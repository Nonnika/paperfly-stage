package cn.paperfly.workbench.home

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.UiMotion
import cn.paperfly.workbench.ui.GlassDrawable
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.function.BiConsumer
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

internal object WorkspaceStylePanel {
    private val PALETTES = arrayOf(
        intArrayOf(0xff141d2b.toInt(), 0xff274049.toInt(), 0xff162131.toInt()),
        intArrayOf(0xff202124.toInt(), 0xff202124.toInt(), 0xff202124.toInt()),
        intArrayOf(0xff122b25.toInt(), 0xff345b45.toInt(), 0xff152a22.toInt()),
        intArrayOf(0xff665e55.toInt(), 0xff665e55.toInt(), 0xff665e55.toInt()),
        intArrayOf(0xff201b38.toInt(), 0xff514466.toInt(), 0xff211d34.toInt()),
    )

    @JvmStatic
    fun show(
        activity: Activity,
        value: WorkspaceStyle,
        show: Consumer<Dialog>,
        apply: Consumer<WorkspaceStyle>,
        image: Runnable,
    ) = show(activity, value, false, show, { style, _ -> apply.accept(style) }, image)

    @JvmStatic
    fun show(
        activity: Activity,
        value: WorkspaceStyle,
        parallel: Boolean,
        show: Consumer<Dialog>,
        apply: BiConsumer<WorkspaceStyle, Boolean>,
        image: Runnable,
    ) {
        val dialog = WorkbenchDialog(
            activity, "外观与比例",
            if (parallel) "多任务模式下背景即时生效，侧栏与比例仅工作台生效" else "调整布局，让工作台更顺手",
            480,
        )
        val c = dialog.context
        val box = dialog.body
        val backgrounds = BackgroundChoices(c, value)
        if (parallel) {
            WorkbenchUi.section(box, "背景")
            box.addView(backgrounds)
            WorkbenchUi.space(box, 8)
            dialog.row(
                WorkbenchIcon.Kind.IMAGE, "选择背景图片",
                when {
                    value.wallpaperBackground -> "当前：桌面壁纸 · 虚化"
                    value.backgroundUri.isEmpty() -> "当前：颜色背景"
                    else -> "当前：自选图片"
                },
                true, false, image,
            )
        }
        WorkbenchUi.section(box, if (parallel) "侧栏（仅工作台生效）" else "侧栏")
        val right: Switch = WorkbenchUi.toggle(c, box, "侧栏放在右侧", null, value.railRight)
        val cardLabel = WorkbenchUi.text(c, "卡片样式", 14, WorkbenchUi.INK)
        cardLabel.setPadding(
            WorkbenchUi.dp(c, 4f), WorkbenchUi.dp(c, 12f), 0, WorkbenchUi.dp(c, 8f),
        )
        box.addView(cardLabel)
        val cards = WorkbenchUi.Choices(c, arrayOf("默认", "紧凑", "仅图标"), value.cardMode)
        cards.contentDescription = "卡片样式"
        box.addView(cards)
        val cardHint = WorkbenchUi.text(c, "紧凑与仅图标均收窄侧栏、扩大主区；卡片间距保持一致", 12, WorkbenchUi.MUTED)
        cardHint.setPadding(
            WorkbenchUi.dp(c, 4f), WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 4f), 0,
        )
        cardHint.maxLines = 2
        box.addView(cardHint)
        WorkbenchUi.space(box, 12)
        val width: SeekBar = WorkbenchUi.slider(c, box, "侧栏宽度", value.landscapeRailDp, 70, 260, " dp")
        val initialWidthProgress = width.progress
        WorkbenchUi.section(box, if (parallel) "主窗口（仅工作台生效）" else "主窗口")
        val scale: SeekBar = WorkbenchUi.slider(
            c, box, "显示比例", (value.primaryScale * 100).roundToInt(), 60, 100, "%",
        )
        val aspects = floatArrayOf(0f, 1.6f, 16f / 9f, 4f / 3f, 1f)
        var selectedAspect = 0
        for (i in aspects.indices) if (abs(aspects[i] - value.aspectRatio) < .01f) selectedAspect = i
        val initialAspect = selectedAspect
        val aspect = WorkbenchUi.Choices(c, arrayOf("自动", "16:10", "16:9", "4:3", "1:1"), selectedAspect)
        aspect.contentDescription = "主窗宽高比"
        box.addView(aspect)
        if (!parallel) {
            WorkbenchUi.section(box, "背景")
            box.addView(backgrounds)
            WorkbenchUi.space(box, 8)
            dialog.row(
                WorkbenchIcon.Kind.IMAGE, "选择背景图片",
                when {
                    value.wallpaperBackground -> "当前：桌面壁纸 · 虚化"
                    value.backgroundUri.isEmpty() -> "当前：颜色背景"
                    else -> "当前：自选图片"
                },
                true, false, image,
            )
        }
        dialog.action("取消", false) { dialog.dismiss() }
        dialog.action("应用", true) {
            val selected = backgrounds.selected
            val rail = if (width.progress == initialWidthProgress) {
                value.landscapeRailDp
            } else {
                width.progress + 70
            }
            val colors = if (selected < 2) {
                intArrayOf(value.backgroundStart, value.backgroundMiddle, value.backgroundEnd)
            } else {
                PALETTES[selected - 2]
            }
            if (selected == 0 && rail == value.landscapeRailDp && right.isChecked == value.railRight &&
                cards.selected() == value.cardMode &&
                scale.progress + 60 == (value.primaryScale * 100).roundToInt() &&
                aspect.selected() == initialAspect
            ) {
                dialog.runAfterDismiss { apply.accept(value, parallel) }
                return@action
            }
            val changed = WorkspaceStyle(
                colors[0], colors[1], colors[2],
                if (rail == value.landscapeRailDp) value.portraitRailDp else max(70, (rail * .59f).roundToInt()),
                rail,
                if (rail == value.landscapeRailDp) value.maxRailFraction else max(.35f, value.maxRailFraction),
                right.isChecked, cards.selected(), (scale.progress + 60) / 100f,
                if (selected == 0) value.backgroundUri else "",
                aspects[aspect.selected()],
                selected == 1 || (selected == 0 && value.wallpaperBackground),
            )
            dialog.runAfterDismiss { apply.accept(changed, parallel) }
        }
        show.accept(dialog)
    }

    private class BackgroundChoices(c: Context, style: WorkspaceStyle) : LinearLayout(c) {
        @JvmField
        var selected = 0
        private val options = arrayOfNulls<View>(7)

        init {
            orientation = VERTICAL
            val names = arrayOf("保留当前", "桌面壁纸", "深海", "石墨", "森林", "暖灰", "紫夜")
            var start = 0
            while (start < 7) {
                val row = LinearLayout(c)
                val rl = LayoutParams(-1, -2)
                rl.bottomMargin = WorkbenchUi.dp(c, 8f)
                addView(row, rl)
                for (col in 0 until 3) {
                    val index = start + col
                    val lp = LayoutParams(0, WorkbenchUi.dp(c, 60f), 1f)
                    if (col > 0) lp.leftMargin = WorkbenchUi.dp(c, 8f)
                    if (index >= 7) {
                        row.addView(View(c), lp)
                        continue
                    }
                    val tile = WorkbenchUi.column(c)
                    tile.gravity = Gravity.CENTER
                    tile.contentDescription = names[index] + "背景"
                    tile.isFocusable = true
                    val colors = when (index) {
                        0 -> intArrayOf(style.backgroundStart, style.backgroundMiddle, style.backgroundEnd)
                        1 -> intArrayOf(0xff5bbba8.toInt(), 0xff567cba.toInt(), 0xff9c71b6.toInt())
                        else -> PALETTES[index - 2]
                    }
                    val swatch = View(c)
                    val gradient = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors)
                    gradient.cornerRadius = WorkbenchUi.dp(c, 5f).toFloat()
                    swatch.background = gradient
                    tile.addView(swatch, LayoutParams(WorkbenchUi.dp(c, 38f), WorkbenchUi.dp(c, 18f)))
                    val label = WorkbenchUi.text(c, names[index], 12, WorkbenchUi.INK)
                    label.gravity = Gravity.CENTER
                    label.setPadding(0, WorkbenchUi.dp(c, 6f), 0, 0)
                    tile.addView(label)
                    row.addView(tile, lp)
                    options[index] = tile
                    UiMotion.attachSpringPress(tile, 0.94f)
                    tile.setOnClickListener { select(index, true) }
                }
                start += 3
            }
            select(0, false)
        }

        fun select(value: Int, animate: Boolean = true) {
            selected = value
            for (i in options.indices) {
                val option = options[i] ?: continue
                val isSelected = i == selected
                option.background = WorkbenchUi.touchDrawable(
                    context, GlassDrawable.card(context, 14f, isSelected), 14f,
                )
                option.isSelected = isSelected
                if (animate && isSelected && UiMotion.animatorsEnabled()) {
                    option.scaleX = 0.94f
                    option.scaleY = 0.94f
                    option.animate().scaleX(1f).scaleY(1f)
                        .setDuration(220L).setInterpolator(UiMotion.SPRING_POP).start()
                }
            }
        }
    }
}
