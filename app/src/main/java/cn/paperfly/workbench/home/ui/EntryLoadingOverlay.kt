package cn.paperfly.workbench.home.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.stage.UiMotion
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.FlatSecondaryButton
import cn.paperfly.workbench.ui.FlatTheme
import androidx.compose.runtime.getValue

@Composable
internal fun EntryLoadingOverlay(
    state: HomeUiState,
    onCancelRoot: () -> Unit,
) {
    val c = FlatTheme.colors
    val context = LocalContext.current
    val logoDrawable = remember(context) { context.getDrawable(R.drawable.ic_workbench) }
    val pulseTransition = rememberInfiniteTransition(label = "entryHalo")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "entryScale",
    )
    val reveal = remember { Animatable(if (UiMotion.animatorsEnabled()) 0.94f else 1f) }
    LaunchedEffect(Unit) {
        if (UiMotion.animatorsEnabled()) {
            reveal.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 380f))
        }
    }
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .graphicsLayer {
                    val s = reveal.value
                    scaleX = s
                    scaleY = s
                    alpha = ((s - 0.92f) / 0.08f).coerceIn(0f, 1f)
                }
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .graphicsLayer {
                        val s = if (UiMotion.animatorsEnabled()) pulse else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .background(c.accentSoft)
                    .border(1.5.dp, c.accentBorder, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center,
            ) {
                DrawableIcon(
                    drawable = logoDrawable,
                    contentDescription = null,
                    modifier = Modifier.size(50.dp),
                    cornerRadius = 14.dp,
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(
                    when {
                        state.waitingRoot -> R.string.home_root_activating
                        state.waitingShizuku -> R.string.home_shizuku_activating
                        else -> R.string.home_entering_workspace
                    },
                ),
                color = c.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            if (state.waitingRoot) {
                Spacer(Modifier.height(18.dp))
                FlatSecondaryButton(
                    text = "取消激活",
                    onClick = onCancelRoot,
                    height = 42.dp,
                )
            }
        }
    }
}
