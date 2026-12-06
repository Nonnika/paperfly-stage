package cn.paperfly.workbench.stage

import android.annotation.SuppressLint
import android.content.Context
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewParent
import android.widget.FrameLayout
import android.widget.ImageView
import cn.paperfly.workbench.ui.GlassDrawable
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Draggable Monochrome Silver glass button (default bottom-left) with spring momentum edge-snapping. */
@SuppressLint("ViewConstructor")
internal class ParallelDockHandle(context: Context, private val reveal: Runnable) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val txSpring = UiMotion.Spring(0.0, UiMotion.BOUNCY, 0.35)
    private val tySpring = UiMotion.Spring(0.0, UiMotion.BOUNCY, 0.35)
    private var velocityTracker: VelocityTracker? = null
    private var downRawX = 0f
    private var downRawY = 0f
    private var startTx = 0f
    private var startTy = 0f
    private var dragging = false
    private var snappedRight = false
    private var lastNanos = 0L
    private var springScheduled = false

    private val springTicker = Choreographer.FrameCallback { nanos ->
        springScheduled = false
        val dt = if (lastNanos == 0L) 0.0 else (nanos - lastNanos) / 1e9
        lastNanos = nanos
        val moving = txSpring.step(dt) or tySpring.step(dt)
        translationX = txSpring.value.toFloat()
        translationY = tySpring.value.toFloat()
        if (moving) scheduleSpring() else lastNanos = 0L
    }

    init {
        background = GlassDrawable.pill(context, 20f)
        WorkbenchUi.applySoftShadow(this, 10f, 0x6c, 0x34)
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
        if (changed && !dragging && !springScheduled) snapToBounds(false, 0f, 0f)
    }

    override fun onDetachedFromWindow() {
        cancelSpring()
        recycleTracker()
        super.onDetachedFromWindow()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animate().cancel()
                cancelSpring()
                recycleTracker()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(event) }
                downRawX = event.rawX
                downRawY = event.rawY
                startTx = translationX
                startTy = translationY
                dragging = false
                UiMotion.pressDown(this, 0.90f)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && hypot(dx, dy) >= touchSlop) {
                    dragging = true
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    if (UiMotion.animatorsEnabled()) {
                        animate().scaleX(1.10f).scaleY(1.10f).setDuration(130L)
                            .setInterpolator(UiMotion.SPRING_POP).start()
                    } else {
                        scaleX = 1.10f
                        scaleY = 1.10f
                    }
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
                var vx = 0f
                var vy = 0f
                velocityTracker?.let { tracker ->
                    tracker.addMovement(event)
                    tracker.computeCurrentVelocity(1000)
                    vx = tracker.xVelocity
                    vy = tracker.yVelocity
                }
                recycleTracker()
                if (wasDragging) {
                    val host = parent
                    if (host is View) {
                        val projectedCenterX = left + translationX + width / 2f + vx * 0.12f
                        snappedRight = projectedCenterX > host.width / 2f
                    }
                    UiMotion.pressUp(this)
                    snapToBounds(true, vx, vy)
                } else {
                    UiMotion.pressUp(this)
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

    private fun snapToBounds(animateMove: Boolean, vx: Float, vy: Float) {
        val parent: ViewParent = parent
        if (parent !is View) return
        val host = parent
        if (host.width == 0 || host.height == 0 || width == 0) return
        val margin = WorkbenchUi.dp(context, 16f)
        val maxTx = max(0f, host.width - width - margin * 2f)
        val minTy = -(max(0f, host.height - height - margin * 2f))
        val targetTx = if (snappedRight) maxTx else 0f
        val targetTy = max(minTy, min(0f, translationY + vy * 0.08f))
        if (animateMove && UiMotion.animatorsEnabled()) {
            txSpring.snap(translationX.toDouble())
            tySpring.snap(translationY.toDouble())
            txSpring.velocity = vx.toDouble().coerceIn(-3500.0, 3500.0)
            tySpring.velocity = vy.toDouble().coerceIn(-3500.0, 3500.0)
            txSpring.target(targetTx.toDouble())
            tySpring.target(targetTy.toDouble())
            scheduleSpring()
        } else {
            cancelSpring()
            translationX = targetTx
            translationY = targetTy
            txSpring.snap(targetTx.toDouble())
            tySpring.snap(targetTy.toDouble())
            scaleX = 1f
            scaleY = 1f
        }
    }

    private fun scheduleSpring() {
        if (springScheduled) return
        springScheduled = true
        Choreographer.getInstance().postFrameCallback(springTicker)
    }

    private fun cancelSpring() {
        if (!springScheduled) return
        springScheduled = false
        lastNanos = 0L
        Choreographer.getInstance().removeFrameCallback(springTicker)
    }

    private fun recycleTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }
}
