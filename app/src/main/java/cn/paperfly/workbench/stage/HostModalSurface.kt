package cn.paperfly.workbench.stage

import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Insets
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.WorkbenchUi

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
    private var blurAnimator: ValueAnimator? = null
    private var showing = false
    private var exiting = false

    init {
        overlay.setBackgroundColor(0x380f172a)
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
            blurred.add(child)
        }
        panel.isClickable = true
        panel.isFocusableInTouchMode = true
        WorkbenchUi.applySoftShadow(panel, 26f, 0x80, 0x40)
        overlay.addView(panel, FrameLayout.LayoutParams(1, 1))
        host.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        panel.requestFocus()

        val targetBlur = WorkbenchUi.dp(panel.context, 14f).toFloat()
        blurAnimator?.cancel()
        blurAnimator = UiMotion.animateBlur(
            blurred,
            fromRadiusPx = 0.5f,
            toRadiusPx = targetBlur,
            fromScale = 1f,
            toScale = 0.988f,
            durationMs = 240L,
            interpolator = UiMotion.EMPHASIZED_DECEL,
        )

        if (!UiMotion.animatorsEnabled()) {
            overlay.alpha = 1f
            panel.alpha = 1f
            panel.scaleX = 1f
            panel.scaleY = 1f
            panel.translationY = 0f
            return
        }
        overlay.alpha = 0f
        overlay.animate().alpha(1f).setDuration(220L).setInterpolator(UiMotion.EMPHASIZED_DECEL).start()
        UiMotion.springPopIn(panel, WorkbenchUi.dp(panel.context, 12f).toFloat(), 0.92f, 270L)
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
        var px = width * 0.5f
        var py = height * 0.5f
        if (anchor != null && anchor.isAttachedToWindow) {
            val a = IntArray(2)
            val o = IntArray(2)
            anchor.getLocationOnScreen(a)
            host.getLocationOnScreen(o)
            x = maxOf(safe.left + gap, minOf(a[0] - o[0], safe.right - width - gap))
            y = maxOf(safe.top + gap, minOf(a[1] + anchor.height - o[1] + gap / 2, safe.bottom - height - gap))
            px = (a[0] + anchor.width * 0.5f - o[0] - x).coerceIn(0f, width.toFloat())
            py = 0f
        }
        panel.pivotX = px
        panel.pivotY = py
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
        restoreAccessibilityAndFocus()
        if (!overlay.isAttachedToWindow || !UiMotion.animatorsEnabled()) {
            finishExit()
            return
        }
        val currentBlur = WorkbenchUi.dp(panel.context, 14f).toFloat()
        blurAnimator?.cancel()
        blurAnimator = UiMotion.animateBlur(
            blurred,
            fromRadiusPx = currentBlur,
            toRadiusPx = 0f,
            fromScale = 0.988f,
            toScale = 1f,
            durationMs = 150L,
            interpolator = UiMotion.EMPHASIZED_ACCEL,
        )
        overlay.animate().alpha(0f).setDuration(150L).setInterpolator(UiMotion.EMPHASIZED_ACCEL)
            .withEndAction { finishExit() }.start()
        UiMotion.springPopOut(panel, WorkbenchUi.dp(panel.context, 8f).toFloat(), 0.94f, 150L)
    }

    private fun restoreAccessibilityAndFocus() {
        for (i in hidden.indices) hidden[i].importantForAccessibility = accessibility[i]
        hidden.clear()
        accessibility.clear()
        previousFocus?.let { if (it.isAttachedToWindow) it.requestFocus() }
    }

    private fun clearBlur() {
        blurAnimator?.cancel()
        blurAnimator = null
        UiMotion.stopBlur(blurred)
        blurred.clear()
    }

    private fun finishExit() {
        if (!exiting) return
        exiting = false
        overlay.animate().cancel()
        panel.animate().cancel()
        clearBlur()
        host.removeView(overlay)
        overlay.removeView(panel)
        overlay.isClickable = true
        panel.isClickable = true
    }
}
