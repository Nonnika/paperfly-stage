package cn.paperfly.workbench.home.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import cn.paperfly.workbench.home.HomeAppAssets
import cn.paperfly.workbench.stage.UiMotion
import cn.paperfly.workbench.model.WorkspaceDefinition
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import cn.paperfly.workbench.ui.FlatTheme

@Composable
internal fun FlatWorkspacePreviewCanvas(
    definition: WorkspaceDefinition?,
    assets: Map<String, HomeAppAssets.Entry>,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val bitmaps = remember(definition, assets) {
        val map = HashMap<String, ImageBitmap>()
        definition?.cards?.forEach { card ->
            card.apps.forEach { app ->
                assets[app.component]?.icon?.let { bmp ->
                    if (!bmp.isRecycled) map[app.component] = bmp.asImageBitmap()
                }
            }
        }
        map
    }
    val transition = rememberInfiniteTransition(label = "previewFloat")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breath",
    )
    val railPath = remember { Path() }

    Canvas(modifier = modifier) {
        val scale = min(size.width / 320f, size.height / 210f)
        val dx = (size.width - 320f * scale) / 2f
        val dy = (size.height - 210f * scale) / 2f
        val floatY = if (UiMotion.animatorsEnabled()) sin(phase * 2.0 * PI).toFloat() * 2.0f else 0f

        drawIntoCanvas { canvas ->
            canvas.save()
            canvas.translate(dx, dy)
            canvas.scale(scale, scale)

            // Tablet outer frame
            drawRoundRect(
                color = c.surfaceSubtle,
                topLeft = Offset(6f, 8f),
                size = Size(308f, 194f),
                cornerRadius = CornerRadius(16f, 16f),
            )
            drawRoundRect(
                color = c.border,
                topLeft = Offset(6.5f, 8.5f),
                size = Size(307f, 193f),
                cornerRadius = CornerRadius(16f, 16f),
                style = Stroke(1f),
            )

            val populated = definition != null && definition.cards.isNotEmpty()
            val railCount = if (populated) min(3, definition!!.cards.size - 1) else 2
            for (i in 1..railCount) {
                val top = 24f + (i - 1) * 48f - floatY * (0.4f + i * 0.15f)
                railPath.reset()
                railPath.moveTo(18f, top)
                railPath.lineTo(72f, top + 3f)
                railPath.lineTo(72f, top + 35f)
                railPath.lineTo(18f, top + 38f)
                railPath.close()
                drawPath(path = railPath, color = c.surface)
                drawPath(path = railPath, color = c.border, style = Stroke(1f))
                if (populated) {
                    val card = definition!!.cards[i]
                    val focused = card.apps.firstOrNull { it.id == card.focusedWindowId } ?: card.apps[0]
                    val bmp = bitmaps[focused.component]
                    if (bmp != null) {
                        drawImage(
                            image = bmp,
                            dstOffset = IntOffset(27, (top + 11f).roundToInt()),
                            dstSize = IntSize(18, 18),
                        )
                    } else {
                        drawRoundRect(
                            color = c.accent,
                            topLeft = Offset(27f, top + 11f),
                            size = Size(18f, 18f),
                            cornerRadius = CornerRadius(5f, 5f),
                        )
                    }
                } else {
                    drawRoundRect(
                        color = c.borderStrong,
                        topLeft = Offset(26f, top + 13f),
                        size = Size(18f, 16f),
                        cornerRadius = CornerRadius(5f, 5f),
                    )
                }
            }

            // Primary window card
            val cardTop = 16f + floatY
            val cardHeight = 144f
            drawRoundRect(
                color = c.surface,
                topLeft = Offset(84f, cardTop),
                size = Size(212f, cardHeight),
                cornerRadius = CornerRadius(14f, 14f),
            )
            drawRoundRect(
                color = c.border,
                topLeft = Offset(84.5f, cardTop + 0.5f),
                size = Size(211f, cardHeight - 1f),
                cornerRadius = CornerRadius(14f, 14f),
                style = Stroke(1f),
            )
            // Cobalt top handle
            drawRoundRect(
                color = c.accent,
                topLeft = Offset(176f, cardTop + 8f),
                size = Size(28f, 3.5f),
                cornerRadius = CornerRadius(2f, 2f),
            )

            if (populated) {
                val mainCard = definition!!.cards[0]
                val count = min(3, mainCard.apps.size)
                val gap = 52f
                for (i in 0 until count) {
                    val app = mainCard.apps[i]
                    val left = 190f - (count - 1) * gap / 2f + i * gap - 21f
                    val top = cardTop + 45f
                    val bmp = bitmaps[app.component]
                    if (bmp != null) {
                        drawImage(
                            image = bmp,
                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = IntSize(42, 42),
                        )
                        drawRoundRect(
                            color = c.border,
                            topLeft = Offset(left, top),
                            size = Size(42f, 42f),
                            cornerRadius = CornerRadius(10.5f, 10.5f),
                            style = Stroke(0.9f),
                        )
                    } else {
                        drawRoundRect(
                            color = c.accent,
                            topLeft = Offset(left, top),
                            size = Size(42f, 42f),
                            cornerRadius = CornerRadius(10.5f, 10.5f),
                        )
                    }
                }
            } else {
                drawRoundRect(
                    color = c.accent,
                    topLeft = Offset(170f, cardTop + 46f),
                    size = Size(40f, 40f),
                    cornerRadius = CornerRadius(11f, 11f),
                )
                drawLine(
                    color = c.onAccent,
                    start = Offset(190f, cardTop + 57f),
                    end = Offset(190f, cardTop + 75f),
                    strokeWidth = 2.4f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = c.onAccent,
                    start = Offset(181f, cardTop + 66f),
                    end = Offset(199f, cardTop + 66f),
                    strokeWidth = 2.4f,
                    cap = StrokeCap.Round,
                )
            }
            drawRoundRect(
                color = c.borderStrong,
                topLeft = Offset(138f, cardTop + 106f),
                size = Size(104f, 5f),
                cornerRadius = CornerRadius(2.5f, 2.5f),
            )
            drawRoundRect(
                color = c.border,
                topLeft = Offset(160f, cardTop + 117f),
                size = Size(60f, 4f),
                cornerRadius = CornerRadius(2f, 2f),
            )

            // Floating Modern Flat mini Dock
            drawRoundRect(
                color = c.surface,
                topLeft = Offset(96f, 172f),
                size = Size(128f, 21f),
                cornerRadius = CornerRadius(10.5f, 10.5f),
            )
            drawRoundRect(
                color = c.border,
                topLeft = Offset(96.5f, 172.5f),
                size = Size(127f, 20f),
                cornerRadius = CornerRadius(10.5f, 10.5f),
                style = Stroke(1f),
            )
            drawRoundRect(
                color = c.accent,
                topLeft = Offset(104f, 177f),
                size = Size(30f, 11f),
                cornerRadius = CornerRadius(5.5f, 5.5f),
            )
            for (i in 0 until 4) {
                drawRoundRect(
                    color = c.borderStrong,
                    topLeft = Offset(142f + i * 18f, 177f),
                    size = Size(11f, 11f),
                    cornerRadius = CornerRadius(4f, 4f),
                )
            }
            canvas.restore()
        }
    }
}
