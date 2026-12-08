package cn.paperfly.workbench.home.ui

import android.app.Activity
import android.app.Dialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.ui.ExpressiveMotion
import cn.paperfly.workbench.ui.FlatSegmentedControl
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.flatSpringPress
import java.util.function.BiConsumer
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

internal object WorkspaceStyleDialog {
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
            activity, activity.getString(R.string.style_title),
            activity.getString(if (parallel) R.string.style_detail_parallel else R.string.style_detail),
            480,
        )
        dialog.setComposeContent {
            StyleBody(activity, value, parallel, image, dialog, apply)
        }
        dialog.action(activity.getString(R.string.common_cancel), false) { dialog.dismiss() }
        dialog.action(activity.getString(R.string.style_apply), true) {}
        show.accept(dialog)
    }

    @Composable
    private fun StyleBody(
        activity: Activity,
        initial: WorkspaceStyle,
        parallel: Boolean,
        image: Runnable,
        dialog: WorkbenchDialog,
        apply: BiConsumer<WorkspaceStyle, Boolean>,
    ) {
        val initialBackground = if (initial.wallpaperBackground) 1 else if (initial.backgroundUri.isEmpty()) 0 else 2
        var background by remember { mutableIntStateOf(initialBackground) }
        var railRight by remember { mutableStateOf(initial.railRight) }
        var cardMode by remember { mutableIntStateOf(initial.cardMode) }
        var railWidth by remember { mutableFloatStateOf(initial.landscapeRailDp.toFloat()) }
        var scalePercent by remember { mutableFloatStateOf(initial.primaryScale * 100) }
        var aspectIndex by remember { mutableIntStateOf(0) }
        val aspects = remember { floatArrayOf(0f, 1.6f, 16f / 9f, 4f / 3f, 1f) }
        remember(initial) {
            for (i in aspects.indices) if (abs(aspects[i] - initial.aspectRatio) < .01f) aspectIndex = i
            true
        }

        val unchanged = background == initialBackground &&
            railWidth.roundToInt() == initial.landscapeRailDp &&
            railRight == initial.railRight &&
            cardMode == initial.cardMode &&
            scalePercent.roundToInt() + 60 == (initial.primaryScale * 100).roundToInt() &&
            aspectIndex == (
                aspects.indices.firstOrNull { abs(aspects[it] - initial.aspectRatio) < .01f }
                    ?: 0
                )

        dialog.setSaveHandler { commit ->
            if (unchanged) {
                commit()
                apply.accept(initial, parallel)
                return@setSaveHandler
            }
            val rail = railWidth.roundToInt()
            val colors = when (background) {
                0 -> intArrayOf(initial.backgroundStart, initial.backgroundMiddle, initial.backgroundEnd)
                else -> PALETTES[background + 1]
            }
            val changed = WorkspaceStyle(
                colors[0], colors[1], colors[2],
                if (rail == initial.landscapeRailDp) initial.portraitRailDp else max(70, (rail * .59f).roundToInt()),
                rail,
                if (rail == initial.landscapeRailDp) initial.maxRailFraction else max(.35f, initial.maxRailFraction),
                railRight, cardMode, (scalePercent.roundToInt()) / 100f,
                if (background == 0) initial.backgroundUri else "",
                aspects[aspectIndex],
                background == 1 && !initial.wallpaperBackground || (background == 1 && initial.wallpaperBackground),
            )
            commit()
            apply.accept(changed, parallel)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (parallel) {
                SectionCard(stringResource(R.string.style_section_background)) {
                    BackgroundGrid(activity, initial, background) { background = it }
                    Spacer(Modifier.height(10.dp))
                    ImageRow(initial, image)
                }
            }
            SectionCard(
                stringResource(if (parallel) R.string.style_section_rail_stage else R.string.style_section_rail),
            ) {
                ToggleRow(stringResource(R.string.style_rail_right), railRight) { railRight = it }
                FieldLabel(stringResource(R.string.style_card_mode))
                FlatSegmentedControl(
                    options = listOf(
                        stringResource(R.string.style_card_default),
                        stringResource(R.string.style_card_compact),
                        stringResource(R.string.style_card_icons),
                    ),
                    selectedIndex = cardMode,
                    onSelect = { cardMode = it },
                )
                Hint(stringResource(R.string.style_card_hint))
                LabeledSlider(
                    label = stringResource(R.string.style_rail_width),
                    value = railWidth,
                    min = 70f,
                    max = 260f,
                    suffix = " dp",
                    onChange = { railWidth = it },
                )
            }
            SectionCard(
                stringResource(if (parallel) R.string.style_section_primary_stage else R.string.style_section_primary),
            ) {
                LabeledSlider(
                    label = stringResource(R.string.style_scale),
                    value = scalePercent,
                    min = 60f,
                    max = 100f,
                    suffix = "%",
                    onChange = { scalePercent = it },
                )
                FieldLabel(stringResource(R.string.style_aspect))
                FlatSegmentedControl(
                    options = listOf("自动", "16:10", "16:9", "4:3", "1:1"),
                    selectedIndex = aspectIndex,
                    onSelect = { aspectIndex = it },
                )
            }
            if (!parallel) {
                SectionCard(stringResource(R.string.style_section_background)) {
                    BackgroundGrid(activity, initial, background) { background = it }
                    Spacer(Modifier.height(10.dp))
                    ImageRow(initial, image)
                }
            }
        }
    }

    @Composable
    private fun SectionCard(title: String, content: @Composable () -> Unit) {
        val c = FlatTheme.colors
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(c.surfaceContainerLow)
                .padding(16.dp),
        ) {
            Text(
                text = title,
                color = c.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            content()
        }
    }

    @Composable
    private fun ImageRow(value: WorkspaceStyle, image: Runnable) {
        val detail = when {
            value.wallpaperBackground -> stringResource(R.string.style_image_wallpaper)
            value.backgroundUri.isEmpty() -> stringResource(R.string.style_image_color)
            else -> stringResource(R.string.style_image_custom)
        }
        cn.paperfly.workbench.ui.DialogRow(
            icon = WorkbenchIcon.Kind.IMAGE,
            label = stringResource(R.string.style_image_pick),
            detail = detail,
            danger = false,
            onClick = { image.run() },
        )
    }

    @Composable
    private fun FieldLabel(text: String) {
        Text(
            text = text,
            color = FlatTheme.colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
        )
    }

    @Composable
    private fun Hint(text: String) {
        Text(
            text = text,
            color = FlatTheme.colors.inkMuted,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }

    @Composable
    private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val c = FlatTheme.colors
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = c.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = c.onAccent,
                    checkedTrackColor = c.accent,
                    uncheckedThumbColor = c.borderStrong,
                    uncheckedTrackColor = c.surfaceContainerHighest,
                    uncheckedBorderColor = c.borderStrong,
                ),
            )
        }
    }

    @Composable
    private fun LabeledSlider(
        label: String,
        value: Float,
        min: Float,
        max: Float,
        suffix: String,
        onChange: (Float) -> Unit,
    ) {
        val colors = FlatTheme.colors
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = colors.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.secondaryContainer)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "${value.roundToInt()}$suffix",
                    color = colors.onSecondaryContainer,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = min..max,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.primaryContainer,
            ),
        )
    }

    @Composable
    private fun BackgroundGrid(activity: Activity, style: WorkspaceStyle, selected: Int, onSelect: (Int) -> Unit) {
        val names = remember {
            listOf(
                activity.getString(R.string.style_bg_keep),
                activity.getString(R.string.style_bg_wallpaper),
                activity.getString(R.string.style_bg_deep_sea),
                activity.getString(R.string.style_bg_graphite),
                activity.getString(R.string.style_bg_forest),
                activity.getString(R.string.style_bg_warm),
                activity.getString(R.string.style_bg_violet),
            )
        }
        val palettes = remember {
            listOf(
                intArrayOf(style.backgroundStart, style.backgroundMiddle, style.backgroundEnd),
                intArrayOf(0xff5bbba8.toInt(), 0xff567cba.toInt(), 0xff9c71b6.toInt()),
            ) + PALETTES.toList()
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            names.forEachIndexed { index, name ->
                if (index % 3 == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (col in 0 until 3) {
                            val i = index + col
                            Box(modifier = Modifier.weight(1f)) {
                                if (i < names.size) {
                                    BackgroundTile(
                                        name = names[i],
                                        colors = palettes[i].map { Color(it) },
                                        selected = i == selected,
                                        onClick = { onSelect(i) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun BackgroundTile(
        name: String,
        colors: List<Color>,
        selected: Boolean,
        onClick: () -> Unit,
    ) {
        val theme = FlatTheme.colors
        val corner by animateDpAsState(
            targetValue = if (selected) 26.dp else 18.dp,
            animationSpec = ExpressiveMotion.fastSpatial(),
            label = "bgCorner",
        )
        val bg by animateColorAsState(
            targetValue = if (selected) theme.primaryContainer else theme.surfaceContainerHigh,
            animationSpec = ExpressiveMotion.fastEffects(),
            label = "bgFill",
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .clip(RoundedCornerShape(corner))
                .background(bg)
                .then(
                    if (selected) Modifier.border(2.dp, theme.accent, RoundedCornerShape(corner))
                    else Modifier,
                )
                .semantics { contentDescription = "${name}背景" }
                .flatSpringPress(pressedScale = 0.94f, role = Role.Button, onClick = onClick)
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 42.dp, height = 20.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(colors)),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = name,
                color = if (selected) theme.onPrimaryContainer else theme.ink,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}
