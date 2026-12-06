package cn.paperfly.workbench.live

import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log

/**
 * Resizes live displays, one window at a time or the whole scene.
 *
 * Kept apart from [LiveWindowEngine.openInstance] because resizing has its own lifecycle: it may
 * have to reattach the Surface on Android 11 while the system animation is still running, and the
 * stage treats the reply as a frame-synchronisation signal rather than a simple success flag.
 */
internal class DisplayResize(private val engine: LiveWindowEngine) {
    fun resizeOne(id: Int, width: Int, height: Int, density: Int, fullscreen: Boolean): Bundle {
        val result = Bundle()
        result.putBoolean("resumed", false)
        val w = engine.windows[id]
        try {
            if (w == null || width < 320 || height < 320 || width > 3200 || height > 3200 ||
                density < 100 || density > 640
            ) {
                throw IllegalArgumentException("窗口参数无效")
    }
        if (!engine.presentation.isPresented()) throw IllegalStateException("工作台已暂离")
        val changed = w.width != width || w.height != height || w.density != density
        val frameAfter = longArrayOf(0)
        val resized = LiveWindowActivity.runResumed(
            ArrayList(engine.windows.values), intArrayOf(id), { LiveTaskVisibility() },
        ) {
            if (changed) {
                frameAfter[0] = if (fullscreen && w.area == null && Build.VERSION.SDK_INT == Build.VERSION_CODES.R) {
                    reattachResizedSurface(w, width, height, density)
                } else {
                    resizeWindow(w, width, height, density)
                }
            }
            w.width = width
            w.height = height
            w.density = density
        }
        for (display in resized.resumedDisplays()) if (display == id) result.putBoolean("resumed", true)
        result.putBoolean("success", resized.success)
        if (resized.success && changed) result.putLong("frameAfterNanos", frameAfter[0])
        if (!resized.success) result.putString("detail", resized.detail)
    } catch (error: Exception) {
        result.putString("detail", error.toString())
    }
    return result
}

    fun resize(width: Int, height: Int, density: Int): Bundle {
        val result = Bundle()
        result.putIntArray("resumedDisplays", IntArray(0))
        val changed = ArrayList<LiveWindowEngine.Window>()
        try {
            if (width < 320 || height < 320 || width > 3200 || height > 3200 ||
                density < 100 || density > 640
            ) {
                throw IllegalArgumentException("画布尺寸无效")
        }
        if (!engine.presentation.isPresented()) throw IllegalStateException("工作台已暂离")
        val targets = ArrayList(engine.windows.values)
        val displays = IntArray(targets.size) { targets[it].displayId() }
        val resized = LiveWindowActivity.runResumed(
            ArrayList(targets), displays, { LiveTaskVisibility() },
        ) {
            try {
                for (w in targets) {
                    resizeWindow(w, width, height, density)
                    changed.add(w)
                }
                for (w in changed) {
                    w.width = width
                    w.height = height
                    w.density = density
                }
            } catch (error: Exception) {
                for (w in changed) {
                    try {
                        resizeWindow(w, w.width, w.height, w.density)
                    } catch (rollback: Exception) {
                        Log.e("WorkbenchLive", "Resize rollback failed", rollback)
                    }
                }
                throw error
            }
        }
        result.putBoolean("success", resized.success)
        result.putIntArray("resumedDisplays", resized.resumedDisplays())
        if (!resized.success) {
            result.putString("detail", resized.detail)
            Log.e("WorkbenchLive", "Resize failed: " + resized.detail)
        } else {
            println("RESIZE windows=${changed.size} ${width}x$height density=$density")
        }
        } catch (error: Exception) {
            result.putString("detail", error.toString())
            Log.e("WorkbenchLive", "Resize failed", error)
        }
        return result
    }

    @Throws(Exception::class)
private fun resizeWindow(window: LiveWindowEngine.Window, width: Int, height: Int, density: Int): Long {
    window.area?.let { return it.resize(width, height, density) }
    // Ordinary displays have no synchronized WM transaction. Frames queued before the
    // resize call completes can still contain the previous display geometry.
    window.display.resize(width, height, density)
    return System.nanoTime()
}

@Throws(Exception::class)
private fun reattachResizedSurface(window: LiveWindowEngine.Window, width: Int, height: Int, density: Int): Long {
    // Android 11 can keep the previous compositor projection after resizing in place.
    // Give its detached state a display traversal before reattaching the same producer.
    if (!window.surfaceAttached) return resizeWindow(window, width, height, density)
    window.display.surface = null
    try {
        SystemClock.sleep(50)
        window.display.resize(width, height, density)
        return System.nanoTime()
    } finally {
        window.display.surface = window.surface
    }
}

}
