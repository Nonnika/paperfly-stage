package cn.paperfly.workbench.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.paperfly.workbench.stage.UiMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Material 3 Expressive scalloped cookie/flower polygon shape for brand badges and empty states.
 */
internal fun ScallopCookieShape(
    lobes: Int = 8,
    amplitudeFraction: Float = 0.085f,
): Shape = GenericShape { size, _ ->
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val baseR = min(cx, cy) * (1f - amplitudeFraction)
    val amp = min(cx, cy) * amplitudeFraction
    val steps = (lobes * 14).coerceAtLeast(48)
    for (i in 0..steps) {
        val theta = (i.toFloat() / steps.toFloat()) * (2.0 * PI)
        val r = baseR + amp * cos(lobes * theta).toFloat()
        val x = cx + r * cos(theta).toFloat()
        val y = cy + r * sin(theta).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/**
 * Soft 4-lobe organic clover shape used for expressive badges and decorative accents.
 */
internal fun SoftCloverShape(
    amplitudeFraction: Float = 0.13f,
): Shape = ScallopCookieShape(lobes = 4, amplitudeFraction = amplitudeFraction)

/**
 * M3 Expressive grouped-list item corner shape: generous outer corners, tight inner seams.
 */
internal fun groupedItemShape(
    index: Int,
    count: Int,
    outerRadius: Dp = 22.dp,
    innerRadius: Dp = 6.dp,
): RoundedCornerShape {
    if (count <= 1) return RoundedCornerShape(outerRadius)
    return when (index) {
        0 -> RoundedCornerShape(
            topStart = outerRadius,
            topEnd = outerRadius,
            bottomStart = innerRadius,
            bottomEnd = innerRadius,
        )
        count - 1 -> RoundedCornerShape(
            topStart = innerRadius,
            topEnd = innerRadius,
            bottomStart = outerRadius,
            bottomEnd = outerRadius,
        )
        else -> RoundedCornerShape(innerRadius)
    }
}

/**
 * Material 3 Expressive shape-morphing organic loading indicator.
 * Respects system animator scale via [UiMotion.animatorsEnabled].
 */
@Composable
internal fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    color: Color = FlatTheme.colors.accent,
    containerColor: Color = FlatTheme.colors.primaryContainer,
) {
    val animated = UiMotion.animatorsEnabled()
    val transition = rememberInfiniteTransition(label = "expressiveLoading")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "loadingSpin",
    )
    val morphPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "loadingMorph",
    )
    val path = Path()
    Box(
        modifier = modifier
            .size(size)
            .clip(ScallopCookieShape(lobes = 6, amplitudeFraction = 0.06f))
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize(0.62f)
                .graphicsLayer {
                    rotationZ = if (animated) rotation else 0f
                },
        ) {
            path.reset()
            val cx = this.size.width * 0.5f
            val cy = this.size.height * 0.5f
            val radius = min(cx, cy)
            val t = if (animated) morphPhase else 0.5f
            val lobes = 4
            val amp = radius * (0.14f + 0.12f * sin(t * PI).toFloat())
            val base = radius - amp
            val steps = 56
            for (i in 0..steps) {
                val theta = (i.toFloat() / steps.toFloat()) * (2.0 * PI)
                val r = base + amp * cos(lobes * theta).toFloat()
                val x = cx + r * cos(theta).toFloat()
                val y = cy + r * sin(theta).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path = path, color = color)
        }
    }
}

/**
 * Gently rotating and breathing scalloped cookie container for brand marks and loading surfaces.
 */
@Composable
internal fun ExpressiveMorphingBackdrop(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val animated = UiMotion.animatorsEnabled()
    val transition = rememberInfiniteTransition(label = "expressiveBackdrop")
    val spin by transition.animateFloat(
        initialValue = -10f,
        targetValue = 10f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "backdropSpin",
    )
    val scale by transition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "backdropPulse",
    )
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (animated) {
                        rotationZ = spin
                        scaleX = scale
                        scaleY = scale
                    }
                }
                .clip(ScallopCookieShape(lobes = 8, amplitudeFraction = 0.085f))
                .background(color),
        )
        content()
    }
}
