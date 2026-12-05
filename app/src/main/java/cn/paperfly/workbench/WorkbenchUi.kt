package cn.paperfly.workbench

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import java.util.function.IntConsumer
import kotlin.math.max
import kotlin.math.roundToInt

/** Shared Monochrome Silver frosted primitives, independent of storage and live windows. */
internal object WorkbenchUi {
    @JvmField val INK = 0xfff5f6f8.toInt()
    @JvmField val MUTED = 0xa8e0e4ea.toInt()
    @JvmField val ACCENT = 0xfff2f4f7.toInt()
    @JvmField val ON_ACCENT = 0xff121418.toInt()
    @JvmField val SURFACE = 0xcc16181d.toInt()
    @JvmField val TILE = 0x1cffffff
    @JvmField val FIELD = 0x16ffffff
    @JvmField val GROUP = 0x0effffff
    @JvmField val LINE = 0x22ffffff
    @JvmField val RIM = 0x36ffffff
    @JvmField val DANGER = 0xffff8a80.toInt()
    @JvmField val DANGER_SURFACE = 0x22ff6e64
    @JvmField val SUCCESS = 0xff5ce0a0.toInt()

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
        ColorStateList.valueOf(0x28ffffff), shape(c, color, radius), shape(c, 0xffffffff.toInt(), radius),
    )

    @JvmStatic
    fun touchBorder(c: Context, color: Int, strokeColor: Int, radius: Float): RippleDrawable {
        val fill = shape(c, color, radius)
        fill.setStroke(max(1, dp(c, .75f)), strokeColor)
        return RippleDrawable(
            ColorStateList.valueOf(0x28ffffff), fill, shape(c, 0xffffffff.toInt(), radius),
        )
    }

    @JvmStatic
    fun glass(c: Context, radius: Float): Drawable = glass(c, radius, 0xd61a1d22.toInt(), 0xe6121418.toInt(), RIM, 0x18ffffff)

    @JvmStatic
    fun glassPanel(c: Context, radius: Float, frosted: Boolean): Drawable = glass(
        c, radius,
        if (frosted) 0xbe1b1e24.toInt() else 0xee191c21.toInt(),
        if (frosted) 0xcf13161b.toInt() else 0xf5111317.toInt(),
        RIM, if (frosted) 0x1cffffff else 0x14ffffff,
    )

    private fun glass(c: Context, radius: Float, startTint: Int, endTint: Int, rim: Int, highlight: Int): Drawable {
        val base = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(startTint, endTint)).apply {
            cornerRadius = dp(c, radius).toFloat()
            setStroke(max(1, dp(c, .75f)), rim)
        }
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(highlight, 0x06ffffff, 0x00ffffff),
        ).apply { cornerRadius = dp(c, radius).toFloat() }
        return LayerDrawable(arrayOf<Drawable>(base, sheen))
    }

    @JvmStatic
    fun panel(c: Context, radius: Float): Drawable = glass(c, radius, 0xee1a1d22.toInt(), 0xf5111317.toInt(), RIM, 0x14ffffff)

    @JvmStatic
    fun field(c: Context, radius: Float): GradientDrawable = shape(c, FIELD, radius).apply {
        setStroke(max(1, dp(c, .75f)), LINE)
    }

    @JvmStatic
    fun groupCard(c: Context, radius: Float): GradientDrawable = shape(c, GROUP, radius).apply {
        setStroke(max(1, dp(c, .75f)), 0x18ffffff)
    }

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
        button.background = if (primary) touch(c, ACCENT, 14f) else touchBorder(c, TILE, LINE, 14f)
        return button
    }

    @JvmStatic
    fun row(c: Context, glyph: WorkbenchIcon.Kind?, label: String, detail: String?, arrow: Boolean, danger: Boolean): LinearLayout {
        val row = LinearLayout(c)
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(c, 14f), dp(c, 12f), dp(c, 14f), dp(c, 12f))
        row.minimumHeight = dp(c, 56f)
        row.background = touch(c, 0, 14f)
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
        input.background = field(c, 14f)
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
        val trackW = dp(c, 46f)
        val trackH = dp(c, 26f)
        val thumbSize = dp(c, 20f)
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
            setColor(0x28ffffff)
            setStroke(max(1, dp(c, 1f)), 0x38ffffff)
        }
        val track = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), trackOn)
            addState(intArrayOf(), trackOff)
        }

        val thumbOnCore = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setSize(thumbSize, thumbSize)
            setColor(ON_ACCENT)
        }
        val thumbOffCore = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setSize(thumbSize, thumbSize)
            setColor(0xff8a92a0.toInt())
        }
        val thumb = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), InsetDrawable(thumbOnCore, inset))
            addState(intArrayOf(), InsetDrawable(thumbOffCore, inset))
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
        val value = text(c, "", 12, INK)
        value.typeface = MEDIUM
        value.setPadding(dp(c, 9f), dp(c, 3f), dp(c, 9f), dp(c, 3f))
        value.background = shape(c, TILE, 99f)
        row.addView(value)
        box.addView(row)
        val bar = SeekBar(c)
        bar.max = max - min
        bar.progress = initial - min
        bar.progressTintList = ColorStateList.valueOf(ACCENT)
        bar.thumbTintList = ColorStateList.valueOf(0xffffffff.toInt())
        bar.progressBackgroundTintList = ColorStateList.valueOf(0x30ffffff)
        bar.contentDescription = label
        box.addView(bar, LinearLayout.LayoutParams(-1, dp(c, 46f)))
        val update = Runnable { value.text = (bar.progress + min).toString() + suffix }
        update.run()
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) = update.run()
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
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

        init {
            setPadding(dp(c, 4f), dp(c, 4f), dp(c, 4f), dp(c, 4f))
            background = field(c, 14f)
            buttons = Array(labels.size) { index ->
                val b = button(c, labels[index], false)
                b.textSize = 12f
                b.setPadding(dp(c, 4f), 0, dp(c, 4f), 0)
                b.minHeight = dp(c, 38f)
                b.minimumHeight = dp(c, 38f)
                addView(b, LayoutParams(0, dp(c, 40f), 1f))
                b.setOnClickListener { select(index, true) }
                b
            }
            current = initial
            select(initial, false)
        }

        fun selected(): Int = current

        private fun select(value: Int, notify: Boolean) {
            current = value
            for (i in buttons.indices) {
                val active = i == value
                buttons[i].isSelected = active
                buttons[i].setTextColor(if (active) ON_ACCENT else MUTED)
                buttons[i].background = touch(context, if (active) ACCENT else 0, 10f)
            }
            if (notify) onSelect?.accept(value)
        }
    }
}
