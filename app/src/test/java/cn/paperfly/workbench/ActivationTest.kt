package cn.paperfly.workbench

import cn.paperfly.workbench.bridge.Activation
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths
import java.util.UUID
import org.junit.Test

import org.junit.Assert.*

class ActivationTest {
    @Test
    fun rootBootstrapLoadsOnlyInstalledApkAndAvoidsShellFiles() {
        val request = UUID.randomUUID()
        val script = Activation.rootScriptBody(request)
        assertTrue(script.contains("[ \"$(id -u)\" = 0 ] || exit 41"))
        assertTrue(script.contains("pm path --user 0 cn.paperfly.workbench"))
        assertTrue(script.contains("cn.paperfly.workbench.StandaloneServer $request"))
        assertFalse(script.contains("/data/local/tmp"))
        assertFalse(script.contains("activate.sh"))
    }

    @Test
    @Throws(Exception::class)
    fun usbScriptChecksShellIdentityBeforeTouchingShellFiles() {
        val script = String(Files.readAllBytes(Paths.get("src/main/assets/activate.sh")), StandardCharsets.UTF_8)
        val shellCheck = script.indexOf("[ \"$(id -u)\" = 2000 ]")
        assertTrue(shellCheck >= 0 && shellCheck < script.indexOf("/data/local/tmp/"))
    }
}
