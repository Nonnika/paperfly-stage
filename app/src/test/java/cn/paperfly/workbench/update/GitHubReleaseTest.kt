package cn.paperfly.workbench.update

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class GitHubReleaseTest {
    @Throws(Exception::class)
    private fun apk(): JSONObject = JSONObject()
        .put("name", NAME)
        .put("browser_download_url", DOWNLOAD)
        .put("state", "uploaded")
        .put("size", 1024)
        .put("digest", "sha256:$SHA256")

    @Throws(Exception::class)
    private fun release(): JSONObject = JSONObject()
        .put("tag_name", "v$VERSION")
        .put("draft", false)
        .put("prerelease", false)
        .put("body", "更新说明")
        .put("assets", JSONArray().put(apk()))

    @Throws(Exception::class)
    private fun parse(value: JSONObject): UpdateRelease? = GitHubRelease.parse(value.toString(), "1.9.9")

    @Test
    @Throws(Exception::class)
    fun findsStableApkAndRequiresHigherInstalledVersionCode() {
        val selected = parse(release())!!
        assertEquals(VERSION, selected.version)
        assertEquals(1024L, selected.size)
        assertEquals(SHA256, selected.sha256)
        assertEquals(URI.create(DOWNLOAD), selected.url)
        assertEquals("更新说明", selected.notes)
        assertTrue(selected.matchesArchive(VERSION, 205, 204))
        assertFalse(selected.matchesArchive(VERSION, 204, 204))
        assertFalse(selected.matchesArchive(VERSION, 203, 204))
        assertFalse(selected.matchesArchive("1.10.3", 205, 204))
    }

    @Test
    @Throws(Exception::class)
    fun skipsSameOlderDraftAndPrereleaseMetadata() {
        assertNull(GitHubRelease.parse(release().toString(), VERSION))
        assertNull(GitHubRelease.parse(release().toString(), "2.0.0"))
        assertNull(parse(release().put("draft", true)))
        assertNull(parse(release().put("prerelease", true)))
        assertThrows(Exception::class.java) { parse(release().put("tag_name", "v1.10.3-rc.1")) }
    }

    @Test
    @Throws(Exception::class)
    fun rejectsMissingDuplicateOrUnverifiedApk() {
        assertThrows(Exception::class.java) { parse(release().put("assets", JSONArray())) }
        assertThrows(Exception::class.java) { parse(release().put("assets", JSONArray().put(apk()).put(apk()))) }
        for (item in arrayOf(
            arrayOf<Any>("name", "other.apk"),
            arrayOf<Any>("state", "new"),
            arrayOf<Any>("size", UpdateRelease.MAX_APK_BYTES + 1),
            arrayOf<Any>("digest", "sha256:abc"),
            arrayOf<Any>("digest", JSONObject.NULL),
            arrayOf<Any>("browser_download_url", DOWNLOAD.replace("/businiaoyo/", "/another-owner/")),
            arrayOf<Any>("browser_download_url", DOWNLOAD.replace("https:", "http:")),
            arrayOf<Any>("browser_download_url", "$DOWNLOAD?extra=1"),
        )) {
            val invalid = release().put("assets", JSONArray().put(apk().put(item[0] as String, item[1])))
            assertThrows(Exception::class.java) { parse(invalid) }
        }
    }

    @Test
    fun followsOnlyGitHubReleaseCdnWithHttpsAndSignedQuery() {
        val path = "/github-production-release-asset/145784175/asset"
        val legitimate = "https://release-assets.githubusercontent.com$path?signature=example"
        assertEquals(URI.create(legitimate), GitHubRelease.downloadRedirect(legitimate))
        for (url in arrayOf<String?>(
            null,
            path,
            legitimate.replace("https:", "http:"),
            legitimate.replace(".com", ".com.evil.test"),
            legitimate.replace(".com", ".com:8080"),
            legitimate.replace("://", "://account@"),
            "$legitimate#fragment",
            legitimate.replace(path, "/elsewhere/asset"),
            legitimate.replace(path, "/github-production-release-asset/../elsewhere"),
        )) {
            assertThrows(IllegalArgumentException::class.java) { GitHubRelease.downloadRedirect(url) }
        }
    }

    companion object {
        private const val VERSION = "1.10.2"
        private const val NAME = "OpenWorkbench-$VERSION-public-debug.apk"
        private const val DOWNLOAD =
            "https://github.com/businiaoyo/paperfly-stage/releases/download/v$VERSION/$NAME"
        private val SHA256 = "a".repeat(64)
    }
}
