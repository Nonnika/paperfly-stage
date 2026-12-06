package cn.paperfly.workbench.update

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class UpdateReleaseTest {
    @Throws(Exception::class)
    private fun valid(): JSONObject = JSONObject()
        .put("schemaVersion", 1)
        .put("appId", "open-workbench")
        .put("channel", "stable")
        .put("versionCode", 35)
        .put("version", "0.15.0")
        .put("notes", "更新说明")
        .put(
            "artifact",
            JSONObject()
                .put("platform", "android")
                .put("arch", "universal")
                .put("kind", "apk")
                .put("contentType", "application/vnd.android.package-archive")
                .put("size", 20)
                .put("sha256", "a".repeat(64))
                .put("url", "$ORIGIN/api/v1/artifacts/id/app.apk"),
        )

    @Throws(Exception::class)
    private fun parse(value: JSONObject): UpdateRelease =
        UpdateRelease.parse(value.toString(), ORIGIN, 34)

    @Test
    @Throws(Exception::class)
    fun acceptsExactContractAndPreservesNotes() {
        val r = parse(valid())
        assertEquals(35, r.versionCode)
        assertEquals("更新说明", r.notes)
        assertEquals(20L, r.size)
    }

    @Test
    @Throws(Exception::class)
    fun rejectsDifferentAppChannelAndSchema() {
        for (item in arrayOf(
            arrayOf("appId", "mobile-nas"),
            arrayOf("channel", "beta"),
            arrayOf("schemaVersion", "2"),
        )) {
            val v = valid().put(item[0], item[1])
            assertThrows(Exception::class.java) { parse(v) }
        }
        val fractional = valid().put("schemaVersion", 1.5)
        assertThrows(Exception::class.java) { parse(fractional) }
    }

    @Test
    @Throws(Exception::class)
    fun refusesDowngradeSameVersionAndFractionalCodes() {
        for (code in arrayOf<Any>(34, 33, -1, 35.5, 2147483648L)) {
            val v = valid().put("versionCode", code)
            assertThrows(Exception::class.java) { parse(v) }
        }
    }

    @Test
    @Throws(Exception::class)
    fun rejectsOffOriginCredentialsRedirectPathsAndWrongScheme() {
        for (url in arrayOf(
            "http://other.local:8787/api/v1/artifacts/id/app.apk",
            "http://192.0.2.53/api/v1/artifacts/id/app.apk",
            "https://192.0.2.53:8787/api/v1/artifacts/id/app.apk",
            "http://user@192.0.2.53:8787/api/v1/artifacts/id/app.apk",
            "http://192.0.2.53:8787/api/v1/artifacts/../admin",
            "file:///tmp/app.apk",
            "/api/v1/artifacts/id/app.apk",
        )) {
            val v = valid()
            v.getJSONObject("artifact").put("url", url)
            assertThrows(Exception::class.java) { parse(v) }
        }
    }

    @Test
    @Throws(Exception::class)
    fun rejectsBadSizeHashAndTarget() {
        for (size in arrayOf<Any>(0, -1, UpdateRelease.MAX_APK_BYTES + 1, 1.5)) {
            val v = valid()
            v.getJSONObject("artifact").put("size", size)
            assertThrows(Exception::class.java) { parse(v) }
        }
        for (pair in arrayOf(
            arrayOf("sha256", "abc"),
            arrayOf("platform", "darwin"),
            arrayOf("arch", "x64"),
            arrayOf("kind", "zip"),
            arrayOf("contentType", "text/html"),
        )) {
            val v = valid()
            v.getJSONObject("artifact").put(pair[0], pair[1])
            assertThrows(Exception::class.java) { parse(v) }
        }
    }

    @Test
    @Throws(Exception::class)
    fun rejectsMissingTruncatedAndOversizedMetadata() {
        assertThrows(Exception::class.java) { UpdateRelease.parse("{", ORIGIN, 34) }
        val v = valid()
        v.remove("artifact")
        assertThrows(Exception::class.java) { parse(v) }
        val notes = valid().put("notes", "n".repeat(16001))
        assertThrows(Exception::class.java) { parse(notes) }
    }

    companion object {
        private val ORIGIN: URI = URI.create("http://192.0.2.53:8787")
    }
}
