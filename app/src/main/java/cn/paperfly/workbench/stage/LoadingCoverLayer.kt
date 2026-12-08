package cn.paperfly.workbench.stage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.ExpressiveLoadingIndicator
import cn.paperfly.workbench.ui.ExpressiveMorphingBackdrop
import cn.paperfly.workbench.ui.ExpressiveMotion
import cn.paperfly.workbench.ui.FlatTheme
import kotlinx.coroutines.delay

/**
 * The loading cover shown over a window's [android.view.TextureView] until its first frame: app
 * icon in a scalloped M3 Expressive container, bold app name, status line, and organic loader.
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
    val colors = FlatTheme.colors
    val scale by animateFloatAsState(if (cover.visible.value) 1f else 1.04f, label = "coverScale")
    // Material 3 Expressive opening: the app well springs in first, then its identity follows.
    val animate = UiMotion.animatorsEnabled()
    val appear = remember { Animatable(if (animate) 0f else 1f) }
    val content = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) { if (animate) appear.animateTo(1f, ExpressiveMotion.defaultSpatial()) }
    LaunchedEffect(Unit) {
        if (!animate) return@LaunchedEffect
        delay(80)
        content.animateTo(1f, ExpressiveMotion.defaultSpatial())
    }

    AnimatedVisibility(
        visible = cover.visible.value,
        enter = fadeIn(animationSpec = ExpressiveMotion.defaultEffects()) +
            scaleIn(initialScale = 0.92f, animationSpec = ExpressiveMotion.defaultSpatial()),
        exit = fadeOut(tween(240)) + scaleOut(targetScale = 1.04f, animationSpec = tween(240)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .scale(scale)
                .background(
                    Brush.linearGradient(
                        listOf(colors.canvas, colors.surfaceContainerLow, colors.surfaceContainer),
                    ),
                )
                .semantics { contentDescription = "${cover.appName.value}，${cover.status.value}" },
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .graphicsLayer {
                        val progress = content.value.coerceIn(0f, 1f)
                        alpha = progress
                        translationY = (1f - progress) * 14.dp.toPx()
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ExpressiveMorphingBackdrop(
                    color = colors.primaryContainer,
                    size = 96.dp,
                    modifier = Modifier
                        .scale(0.6f + 0.4f * appear.value)
                        .alpha(appear.value.coerceIn(0f, 1f)),
                ) {
                    DrawableIcon(
                        drawable = cover.iconDrawable,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        cornerRadius = 17.dp,
                    )
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    text = cover.appName.value,
                    color = colors.ink,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = cover.status.value,
                    color = colors.inkMuted,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Spacer(Modifier.height(16.dp))
                ExpressiveLoadingIndicator(size = 38.dp)
            }
        }
    }
}
