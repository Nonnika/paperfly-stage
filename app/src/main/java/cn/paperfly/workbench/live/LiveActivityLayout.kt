package cn.paperfly.workbench.live

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.graphics.Rect
import android.os.Bundle
import android.os.IBinder
import android.view.WindowInsets
import java.lang.reflect.Method

/** Reads optional platform layout metadata after the engine has verified the task's ownership. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal object LiveActivityLayout {
    @JvmStatic
    fun read(task: Any?, top: ComponentName, width: Int, height: Int, density: Int): Bundle {
        val result = Bundle()
        val activity = field(task, "topActivityInfo")
        if (activity !is ActivityInfo) return result
        if (top.packageName != activity.packageName) return result
        val compat = field(task, "appCompatTaskInfo")
        val letterboxed = isLetterboxed(compat)
        result.putBoolean("success", true)
        result.putString("component", top.flattenToShortString())
        result.putBoolean("fixedPortrait", fixedPortrait(activity.screenOrientation))
        result.putBoolean("letterboxed", letterboxed)
        result.putInt("canvasWidth", width)
        result.putInt("canvasHeight", height)
        result.putInt("densityDpi", density)

        if (letterboxed && field(task, "isTopActivityTransparent") != true) {
            // These coordinates are local to the display. Workbench task areas start at (0, 0).
            var bounds = contained(field(compat, "topActivityLetterboxBounds"), width, height)
            if (bounds == null) {
                // Some releases expose app bounds independently of letterbox bounds. Use them
                // only when they agree with the reported inner letterbox dimensions, so that
                // insets inside the Activity never get mistaken for an empty margin.
                val appBounds = contained(field(compat, "topActivityAppBounds"), width, height)
                if (appBounds != null &&
                    appBounds.width() == field(compat, "topActivityLetterboxWidth") &&
                    appBounds.height() == field(compat, "topActivityLetterboxHeight")
                ) {
                    bounds = appBounds
                }
            }
            if (bounds != null) {
                result.putInt("left", bounds.left)
                result.putInt("top", bounds.top)
                result.putInt("right", bounds.right)
                result.putInt("bottom", bounds.bottom)
            }
        }
        return result
    }

    /** Read display-local IME visibility, including an IME spanning an Activity's margins. */
    @JvmStatic
    fun reportImeVisibility(result: Bundle, windowManager: Any?, displayId: Int) {
        if (windowManager == null) return
        try {
            val stateType = Class.forName("android.view.InsetsState")
            val state = stateType.getConstructor().newInstance()
            // System bar consumption is returned separately. The filled InsetsState carries
            // visibility for sources on this display, without limiting it to app bounds.
            windowManager.javaClass.getMethod("getWindowInsets", Int::class.javaPrimitiveType, IBinder::class.java, stateType)
                .invoke(windowManager, displayId, null, state)
            val displayFrame = stateType.getMethod("getDisplayFrame").invoke(state)
            if (displayFrame !is Rect || displayFrame.isEmpty) return
            val sourceAt: Method = stateType.getMethod("sourceAt", Int::class.javaPrimitiveType)
            val size = stateType.getMethod("sourceSize").invoke(state) as Int
            for (index in 0 until size) {
                val source = sourceAt.invoke(state, index)
                val type = source.javaClass.getMethod("getType").invoke(source) as Int
                if (type == WindowInsets.Type.ime() &&
                    source.javaClass.getMethod("isVisible").invoke(source) == true
                ) {
                    result.putBoolean("imeVisible", true)
                    return
                }
            }
            result.putBoolean("imeVisible", false)
        } catch (unavailable: ReflectiveOperationException) {
            // OEMs may omit these APIs. Leave the visibility state unknown.
        } catch (unavailable: RuntimeException) {
        } catch (unavailable: LinkageError) {
        }
    }

    private fun fixedPortrait(orientation: Int): Boolean = when (orientation) {
        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
        ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
        ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT,
        ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT,
        -> true
        else -> false
    }

    private fun isLetterboxed(compat: Any?): Boolean {
        if (compat == null) return false
        return try {
            compat.javaClass.getMethod("isTopActivityLetterboxed").invoke(compat) == true
        } catch (unavailable: ReflectiveOperationException) {
            field(compat, "topActivityBoundsLetterboxed") == true
        } catch (unavailable: SecurityException) {
            field(compat, "topActivityBoundsLetterboxed") == true
        }
    }

    private fun contained(value: Any?, width: Int, height: Int): Rect? {
        if (value !is Rect) return null
        return if (!value.isEmpty && value.left >= 0 && value.top >= 0 &&
            value.right <= width && value.bottom <= height
        ) {
            value
        } else {
            null
        }
    }

    private fun field(target: Any?, name: String): Any? {
        if (target == null) return null
        return try {
            target.javaClass.getField(name).get(target)
        } catch (unavailable: ReflectiveOperationException) {
            null
        } catch (unavailable: SecurityException) {
            null
        }
    }
}
