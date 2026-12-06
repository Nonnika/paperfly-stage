package cn.paperfly.workbench.bridge

import android.content.Context
import cn.paperfly.workbench.StandaloneServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID

internal object Activation {
    const val COMMAND: String = "adb shell 'APK=\$(pm path cn.paperfly.workbench | cut -d: -f2 | head -n 1); " +
        "if [ -n \"\$APK\" ] && SCRIPT=\$(unzip -p \"\$APK\" assets/activate.sh) && [ -n \"\$SCRIPT\" ]; " +
        "then printf \"%s\\n\" \"\$SCRIPT\" | sh; else exit 1; fi'"

    // Keep the file available to USB launchers shipped before APK assets were supported.
    @JvmStatic
    @Throws(IOException::class)
    fun writeScript(context: Context) {
        val dir = context.getExternalFilesDir(null)
            ?: throw IOException("应用文件目录不可用，请解锁设备后重试")
        val temporary = File(dir, "activate.sh.tmp")
        FileOutputStream(temporary).use { out ->
            out.write(scriptBody(context).toByteArray(StandardCharsets.UTF_8))
            out.fd.sync()
        }
        if (!temporary.renameTo(File(dir, "activate.sh"))) throw IOException("无法生成 USB 激活脚本")
    }

    @JvmStatic
    @Throws(IOException::class)
    fun scriptBody(context: Context): String {
        context.assets.open("activate.sh").use { script ->
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) {
                val count = script.read(buffer)
                if (count == -1) break
                bytes.write(buffer, 0, count)
            }
            return String(bytes.toByteArray(), StandardCharsets.UTF_8)
        }
    }

    @JvmStatic
    fun rootScriptBody(request: UUID): String =
        // Never execute the USB script or follow files in the shell-owned temporary directory as root.
        "PATH=/system/bin; export PATH\n" +
            "[ \"\$(id -u)\" = 0 ] || exit 41\n" +
            "APK=\$(pm path --user 0 cn.paperfly.workbench | sed -n 's/^package://p' | head -n 1)\n" +
            "[ -r \"\$APK\" ] && [ -x /system/bin/app_process ] && [ -x /system/bin/nohup ] || exit 42\n" +
            "CLASSPATH=\"\$APK\" /system/bin/nohup /system/bin/app_process /system/bin" +
            " cn.paperfly.workbench.StandaloneServer $request >/dev/null 2>&1 </dev/null &\n"
}
