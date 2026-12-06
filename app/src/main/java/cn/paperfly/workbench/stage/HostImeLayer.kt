package cn.paperfly.workbench.stage

import android.app.Activity
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/** Keeps fallback IME layered with this Activity without taking input from a live display. */
internal class HostImeLayer(activity: Activity) : AutoCloseable {
    private val decor: View = activity.window.decorView
    private val manager: WindowManager = activity.windowManager
    private val anchor: View = View(activity).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private var closed = false
    private var attached = false
    private val attach = Runnable { attach() }

    init {
        decor.post(attach)
    }

    private fun attach() {
        if (closed || attached || decor.windowToken == null) return
        // Both flags make this child a layering target, but never an input/focus target.
        // The actual host remains focusable + ALT_FOCUSABLE_IM for physical navigation.
        // Without an eligible child, fallback IME can stay parented to the hidden home Activity.
        val params = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        )
        params.token = decor.windowToken
        params.gravity = Gravity.TOP or Gravity.START
        params.title = "Workbench IME layer"
        manager.addView(anchor, params)
        attached = true
    }

    override fun close() {
        closed = true
        decor.removeCallbacks(attach)
        if (attached) {
            manager.removeViewImmediate(anchor)
            attached = false
        }
    }
}
