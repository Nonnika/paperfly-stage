package cn.paperfly.workbench.stage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.stage.host.beginParallelTileDrag
import cn.paperfly.workbench.stage.host.endParallelTileDrag
import cn.paperfly.workbench.stage.host.moveParallelTileDrag
import cn.paperfly.workbench.stage.host.showParallelTileMenuAt
import cn.paperfly.workbench.ui.FlatTheme

/**
 * Multi-task window controls: a grabber capsule above each tile (tap opens its menu, drag moves the
 * live window to another tile) and the slot-pick overlay used when a new app must claim a tile.
 *
 * Geometry comes from [ParallelControlsState] (published from [ParallelLayout]); gestures call the
 * same stage entry points the old View version used.
 */
@Composable
internal fun ParallelControlsLayer(screen: StageScreen) {
    val state = screen.parallelWindowControls
    val geometry = state.layout.value ?: return
    val visible = state.show.value || state.picking.value || state.dragging.value
    if (!visible) return
    val density = LocalDensity.current.density

    Box(modifier = Modifier.fillMaxSize()) {
        InnerControls(screen, geometry)
    }
}

@Composable
private fun InnerControls(screen: StageScreen, geometry: ParallelLayout) {
    val state = screen.parallelWindowControls
    val colors = FlatTheme.colors
    val density = LocalDensity.current.density
    if (state.picking.value) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = colors.scrim.copy(alpha = 0.28f))
        }
        state.cardIds.value.forEachIndexed { index, cardId ->
            if (index >= geometry.tileCount()) return@forEachIndexed
            val tile = geometry.tile(index)
            PickTarget(
                label = "替换 ${state.names.value.getOrElse(index) { "该格位" }}",
                bounds = tile,
                onPick = { state.pick(cardId) },
            )
        }
        PickHeader(prompt = state.pickPrompt.value, onCancel = { state.cancelPick(notify = true) })
        return
    }

    // Focus highlight around the focused tile.
    val focus = state.focused.value
    if (state.show.value && focus in 0 until geometry.tileCount()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val tile = geometry.tile(focus)
            val inset = 1.5f * density
            drawRoundRect(
                color = colors.accent.copy(alpha = 0.22f),
                topLeft = Offset(tile.left + inset, tile.top + inset),
                size = Size(tile.width() - 2 * inset, tile.height() - 2 * inset),
                cornerRadius = CornerRadius(14 * density),
                style = Stroke(width = 4.5f * density),
            )
            drawRoundRect(
                color = colors.accent,
                topLeft = Offset(tile.left + inset, tile.top + inset),
                size = Size(tile.width() - 2 * inset, tile.height() - 2 * inset),
                cornerRadius = CornerRadius(14 * density),
                style = Stroke(width = 2.0f * density),
            )
        }
    }

    // Grabber capsule per tile.
    if (!state.dragging.value) {
        state.cardIds.value.forEachIndexed { index, cardId ->
            if (index >= geometry.tileCount()) return@forEachIndexed
            val tile = geometry.tile(index)
            Grabber(
                focused = index == focus,
                description = "操作或拖动 ${state.names.value.getOrElse(index) { "该格位" }}",
                onOffset = { modifier ->
                    modifier.offset(
                        x = ((tile.left + (tile.width() - 56 * density) / 2f) / density).dp,
                        y = (tile.top / density + 1).dp,
                    )
                },
                grabberOrigin = Offset(tile.left + (tile.width() - 56 * density) / 2f, tile.top + 1 * density),
                onTap = { showParallelTileMenuFor(screen, cardId, tile) },
                onDrag = { _, localOffset, screenOffset ->
                    if (localOffset == Offset.Zero) {
                        // Start: report raw coordinates the drag pipeline expects.
                        val location = IntArray(2)
                        screen.scene.getLocationOnScreen(location)
                        beginParallelTileDragFor(screen, cardId, location[0] + tile.left + tile.width() / 2, location[1] + tile.top + 13 * density)
                    } else {
                        val location = IntArray(2)
                        screen.scene.getLocationOnScreen(location)
                        moveParallelTileDragFor(screen, location[0] + screenOffset.x, location[1] + screenOffset.y)
                    }
                },
                onDragEnd = { commit ->
                    endParallelTileDragFor(screen, commit)
                },
            )
        }
    }
}

private fun beginParallelTileDragFor(screen: StageScreen, cardId: String, x: Float, y: Float) {
    screen.parallelWindowControls.setDragging(cardIdsIndexOf(screen, cardId))
    screen.beginParallelTileDrag(cardId, x, y)
}

private fun moveParallelTileDragFor(screen: StageScreen, x: Float, y: Float) {
    screen.moveParallelTileDrag(x, y)
}

private fun endParallelTileDragFor(screen: StageScreen, commit: Boolean) {
    screen.parallelWindowControls.setDragging(-1)
    screen.endParallelTileDrag(0f, 0f, commit)
}

private fun cardIdsIndexOf(screen: StageScreen, cardId: String): Int =
    screen.parallelWindowControls.cardIds.value.indexOf(cardId)

private fun showParallelTileMenuFor(screen: StageScreen, cardId: String, tile: StageLayout.Bounds) {
    // The menu anchors near the tile's top edge.
    val anchorRect = android.graphics.Rect(
        (tile.left + tile.width() / 2 - 80).toInt(), tile.top.toInt(),
        (tile.left + tile.width() / 2 + 80).toInt(), (tile.top + 26 * 3).toInt(),
    )
    screen.showParallelTileMenuAt(cardId, anchorRect)
}

@Composable
private fun Grabber(
    focused: Boolean,
    description: String,
    onOffset: (Modifier) -> Modifier,
    grabberOrigin: Offset,
    onTap: () -> Unit,
    onDrag: (start: Boolean, local: Offset, screenPoint: Offset) -> Unit,
    onDragEnd: (commit: Boolean) -> Unit,
) {
    val started = java.util.concurrent.atomic.AtomicBoolean(false)
    Box(
        modifier = onOffset(
            Modifier
                .size(width = 56.dp, height = 26.dp),
        )
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .pointerInput(focused) {
                detectTapGestures(
                    onPress = {
                        onDrag(true, Offset.Zero, Offset.Zero)
                        started.set(true)
                        tryAwaitRelease()
                    },
                    onTap = { onTap() },
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { if (!started.get()) onDrag(true, Offset.Zero, Offset.Zero) },
                    onDrag = { change, _ ->
                        onDrag(false, change.position, grabberOrigin + change.position)
                    },
                    onDragEnd = {
                        started.set(false)
                        onDragEnd(true)
                    },
                    onDragCancel = {
                        started.set(false)
                        onDragEnd(false)
                    },
                )
            },
    ) {
        GrabberCanvas(focused)
    }
}

@Composable
private fun GrabberCanvas(focused: Boolean) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = 9.dp.toPx()
        val halfW = 13.2f.dp.toPx()
        val halfH = 5.2f.dp.toPx()
        val bg = if (focused) 0x5C14171C else 0x3E14171C
        val rim = if (focused) 0x42FFFFFF else 0x2AFFFFFF
        drawRoundRect(
            color = Color(bg),
            topLeft = Offset(cx - halfW, cy - halfH),
            size = Size(halfW * 2, halfH * 2),
            cornerRadius = CornerRadius(halfH),
        )
        drawRoundRect(
            color = Color(rim),
            topLeft = Offset(cx - halfW, cy - halfH),
            size = Size(halfW * 2, halfH * 2),
            cornerRadius = CornerRadius(halfH),
            style = Stroke(0.85f.dp.toPx()),
        )
        val dotR = 1.55f.dp.toPx()
        val spacing = 5.4f.dp.toPx()
        val dotColor = if (focused) Color(0xEBF5F6F8) else Color(0xB8F5F6F8)
        drawCircle(dotColor, dotR, Offset(cx - spacing, cy))
        drawCircle(dotColor, dotR, Offset(cx, cy))
        drawCircle(dotColor, dotR, Offset(cx + spacing, cy))
    }
}

@Composable
private fun PickTarget(label: String, bounds: StageLayout.Bounds, onPick: () -> Unit) {
    val colors = FlatTheme.colors
    val density = LocalDensity.current.density
    Box(
        modifier = Modifier
            .offset(x = (bounds.left / density).dp, y = (bounds.top / density).dp)
            .size((bounds.width() / density).dp, (bounds.height() / density).dp)
            .padding(2.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(2.dp, colors.accent, RoundedCornerShape(16.dp))
            .semantics { contentDescription = label }
            .pointerInput(label) {
                detectTapGestures(onTap = { onPick() })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(colors.accent)
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Text(text = label, color = colors.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PickHeader(prompt: String, onCancel: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        HeaderContent(prompt, onCancel)
    }
}

@Composable
private fun HeaderContent(prompt: String, onCancel: () -> Unit) {
    val colors = FlatTheme.colors
    Row(
        modifier = Modifier
            .offset(y = (-24).dp)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh.copy(alpha = 0.94f))
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = prompt, color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(colors.secondaryContainer)
                .pointerInput(Unit) { detectTapGestures(onTap = { onCancel() }) }
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(text = "取消", color = colors.onSecondaryContainer, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}
