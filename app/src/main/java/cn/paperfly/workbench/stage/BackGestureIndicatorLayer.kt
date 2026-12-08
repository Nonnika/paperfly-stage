package cn.paperfly.workbench.stage

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import cn.paperfly.workbench.ui.FlatTheme
import kotlin.math.min

/**
 * The right-edge back gesture indicator: an elastic droplet whose arrow turns primary once armed.
 *
 * Only presentation lives here; [EdgeBackGesture] still decides when the gesture commits.
 */
@Composable
internal fun BackGestureIndicatorLayer(screen: StageScreen) {
    val state = screen.backGesture.indicator
    val target = if (state.visible.value) state.progress.value else 0f
    val progress by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(if (state.visible.value) 0 else 140),
        label = "backProgress",
    )
    if (progress <= 0.01f) return
    val colors = FlatTheme.colors
    val density = LocalDensity.current.density
    val y = state.y.value

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val p = progress.coerceIn(0f, 1.35f)
        val reach = (18f + 22f * min(1.25f, p)) * density
        val spreadY = (54f - 10f * min(1f, p)) * density
        val peakX = w - reach

        val blob = Path().apply {
            moveTo(w, y - spreadY)
            cubicTo(w, y - spreadY * 0.45f, peakX, y - spreadY * 0.40f, peakX, y)
            cubicTo(peakX, y + spreadY * 0.40f, w, y + spreadY * 0.45f, w, y + spreadY)
            close()
        }
        val fillStart = if (p >= 1f) colors.primaryContainer else colors.surfaceContainerHigh
        val fillEnd = if (p >= 1f) colors.primaryContainer.copy(alpha = 0.92f) else colors.surfaceContainer
        drawPath(
            path = blob,
            brush = Brush.linearGradient(
                listOf(fillStart, fillEnd),
                start = Offset(peakX, y - spreadY * 0.6f),
                end = Offset(peakX + (w - peakX), y + spreadY * 0.6f),
            ),
        )
        drawPath(
            path = blob,
            color = if (p >= 1f) colors.accent.copy(alpha = 0.45f) else colors.outlineVariant.copy(alpha = 0.45f),
            style = Stroke(width = density),
        )

        val arrowColor = if (p >= 1f) colors.onPrimaryContainer else colors.ink
        val arrowAlpha = min(1f, p * 1.4f)
        val arrowScale = 0.72f + 0.34f * min(1.1f, p)
        val cx = w - reach * 0.48f
        val dx = 4.2f * density * arrowScale
        val dy = 6.2f * density * arrowScale
        val stroke = (if (p >= 1f) 2.6f else 2.1f) * density
        drawLine(
            color = arrowColor.copy(alpha = arrowAlpha),
            start = Offset(cx + dx * 0.6f, y - dy),
            end = Offset(cx - dx * 0.6f, y),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = arrowColor.copy(alpha = arrowAlpha),
            start = Offset(cx - dx * 0.6f, y),
            end = Offset(cx + dx * 0.6f, y + dy),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}
