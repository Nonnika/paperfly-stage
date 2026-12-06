package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import cn.paperfly.workbench.model.WorkspaceCard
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

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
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
        active = -1
        val current = card ?: return
        preview = current.weights
        position()
        actions.end(current, preview, false)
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
        if (!dragging() || !moved) return
        val middle = if (horizontal) (area.top + area.bottom) / 2 else (area.left + area.right) / 2
        val x = if (horizontal) coordinate(active) else middle
        val y = if (horizontal) middle - dp(38f) else coordinate(active) - dp(16f)
        paint.style = Paint.Style.FILL
        paint.color = 0xe616181d.toInt()
        canvas.drawRoundRect(
            x - dp(62f), y - dp(22f), x + dp(62f), y + dp(10f),
            dp(16f).toFloat(), dp(16f).toFloat(), paint,
        )
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1, dp(.75f)).toFloat()
        paint.color = WorkbenchUi.RIM
        canvas.drawRoundRect(
            x - dp(62f), y - dp(22f), x + dp(62f), y + dp(10f),
            dp(16f).toFloat(), dp(16f).toFloat(), paint,
        )
        paint.style = Paint.Style.FILL
        paint.color = WorkbenchUi.ACCENT
        paint.textSize = dp(13f).toFloat()
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(
            (preview[active] * 100).roundToInt().toString() + "% / " +
                (preview[active + 1] * 100).roundToInt() + "%",
            x, y - dp(1f), paint,
        )
    }

    private fun finish(commit: Boolean) {
        val original = card ?: return
        val selected = preview
        active = -1
        actions.end(original, selected, commit)
        position()
    }

    private inner class Handle(context: Context, @JvmField val index: Int) : View(context) {
        init {
            isFocusable = true
            setOnClickListener {
                val current = card
                if (current != null && index + 1 < current.apps.size) {
                    actions.edit(current, index, horizontal, this)
                }
            }
        }

        override fun onDraw(canvas: Canvas) {
            paint.color = if (index == active) WorkbenchUi.ACCENT else 0xddffffff.toInt()
            val x = width / 2f
            val y = height / 2f
            canvas.drawRoundRect(
                x - dp(if (horizontal) 2f else 22f), y - dp(if (horizontal) 22f else 2f),
                x + dp(if (horizontal) 2f else 22f), y + dp(if (horizontal) 22f else 2f),
                dp(2f).toFloat(), dp(2f).toFloat(), paint,
            )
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
                parent.requestDisallowInterceptTouchEvent(true)
                actions.begin(current)
                position()
                return true
            }
            if (active != index) return false
            if (action == MotionEvent.ACTION_CANCEL || event.pointerCount > 1) {
                cancel()
                return true
            }
            if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
                moved = moved || hypot(x - downX, y - downY) >
                    ViewConfiguration.get(context).scaledTouchSlop
                val current = card
                val area = bounds
                if (moved && current != null && area != null) {
                    val next = PaneLayout.moveDivider(
                        area, current.weights, index,
                        (if (horizontal) x else y) - grabOffset, horizontal, gap, dp(100f).toFloat(),
                    )
                    if (next != preview) {
                        preview = next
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
