package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.util.function.Consumer
import kotlin.math.max

/** Visual thumbnail picker for Multitask mode layouts (2, 3, or 4 tiles). */
internal object ParallelLayoutPicker {
    @JvmStatic
    fun show(
        activity: Activity,
        anchor: View?,
        tileCount: Int,
        current: ParallelLayout.Preset?,
        show: Consumer<Dialog>,
        onSelect: Consumer<ParallelLayout.Preset>,
    ) {
        val presets = ParallelLayout.Preset.forCount(tileCount)
        if (presets.isEmpty()) return
        val columns = if (presets.size <= 2) 2 else 3
        val dialogWidth = if (columns == 2) 320 else 420
        val dialog = WorkbenchDialog(
            activity, "多窗布局", "当前 $tileCount 个窗口 · 自动记忆各窗口数偏好", dialogWidth,
        )
        if (anchor != null) dialog.anchoredTo(anchor)
        val c = dialog.context
        val grid = WorkbenchUi.column(c)
        var start = 0
        while (start < presets.size) {
            val row = LinearLayout(c)
            row.isBaselineAligned = false
            val rowLp = LinearLayout.LayoutParams(-1, -2)
            if (start > 0) rowLp.topMargin = WorkbenchUi.dp(c, 10f)
            for (col in 0 until columns) {
                val index = start + col
                val lp = LinearLayout.LayoutParams(0, -2, 1f)
                if (col > 0) lp.leftMargin = WorkbenchUi.dp(c, 10f)
                if (index >= presets.size) {
                    row.addView(View(c), lp)
                    continue
                }
                val preset = presets[index]
                val selected = preset == current
                val card = WorkbenchUi.column(c)
                card.gravity = Gravity.CENTER
                card.setPadding(
                    WorkbenchUi.dp(c, 10f), WorkbenchUi.dp(c, 12f),
                    WorkbenchUi.dp(c, 10f), WorkbenchUi.dp(c, 10f),
                )
                card.background = WorkbenchUi.touchBorder(
                    c,
                    if (selected) 0x26f2f4f7 else WorkbenchUi.TILE,
                    if (selected) WorkbenchUi.ACCENT else WorkbenchUi.LINE, 16f,
                )
                card.isFocusable = true
                card.contentDescription = preset.label + if (selected) "，当前布局" else ""
                val thumb = ThumbnailView(c, preset, selected)
                card.addView(
                    thumb,
                    LinearLayout.LayoutParams(WorkbenchUi.dp(c, 74f), WorkbenchUi.dp(c, 48f)),
                )
                val label = WorkbenchUi.text(
                    c, preset.label, 12, if (selected) WorkbenchUi.ACCENT else WorkbenchUi.INK,
                )
                label.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                label.gravity = Gravity.CENTER
                label.isSingleLine = true
                val labelLp = LinearLayout.LayoutParams(-1, -2)
                labelLp.topMargin = WorkbenchUi.dp(c, 8f)
                card.addView(label, labelLp)
                card.setOnClickListener { dialog.runAfterDismiss { onSelect.accept(preset) } }
                row.addView(card, lp)
            }
            grid.addView(row, rowLp)
            start += columns
        }
        dialog.body.addView(grid)
        show.accept(dialog)
    }

    @SuppressLint("ViewConstructor")
    private class ThumbnailView(
        context: Context,
        private val preset: ParallelLayout.Preset,
        selected: Boolean,
    ) : View(context) {
        private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val primaryTilePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()

        init {
            framePaint.style = Paint.Style.STROKE
            framePaint.strokeWidth = WorkbenchUi.dp(context, 1f).toFloat()
            framePaint.color = if (selected) 0x58ffffff else 0x26ffffff
            tilePaint.style = Paint.Style.FILL
            tilePaint.color = if (selected) 0x78f2f4f7 else 0x38e0e4ea
            primaryTilePaint.style = Paint.Style.FILL
            primaryTilePaint.color = if (selected) 0xdcf2f4f7.toInt() else 0x62e0e4ea
        }

        override fun onDraw(canvas: Canvas) {
            val w = width
            val h = height
            if (w <= 4 || h <= 4) return
            val d = resources.displayMetrics.density
            val pad = 3f * d
            rect.set(pad / 2f, pad / 2f, w - pad / 2f, h - pad / 2f)
            canvas.drawRoundRect(rect, 6f * d, 6f * d, framePaint)

            val fractions = FloatArray(ParallelLayout.Axis.entries.size)
            for (axis in ParallelLayout.Axis.entries) {
                fractions[axis.ordinal] = ParallelLayout.defaultFraction(preset, axis)
            }
            val simW = 300
            val simH = 200
            val layout = ParallelLayout(simW, simH, 2f, preset.tileCount, fractions, ParallelLayout.PAIR_AUTO, preset)
            val innerL = pad + 1.5f * d
            val innerT = pad + 1.5f * d
            val innerW = w - innerL * 2f
            val innerH = h - innerT * 2f
            val sx = innerW / (simW - 24f)
            val sy = innerH / simH
            var maxArea = 0f
            for (i in 0 until layout.tileCount()) {
                val b = layout.tile(i)
                maxArea = max(maxArea, b.width() * b.height())
            }
            val tileRadius = 3.2f * d
            for (i in 0 until layout.tileCount()) {
                val b = layout.tile(i)
                val area = b.width() * b.height()
                val isLarge = area >= maxArea * .95f && layout.tileCount() > 2 &&
                    preset != ParallelLayout.Preset.FOUR_GRID && preset != ParallelLayout.Preset.THREE_COLUMNS
                rect.set(
                    innerL + (b.left - 12f) * sx,
                    innerT + b.top * sy,
                    innerL + (b.right - 12f) * sx,
                    innerT + b.bottom * sy,
                )
                canvas.drawRoundRect(rect, tileRadius, tileRadius, if (isLarge) primaryTilePaint else tilePaint)
            }
        }
    }
}
