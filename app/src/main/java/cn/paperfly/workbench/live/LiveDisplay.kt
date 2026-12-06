package cn.paperfly.workbench.live

import android.annotation.SuppressLint
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.display.VirtualDisplayConfig
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.Surface

/** Creates the engine's display, optionally allowing the app to reflow across pane shapes. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal object LiveDisplay {
    @JvmStatic
    fun optionalFlag(owner: Class<*>, name: String): Int = try {
        owner.getField(name).getInt(null)
    } catch (unavailable: NoSuchFieldException) {
        0
    } catch (unavailable: IllegalAccessException) {
        0
    } catch (unavailable: SecurityException) {
        0
    }

    @JvmStatic
    fun virtualDisplayFlags(displayManagerClass: Class<*>, baseFlags: Int): Int {
        val flags = baseFlags or
            optionalFlag(displayManagerClass, "VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH") or
            optionalFlag(displayManagerClass, "VIRTUAL_DISPLAY_FLAG_TRUSTED") or
            optionalFlag(displayManagerClass, "VIRTUAL_DISPLAY_FLAG_OWN_DISPLAY_GROUP")
        // Independent focus can strand the IME client on a card that is no longer selected.
        return LiveFocusPolicy.withSharedFocus(
            flags,
            optionalFlag(displayManagerClass, "VIRTUAL_DISPLAY_FLAG_OWN_FOCUS"),
        )
    }

    @JvmStatic
    fun create(
        manager: DisplayManager,
        packageName: String,
        width: Int,
        height: Int,
        density: Int,
        surface: Surface,
        flags: Int,
    ): VirtualDisplay {
        val name = "OpenWorkbench $packageName"
        if (Build.VERSION.SDK_INT >= 36 && LiveCanvasPolicy.ignoreActivitySizeRestrictions(
                Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT, packageName,
            )
        ) {
            try {
                // Android's optional setting is scoped to this trusted virtual display and
                // must be enabled at creation, before the task reports its first configuration.
                val builder = VirtualDisplayConfig.Builder(name, width, height, density)
                    .setFlags(flags).setSurface(surface)
                VirtualDisplayConfig.Builder::class.java
                    .getMethod("setIgnoreActivitySizeRestrictions", Boolean::class.javaPrimitiveType)
                    .invoke(builder, true)
                val display = manager.createVirtualDisplay(builder.build())
                if (display != null) return display
            } catch (unavailable: ReflectiveOperationException) {
                Log.d("WorkbenchLive", "Per-display size compatibility unavailable", unavailable)
            } catch (unavailable: RuntimeException) {
                Log.d("WorkbenchLive", "Per-display size compatibility unavailable", unavailable)
            } catch (unavailable: LinkageError) {
                Log.d("WorkbenchLive", "Per-display size compatibility unavailable", unavailable)
            }
        }
        return try {
            manager.createVirtualDisplay(name, width, height, density, surface, flags)
        } catch (denied: SecurityException) {
            // Some Android releases expose these flags but do not grant them to shell.
            val ordinaryFlags = flags and
                (optionalFlag(DisplayManager::class.java, "VIRTUAL_DISPLAY_FLAG_TRUSTED") or
                    optionalFlag(DisplayManager::class.java, "VIRTUAL_DISPLAY_FLAG_OWN_DISPLAY_GROUP")).inv()
            if (ordinaryFlags == flags) throw denied
            Log.i("WorkbenchLive", "Using ordinary virtual display after optional flags were denied")
            manager.createVirtualDisplay(name, width, height, density, surface, ordinaryFlags)
        }
    }

    @JvmStatic
    fun isTrusted(display: VirtualDisplay): Boolean =
        (display.display.flags and optionalFlag(Display::class.java, "FLAG_TRUSTED")) != 0
}
