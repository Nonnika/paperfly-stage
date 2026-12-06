package cn.paperfly.workbench.update

import org.json.JSONObject
import java.net.URI
import java.util.regex.Pattern

/** Stable Android releases published by the project's public GitHub repository. */
internal object GitHubRelease {
    private const val REPOSITORY = "businiaoyo/paperfly-stage"
    const val PAGE = "https://github.com/$REPOSITORY/releases/latest"
    @JvmField
    val LATEST: URI = URI.create("https://api.github.com/repos/$REPOSITORY/releases/latest")
    private val VERSION: Pattern =
        Pattern.compile("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})")

    @JvmStatic
    @Throws(Exception::class)
    fun parse(body: String, installedVersion: String): UpdateRelease? {
        val release = JSONObject(body)
        if (release.getBoolean("draft") || release.getBoolean("prerelease")) return null
        val tag = release.getString("tag_name")
        val published = VERSION.matcher(if (tag.startsWith("v")) tag.substring(1) else "")
        UpdateRelease.require(published.matches(), "GitHub 发布标签不是正式版本")
        val installed = VERSION.matcher(installedVersion)
        UpdateRelease.require(installed.matches(), "当前版本不支持 GitHub 正式版更新")
        if (compare(published, installed) <= 0) return null

        val version = published.group()
        val filename = "OpenWorkbench-$version-public-debug.apk"
        val url = URI.create("https://github.com/$REPOSITORY/releases/download/$tag/$filename")
        val assets = release.getJSONArray("assets")
        var apk: JSONObject? = null
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            if (filename != asset.optString("name")) continue
            UpdateRelease.require(apk == null, "GitHub 发布包含重复安装包")
            apk = asset
        }
        UpdateRelease.require(apk != null && "uploaded" == apk!!.optString("state"), "GitHub 发布缺少 Android 安装包")
        UpdateRelease.require(url.toString() == apk!!.getString("browser_download_url"), "GitHub 安装包地址无效")
        val digest = apk!!.getString("digest")
        UpdateRelease.require(digest.startsWith("sha256:"), "GitHub 安装包缺少 SHA-256 校验值")
        return UpdateRelease.fromGitHub(
            version, release.optString("body", ""), url,
            UpdateRelease.integer(apk!!, "size"), digest.substring(7),
        )
    }

    @JvmStatic
    fun downloadRedirect(location: String?): URI {
        UpdateRelease.require(location != null, "GitHub 下载重定向缺少地址")
        val target = try {
            URI.create(location!!)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("GitHub 下载跳转地址无效")
        }
        UpdateRelease.require(
            "https" == target.scheme &&
                "release-assets.githubusercontent.com" == target.host &&
                (target.port == -1 || target.port == 443) &&
                target.userInfo == null && target.fragment == null &&
                target.rawPath.startsWith("/github-production-release-asset/") &&
                target.normalize() == target,
            "GitHub 下载跳转目标无效",
        )
        return target
    }

    private fun compare(first: java.util.regex.Matcher, second: java.util.regex.Matcher): Int {
        for (i in 1..3) {
            val result = Integer.compare(
                Integer.parseInt(first.group(i) ?: "0"),
                Integer.parseInt(second.group(i) ?: "0"),
            )
            if (result != 0) return result
        }
        return 0
    }
}
