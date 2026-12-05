package cn.paperfly.workbench

import android.app.Activity
import android.graphics.Insets
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout

/** A modal surface in the existing window; never changes wallpaper or live Surface ownership. */
internal class HostModalSurface(
    activity: Activity,
    private val panel: View,
    private val dismiss: Runnable,
    private val fit: Runnable,
) {
    private val host: FrameLayout = activity.findViewById(android.R.id.content)
    private val overlay = FrameLayout(activity)
    private val previousFocus: View? = activity.currentFocus
    private val hidden = ArrayList<View>()
    private val accessibility = ArrayList<Int>()
    private val blurred = ArrayList<View>()
    private var showing = false
    private var exiting = false

    init {
        overlay.setBackgroundColor(0x4a080a0e)
        overlay.isClickable = true
        overlay.setOnClickListener { dismiss.run() }
        overlay.translationZ = WorkbenchUi.dp(panel.context, 100f).toFloat()
        overlay.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (showing && (r - l != or - ol || b - t != ob - ot)) fit.run()
        }
        overlay.setOnApplyWindowInsetsListener { _, insets ->
            if (showing) overlay.post(fit)
            insets
        }
        panel.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (showing && (r - l != or - ol || b - t != ob - ot)) overlay.post(fit)
        }
    }

    fun show() {
        if (showing) return
        if (exiting) finishExit()
        showing = true
        (panel.parent as? ViewGroup)?.removeView(panel)
        for (i in 0 until host.childCount) {
            val child = host.getChildAt(i)
            hidden.add(child)
            accessibility.add(child.importantForAccessibility)
            child.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val radius = WorkbenchUi.dp(panel.context, 6f).toFloat()
                child.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
                blurred.add(child)
            }
        }
        panel.isClickable = true
        panel.isFocusableInTouchMode = true
        panel.elevation = WorkbenchUi.dp(panel.context, 24f).toFloat()
        panel.alpha = 0f
        panel.scaleX = .95f
        panel.scaleY = .95f
        panel.translationY = WorkbenchUi.dp(panel.context, 8f).toFloat()
        overlay.addView(panel, FrameLayout.LayoutParams(1, 1))
        overlay.alpha = 0f
        host.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        panel.requestFocus()
        overlay.animate().alpha(1f).setDuration(150).setInterpolator(DecelerateInterpolator()).start()
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
            .setDuration(190).setInterpolator(DecelerateInterpolator(1.6f)).start()
    }

    fun isShowing(): Boolean = showing

    fun available(screen: Rect, safe: Insets, keyboard: Int): Rect {
        val origin = IntArray(2)
        host.getLocationOnScreen(origin)
        val w = if (host.width > 0) host.width else screen.width()
        val h = if (host.height > 0) host.height else screen.height()
        return Rect(
            maxOf(0, screen.left + safe.left - origin[0]),
            maxOf(0, screen.top + safe.top - origin[1]),
            minOf(w, screen.right - safe.right - origin[0]),
            minOf(h, screen.bottom - maxOf(safe.bottom, keyboard) - origin[1]),
        )
    }

    fun place(width: Int, height: Int, safe: Rect, anchor: View?) {
        val gap = WorkbenchUi.dp(panel.context, 16f)
        var x = safe.left + (safe.width() - width) / 2
        var y = safe.top + (safe.height() - height) / 2
        if (anchor != null && anchor.isAttachedToWindow) {
            val a = IntArray(2)
            val o = IntArray(2)
            anchor.getLocationOnScreen(a)
            host.getLocationOnScreen(o)
            x = maxOf(safe.left + gap, minOf(a[0] - o[0], safe.right - width - gap))
            y = maxOf(safe.top + gap, minOf(a[1] + anchor.height - o[1] + gap / 2, safe.bottom - height - gap))
        }
        val lp = panel.layoutParams as FrameLayout.LayoutParams
        if (lp.width != width || lp.height != -2 || lp.leftMargin != x || lp.topMargin != y) {
            lp.width = width
            lp.height = -2
            lp.leftMargin = x
            lp.topMargin = y
            panel.layoutParams = lp
        }
    }

    fun dismiss() {
        if (!showing) return
        showing = false
        exiting = true
        overlay.animate().cancel()
        panel.animate().cancel()
        overlay.isClickable = false
        panel.isClickable = false
        restoreHostState()
        if (!overlay.isAttachedToWindow) {
            finishExit()
            return
        }
        overlay.animate().alpha(0f).setDuration(115).setInterpolator(DecelerateInterpolator())
            .withEndAction { finishExit() }.start()
        panel.animate().alpha(0f).scaleX(.96f).scaleY(.96f)
            .translationY(WorkbenchUi.dp(panel.context, 6f).toFloat())
            .setDuration(115).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun restoreHostState() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            for (child in blurred) child.setRenderEffect(null)
        }
        blurred.clear()
        for (i in hidden.indices) hidden[i].importantForAccessibility = accessibility[i]
        hidden.clear()
        accessibility.clear()
        previousFocus?.let { if (it.isAttachedToWindow) it.requestFocus() }
    }

    private fun finishExit() {
        if (!exiting) return
        exiting = false
        overlay.animate().cancel()
        panel.animate().cancel()
        host.removeView(overlay)
        overlay.removeView(panel)
        overlay.isClickable = true
        panel.isClickable = true
    }
}
