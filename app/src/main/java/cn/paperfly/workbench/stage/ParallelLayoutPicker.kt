package cn.paperfly.workbench.stage

import android.app.Activity
import android.app.Dialog
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.ui.ExpressiveMotion
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.flatReveal
import cn.paperfly.workbench.ui.flatSpringPress
import java.util.function.Consumer
import kotlin.math.max
import kotlin.math.min

/** Visual thumbnail picker for Multitask mode layouts (2, 3, or 4 tiles), powered by Jetpack Compose. */
internal object ParallelLayoutPicker {
    @JvmStatic
    fun show(
        activity: Activity,
        anchor: Any?,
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
        when (anchor) {
            is View -> dialog.anchoredTo(anchor)
            is android.graphics.Rect -> dialog.anchoredTo(anchor)
        }
        dialog.setComposeContent {
            val rows = remember(presets, columns) { presets.chunked(columns) }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEachIndexed { rIdx, rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowPresets.forEachIndexed { cIdx, preset ->
                            val index = rIdx * columns + cIdx
                            val selected = preset == current
                            PresetCard(
                                preset = preset,
                                selected = selected,
                                delayMs = min(180, index * 30),
                                onClick = { dialog.runAfterDismiss { onSelect.accept(preset) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(columns - rowPresets.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        show.accept(dialog)
    }

    @Composable
    private fun PresetCard(
        preset: ParallelLayout.Preset,
        selected: Boolean,
        delayMs: Int,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
    ) {
        val c = FlatTheme.colors
        val corner by animateDpAsState(
            targetValue = if (selected) 24.dp else 18.dp,
            animationSpec = ExpressiveMotion.fastSpatial(),
            label = "presetCorner",
        )
        val bg by animateColorAsState(
            targetValue = if (selected) c.primaryContainer else c.surfaceContainerLow,
            animationSpec = ExpressiveMotion.fastEffects(),
            label = "presetBg",
        )
        val desc = preset.label + if (selected) "，当前布局" else ""
        Column(
            modifier = modifier
                .flatReveal(delayMillis = delayMs, offsetYDp = 8f)
                .clip(RoundedCornerShape(corner))
                .background(bg)
                .then(
                    if (selected) Modifier.border(2.dp, c.accent, RoundedCornerShape(corner))
                    else Modifier,
                )
                .semantics { contentDescription = desc }
                .flatSpringPress(pressedScale = 0.93f, role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PresetThumbnail(preset = preset, selected = selected, modifier = Modifier.size(width = 74.dp, height = 48.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                text = preset.label,
                color = if (selected) c.onPrimaryContainer else c.ink,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    @Composable
    private fun PresetThumbnail(
        preset: ParallelLayout.Preset,
        selected: Boolean,
        modifier: Modifier = Modifier,
    ) {
        val c = FlatTheme.colors
        Canvas(modifier = modifier) {
            val w = size.width
            val h = size.height
            if (w <= 4f || h <= 4f) return@Canvas
            val d = density
            val pad = 3f * d
            drawRoundRect(
                color = if (selected) c.accent else c.borderStrong,
                topLeft = Offset(pad / 2f, pad / 2f),
                size = Size(w - pad, h - pad),
                cornerRadius = CornerRadius(8f * d, 8f * d),
                style = Stroke(width = 1.2f * d),
            )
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
            val tileRadius = 4f * d
            for (i in 0 until layout.tileCount()) {
                val b = layout.tile(i)
                val area = b.width() * b.height()
                val isLarge = area >= maxArea * .95f && layout.tileCount() > 2 &&
                    preset != ParallelLayout.Preset.FOUR_GRID && preset != ParallelLayout.Preset.THREE_COLUMNS
                val left = innerL + (b.left - 12f) * sx
                val top = innerT + b.top * sy
                val right = innerL + (b.right - 12f) * sx
                val bottom = innerT + b.bottom * sy
                drawRoundRect(
                    color = when {
                        selected && isLarge -> c.accent
                        selected -> c.accent.copy(alpha = 0.55f)
                        isLarge -> c.inkMuted.copy(alpha = 0.45f)
                        else -> c.surfaceContainerHighest
                    },
                    topLeft = Offset(left, top),
                    size = Size((right - left).coerceAtLeast(1f), (bottom - top).coerceAtLeast(1f)),
                    cornerRadius = CornerRadius(tileRadius, tileRadius),
                )
            }
        }
    }
}
