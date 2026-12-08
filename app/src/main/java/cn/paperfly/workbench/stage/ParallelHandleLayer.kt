package cn.paperfly.workbench.stage

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.ui.ExpressiveMotion
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchIcon

/**
 * The floating multi-task handle: tap to reveal the Dock, drag (with momentum) to dock it to the
 * left or right edge. Geometry lives in [ParallelHandleState]; Compose animates between edges.
 */
@Composable
internal fun ParallelHandleLayer(screen: StageScreen) {
    val state = screen.parallelTools
    if (!state.visible.value) return
    val colors = FlatTheme.colors
    val density = LocalDensity.current.density
    var dragging by remember { mutableStateOf(false) }
    var scale by remember { mutableStateOf(1f) }
    val animatedScale by animateFloatAsState(
        targetValue = if (dragging) 1.1f else scale,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "handleScale",
    )
    val handleCorner by animateDpAsState(
        targetValue = if (dragging || scale < 1f) 14.dp else 22.dp,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "handleCorner",
    )
    // Horizontal travel between the two edges (44dp handle + 12dp margins).
    val edgeMargin = 12.dp
    val animatedAlignment by animateDpAsState(
        targetValue = if (state.snapRight.value) edgeMargin else 0.dp,
        animationSpec = ExpressiveMotion.defaultSpatial(),
        label = "handleEdge",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .alpha(state.alpha.value),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = animatedAlignment, y = (-(state.bottomInset.value / density)).dp)
                .size(44.dp)
                .scale(animatedScale)
                .clip(RoundedCornerShape(handleCorner))
                .background(colors.primaryContainer.copy(alpha = 0.94f))
                .semantics {
                    contentDescription = "显示多任务 Dock 与窗口控制 · 轻点唤出 Dock，拖动可贴边停靠"
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            scale = 0.9f
                            tryAwaitRelease()
                            scale = 1f
                        },
                        onTap = {
                            screen.setParallelControlsVisible(true)
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { dragging = true },
                        onDrag = { change, dragAmount ->
                            // Decide the edge from the horizontal pull direction.
                            if (dragAmount.x > 8f) state.snapRight.value = true
                            if (dragAmount.x < -8f) state.snapRight.value = false
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    )
                }
                .padding(10.dp),
            contentAlignment = Alignment.Center,
        ) {
            FlatIcon(WorkbenchIcon.Kind.DOCK, tint = colors.onPrimaryContainer, modifier = Modifier.size(20.dp))
        }
    }
}
