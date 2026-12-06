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
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.SeekBar
import cn.paperfly.workbench.stage.ParallelLayout.Axis
import cn.paperfly.workbench.ui.WorkbenchUi
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Draws the gutter controls and handles touches around their seams. */
@SuppressLint("ViewConstructor")
internal class ParallelDividers(context: Context, private val listener: Listener) : FrameLayout(context) {
    interface Listener {
        fun begin(axis: Axis): Boolean
        fun move(axis: Axis, sceneCoordinate: Float)
        fun end(commit: Boolean)
        fun step(axis: Axis, direction: Int)

        fun reset(axis: Axis) {}
    }

    private val columns: Handle
    private val rows: Handle
    private val trailingRows: Handle
    private val secondColumns: Handle
    private val secondRows: Handle
    private val dropPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dropGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dropFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val maskFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelBackground = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelRim = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelRimShader = LinearGradient(
        0f, 0f, 1f, 1f,
        intArrayOf(0x300f172a, 0x1c0f172a, 0x280f172a),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val labelRimMatrix = Matrix()
    private val labelText = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val sceneOrigin = IntArray(2)
    private var active: Handle? = null
    private var layout: ParallelLayout? = null
    private var dropTarget: StageLayout.Bounds? = null
    private var addTarget: StageLayout.Bounds? = null
    private var dropLabel: String? = null

    init {
        setWillNotDraw(false)
        val density = resources.displayMetrics.density
        dropPaint.style = Paint.Style.STROKE
        dropPaint.color = WorkbenchUi.ACCENT
        dropPaint.strokeWidth = 2.2f * density
        dropGlowPaint.style = Paint.Style.STROKE
        dropGlowPaint.color = 0x382563eb
        dropGlowPaint.strokeWidth = 6f * density
        dropFill.style = Paint.Style.FILL
        dropFill.color = 0x1a2563eb
        maskFill.style = Paint.Style.FILL
        maskFill.color = 0x1c0f172a
        labelBackground.color = 0xf5ffffff.toInt()
        labelRim.style = Paint.Style.STROKE
        labelRim.strokeWidth = 0.9f * density
        labelText.color = WorkbenchUi.INK
        labelText.textAlign = Paint.Align.CENTER
        labelText.textSize = 12.5f * density
        labelText.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        layoutDirection = LAYOUT_DIRECTION_LTR
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        columns = Handle(context, Axis.COLUMNS, "多任务窗口列宽")
        rows = Handle(context, Axis.ROWS, "多任务窗口行高")
        trailingRows = Handle(context, Axis.TRAILING_ROWS, "右列窗口行高")
        secondColumns = Handle(context, Axis.SECOND_COLUMNS, "右侧列宽")
        secondRows = Handle(context, Axis.SECOND_ROWS, "下侧行高")
        addView(columns, LayoutParams(1, 1))
        addView(rows, LayoutParams(1, 1))
        addView(trailingRows, LayoutParams(1, 1))
        addView(secondColumns, LayoutParams(1, 1))
        addView(secondRows, LayoutParams(1, 1))
        visibility = GONE
    }

    fun update(layout: ParallelLayout?, columnFraction: Float, rowFraction: Float, trailingRowFraction: Float) {
        if (layout == null && this.layout == null && visibility == GONE) return
        update(layout, floatArrayOf(columnFraction, rowFraction, trailingRowFraction, 2f / 3f, 2f / 3f))
    }

    fun update(layout: ParallelLayout?, fractions: FloatArray) {
        if (layout == null && this.layout == null && visibility == GONE) return
        this.layout = layout
        columns.position(fractions[Axis.COLUMNS.ordinal])
        rows.position(fractions[Axis.ROWS.ordinal])
        trailingRows.position(fractions[Axis.TRAILING_ROWS.ordinal])
        secondColumns.position(fractions[Axis.SECOND_COLUMNS.ordinal])
        secondRows.position(fractions[Axis.SECOND_ROWS.ordinal])
        visibility = if (layout == null) GONE else VISIBLE
        val current = active
        if (current != null && current.visibility != VISIBLE) cancel()
    }

    fun showDropTarget(bounds: StageLayout.Bounds?, label: String?) {
        if (sameBounds(dropTarget, bounds) && dropLabel == label) return
        dropTarget = bounds
        dropLabel = label
        invalidate()
    }

    fun showAddTarget(bounds: StageLayout.Bounds?) {
        if (sameBounds(addTarget, bounds)) return
        addTarget = bounds
        invalidate()
    }

    private fun sameBounds(a: StageLayout.Bounds?, b: StageLayout.Bounds?): Boolean {
        if (a === b) return true
        if (a == null || b == null) return false
        return a.left == b.left && a.top == b.top && a.right == b.right && a.bottom == b.bottom
    }

    override fun onDraw(canvas: Canvas) {
        val density = resources.displayMetrics.density
        addTarget?.let {
            drawFill(canvas, it, density, dropFill)
            drawOutline(canvas, it, density)
            drawBadge(canvas, "添加新格", it, density, true)
        }
        dropTarget?.let {
            drawFill(canvas, it, density, maskFill)
            drawOutline(canvas, it, density)
            dropLabel?.let { label -> drawBadge(canvas, label, it, density, false) }
        }
    }

    private fun drawFill(canvas: Canvas, bounds: StageLayout.Bounds, density: Float, paint: Paint) {
        val inset = 1.5f * density
        val radius = 10 * density
        canvas.drawRoundRect(
            bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset,
            radius, radius, paint,
        )
    }

    private fun drawOutline(canvas: Canvas, bounds: StageLayout.Bounds, density: Float) {
        val inset = 1.5f * density
        val radius = 10 * density
        canvas.drawRoundRect(
            bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset,
            radius, radius, dropGlowPaint,
        )
        canvas.drawRoundRect(
            bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset,
            radius, radius, dropPaint,
        )
    }

    private fun drawBadge(
        canvas: Canvas,
        label: String,
        bounds: StageLayout.Bounds,
        density: Float,
        above: Boolean,
    ) {
        val lines = ParallelDropFeedback.lines(label)
        val badge = ParallelDropFeedback.badge(bounds, density, above)
        val maxWidth = max(0f, badge.width() - 24 * density)
        val title = android.text.TextUtils.ellipsize(
            lines.title, labelText, maxWidth, android.text.TextUtils.TruncateAt.END,
        ).toString()
        val width = min(maxWidth, labelText.measureText(title) + 28 * density)
        val left = (badge.left + badge.right) / 2 - width / 2
        val radius = badge.height() * 0.5f
        canvas.drawRoundRect(
            left, badge.top, left + width, badge.bottom, radius, radius, labelBackground,
        )
        labelRimMatrix.setScale(max(1f, width), max(1f, badge.height()))
        labelRimMatrix.postTranslate(left, badge.top)
        labelRimShader.setLocalMatrix(labelRimMatrix)
        labelRim.shader = labelRimShader
        canvas.drawRoundRect(
            left, badge.top, left + width, badge.bottom, radius, radius, labelRim,
        )
        labelRim.shader = null
        canvas.drawText(title, left + width / 2, badge.top + 20 * density, labelText)
    }

    fun cancel() {
        active?.finish(false)
    }

    fun dragging(): Boolean = active?.resizing == true

    fun handlesKey(focus: View?, code: Int): Boolean =
        focus === columns && columns.handlesKey(code) ||
            focus === rows && rows.handlesKey(code) ||
            focus === trailingRows && trailingRows.handlesKey(code) ||
            focus === secondColumns && secondColumns.handlesKey(code) ||
            focus === secondRows && secondRows.handlesKey(code)

    private inner class Handle(context: Context, private val axis: Axis, label: String) : View(context) {
        private val column = axis.isColumn()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val gutter = RectF()
        private var center = 0f
        private var grabOffset = 0f
        private var downCoordinate = 0f
        private var emphasis = 0f
        @JvmField var resizing = false
        private var lastTapMs = 0L
        private var highlight: ValueAnimator? = null
        private var percentage = -1

        init {
            visibility = GONE
            isFocusable = true
            contentDescription = label
            tooltipText = if (column) "左右拖动调整列宽" else "上下拖动调整行高"
            pointerIcon = PointerIcon.getSystemIcon(
                context,
                if (column) PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW else PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW,
            )
        }

        fun position(fraction: Float) {
            val hit = layout?.dividerHit(axis)
            if (hit == null) {
                if (visibility != GONE) visibility = GONE
                return
            }
            val width = ceil(hit.width().toDouble()).toInt()
            val height = ceil(hit.height().toDouble()).toInt()
            val x = hit.left
            val y = hit.top
            val draw = layout!!.divider(axis)!!
            val gl = draw.left - x
            val gt = draw.top - y
            val gr = draw.right - x
            val gb = draw.bottom - y
            val gutterChanged = visibility != VISIBLE || gutter.left != gl || gutter.top != gt ||
                gutter.right != gr || gutter.bottom != gb
            if (gutterChanged) gutter.set(gl, gt, gr, gb)
            center = if (column) x + gutter.centerX() else y + gutter.centerY()
            val params = layoutParams as LayoutParams
            if (params.width != width || params.height != height) {
                params.width = width
                params.height = height
                layoutParams = params
            }
            if (translationX != x) translationX = x
            if (translationY != y) translationY = y
            if (visibility != VISIBLE) visibility = VISIBLE
            if (gutterChanged) invalidate()
            val nextPercentage = (ParallelLayout.clampFraction(fraction) * 100).roundToInt()
            if (percentage != nextPercentage) {
                percentage = nextPercentage
                stateDescription = "$percentage%"
            }
        }

        override fun onDraw(canvas: Canvas) {
            val halfThickness = pixels(1.1f + .55f * emphasis)
            val halfLength = pixels((if (column) 22 else 17) + 4 * emphasis)
            paint.color = 0x160f172a
            paint.alpha = 18 + (18 * emphasis).roundToInt()
            canvas.drawRect(gutter, paint)
            if (emphasis > 0.02f) {
                paint.color = 0x382563eb
                paint.alpha = (0x5c * emphasis).roundToInt()
                drawGrip(canvas, halfThickness + pixels(2.2f), halfLength + pixels(2.2f))
            }
            paint.color = 0x2a0f172a
            paint.alpha = 46 + (28 * emphasis).roundToInt()
            drawGrip(canvas, halfThickness + pixels(.75f), halfLength + pixels(.75f))
            paint.color = if (resizing) WorkbenchUi.ACCENT else 0xf5ffffff.toInt()
            paint.alpha = 215 + (40 * emphasis).roundToInt()
            drawGrip(canvas, halfThickness, halfLength)
            paint.alpha = 255
        }

        private fun drawGrip(canvas: Canvas, halfThickness: Float, halfLength: Float) {
            val x = gutter.centerX()
            val y = gutter.centerY()
            val halfWidth = min(gutter.width() / 2, if (column) halfThickness else halfLength)
            val halfHeight = min(gutter.height() / 2, if (column) halfLength else halfThickness)
            val radius = min(halfWidth, halfHeight)
            canvas.drawRoundRect(
                x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight, radius, radius, paint,
            )
        }

        private fun updateHighlight() {
            val target = if (active === this) 1f else if (isFocused || isHovered) .5f else 0f
            highlight?.cancel()
            if (emphasis == target) return
            if (!UiMotion.animatorsEnabled()) {
                emphasis = target
                invalidate()
                return
            }
            highlight = ValueAnimator.ofFloat(emphasis, target).apply {
                duration = if (target > emphasis) 100L else 150L
                interpolator = UiMotion.SILK_OUT
                addUpdateListener { animator ->
                    emphasis = animator.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        override fun onDetachedFromWindow() {
            highlight?.cancel()
            highlight = null
            super.onDetachedFromWindow()
        }

        override fun onFocusChanged(gainFocus: Boolean, direction: Int, oldFocus: Rect?) {
            super.onFocusChanged(gainFocus, direction, oldFocus)
            updateHighlight()
        }

        override fun onHoverChanged(hovered: Boolean) {
            super.onHoverChanged(hovered)
            updateHighlight()
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_DOWN) {
                val currentLayout = layout
                if (active != null || currentLayout == null) return false
                this@ParallelDividers.getLocationOnScreen(sceneOrigin)
                val x = event.rawX - sceneOrigin[0]
                val y = event.rawY - sceneOrigin[1]
                if (currentLayout.dividerAt(x, y) != axis) return false
                active = this
                downCoordinate = if (column) x else y
                grabOffset = downCoordinate - center
                requestDisallowAncestors(true)
                updateHighlight()
                return true
            }
            if (active !== this) return false
            if (action == MotionEvent.ACTION_CANCEL || event.pointerCount > 1) {
                finish(false)
            } else if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
                val coordinate = sceneCoordinate(event)
                val slop = if (event.isFromSource(InputDevice.SOURCE_MOUSE)) 0f else pixels(2f)
                if (!resizing && abs(coordinate - downCoordinate) > slop) {
                    resizing = listener.begin(axis)
                    if (resizing && !event.isFromSource(InputDevice.SOURCE_MOUSE)) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
                if (resizing) listener.move(axis, coordinate - grabOffset)
                if (action == MotionEvent.ACTION_UP && active === this) {
                    val wasResizing = resizing
                    finish(true)
                    if (!wasResizing) {
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - lastTapMs <= 320) {
                            lastTapMs = 0
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            listener.reset(axis)
                        } else {
                            lastTapMs = now
                        }
                    }
                }
            }
            return true
        }

        private fun sceneCoordinate(event: MotionEvent): Float {
            this@ParallelDividers.getLocationOnScreen(sceneOrigin)
            return if (column) event.rawX - sceneOrigin[0] else event.rawY - sceneOrigin[1]
        }

        private fun requestDisallowAncestors(disallow: Boolean) {
            parent?.requestDisallowInterceptTouchEvent(disallow)
        }

        fun finish(commit: Boolean) {
            active = null
            requestDisallowAncestors(false)
            updateHighlight()
            if (resizing) {
                resizing = false
                listener.end(commit)
            }
        }

        fun handlesKey(code: Int): Boolean = if (column) {
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
        } else {
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
        }

        override fun onKeyDown(code: Int, event: KeyEvent): Boolean {
            if (!handlesKey(code)) return super.onKeyDown(code, event)
            listener.step(
                axis,
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_DOWN) 1 else -1,
            )
            return true
        }

        override fun onKeyUp(code: Int, event: KeyEvent): Boolean =
            handlesKey(code) || super.onKeyUp(code, event)

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = SeekBar::class.java.name
            info.isScrollable = true
            info.rangeInfo = AccessibilityNodeInfo.RangeInfo(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,
                ParallelLayout.clampFraction(0f) * 100, ParallelLayout.clampFraction(1f) * 100,
                percentage.toFloat(),
            )
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }

        override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
            if (isShown && (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ||
                    action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            ) {
                listener.step(
                    axis,
                    if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) 1 else -1,
                )
                return true
            }
            return super.performAccessibilityAction(action, arguments)
        }

        private fun pixels(dp: Float): Float = dp * resources.displayMetrics.density
    }
}
