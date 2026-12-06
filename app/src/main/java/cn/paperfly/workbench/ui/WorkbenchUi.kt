package cn.paperfly.workbench.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import cn.paperfly.workbench.R
import cn.paperfly.workbench.stage.UiMotion
import java.util.function.IntConsumer
import kotlin.math.max
import kotlin.math.roundToInt

/** Shared Modern Flat Porcelain & Cobalt primitives, independent of storage and live windows. */
internal object WorkbenchUi {
    @JvmField val INK = 0xff0f172a.toInt()
    @JvmField val MUTED = 0xff64748b.toInt()
    @JvmField val ACCENT = 0xff2563eb.toInt()
    @JvmField val ON_ACCENT = 0xffffffff.toInt()
    @JvmField val SURFACE = 0xf2f8fafc.toInt()
    @JvmField val TILE = 0xfff1f5f9.toInt()
    @JvmField val FIELD = 0xffeef2f6.toInt()
    @JvmField val GROUP = 0xfff1f5f9.toInt()
    @JvmField val LINE = 0x1c0f172a
    @JvmField val RIM = 0x220f172a
    @JvmField val DANGER = 0xffdc2626.toInt()
    @JvmField val DANGER_SURFACE = 0x16ef4444
    @JvmField val SUCCESS = 0xff16a34a.toInt()

    private val MEDIUM: Typeface
        get() = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    @JvmStatic
    fun dp(c: Context, value: Float): Int = (value * c.resources.displayMetrics.density).roundToInt()

    @JvmStatic
    fun shape(c: Context, color: Int, radius: Float): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(c, radius).toFloat()
    }

    @JvmStatic
    fun touch(c: Context, color: Int, radius: Float): RippleDrawable = RippleDrawable(
        ColorStateList.valueOf(0x160f172a), shape(c, color, radius), shape(c, 0xffffffff.toInt(), radius),
    )

    @JvmStatic
    fun touchBorder(c: Context, color: Int, strokeColor: Int, radius: Float): RippleDrawable {
        val fill = shape(c, color, radius)
        fill.setStroke(max(1, dp(c, 1f)), strokeColor)
        return RippleDrawable(
            ColorStateList.valueOf(0x160f172a), fill, shape(c, 0xffffffff.toInt(), radius),
        )
    }

    @JvmStatic
    fun touchDrawable(c: Context, content: Drawable, radius: Float): RippleDrawable = RippleDrawable(
        ColorStateList.valueOf(0x160f172a), content, shape(c, 0xffffffff.toInt(), radius),
    )

    @JvmStatic
    @JvmOverloads
    fun applySoftShadow(view: View, elevationDp: Float, spotAlpha: Int = 0x5c, ambientAlpha: Int = 0x30) {
        view.elevation = 0f
    }

    @JvmStatic
    fun glass(c: Context, radius: Float): Drawable = GlassDrawable.bar(c, radius)

    @JvmStatic
    fun glassPanel(c: Context, radius: Float, frosted: Boolean): Drawable = GlassDrawable.panel(c, radius, frosted)

    @JvmStatic
    fun panel(c: Context, radius: Float): Drawable = GlassDrawable.panel(c, radius, false)

    @JvmStatic
    fun field(c: Context, radius: Float): Drawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), GlassDrawable.well(c, radius, true))
        addState(intArrayOf(), GlassDrawable.well(c, radius, false))
    }

    @JvmStatic
    fun groupCard(c: Context, radius: Float): Drawable = GlassDrawable.card(c, radius, false)

    @JvmStatic
    fun text(c: Context, value: String, sp: Int, color: Int): TextView = TextView(c).apply {
        text = value
        textSize = sp.toFloat()
        setTextColor(color)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }

    @JvmStatic
    fun column(c: Context): LinearLayout = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

    @JvmStatic
    fun space(box: LinearLayout, height: Int) {
        box.addView(View(box.context), LinearLayout.LayoutParams(1, dp(box.context, height.toFloat())))
    }

    @JvmStatic
    fun section(box: LinearLayout, label: String) {
        val c = box.context
        val title = text(c, label, 12, MUTED)
        title.typeface = MEDIUM
        title.letterSpacing = 0.02f
        title.setPadding(dp(c, 4f), dp(c, 18f), 0, dp(c, 8f))
        box.addView(title)
    }

    @JvmStatic
    fun icon(c: Context, kind: WorkbenchIcon.Kind, color: Int): ImageView {
        val view = ImageView(c)
        view.setImageDrawable(WorkbenchIcon(kind, color))
        view.scaleType = ImageView.ScaleType.FIT_CENTER
        view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        return view
    }

    @JvmStatic
    fun iconButton(c: Context, kind: WorkbenchIcon.Kind, label: String): ImageButton {
        val button = ImageButton(c)
        button.setImageDrawable(WorkbenchIcon(kind, INK))
        button.scaleType = ImageView.ScaleType.FIT_CENTER
        button.setPadding(dp(c, 12f), dp(c, 12f), dp(c, 12f), dp(c, 12f))
        button.background = touch(c, 0, 24f)
        button.contentDescription = label
        button.tooltipText = label
        UiMotion.attachSpringPress(button, 0.90f)
        return button
    }

    @JvmStatic
    fun button(c: Context, label: String, primary: Boolean): Button {
        val button = Button(c)
        button.text = label
        button.textSize = 14f
        button.isAllCaps = false
        button.includeFontPadding = false
        button.gravity = Gravity.CENTER
        button.setTextColor(if (primary) ON_ACCENT else INK)
        button.typeface = MEDIUM
        button.setPadding(dp(c, 14f), dp(c, 10f), dp(c, 14f), dp(c, 10f))
        button.minHeight = dp(c, 48f)
        button.minimumHeight = dp(c, 48f)
        button.minWidth = 0
        button.minimumWidth = 0
        button.stateListAnimator = null
        val d = c.resources.displayMetrics.density
        if (primary) {
            button.background = touchDrawable(c, LuminousAccentDrawable(12f * d, d), 12f)
        } else {
            button.background = touchDrawable(c, GlassDrawable.card(c, 12f, false), 12f)
        }
        UiMotion.attachSpringPress(button, 0.96f)
        return button
    }

    @JvmStatic
    fun row(c: Context, glyph: WorkbenchIcon.Kind?, label: String, detail: String?, arrow: Boolean, danger: Boolean): LinearLayout {
        val row = LinearLayout(c)
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(c, 14f), dp(c, 12f), dp(c, 14f), dp(c, 12f))
        row.minimumHeight = dp(c, 56f)
        row.background = touch(c, 0, 12f)
        if (glyph != null) {
            row.addView(
                icon(c, glyph, if (danger) DANGER else ACCENT),
                LinearLayout.LayoutParams(dp(c, 22f), dp(c, 22f)),
            )
        }
        val words = column(c)
        val title = text(c, label, 15, if (danger) DANGER else INK)
        title.typeface = MEDIUM
        words.addView(title)
        if (!detail.isNullOrEmpty()) {
            val subtitle = text(c, detail, 12, MUTED)
            subtitle.setPadding(0, dp(c, 4f), 0, 0)
            subtitle.maxLines = 2
            subtitle.ellipsize = android.text.TextUtils.TruncateAt.END
            words.addView(subtitle)
        }
        val wl = LinearLayout.LayoutParams(0, -2, 1f)
        wl.leftMargin = dp(c, if (glyph == null) 0f else 14f)
        row.addView(words, wl)
        if (arrow) {
            val lp = LinearLayout.LayoutParams(dp(c, 16f), dp(c, 16f))
            lp.leftMargin = dp(c, 8f)
            row.addView(icon(c, WorkbenchIcon.Kind.NEXT, MUTED), lp)
        }
        row.isFocusable = true
        UiMotion.attachSpringPress(row, 0.985f)
        return row
    }

    @JvmStatic
    fun menuRow(c: Context, glyph: WorkbenchIcon.Kind?, label: String, danger: Boolean): LinearLayout {
        val row = LinearLayout(c)
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPaddingRelative(dp(c, 10f), dp(c, 5f), dp(c, 10f), dp(c, 5f))
        row.minimumHeight = dp(c, 48f)
        row.background = touch(c, 0, 11f)
        row.isFocusable = true
        row.contentDescription = label
        if (glyph != null) {
            row.addView(
                icon(c, glyph, if (danger) DANGER else MUTED),
                LinearLayout.LayoutParams(dp(c, 18f), dp(c, 18f)),
            )
        }
        val title = text(c, label, 14, if (danger) DANGER else INK)
        title.typeface = MEDIUM
        title.maxLines = 2
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        title.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val lp = LinearLayout.LayoutParams(0, -2, 1f)
        if (glyph != null) lp.marginStart = dp(c, 10f)
        row.addView(title, lp)
        UiMotion.attachSpringPress(row, 0.975f)
        return row
    }

    @JvmStatic
    fun input(c: Context, hint: String): EditText {
        val input = EditText(c)
        input.isSingleLine = true
        input.textSize = 16f
        input.setTextColor(INK)
        input.setHintTextColor(MUTED)
        input.hint = hint
        input.setPadding(dp(c, 16f), dp(c, 14f), dp(c, 16f), dp(c, 14f))
        input.background = field(c, 12f)
        @Suppress("DEPRECATION")
        input.setSelectAllOnFocus(true)
        input.filters = arrayOf(android.text.InputFilter.LengthFilter(40))
        return input
    }

    @JvmStatic
    fun toggle(c: Context, box: LinearLayout, label: String, detail: String?, checked: Boolean): Switch {
        val row = row(c, null, label, detail, false, false)
        val toggle = Switch(c)
        toggle.showText = false
        toggle.contentDescription = label
        toggle.isChecked = checked
        styleSwitch(toggle)
        row.addView(toggle)
        row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        box.addView(row)
        return toggle
    }

    @JvmStatic
    fun styleSwitch(toggle: Switch) {
        val c = toggle.context
        val trackW = dp(c, 48f)
        val trackH = dp(c, 28f)
        val thumbSize = dp(c, 22f)
        val inset = dp(c, 3f)

        val trackOn = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setSize(trackW, trackH)
            cornerRadius = trackH / 2f
            setColor(ACCENT)
        }
        val trackOff = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setSize(trackW, trackH)
            cornerRadius = trackH / 2f
            setColor(0xffcbd5e1.toInt())
        }
        val track = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), trackOn)
            addState(intArrayOf(), trackOff)
        }

        val thumbCore = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setSize(thumbSize, thumbSize)
            setColor(ON_ACCENT)
        }
        val thumb = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), InsetDrawable(thumbCore, inset))
            addState(intArrayOf(), InsetDrawable(thumbCore, inset))
        }

        toggle.trackTintList = null
        toggle.thumbTintList = null
        toggle.trackDrawable = track
        toggle.thumbDrawable = thumb
        toggle.switchMinWidth = trackW
    }

    @JvmStatic
    fun slider(c: Context, box: LinearLayout, label: String, initial: Int, min: Int, max: Int, suffix: String): SeekBar {
        val row = LinearLayout(c)
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(c, 4f), 0, dp(c, 4f), 0)
        row.addView(text(c, label, 14, INK), LinearLayout.LayoutParams(0, -2, 1f))
        val value = text(c, "", 12, ACCENT)
        value.typeface = MEDIUM
        value.setPadding(dp(c, 10f), dp(c, 4f), dp(c, 10f), dp(c, 4f))
        value.background = shape(c, 0xffeff6ff.toInt(), 99f)
        row.addView(value)
        box.addView(row)

        val bar = SeekBar(c)
        bar.max = max - min
        bar.progress = initial - min
        bar.splitTrack = false

        val trackBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(c, 3f).toFloat()
            setColor(0xffe2e8f0.toInt())
        }
        val trackFill = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(c, 3f).toFloat()
            setColor(ACCENT)
        }
        val progressLayers = LayerDrawable(
            arrayOf(
                InsetDrawable(trackBg, 0, dp(c, 17f), 0, dp(c, 17f)),
                InsetDrawable(ClipDrawable(trackFill, Gravity.START, ClipDrawable.HORIZONTAL), 0, dp(c, 17f), 0, dp(c, 17f)),
            ),
        )
        progressLayers.setId(0, android.R.id.background)
        progressLayers.setId(1, android.R.id.progress)
        bar.progressDrawable = progressLayers
        bar.progressTintList = null
        bar.progressBackgroundTintList = null

        val thumbDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setSize(dp(c, 20f), dp(c, 20f))
            setColor(ON_ACCENT)
            setStroke(max(1, dp(c, 2f)), ACCENT)
        }
        bar.thumb = thumbDrawable
        bar.thumbTintList = null
        bar.thumbOffset = dp(c, 10f)
        bar.contentDescription = label
        box.addView(bar, LinearLayout.LayoutParams(-1, dp(c, 44f)))

        val update = Runnable { value.text = (bar.progress + min).toString() + suffix }
        update.run()
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) = update.run()
            override fun onStartTrackingTouch(s: SeekBar) {
                if (UiMotion.animatorsEnabled()) {
                    value.animate().scaleX(1.08f).scaleY(1.08f).setDuration(110L)
                        .setInterpolator(UiMotion.SILK_OUT).start()
                }
            }

            override fun onStopTrackingTouch(s: SeekBar) {
                if (UiMotion.animatorsEnabled()) {
                    value.animate().scaleX(1f).scaleY(1f).setDuration(220L)
                        .setInterpolator(UiMotion.SPRING_POP).start()
                }
            }
        })
        return bar
    }

    class Choices @JvmOverloads constructor(
        c: Context,
        labels: Array<String>,
        initial: Int,
        private val onSelect: IntConsumer? = null,
    ) : LinearLayout(c) {
        private var current: Int
        private val buttons: Array<Button>
        private val pillLeft = UiMotion.Spring(0.0, UiMotion.SMOOTH, 0.25)
        private val pillWidth = UiMotion.Spring(0.0, UiMotion.SMOOTH, 0.25)
        private val pillFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = ACCENT
        }
        private val pillRect = RectF()
        private val argb = ArgbEvaluator()
        private var colorAnimator: ValueAnimator? = null
        private var lastNanos = 0L
        private var frameScheduled = false
        private var initializedBounds = false

        private val ticker = Choreographer.FrameCallback { nanos ->
            frameScheduled = false
            val dt = if (lastNanos == 0L) 0.0 else (nanos - lastNanos) / 1e9
            lastNanos = nanos
            val moving = pillLeft.step(dt) or pillWidth.step(dt)
            invalidate()
            if (moving) {
                scheduleTick()
            } else {
                lastNanos = 0L
            }
        }

        init {
            setWillNotDraw(false)
            setPadding(dp(c, 4f), dp(c, 4f), dp(c, 4f), dp(c, 4f))
            background = shape(c, 0xffe2e8f0.toInt(), 12f)
            buttons = Array(labels.size) { index ->
                val b = Button(c).apply {
                    text = labels[index]
                    textSize = 12f
                    isAllCaps = false
                    includeFontPadding = false
                    gravity = Gravity.CENTER
                    typeface = MEDIUM
                    setPadding(dp(c, 4f), 0, dp(c, 4f), 0)
                    minHeight = dp(c, 38f)
                    minimumHeight = dp(c, 38f)
                    minWidth = 0
                    minimumWidth = 0
                    stateListAnimator = null
                    background = touch(c, 0, 9f)
                }
                UiMotion.attachSpringPress(b, 0.95f)
                addView(b, LayoutParams(0, dp(c, 40f), 1f))
                b.setOnClickListener { select(index, true) }
                b
            }
            current = initial
            select(initial, false)
        }

        fun selected(): Int = current

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            super.onLayout(changed, l, t, r, b)
            val active = buttons.getOrNull(current) ?: return
            if (active.width <= 0) return
            if (!initializedBounds) {
                initializedBounds = true
                pillLeft.snap(active.left.toDouble())
                pillWidth.snap(active.width.toDouble())
            } else if (!frameScheduled) {
                pillLeft.snap(active.left.toDouble())
                pillWidth.snap(active.width.toDouble())
            }
        }

        override fun onDraw(canvas: Canvas) {
            if (initializedBounds && pillWidth.value > 1.0) {
                val radius = dp(context, 9f).toFloat()
                pillRect.set(
                    pillLeft.value.toFloat(),
                    paddingTop.toFloat(),
                    (pillLeft.value + pillWidth.value).toFloat(),
                    (height - paddingBottom).toFloat(),
                )
                canvas.drawRoundRect(pillRect, radius, radius, pillFill)
            }
            super.onDraw(canvas)
        }

        override fun onDetachedFromWindow() {
            cancelTick()
            colorAnimator?.cancel()
            colorAnimator = null
            super.onDetachedFromWindow()
        }

        private fun select(value: Int, notify: Boolean) {
            val prev = current
            current = value
            colorAnimator?.cancel()
            colorAnimator = null
            if (notify && prev != value && UiMotion.animatorsEnabled()) {
                val starts = IntArray(buttons.size) { buttons[it].currentTextColor }
                val targets = IntArray(buttons.size) { if (it == value) ON_ACCENT else MUTED }
                for (i in buttons.indices) buttons[i].isSelected = (i == value)
                colorAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 180L
                    interpolator = UiMotion.SILK_OUT
                    addUpdateListener { anim ->
                        val f = anim.animatedValue as Float
                        for (i in buttons.indices) {
                            buttons[i].setTextColor(argb.evaluate(f, starts[i], targets[i]) as Int)
                        }
                    }
                    start()
                }
            } else {
                for (i in buttons.indices) {
                    val active = i == value
                    buttons[i].isSelected = active
                    buttons[i].setTextColor(if (active) ON_ACCENT else MUTED)
                }
            }
            val targetBtn = buttons.getOrNull(value)
            if (targetBtn != null && targetBtn.width > 0 && initializedBounds) {
                if (notify && UiMotion.animatorsEnabled()) {
                    pillLeft.target(targetBtn.left.toDouble())
                    pillWidth.target(targetBtn.width.toDouble())
                    scheduleTick()
                } else {
                    cancelTick()
                    pillLeft.snap(targetBtn.left.toDouble())
                    pillWidth.snap(targetBtn.width.toDouble())
                    invalidate()
                }
            }
            if (notify) onSelect?.accept(value)
        }

        private fun scheduleTick() {
            if (frameScheduled) return
            frameScheduled = true
            Choreographer.getInstance().postFrameCallback(ticker)
        }

        private fun cancelTick() {
            if (!frameScheduled) return
            frameScheduled = false
            lastNanos = 0L
            Choreographer.getInstance().removeFrameCallback(ticker)
        }
    }
}
