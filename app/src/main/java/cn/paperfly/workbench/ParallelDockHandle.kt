package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewParent
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Draggable Monochrome Silver glass button (default bottom-left) that auto-snaps to left/right screen edge. */
@SuppressLint("ViewConstructor")
internal class ParallelDockHandle(context: Context, private val reveal: Runnable) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val decel = DecelerateInterpolator(1.6f)
    private var downRawX = 0f
    private var downRawY = 0f
    private var startTx = 0f
    private var startTy = 0f
    private var dragging = false
    private var snappedRight = false

    init {
        background = WorkbenchUi.glass(context, 20f)
        elevation = WorkbenchUi.dp(context, 8f).toFloat()
        clipToOutline = true
        isFocusable = true
        contentDescription = "显示多任务 Dock 与窗口控制"
        tooltipText = "轻点唤出 Dock · 拖动可贴边停靠"
        val icon: ImageView = WorkbenchUi.icon(context, WorkbenchIcon.Kind.DOCK, WorkbenchUi.INK)
        val iconSize = WorkbenchUi.dp(context, 19f)
        addView(icon, LayoutParams(iconSize, iconSize, Gravity.CENTER))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed && !dragging) snapToBounds(false)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animate().cancel()
                downRawX = event.rawX
                downRawY = event.rawY
                startTx = translationX
                startTy = translationY
                dragging = false
                animate().scaleX(.92f).scaleY(.92f).setDuration(80).start()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && hypot(dx, dy) >= touchSlop) {
                    dragging = true
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    animate().scaleX(1.08f).scaleY(1.08f).setDuration(100).start()
                }
                if (dragging) {
                    val host = parent
                    if (host is View) {
                        val margin = WorkbenchUi.dp(context, 16f)
                        val maxTx = max(0f, host.width - width - margin * 2f)
                        val minTy = -(max(0f, host.height - height - margin * 2f))
                        translationX = max(0f, min(maxTx, startTx + dx))
                        translationY = max(minTy, min(0f, startTy + dy))
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasDragging = dragging
                dragging = false
                if (wasDragging) {
                    val host = parent
                    if (host is View) {
                        val centerX = left + translationX + width / 2f
                        snappedRight = centerX > host.width / 2f
                    }
                    snapToBounds(true)
                } else {
                    animate().scaleX(1f).scaleY(1f).setDuration(110).start()
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        performClick()
                        reveal.run()
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    private fun snapToBounds(animateMove: Boolean) {
        val parent: ViewParent = parent
        if (parent !is View) return
        val host = parent
        if (host.width == 0 || host.height == 0 || width == 0) return
        val margin = WorkbenchUi.dp(context, 16f)
        val maxTx = max(0f, host.width - width - margin * 2f)
        val minTy = -(max(0f, host.height - height - margin * 2f))
        val targetTx = if (snappedRight) maxTx else 0f
        val targetTy = max(minTy, min(0f, translationY))
        if (animateMove) {
            animate().translationX(targetTx).translationY(targetTy).scaleX(1f).scaleY(1f)
                .setDuration(220).setInterpolator(decel).start()
        } else {
            translationX = targetTx
            translationY = targetTy
            scaleX = 1f
            scaleY = 1f
        }
    }
}
