package cn.paperfly.workbench.stage

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.ui.DrawableIcon
import kotlin.math.sin
import kotlin.math.min

/**
 * The loading cover shown over a window's [android.view.TextureView] until its first frame: app
 * icon in a porcelain well with a shimmer sweep, app name, status line, and the 3-dot wave.
 *
 * State comes from [LoadingCoverState]; the reveal is Compose's own fade+scale out.
 */
@Composable
internal fun LoadingCoverLayer(screen: StageScreen) {
    for (w in screen.windows) {
        CoverFor(w)
    }
}

@Composable
private fun CoverFor(w: cn.paperfly.workbench.stage.window.AppWindow) {
    val cover = w.cover
    val transition = rememberInfiniteTransition(label = "shimmer")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerPhase",
    )
    val scale by animateFloatAsState(if (cover.visible.value) 1f else 1.04f, label = "coverScale")

    AnimatedVisibility(
        visible = cover.visible.value,
        enter = fadeIn(),
        exit = fadeOut(tween(240)) + scaleOut(targetScale = 1.04f, animationSpec = tween(240)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .scale(scale)
                .background(
                    Brush.linearGradient(listOf(Color(0xFFF8FAFC), Color(0xFFF1F5F9), Color(0xFFEEF2F6))),
                )
                .semantics { contentDescription = "${cover.appName.value}，${cover.status.value}" },
        ) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .padding(14.dp / 28 * 14),
                ) {
                    // Icon well with shimmer sweep.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.White),
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val sweep = size.width * 0.7f
                            val x = -sweep + phase * (size.width + 2 * sweep)
                            drawRect(
                                brush = Brush.linearGradient(
                                    listOf(Color(0x002563EB), Color(0x1C2563EB), Color(0x002563EB)),
                                    start = Offset(x, 0f),
                                    end = Offset(x + sweep, size.height),
                                ),
                            )
                            drawRoundRect(
                                color = Color(0xFFE2E8F0),
                                cornerRadius = CornerRadius(22.dp.toPx()),
                                style = Stroke(1.2.dp.toPx()),
                            )
                        }
                    }
                    DrawableIcon(
                        drawable = cover.iconDrawable,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().padding(6.dp),
                        cornerRadius = 16.dp,
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = cover.appName.value,
                    color = Color(0xFF0F172A),
                    fontSize = 24.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = cover.status.value,
                    color = Color(0xFF64748B),
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Spacer(Modifier.height(14.dp))
                WaveDots(phase)
            }
        }
    }
}

@Composable
private fun WaveDots(phase: Float) {
    Canvas(modifier = Modifier.size(width = 34.dp, height = 8.dp)) {
        val cy = size.height / 2
        val spacing = 10.dp.toPx()
        val cx = size.width / 2
        for (i in -1..1) {
            val wave = 0.5f + 0.5f * sin(phase * 2.0 * Math.PI - i * 0.85).toFloat()
            drawCircle(
                color = Color(0xFF2563EB).copy(alpha = (85 + 150 * wave) / 255f),
                radius = (2.1f + 0.9f * wave).dp.toPx(),
                center = Offset(cx + i * spacing, cy),
            )
        }
    }
}
