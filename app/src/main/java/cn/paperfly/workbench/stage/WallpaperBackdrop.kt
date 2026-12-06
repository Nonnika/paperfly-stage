package cn.paperfly.workbench.stage

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import java.util.function.Consumer
import kotlin.math.min
import kotlin.math.roundToInt

/** System-composited home wallpaper, without wallpaper file access or a shell theme API. */
internal class WallpaperBackdrop : AutoCloseable {
    private var window: Window? = null
    private var manager: WindowManager? = null
    private var listener: Consumer<Boolean>? = null

    @JvmOverloads
    fun apply(target: Window, wm: WindowManager, scene: View, picker: Boolean = false) {
        close()
        window = target
        manager = wm
        target.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        target.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        target.decorView.setBackgroundColor(Color.TRANSPARENT)
        if (Build.VERSION.SDK_INT >= 31) {
            target.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            val radius = min(150, (60 * scene.resources.displayMetrics.density).roundToInt())
            target.attributes = target.attributes.also { it.setBlurBehindRadius(radius) }
            val callback = Consumer<Boolean> { enabled ->
                scene.setBackgroundColor(
                    if (picker) {
                        if (enabled) 0xc4101928.toInt() else 0xed101928.toInt()
                    } else {
                        if (enabled) 0x75202b3b else 0xc0202b3b.toInt()
                    },
                )
            }
            listener = callback
            wm.addCrossWindowBlurEnabledListener(callback)
        } else {
            scene.setBackgroundColor(if (picker) 0xed101928.toInt() else 0xb0202b3b.toInt())
        }
    }

    override fun close() {
        if (Build.VERSION.SDK_INT >= 31) {
            val activeManager = manager
            val activeListener = listener
            if (activeManager != null && activeListener != null) {
                activeManager.removeCrossWindowBlurEnabledListener(activeListener)
            }
        }
        window?.let {
            it.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER or WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            if (Build.VERSION.SDK_INT >= 31) {
                it.attributes = it.attributes.also { attrs -> attrs.setBlurBehindRadius(0) }
            }
        }
        window = null
        manager = null
        listener = null
    }
}
