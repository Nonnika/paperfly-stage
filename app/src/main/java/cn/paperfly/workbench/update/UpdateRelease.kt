package cn.paperfly.workbench.update

import org.json.JSONObject
import java.net.URI
import java.util.Locale

/** Validated release metadata; no credentials, Android objects or workspace configuration. */
class UpdateRelease private constructor(
    @JvmField val versionCode: Long,
    @JvmField val version: String,
    @JvmField val notes: String,
    @JvmField val url: URI,
    @JvmField val size: Long,
    @JvmField val sha256: String,
) {
    fun matchesArchive(name: String?, code: Long, installedCode: Long): Boolean =
        code > installedCode && version == name &&
            (versionCode == APK_VERSION_CODE_ONLY || versionCode == code)

    override fun toString(): String = "UpdateRelease($version, $size bytes)"

    companion object {
        const val APP_ID = "open-workbench"
        const val CHANNEL = "stable"
        const val MAX_APK_BYTES = 128L * 1024 * 1024
        private const val APK_VERSION_CODE_ONLY = 0L

        @JvmStatic
        @Throws(Exception::class)
        fun parse(body: String, origin: URI, current: Long): UpdateRelease {
            val value = JSONObject(body)
            require(integer(value, "schemaVersion") == 1L, "更新清单版本不支持")
            require(APP_ID == value.getString("appId") && CHANNEL == value.getString("channel")) {
                "更新清单不属于开放工作台"
            }
            val code = integer(value, "versionCode")
            require(code > current && code <= Int.MAX_VALUE) { "更新版本必须高于当前版本" }
            val version = value.getString("version")
            require(version.trim().isNotEmpty() && version.length <= 64) { "更新版本名称无效" }
            val notes = value.optString("notes", "")
            val artifact = value.getJSONObject("artifact")
            require(
                "android" == artifact.getString("platform") &&
                    "universal" == artifact.getString("arch") &&
                    "apk" == artifact.getString("kind")
            ) { "更新包平台不匹配" }
            require("application/vnd.android.package-archive" == artifact.getString("contentType")) {
                "更新文件不是 APK"
            }
            val url = URI(artifact.getString("url"))
            require(
                url.host != null && url.host.equals(origin.host, ignoreCase = true) &&
                    port(url) == port(origin) &&
                    url.scheme.equals(origin.scheme, ignoreCase = true) &&
                    url.userInfo == null && url.fragment == null && url.query == null &&
                    url.path.startsWith("/api/v1/artifacts/") && url.normalize() == url
            ) { "更新包地址不属于当前更新中心" }
            return validated(code, version, notes, url, integer(artifact, "size"), artifact.getString("sha256"))
        }

        @JvmStatic
        internal fun fromGitHub(version: String, notes: String, url: URI, size: Long, hash: String): UpdateRelease =
            validated(APK_VERSION_CODE_ONLY, version, notes, url, size, hash)

        private fun validated(code: Long, version: String, notes: String, url: URI, size: Long, hash: String): UpdateRelease {
            require(notes.length <= 16000) { "更新说明过长" }
            require(size in 1..MAX_APK_BYTES) { "更新包大小无效" }
            val normalized = hash.lowercase(Locale.ROOT)
            require(SHA256.matches(normalized)) { "更新包校验信息无效" }
            return UpdateRelease(code, version, notes, url, size, normalized)
        }

        private fun port(url: URI): Int = when {
            url.port >= 0 -> url.port
            "https".equals(url.scheme, ignoreCase = true) -> 443
            else -> 80
        }

        @JvmStatic
        @Throws(Exception::class)
        internal fun integer(value: JSONObject, key: String): Long {
            val raw = value.get(key).toString()
            require(INTEGER.matches(raw)) { "更新清单整数无效" }
            return raw.toLong()
        }

        @JvmStatic
        internal fun require(valid: Boolean, message: String) {
            if (!valid) throw IllegalArgumentException(message)
        }

        private val SHA256 = Regex("[0-9a-f]{64}")
        private val INTEGER = Regex("[0-9]{1,12}")
    }
}
