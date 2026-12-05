package cn.paperfly.workbench.activation

import android.content.Context
import android.os.Build
import android.provider.Settings

/** Read-only settings adapter. OEM keys may be unavailable; unknown is distinct from disabled. */
internal class AdbDebugState private constructor(
    @JvmField val usb: Int,
    @JvmField val wireless: Int,
    @JvmField val charging: Int,
) {
    fun diagnostic(): String = "usb=$usb wireless=$wireless charging=$charging"

    fun connectionHint(): String = AdbPrerequisites.connectionHint(Build.MANUFACTURER, usb, wireless, charging)

    companion object {
        @JvmStatic
        fun read(context: Context): AdbDebugState = AdbDebugState(
            read(context, Settings.Global.ADB_ENABLED),
            read(context, "adb_wifi_enabled"),
            read(context, "allow_charging_adb"),
        )

        private fun read(context: Context, key: String): Int = try {
            Settings.Global.getInt(context.contentResolver, key, -1)
        } catch (inaccessible: RuntimeException) {
            -1
        }
    }
}
