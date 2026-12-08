package cn.paperfly.workbench.stage

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.stage.host.stepSplitDivider
import cn.paperfly.workbench.ui.ExpressiveMotion
import cn.paperfly.workbench.ui.FlatTheme
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Split-divider handles above the focused card's panes.
 *
 * One handle per adjacent pair: drag to change weights (with a percentage HUD), tap to open the
 * window menu. Geometry comes from [SplitDividerState]; the weight math stays in [PaneLayout] so
 * the stage and this layer always agree.
 */
@Composable
internal fun SplitDividerLayer(screen: StageScreen) {
    val state = screen.splitDivider
    val config = state.configuration.value ?: return
    val callbacks = screen.splitDividerCallbacks
    val density = LocalDensity.current.density
    val touchSlop = LocalViewConfiguration.current.touchSlop

    for (index in 0 until config.weights.size - 1) {
        val coordinate = PaneLayout.divider(config.area, state.preview.value, index, config.horizontal, config.gap)
        val middle = if (config.horizontal) {
            (config.area.top + config.area.bottom) / 2f
        } else {
            (config.area.left + config.area.right) / 2f
        }
        val wDp = (if (config.horizontal) 32f else 64f)
        val hDp = (if (config.horizontal) 64f else 32f)
        val x = (if (config.horizontal) coordinate else middle) - wDp * density / 2f
        val y = (if (config.horizontal) middle else coordinate) - hDp * density / 2f
        val description = "第 " + (index + 1) + " 和第 " + (index + 2) + " 个应用的分隔条：拖动调比例，轻点管理窗口"
        var dragStart by remember(index) { mutableStateOf(Offset.Zero) }
        var grabOffset by remember(index) { mutableStateOf(0f) }

        Box(
            modifier = Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .size(wDp.dp, hDp.dp)
                .semantics {
                    contentDescription = description
                    stateDescription = "${(state.preview.value[index] * 100).roundToInt()}%"
                    // Accessibility: step the divider like a seekbar.
                    customActions = listOf(
                        CustomAccessibilityAction("增加比例") {
                            screen.stepSplitDivider(config, index, +1f)
                            true
                        },
                        CustomAccessibilityAction("减少比例") {
                            screen.stepSplitDivider(config, index, -1f)
                            true
                        },
                    )
                }
                .pointerInput(index, config) {
                    detectTapGestures(
                        onPress = { offset ->
                            val current = config
                            state.beginDrag(index)
                            dragStart = offset
                            grabOffset = (if (current.horizontal) offset.x else offset.y) -
                                ((if (current.horizontal) coordinate else middle) - (if (current.horizontal) x else y))
                            callbacks.begin(current.cardId)
                            val pointerId = current
                            try {
                                val released = awaitPointerEventScope {
                                    var movedNow = false
                                    var released = false
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull() ?: break
                                        if (!change.pressed) {
                                            released = true
                                            break
                                        }
                                        val pos = change.position
                                        val travelled = hypot(pos.x - dragStart.x, pos.y - dragStart.y)
                                        if (!movedNow && travelled > touchSlop) {
                                            movedNow = true
                                            state.setMoved(true)
                                        }
                                        if (movedNow) {
                                            val raw = (if (current.horizontal) x + pos.x else y + pos.y)
                                            val next = PaneLayout.moveDivider(
                                                current.area, current.weights, index,
                                                raw - grabOffset, current.horizontal, current.gap,
                                                density * 100f,
                                            )
                                            if (next != state.preview.value) {
                                                state.updatePreview(next)
                                                callbacks.preview(current.cardId, next)
                                            }
                                        }
                                        change.consume()
                                    }
                                    released
                                }
                                val commit = released && state.moved.value
                                state.endDrag()
                                callbacks.end(current.cardId, state.preview.value, commit)
                            } finally {
                                if (state.active.value >= 0) state.cancel()
                            }
                        },
                        onTap = {
                            callbacks.edit(config.cardId, index, config.horizontal, config.area)
                        },
                    )
                },
        ) {
            HandleCanvas(horizontal = config.horizontal, active = state.active.value == index)
        }
    }

    // Percentage HUD while dragging.
    val activeIndex = state.active.value
    if (activeIndex >= 0 && state.moved.value && activeIndex + 1 < state.preview.value.size) {
        HudLabel(
            text = "${(state.preview.value[activeIndex] * 100).roundToInt()}% / " +
                "${(state.preview.value[activeIndex + 1] * 100).roundToInt()}%",
            config = config,
            index = activeIndex,
            state = state,
        )
    }
}

@Composable
private fun HandleCanvas(horizontal: Boolean, active: Boolean) {
    val colors = FlatTheme.colors
    val emphasis by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "splitEmphasis",
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        val halfThick = 2.2.dp.toPx() + 0.85.dp.toPx() * emphasis
        val halfLen = 22.dp.toPx() + 6.dp.toPx() * emphasis
        val cx = size.width / 2f
        val cy = size.height / 2f
        val left = cx - (if (horizontal) halfThick else halfLen)
        val top = cy - (if (horizontal) halfLen else halfThick)
        val right = cx + (if (horizontal) halfThick else halfLen)
        val bottom = cy + (if (horizontal) halfLen else halfThick)
        val shape = Rect(left, top, right, bottom)
        val radius = CornerRadius(3.dp.toPx())
        // soft rim
        drawRoundRect(
            color = colors.scrim.copy(alpha = 0.16f),
            topLeft = Offset(left - 0.8.dp.toPx(), top - 0.8.dp.toPx()),
            size = Size(shape.width + 1.6.dp.toPx(), shape.height + 1.6.dp.toPx()),
            cornerRadius = radius,
        )
        // core pill
        drawRoundRect(
            color = if (active) colors.accent else colors.surfaceContainerLowest.copy(alpha = 0.94f),
            topLeft = Offset(left, top),
            size = shape.size,
            cornerRadius = radius,
        )
    }
}

@Composable
private fun HudLabel(
    text: String,
    config: SplitDividerState.Configuration,
    index: Int,
    state: SplitDividerState,
) {
    val colors = FlatTheme.colors
    val density = LocalDensity.current.density
    val coordinate = PaneLayout.divider(config.area, state.preview.value, index, config.horizontal, config.gap)
    val middle = if (config.horizontal) (config.area.top + config.area.bottom) / 2 else (config.area.left + config.area.right) / 2
    val x = if (config.horizontal) coordinate else middle
    val y = if (config.horizontal) middle - 40f * density else coordinate - 18f * density
    Box(
        modifier = Modifier.offset { IntOffset((x / density - 64).roundToInt(), (y / density).roundToInt()) },
    ) {
        Surface(
            shape = CircleShape,
            color = colors.primaryContainer,
            shadowElevation = 2.dp,
        ) {
            Text(
                text = text,
                color = colors.onPrimaryContainer,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}
