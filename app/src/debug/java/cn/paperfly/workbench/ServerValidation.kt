package cn.paperfly.workbench

import android.content.Context
import android.os.SystemClock
import cn.paperfly.workbench.bridge.WorkbenchService
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.FileReader
import java.io.IOException
import java.nio.charset.StandardCharsets
import org.json.JSONObject

/** One-shot, shell-armed offline QA restoration. No Binder method or normal app UI can arm it. */
internal object ServerValidation {
    private val CONNECTED = Regex("(?m)^\\s*connected=(true|false)\\s*$")

    @JvmStatic
    fun attach(context: Context) {
        val arm = File("/data/local/tmp/paperfly-workbench-offline-restore.once")
        val runId = try {
            BufferedReader(FileReader(arm)).use { it.readLine() }
        } catch (error: Exception) {
            return
        } ?: return
        val args = runId.split(" ")
        val nonce = args[0]
        val unplugged = args.size == 2 && args[1] == "unplugged"
        if (!nonce.matches(Regex("[0-9a-f]{32}")) || !arm.delete()) return
        Thread({
            val log = File("/data/local/tmp/paperfly-workbench-offline-restore.log")
            val until = SystemClock.elapsedRealtime() + 28800000
            try {
                while (SystemClock.elapsedRealtime() < until) {
                    val usbDump = WorkbenchService.run("/system/bin/dumpsys", "usb").output
                    val usb = CONNECTED.find(usbDump)
                    if (usb == null) {
                        Thread.sleep(500)
                        continue
                    }
                    val connected = usb.groupValues[1].toBoolean()
                    val usbSetting = setting("adb_enabled")
                    val wifiSetting = setting("adb_wifi_enabled")
                    if (wifiSetting == "0" && (if (unplugged) !connected else usbSetting == "0")) {
                        append(
                            log,
                            (if (unplugged) "wifi_off_usb_unplugged " else "both_off ") +
                                System.currentTimeMillis() + " helper_pid=" + android.os.Process.myPid(),
                        )
                        Thread.sleep(8000)
                        val adbd = WorkbenchService.run("/system/bin/pidof", "adbd").output.trim()
                        append(log, "adbd_after_8s=$adbd")
                        val signal = JSONObject().put("run_id", nonce)
                            .put("usb_debugging", usbSetting.toInt())
                            .put("wireless_debugging", 0)
                            .put("usb_connected", connected)
                            .put("condition", if (unplugged) "wireless_off_usb_unplugged" else "both_debug_settings_off")
                            .put("helper_pid", android.os.Process.myPid())
                            .put("adbd_pid_after_8s", adbd)
                            .put("at", System.currentTimeMillis())
                        val external = File("/sdcard/Android/data/cn.paperfly.workbench/files/offline-transports-off.json")
                        FileOutputStream(external).use {
                            it.write(signal.toString().toByteArray(StandardCharsets.UTF_8))
                            it.fd.sync()
                        }
                        Thread.sleep(42000)
                        if (!unplugged) WorkbenchService.run("/system/bin/settings", "put", "global", "adb_enabled", "1")
                        WorkbenchService.run("/system/bin/settings", "put", "global", "adb_wifi_enabled", "1")
                        append(log, "restored " + System.currentTimeMillis() + " helper_pid=" + android.os.Process.myPid())
                        return@Thread
                    }
                    Thread.sleep(2000)
                }
                append(log, "expired without changing settings")
            } catch (error: Exception) {
                try {
                    append(log, "error $error")
                } catch (ignored: Exception) {
                }
            }
        }, "offline-validation-restore").start()
    }

    private fun setting(name: String): String =
        WorkbenchService.run("/system/bin/settings", "get", "global", name).output.trim()

    @Throws(IOException::class)
    private fun append(file: File, value: String) {
        FileOutputStream(file, true).use {
            it.write((value + "\n").toByteArray(StandardCharsets.UTF_8))
            it.fd.sync()
        }
    }
}
