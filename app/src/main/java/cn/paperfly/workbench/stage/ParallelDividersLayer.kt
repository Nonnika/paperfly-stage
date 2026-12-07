package cn.paperfly.workbench.stage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.stage.ParallelLayout.Axis
import cn.paperfly.workbench.stage.host.beginParallelResize
import cn.paperfly.workbench.stage.host.finishParallelResize
import cn.paperfly.workbench.stage.host.previewParallelResize
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Multi-task gutter handles and drop-target highlights, drawn from [ParallelDividersState].
 *
 * Each gutter is a full-strip pointer target with a centered grip; drag adjusts the fraction, a
 * double tap resets to the preset, and keyboard/accessibility steps by 2%.
 */
@Composable
internal fun ParallelDividersLayer(screen: StageScreen) {
    val state = screen.parallelDividers
    val geometry = state.layout.value ?: return
    val callbacks = screen.parallelDividerCallbacks
    val density = LocalDensity.current.density
    val touchSlop = LocalViewConfiguration.current.touchSlop

    for (axis in Axis.entries) {
        val hit = geometry.dividerHit(axis) ?: continue
        val draw = geometry.divider(axis) ?: continue
        val column = axis.isColumn()
        val label = when (axis) {
            Axis.COLUMNS -> "多任务窗口列宽"
            Axis.ROWS -> "多任务窗口行高"
            Axis.TRAILING_ROWS -> "右列窗口行高"
            Axis.SECOND_COLUMNS -> "右侧列宽"
            Axis.SECOND_ROWS -> "下侧行高"
        }
        val fraction = state.fractions.value.getOrElse(axis.ordinal) { .5f }
        val description = label
        val stateText = "${(ParallelLayout.clampFraction(fraction) * 100).roundToInt()}%"
        var downCoordinate by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        var grabOffset by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        var lastTapAt by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(0L) }

        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (hit.left - draw.left).roundToInt(),
                        (hit.top - draw.top).roundToInt(),
                    )
                }
                .size(
                    width = ceil(hit.width().toDouble()).toInt().coerceAtLeast(1).div(density).dp,
                    height = ceil(hit.height().toDouble()).toInt().coerceAtLeast(1).div(density).dp,
                )
                .semantics {
                    contentDescription = description
                    stateDescription = stateText
                    customActions = listOf(
                        CustomAccessibilityAction("增大") {
                            callbacks.step(axis, 1); true
                        },
                        CustomAccessibilityAction("减小") {
                            callbacks.step(axis, -1); true
                        },
                    )
                }
                .pointerInput(axis, geometry) {
                    detectTapGestures(
                        onPress = { offset ->
                            val originX = (hit.left - draw.left)
                            val originY = (hit.top - draw.top)
                            val x = originX + offset.x * density
                            val y = originY + offset.y * density
                            if (state.active.value != null) return@detectTapGestures
                            val center = if (column) (draw.left + draw.right) / 2f else (draw.top + draw.bottom) / 2f
                            downCoordinate = if (column) x else y
                            grabOffset = downCoordinate - center
                            state.setActive(axis)
                            var moved = false
                            var released = false
                            try {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull() ?: break
                                        if (!change.pressed) {
                                            released = true
                                            break
                                        }
                                        val px = originX + change.position.x * density
                                        val py = originY + change.position.y * density
                                        val coordinate = if (column) px else py
                                        if (!moved && abs(coordinate - downCoordinate) > touchSlop) {
                                            moved = callbacks.begin(axis)
                                        }
                                        if (moved) callbacks.move(axis, coordinate - grabOffset)
                                        change.consume()
                                    }
                                }
                            } finally {
                                val wasResizing = moved
                                state.setActive(null)
                                if (wasResizing) callbacks.end(released)
                                if (!wasResizing && released) {
                                    val now = android.os.SystemClock.uptimeMillis()
                                    if (now - lastTapAt <= 320) {
                                        lastTapAt = 0
                                        callbacks.reset(axis)
                                    } else {
                                        lastTapAt = now
                                    }
                                }
                            }
                        },
                    )
                },
        ) {
            GripCanvas(column = column, active = state.active.value == axis)
        }
    }

    // Drop-target and add-target highlights.
    DropHighlight(state.dropTarget.value, state.dropLabel.value)
    DropHighlight(state.addTarget.value, "添加新格")
}

@Composable
private fun GripCanvas(column: Boolean, active: Boolean) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val gutter = size
        val cx = gutter.width / 2f
        val cy = gutter.height / 2f
        val halfThickness = 1.1.dp.toPx() + 0.55.dp.toPx()
        val halfLength = (if (column) 22f else 17f).dp.toPx() + 4.dp.toPx() / 2
        // faint strip
        drawRect(color = Color(0x160F172A).copy(alpha = .07f), topLeft = Offset.Zero, size = gutter)
        // rim
        val rimLeft = cx - (if (column) halfThickness + 0.75.dp.toPx() else halfLength + 0.75.dp.toPx())
        val rimTop = cy - (if (column) halfLength + 0.75.dp.toPx() else halfThickness + 0.75.dp.toPx())
        drawRoundRect(
            color = Color(0x2A0F172A),
            topLeft = Offset(rimLeft, rimTop),
            size = Size(
                (if (column) halfThickness else halfLength) * 2 + 1.5.dp.toPx(),
                (if (column) halfLength else halfThickness) * 2 + 1.5.dp.toPx(),
            ),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        // core
        drawRoundRect(
            color = if (active) Color(0xFF2563EB) else Color(0xF5FFFFFF),
            topLeft = Offset(cx - (if (column) halfThickness else halfLength), cy - (if (column) halfLength else halfThickness)),
            size = Size(
                (if (column) halfThickness else halfLength) * 2,
                (if (column) halfLength else halfThickness) * 2,
            ),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
        )
    }
}

@Composable
private fun DropHighlight(bounds: StageLayout.Bounds?, label: String?) {
    if (bounds == null) return
    val density = LocalDensity.current.density
    val sceneOrigin = androidx.compose.ui.platform.LocalView.current.let { view ->
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        location
    }
    Canvas(modifier = Modifier.fillMaxSize()) {
        val inset = 1.5f * density
        val radius = 10 * density
        drawRoundRect(
            color = Color(0x1A2563EB),
            topLeft = Offset(bounds.left + inset, bounds.top + inset),
            size = Size(bounds.width() - 2 * inset, bounds.height() - 2 * inset),
            cornerRadius = CornerRadius(radius),
        )
        drawRoundRect(
            color = Color(0x382563EB),
            topLeft = Offset(bounds.left + inset, bounds.top + inset),
            size = Size(bounds.width() - 2 * inset, bounds.height() - 2 * inset),
            cornerRadius = CornerRadius(radius),
            style = Stroke(width = 6f * density),
        )
        drawRoundRect(
            color = Color(0xFF2563EB),
            topLeft = Offset(bounds.left + inset, bounds.top + inset),
            size = Size(bounds.width() - 2 * inset, bounds.height() - 2 * inset),
            cornerRadius = CornerRadius(radius),
            style = Stroke(width = 2.2f * density),
        )
    }
    if (label != null && label.isNotEmpty()) {
        val badge = ParallelDropFeedback.badge(bounds, density, above = false)
        Box(
            modifier = Modifier.offset {
                IntOffset(
                    (badge.left).roundToInt(),
                    (badge.top).roundToInt(),
                )
            },
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xF5FFFFFF),
                shadowElevation = 2.dp,
            ) {
                Text(
                    text = label,
                    color = Color(0xFF0F172A),
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                )
            }
        }
    }
}
