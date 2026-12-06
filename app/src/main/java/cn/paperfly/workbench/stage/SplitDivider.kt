package cn.paperfly.workbench.stage

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.ui.WorkbenchUi
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** One independently accessible handle per adjacent pair; preview is never persisted here. */
@SuppressLint("ViewConstructor")
internal class SplitDivider(context: Context, private val actions: Actions) : FrameLayout(context) {
    interface Actions {
        fun begin(card: WorkspaceCard)
        fun preview(card: WorkspaceCard, weights: List<Float>)
        fun end(card: WorkspaceCard, weights: List<Float>, commit: Boolean)
        fun edit(card: WorkspaceCard, boundary: Int, horizontal: Boolean, anchor: View)
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val hudRimShader = LinearGradient(
        0f, 0f, 1f, 1f,
        intArrayOf(0x300f172a, 0x1c0f172a, 0x280f172a),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val hudRimMatrix = Matrix()
    private val hudRect = RectF()
    private val handles = ArrayList<Handle>()
    private var bounds: StageLayout.Bounds? = null
    private var card: WorkspaceCard? = null
    private var preview: List<Float> = emptyList()
    private var horizontal = false
    private var moved = false
    private var gap = 0f
    private var downX = 0f
    private var downY = 0f
    private var grabOffset = 0f
    private var active = -1
    private var hudAlpha = 0f
    private var hudAnimator: ValueAnimator? = null
    private var lastHalfSign = 0

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    fun configure(value: WorkspaceCard, area: StageLayout.Bounds, across: Boolean, spacing: Float) {
        val current = card
        if (!dragging() && current != null && value.id == current.id && value.apps == current.apps &&
            value.weights == current.weights && across == horizontal && gap == spacing &&
            bounds != null && bounds!!.left == area.left && bounds!!.top == area.top &&
            bounds!!.right == area.right && bounds!!.bottom == area.bottom &&
            handles.size == value.apps.size - 1
        ) {
            return
        }
        if (dragging() && (current == null || value.id != current.id || value.apps != current.apps ||
                value.weights != current.weights || across != horizontal ||
                bounds?.left != area.left || bounds?.top != area.top ||
                bounds?.right != area.right || bounds?.bottom != area.bottom)
        ) {
            cancel()
        }
        card = value
        bounds = area
        horizontal = across
        gap = spacing
        if (!dragging()) preview = value.weights
        while (handles.size > value.apps.size - 1) removeView(handles.removeAt(handles.size - 1))
        while (handles.size < value.apps.size - 1) {
            val handle = Handle(context, handles.size)
            handles.add(handle)
            addView(handle, LayoutParams(1, 1))
        }
        position()
    }

    fun dragging(): Boolean = active >= 0

    fun cancel() {
        if (!dragging()) return
        val prevActive = active
        active = -1
        handles.getOrNull(prevActive)?.animateEmphasis()
        animateHud(false)
        val current = card ?: return
        preview = current.weights
        position()
        actions.end(current, preview, false)
    }

    private fun animateHud(show: Boolean) {
        val target = if (show) 1f else 0f
        hudAnimator?.cancel()
        if (!UiMotion.animatorsEnabled()) {
            hudAlpha = target
            invalidate()
            return
        }
        hudAnimator = ValueAnimator.ofFloat(hudAlpha, target).apply {
            duration = if (show) 140L else 120L
            interpolator = UiMotion.SILK_OUT
            addUpdateListener {
                hudAlpha = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        hudAnimator?.cancel()
        hudAnimator = null
        super.onDetachedFromWindow()
    }

    private fun dp(value: Float): Int = WorkbenchUi.dp(context, value)

    private fun coordinate(index: Int): Float {
        val area = bounds ?: return 0f
        return PaneLayout.divider(area, preview, index, horizontal, gap)
    }

    private fun position() {
        val area = bounds ?: return
        val middle = if (horizontal) (area.top + area.bottom) / 2 else (area.left + area.right) / 2
        for (i in handles.indices) {
            val handle = handles[i]
            val lp = handle.layoutParams as LayoutParams
            val w = dp(if (horizontal) 32f else 64f)
            val h = dp(if (horizontal) 64f else 32f)
            if (lp.width != w || lp.height != h) {
                lp.width = w
                lp.height = h
                handle.layoutParams = lp
            }
            handle.translationX = (if (horizontal) coordinate(i) else middle) - w / 2f
            handle.translationY = (if (horizontal) middle else coordinate(i)) - h / 2f
            val description = "第 " + (i + 1) + " 和第 " + (i + 2) + " 个应用的分隔条：拖动调比例，轻点管理窗口"
            handle.contentDescription = description
            handle.tooltipText = "拖动调比例 · 轻点管理窗口"
            handle.invalidate()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val area = bounds ?: return
        if ((!dragging() || !moved) && hudAlpha <= 0.01f) return
        val idx = if (active >= 0) active else 0
        if (idx + 1 >= preview.size) return
        val middle = if (horizontal) (area.top + area.bottom) / 2 else (area.left + area.right) / 2
        val x = if (horizontal) coordinate(idx) else middle
        val y = if (horizontal) middle - dp(40f) else coordinate(idx) - dp(18f)
        val a = if (dragging() && moved) max(0.01f, hudAlpha) else hudAlpha
        if (a <= 0.01f) return

        val halfW = dp(64f).toFloat()
        val topOffset = dp(23f).toFloat()
        val bottomOffset = dp(11f).toFloat()
        val radius = dp(17f).toFloat()
        hudRect.set(x - halfW, y - topOffset, x + halfW, y + bottomOffset)

        val save = canvas.save()
        val scale = 0.90f + 0.10f * a
        canvas.scale(scale, scale, x, (hudRect.top + hudRect.bottom) * 0.5f)

        paint.style = Paint.Style.FILL
        paint.color = 0xf5ffffff.toInt()
        paint.alpha = (0xf5 * a).roundToInt()
        canvas.drawRoundRect(hudRect, radius, radius, paint)

        rimPaint.strokeWidth = max(1, dp(.85f)).toFloat()
        hudRimMatrix.setScale(max(1f, hudRect.width()), max(1f, hudRect.height()))
        hudRimMatrix.postTranslate(hudRect.left, hudRect.top)
        hudRimShader.setLocalMatrix(hudRimMatrix)
        rimPaint.shader = hudRimShader
        rimPaint.alpha = (255 * a).roundToInt()
        canvas.drawRoundRect(hudRect, radius, radius, rimPaint)
        rimPaint.shader = null

        paint.style = Paint.Style.FILL
        paint.color = WorkbenchUi.ACCENT
        paint.alpha = (255 * a).roundToInt()
        paint.textSize = dp(13f).toFloat()
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(
            (preview[idx] * 100).roundToInt().toString() + "% / " +
                (preview[idx + 1] * 100).roundToInt() + "%",
            x, y - dp(1.5f), paint,
        )
        paint.alpha = 255
        canvas.restoreToCount(save)
    }

    private fun finish(commit: Boolean) {
        val original = card ?: return
        val selected = preview
        val prevActive = active
        active = -1
        handles.getOrNull(prevActive)?.animateEmphasis()
        animateHud(false)
        actions.end(original, selected, commit)
        position()
    }

    private inner class Handle(context: Context, @JvmField val index: Int) : View(context) {
        private var emphasis = 0f
        private var emphasisAnimator: ValueAnimator? = null

        init {
            isFocusable = true
            setOnClickListener {
                val current = card
                if (current != null && index + 1 < current.apps.size) {
                    actions.edit(current, index, horizontal, this)
                }
            }
        }

        fun animateEmphasis() {
            val target = if (index == active) 1f else if (isFocused || isHovered) 0.5f else 0f
            emphasisAnimator?.cancel()
            if (emphasis == target) return
            if (!UiMotion.animatorsEnabled()) {
                emphasis = target
                invalidate()
                return
            }
            emphasisAnimator = ValueAnimator.ofFloat(emphasis, target).apply {
                duration = if (target > emphasis) 100L else 150L
                interpolator = UiMotion.SILK_OUT
                addUpdateListener {
                    emphasis = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        override fun onFocusChanged(gainFocus: Boolean, direction: Int, oldFocus: Rect?) {
            super.onFocusChanged(gainFocus, direction, oldFocus)
            animateEmphasis()
        }

        override fun onHoverChanged(hovered: Boolean) {
            super.onHoverChanged(hovered)
            animateEmphasis()
        }

        override fun onDetachedFromWindow() {
            emphasisAnimator?.cancel()
            emphasisAnimator = null
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val x = width / 2f
            val y = height / 2f
            val halfThick = dp(2.0f) + dp(0.75f) * emphasis
            val halfLen = dp(22f) + dp(5f) * emphasis

            // Subtle ambient glow halo when pressed/hovered
            if (emphasis > 0.02f) {
                paint.color = 0x382563eb
                paint.alpha = (0x60 * emphasis).roundToInt()
                val haloPad = dp(2.2f)
                canvas.drawRoundRect(
                    x - (if (horizontal) halfThick else halfLen) - haloPad,
                    y - (if (horizontal) halfLen else halfThick) - haloPad,
                    x + (if (horizontal) halfThick else halfLen) + haloPad,
                    y + (if (horizontal) halfLen else halfThick) + haloPad,
                    dp(4.5f).toFloat(), dp(4.5f).toFloat(), paint,
                )
            }

            paint.color = 0x2a0f172a
            val rimPad = dp(0.8f).toFloat()
            canvas.drawRoundRect(
                x - (if (horizontal) halfThick else halfLen) - rimPad,
                y - (if (horizontal) halfLen else halfThick) - rimPad,
                x + (if (horizontal) halfThick else halfLen) + rimPad,
                y + (if (horizontal) halfLen else halfThick) + rimPad,
                dp(3f).toFloat(), dp(3f).toFloat(), paint,
            )

            paint.color = if (index == active) WorkbenchUi.ACCENT else 0xf2ffffff.toInt()
            paint.alpha = (210 + 45 * emphasis).roundToInt().coerceIn(0, 255)
            canvas.drawRoundRect(
                x - (if (horizontal) halfThick else halfLen),
                y - (if (horizontal) halfLen else halfThick),
                x + (if (horizontal) halfThick else halfLen),
                y + (if (horizontal) halfLen else halfThick),
                dp(2.5f).toFloat(), dp(2.5f).toFloat(), paint,
            )
            paint.alpha = 255
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val action = event.actionMasked
            val origin = IntArray(2)
            this@SplitDivider.getLocationOnScreen(origin)
            val x = event.rawX - origin[0]
            val y = event.rawY - origin[1]
            if (action == MotionEvent.ACTION_DOWN) {
                val current = card ?: return false
                active = index
                preview = current.weights
                downX = x
                downY = y
                grabOffset = (if (horizontal) x else y) - coordinate(index)
                moved = false
                lastHalfSign = if (index + 1 < preview.size) {
                    val diff = preview[index] - preview[index + 1]
                    if (abs(diff) < 0.015f) 0 else if (diff > 0f) 1 else -1
                } else 0
                parent.requestDisallowInterceptTouchEvent(true)
                actions.begin(current)
                animateEmphasis()
                position()
                return true
            }
            if (active != index) return false
            if (action == MotionEvent.ACTION_CANCEL || event.pointerCount > 1) {
                cancel()
                return true
            }
            if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
                val nowMoved = moved || hypot(x - downX, y - downY) >
                    ViewConfiguration.get(context).scaledTouchSlop
                if (nowMoved && !moved) {
                    moved = true
                    animateHud(true)
                }
                val current = card
                val area = bounds
                if (moved && current != null && area != null) {
                    val next = PaneLayout.moveDivider(
                        area, current.weights, index,
                        (if (horizontal) x else y) - grabOffset, horizontal, gap, dp(100f).toFloat(),
                    )
                    if (next != preview) {
                        preview = next
                        if (index + 1 < next.size) {
                            val diff = next[index] - next[index + 1]
                            val sign = if (abs(diff) < 0.015f) 0 else if (diff > 0f) 1 else -1
                            if (sign == 0 && lastHalfSign != 0) {
                                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            lastHalfSign = sign
                        }
                        actions.preview(current, preview)
                        position()
                    }
                }
                if (action == MotionEvent.ACTION_UP) {
                    val click = !moved
                    finish(moved)
                    if (click) performClick()
                }
            }
            return true
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = "android.widget.SeekBar"
            val pair = preview[index] + preview[index + 1]
            info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, 0f, 100f, preview[index] * 100 / pair,
            )
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }

        override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
            val current = card
            val area = bounds
            if (current != null && area != null && isShown &&
                (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ||
                    action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            ) {
                val length = (if (horizontal) area.width() else area.height()) - gap * (preview.size - 1)
                val next = PaneLayout.moveDivider(
                    area, current.weights, index,
                    coordinate(index) + length * .05f *
                        (if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) 1 else -1),
                    horizontal, gap, dp(100f).toFloat(),
                )
                actions.begin(current)
                actions.preview(current, next)
                actions.end(current, next, true)
                return true
            }
            return super.performAccessibilityAction(action, args)
        }
    }
}
