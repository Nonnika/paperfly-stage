package cn.paperfly.workbench.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import cn.paperfly.workbench.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.function.LongConsumer

/** App-UID network/download adapter. It has no access to the privileged workspace service. */
class UpdateClient(context: Context) : AutoCloseable {
    private val context: Context = context.applicationContext
    @Volatile
    private var closed = false
    @Volatile
    private var active: HttpURLConnection? = null

    @Throws(Exception::class)
    private fun open(url: URI, accept: String): HttpURLConnection {
        if (closed) throw IOException("更新操作已取消")
        val connection = URL(url.toString()).openConnection() as HttpURLConnection
        active = connection
        connection.connectTimeout = 8000
        connection.readTimeout = 15000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.setRequestProperty("Accept", accept)
        connection.setRequestProperty("User-Agent", "OpenWorkbench/" + BuildConfig.VERSION_NAME)
        if (closed) {
            connection.disconnect()
            throw IOException("更新操作已取消")
        }
        return connection
    }

    @Throws(Exception::class)
    fun check(): UpdateRelease? {
        val github = usesGitHub()
        val url = if (github) {
            GitHubRelease.LATEST
        } else {
            URI.create(
                BASE + "/api/v1/apps/" + UpdateRelease.APP_ID + "/" + UpdateRelease.CHANNEL +
                    "/latest?platform=android&arch=universal&currentVersionCode=" + BuildConfig.VERSION_CODE,
            )
        }
        val connection = open(url, if (github) "application/vnd.github+json" else "application/json")
        try {
            if (github) connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            val status = connection.responseCode
            if (!github && status == 204) return null
            if (github && (status == 403 || status == 429)) {
                throw IOException("GitHub 暂时限制了更新检查，请稍后重试。")
            }
            if (status != 200) {
                throw IOException((if (github) "GitHub 发布服务" else "更新中心") + "暂不可用（" + status + "）")
            }
            connection.inputStream.use { input ->
                ByteArrayOutputStream().use { bytes ->
                    val buffer = ByteArray(4096)
                    val deadline = System.nanoTime() + 20_000_000_000L
                    while (true) {
                        val count = input.read(buffer)
                        if (count == -1) break
                        if (closed || System.nanoTime() > deadline) throw IOException("更新检查超时或已取消")
                        if (bytes.size() + count > 128 * 1024) throw IOException("更新清单过大")
                        bytes.write(buffer, 0, count)
                    }
                    val body = bytes.toString("UTF-8")
                    return if (github) {
                        GitHubRelease.parse(body, BuildConfig.VERSION_NAME)
                    } else {
                        UpdateRelease.parse(body, URI.create(BASE), BuildConfig.VERSION_CODE.toLong())
                    }
                }
            }
        } finally {
            disconnect(connection)
        }
    }

    @Throws(Exception::class)
    fun download(release: UpdateRelease, progress: LongConsumer): File {
        val directory = File(context.cacheDir, "updates")
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("无法创建更新缓存")
        val partial = File.createTempFile("download-", ".apk", directory)
        var connection: HttpURLConnection? = null
        try {
            connection = open(
                release.url,
                if (usesGitHub()) "application/octet-stream" else "application/vnd.android.package-archive",
            )
            var status = connection.responseCode
            if (usesGitHub() && isRedirect(status)) {
                val target = GitHubRelease.downloadRedirect(connection.getHeaderField("Location"))
                disconnect(connection)
                connection = open(target, "application/octet-stream")
                status = connection.responseCode
            }
            if (status != 200) throw IOException("下载失败，请重新检查更新")
            val length = connection.contentLengthLong
            if (length >= 0 && length != release.size) throw IOException("更新包大小与清单不一致")
            val deadline = System.nanoTime() + 120_000_000_000L
            connection.inputStream.use { input ->
                FileOutputStream(partial).use { output ->
                    UpdateIntegrity.copy(
                        input, output, release.size, release.sha256,
                        { closed || System.nanoTime() > deadline }, progress,
                    )
                    output.fd.sync()
                }
            }
            verifyArchive(partial, release)
            val output = verifiedFile(context)
            if (!partial.renameTo(output)) throw IOException("无法保存更新包")
            return output
        } finally {
            connection?.let { disconnect(it) }
            partial.delete()
        }
    }

    @Throws(Exception::class)
    fun verify(apk: File, release: UpdateRelease) {
        FileInputStream(apk).use { input ->
            UpdateIntegrity.copy(
                input, object : OutputStream() {
                    override fun write(b: Int) {}
                    override fun write(b: ByteArray, off: Int, len: Int) {}
                },
                release.size, release.sha256, { closed }, {},
            )
        }
        verifyArchive(apk, release)
    }

    @Throws(Exception::class)
    private fun verifyArchive(apk: File, release: UpdateRelease) {
        val pm = context.packageManager
        val archive: PackageInfo? = pm.getPackageArchiveInfo(
            apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES,
        )
        val installed: PackageInfo = pm.getPackageInfo(
            context.packageName, PackageManager.GET_SIGNING_CERTIFICATES,
        )
        if (archive == null || context.packageName != archive.packageName ||
            !release.matchesArchive(archive.versionName, archive.longVersionCode, installed.longVersionCode)
        ) {
            throw IOException("更新包的应用或版本不匹配")
        }
        val old = installed.signingInfo
        val next = archive.signingInfo
        if (old == null || next == null) throw IOException("无法核对应用签名")
        val current = signers(next.apkContentsSigners)
        var history = signers(next.signingCertificateHistory)
        if (history.isEmpty()) history = current
        if (!UpdateIntegrity.compatibleSigners(
                old.hasMultipleSigners(), signers(old.apkContentsSigners),
                next.hasMultipleSigners(), current, history,
            )
        ) {
            throw IOException("更新包签名与当前应用不一致")
        }
        val info = archive.applicationInfo
        if (info != null && info.minSdkVersion > android.os.Build.VERSION.SDK_INT) {
            throw IOException("此更新需要更高的 Android 版本")
        }
    }

    private fun disconnect(connection: HttpURLConnection) {
        connection.disconnect()
        if (active === connection) active = null
    }

    override fun close() {
        closed = true
        active?.disconnect()
    }

    companion object {
        private val BASE: String = BuildConfig.UPDATE_ORIGIN
        @JvmField
        val GITHUB_RELEASE_PAGE: String = GitHubRelease.PAGE

        @JvmStatic
        fun usesGitHub(): Boolean = BASE.isEmpty()

        @JvmStatic
        fun verifiedFile(context: Context): File = File(context.cacheDir, "updates/verified.apk")

        private fun isRedirect(code: Int): Boolean =
            code == 301 || code == 302 || code == 303 || code == 307 || code == 308

        @Throws(Exception::class)
        private fun signers(signatures: Array<Signature>?): Set<String> {
            val result = HashSet<String>()
            if (signatures != null) {
                for (signature in signatures) {
                    result.add(
                        UpdateIntegrity.hex(MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())),
                    )
                }
            }
            return result
        }
    }
}
