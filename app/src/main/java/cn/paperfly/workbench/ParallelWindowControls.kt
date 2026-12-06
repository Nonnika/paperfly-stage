package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Collections
import java.util.function.Consumer
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Ultra-slim top-center grabber bars (tap for menu, drag to move live window) and direct visual slot picker. */
@SuppressLint("ViewConstructor")
internal class ParallelWindowControls(context: Context, private val actions: Actions) : FrameLayout(context) {
    interface Actions {
        fun menu(cardId: String, anchor: View)
        fun dragStart(cardId: String, rawX: Float, rawY: Float)
        fun dragMove(rawX: Float, rawY: Float)
        fun dragEnd(rawX: Float, rawY: Float, commit: Boolean)
    }

    private val focusPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pickScrim = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pickBorder = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grabbers = arrayOfNulls<GrabberBar>(ParallelSession.MAX_VISIBLE)
    private val slotTargets = arrayOfNulls<FrameLayout>(ParallelSession.MAX_VISIBLE)
    private val slotBadges = arrayOfNulls<TextView>(ParallelSession.MAX_VISIBLE)
    private val pickHeader: LinearLayout
    private val pickPrompt: TextView
    private val pickCancel: Button
    private val touchSlop: Int
    private var layout: ParallelLayout? = null
    private var cardIds: List<String> = emptyList()
    private var names: List<String> = emptyList()
    private var show = false
    private var picking = false
    private var dragging = false
    private var focused = -1
    private var onPickSlot: Consumer<String>? = null
    private var onCancelPick: Runnable? = null

    init {
        touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        setWillNotDraw(false)
        val density = resources.displayMetrics.density
        focusPaint.style = Paint.Style.STROKE
        focusPaint.color = 0x70f2f4f7
        focusPaint.strokeWidth = 1.5f * density
        pickScrim.style = Paint.Style.FILL
        pickScrim.color = 0x66080a0e
        pickBorder.style = Paint.Style.STROKE
        pickBorder.color = 0x99f2f4f7.toInt()
        pickBorder.strokeWidth = 1.5f * density

        for (index in 0 until ParallelSession.MAX_VISIBLE) {
            val slot = index
            val bar = GrabberBar(context, slot)
            grabbers[index] = bar
            addView(bar, LayoutParams(dp(56f), dp(26f)))

            val target = FrameLayout(context)
            target.visibility = GONE
            target.isFocusable = true
            target.background = WorkbenchUi.touch(context, 0x00000000, 10f)
            val badge = WorkbenchUi.text(context, "", 13, WorkbenchUi.ON_ACCENT)
            badge.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            badge.gravity = Gravity.CENTER
            badge.isSingleLine = true
            badge.ellipsize = TextUtils.TruncateAt.END
            badge.setPadding(dp(16f), dp(9f), dp(16f), dp(9f))
            badge.background = WorkbenchUi.shape(context, WorkbenchUi.ACCENT, 20f)
            badge.elevation = dp(6f).toFloat()
            target.addView(
                badge,
                LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER),
            )
            target.setOnClickListener {
                if (!picking || slot >= cardIds.size) return@setOnClickListener
                val chosen = cardIds[slot]
                val callback = onPickSlot
                cancelSlotPick(false)
                callback?.accept(chosen)
            }
            slotTargets[index] = target
            slotBadges[index] = badge
            addView(target, LayoutParams(1, 1))
        }

        pickHeader = LinearLayout(context)
        pickHeader.orientation = LinearLayout.HORIZONTAL
        pickHeader.gravity = Gravity.CENTER_VERTICAL
        pickHeader.setPadding(dp(16f), dp(8f), dp(10f), dp(8f))
        pickHeader.background = WorkbenchUi.glass(context, 22f)
        pickHeader.elevation = dp(12f).toFloat()
        pickHeader.visibility = GONE
        pickPrompt = WorkbenchUi.text(context, "", 13, WorkbenchUi.INK)
        pickPrompt.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        pickPrompt.isSingleLine = true
        pickPrompt.ellipsize = TextUtils.TruncateAt.END
        pickHeader.addView(
            pickPrompt,
            LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT),
        )
        pickCancel = WorkbenchUi.button(context, "取消", false)
        pickCancel.textSize = 12f
        pickCancel.minHeight = dp(34f)
        pickCancel.minimumHeight = dp(34f)
        pickCancel.setPadding(dp(12f), dp(4f), dp(12f), dp(4f))
        pickCancel.background = WorkbenchUi.touchBorder(context, WorkbenchUi.TILE, WorkbenchUi.LINE, 17f)
        pickCancel.setOnClickListener { cancelSlotPick(true) }
        val cancelLp = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(34f))
        cancelLp.marginStart = dp(12f)
        pickHeader.addView(pickCancel, cancelLp)
        val headerLp = LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        )
        headerLp.bottomMargin = dp(24f)
        addView(pickHeader, headerLp)
        visibility = GONE
    }

    fun isPickingSlot(): Boolean = picking

    fun startSlotPick(incomingAppName: String?, onPick: Consumer<String>, onCancel: Runnable) {
        picking = true
        onPickSlot = onPick
        onCancelPick = onCancel
        pickPrompt.text = if (incomingAppName.isNullOrEmpty()) {
            "轻点要替换的窗口"
        } else {
            "轻点要替换的窗口，放入「" + incomingAppName + "」"
        }
        isClickable = true
        setOnClickListener { cancelSlotPick(true) }
        layoutControls()
    }

    fun cancelSlotPick(notify: Boolean): Boolean {
        if (!picking) return false
        picking = false
        val cancel = onCancelPick
        onPickSlot = null
        onCancelPick = null
        isClickable = false
        setOnClickListener(null)
        layoutControls()
        if (notify) cancel?.run()
        return true
    }

    fun update(layout: ParallelLayout?, cardIds: List<String>, names: List<String>, show: Boolean, focused: Int) {
        if (layout == null && this.layout == null && visibility == GONE && !picking && !dragging) return
        this.layout = layout
        this.cardIds = cardIds
        this.names = names
        this.show = show
        this.focused = focused
        if (picking && (layout == null || cardIds.isEmpty())) cancelSlotPick(false)
        layoutControls()
    }

    private fun layoutControls() {
        val current = layout
        val visibleRoot = current != null && (show || picking || dragging)
        visibility = if (visibleRoot) VISIBLE else GONE
        pickHeader.visibility = if (picking && current != null) VISIBLE else GONE
        val barW = dp(56f)
        val topMargin = dp(1f)
        for (index in 0 until ParallelSession.MAX_VISIBLE) {
            val hasTile = current != null && index < current.tileCount() && index < cardIds.size
            val bar = grabbers[index]!!
            val showBar = show && !picking && !dragging && hasTile
            val showPick = picking && hasTile
            bar.visibility = if (showBar || bar.activeDrag) VISIBLE else GONE
            bar.alpha = if (bar.activeDrag) 0f else 1f
            val target = slotTargets[index]!!
            target.visibility = if (showPick) VISIBLE else GONE
            if (!hasTile) continue
            val tile = current!!.tile(index)
            val name = if (index < names.size) names[index] else "该格位"
            if (showBar) {
                bar.translationX = tile.left + (tile.width() - barW) / 2f
                bar.translationY = tile.top + topMargin
                val desc = "操作或拖动 $name"
                if (desc != bar.contentDescription) bar.contentDescription = desc
                if ("轻点操作 · 拖动交换位置" != bar.tooltipText) bar.tooltipText = "轻点操作 · 拖动交换位置"
            }
            if (showPick) {
                val lp = target.layoutParams as LayoutParams
                val w = max(1, tile.width().roundToInt())
                val h = max(1, tile.height().roundToInt())
                if (lp.width != w || lp.height != h) {
                    lp.width = w
                    lp.height = h
                    target.layoutParams = lp
                }
                target.translationX = tile.left
                target.translationY = tile.top
                val replaceLabel = "替换 $name"
                val badge = slotBadges[index]!!
                if (!replaceLabel.contentEquals(badge.text)) badge.text = replaceLabel
                if (replaceLabel != target.contentDescription) target.contentDescription = replaceLabel
            }
        }
        invalidate()
    }

    private val hitLocation = IntArray(2)

    fun hitsAction(x: Float, y: Float): Boolean {
        if (picking || dragging) return true
        for (bar in grabbers) {
            if (bar == null || !bar.isShown) continue
            bar.getLocationOnScreen(hitLocation)
            if (x >= hitLocation[0] && x < hitLocation[0] + bar.width &&
                y >= hitLocation[1] && y < hitLocation[1] + bar.height
            ) {
                return true
            }
        }
        return false
    }

    override fun onDraw(canvas: Canvas) {
        val current = layout ?: return
        if (dragging) return
        val density = resources.displayMetrics.density
        val inset = 1.5f * density
        val radius = 10 * density
        if (picking) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), pickScrim)
            var index = 0
            while (index < current.tileCount() && index < cardIds.size) {
                val tile = current.tile(index)
                canvas.drawRoundRect(
                    tile.left + inset, tile.top + inset, tile.right - inset, tile.bottom - inset,
                    radius, radius, pickBorder,
                )
                index++
            }
            return
        }
        if (!show || focused < 0 || focused >= current.tileCount()) return
        val tile = current.tile(focused)
        canvas.drawRoundRect(
            tile.left + inset, tile.top + inset, tile.right - inset, tile.bottom - inset,
            radius, radius, focusPaint,
        )
    }

    private inner class GrabberBar(context: Context, private val slot: Int) : View(context) {
        private val capsuleBg = Paint(Paint.ANTI_ALIAS_FLAG)
        private val capsuleRim = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var downX = 0f
        private var downY = 0f
        private var pressed = false
        @JvmField var activeDrag = false

        init {
            isFocusable = true
            visibility = GONE
            capsuleBg.style = Paint.Style.FILL
            capsuleRim.style = Paint.Style.STROKE
            capsuleRim.strokeWidth = .8f * resources.displayMetrics.density
            dotPaint.style = Paint.Style.FILL
        }

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val isFocused = slot == focused
            val cx = width / 2f
            val cy = 9f * d
            val halfW = (if (pressed) 14.5f else 13f) * d
            val halfH = (if (pressed) 5.8f else 5.2f) * d
            capsuleBg.color = if (pressed) 0x8014171c.toInt() else if (isFocused) 0x5214171c else 0x3614171c
            capsuleRim.color = if (pressed) 0x58ffffff else if (isFocused) 0x38ffffff else 0x24ffffff
            canvas.drawRoundRect(cx - halfW, cy - halfH, cx + halfW, cy + halfH, halfH, halfH, capsuleBg)
            canvas.drawRoundRect(cx - halfW, cy - halfH, cx + halfW, cy + halfH, halfH, halfH, capsuleRim)
            dotPaint.color = if (pressed) 0xffffffff.toInt() else if (isFocused) 0xebf5f6f8.toInt() else 0xb8f5f6f8.toInt()
            val dotR = (if (pressed) 1.75f else 1.55f) * d
            val spacing = 5.4f * d
            canvas.drawCircle(cx - spacing, cy, dotR, dotPaint)
            canvas.drawCircle(cx, cy, dotR, dotPaint)
            canvas.drawCircle(cx + spacing, cy, dotR, dotPaint)
        }

        override fun performClick(): Boolean {
            super.performClick()
            if (slot < cardIds.size) actions.menu(cardIds[slot], this)
            return true
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (picking || slot >= cardIds.size) return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    pressed = true
                    activeDrag = false
                    parent?.requestDisallowInterceptTouchEvent(true)
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val rx = event.rawX
                    val ry = event.rawY
                    if (!activeDrag && hypot(rx - downX, ry - downY) > touchSlop) {
                        activeDrag = true
                        dragging = true
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        actions.dragStart(cardIds[slot], downX, downY)
                        layoutControls()
                    }
                    if (activeDrag) actions.dragMove(rx, ry)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasDrag = activeDrag
                    pressed = false
                    activeDrag = false
                    dragging = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    if (wasDrag) {
                        actions.dragEnd(event.rawX, event.rawY, event.actionMasked == MotionEvent.ACTION_UP)
                        layoutControls()
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        performClick()
                    }
                    invalidate()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    private fun dp(value: Float): Int = WorkbenchUi.dp(context, value)
}
