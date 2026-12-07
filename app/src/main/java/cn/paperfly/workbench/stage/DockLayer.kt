package cn.paperfly.workbench.stage

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.alpha as alphaMod
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.stage.host.exitDockParallel
import cn.paperfly.workbench.stage.host.openDockParallelLayout
import cn.paperfly.workbench.stage.host.openDockParallelMenu
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchIcon
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The Dock pill: horizontally scrolling shortcuts with section dividers, plus the parallel-mode
 * layout/exit/menu buttons.
 *
 * Gestures still map one-to-one onto the stage's existing entry points: tap selects, long press
 * opens the item's menu, an upward drag past the slop starts dock drag-to-split, and a horizontal
 * drag aborts the press so the row can scroll.
 */
@Composable
internal fun DockLayer(screen: StageScreen) {
    val dock = screen.dock
    val state = dock.state
    val colors = FlatTheme.colors
    val density = LocalDensity.current.density
    val view = LocalView.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val scroll = rememberScrollState()

    val reveal by animateFloatAsState(
        targetValue = if (state.revealed.value) 1f else 0f,
        animationSpec = if (state.revealed.value) {
            spring(dampingRatio = 0.82f, stiffness = 420f)
        } else {
            tween(140)
        },
        label = "dockReveal",
    )
    val dragFade by animateFloatAsState(
        targetValue = if (state.dragHidden.value) 0f else 1f,
        animationSpec = tween(160),
        label = "dockDragFade",
    )
    val alpha = reveal * dragFade * if (state.interactive.value) 1f else 0.4f
    if (reveal <= 0.01f) return

    Row(
        modifier = Modifier
            .height(56.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xE6F8FAFC))
            .alpha(alpha)
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .horizontalScroll(scroll),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val items = state.items.value
            var previousSection = -1
            items.forEachIndexed { index, item ->
                if (previousSection >= 0 && previousSection != item.section) {
                    SectionDivider()
                }
                previousSection = item.section
                DockTile(screen, item, density, touchSlop, view)
                if (index != items.lastIndex) Spacer(Modifier.width(4.dp))
            }
        }
        if (state.showParallelLayout.value || state.showParallelExit.value || state.showParallelMenu.value) {
            DockDivider()
        }
        if (state.showParallelLayout.value) {
            DockActionButton(WorkbenchIcon.Kind.LAYOUT_GRID, "切换多窗布局", active = false) {
                screen.openDockParallelLayout()
            }
        }
        if (state.showParallelExit.value) {
            DockActionButton(WorkbenchIcon.Kind.MULTITASK, "返回工作台模式，保留全部窗口", active = true) {
                screen.exitDockParallel()
            }
        }
        if (state.showParallelMenu.value) {
            DockActionButton(WorkbenchIcon.Kind.MENU, "多任务菜单", active = false) {
                screen.openDockParallelMenu()
            }
        }
        if (state.items.value.isEmpty()) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .semantics {
                        contentDescription = "添加应用"
                        role = Role.Button
                    }
                    .pointerInput(Unit) { detectTapGestures(onTap = { state.add?.invoke() }) },
                contentAlignment = Alignment.Center,
            ) {
                FlatIcon(WorkbenchIcon.Kind.PLUS, tint = colors.accent, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun DockTile(
    screen: StageScreen,
    item: StageDock.Item,
    density: Float,
    touchSlop: Float,
    view: android.view.View,
) {
    val dock = screen.dock
    val state = dock.state
    val colors = FlatTheme.colors
    var pressed by remember(item.key) { mutableStateOf(false) }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = tween(90),
        label = "tilePress",
    )
    val description = when {
        item.isFolder() -> "${item.name} · 文件夹 · ${item.children.size} 个应用"
        item.id < 0 -> "打开 ${item.name}"
        else -> "切换 ${item.name}"
    } + if (item.available) "" else " · 暂不可用"

    Box(
        modifier = Modifier
            .height(48.dp)
            .width(48.dp)
            .scale(pressScale)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (item.selected) colors.accentSoft else Color(0x00000000),
            )
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .pointerInput(item.key) {
                detectTapGestures(
                    onPress = {
                        state.press(item.key)
                        pressed = true
                        state.pressChanged?.invoke()
                        tryAwaitRelease()
                        pressed = false
                        state.press(null)
                        state.pressChanged?.invoke()
                    },
                    onTap = {
                        if (item.available) {
                            state.select?.invoke(item, tileRect(view))
                        }
                    },
                    onLongPress = {
                        state.menu?.invoke(item, tileRect(view))
                    },
                )
            }
            .pointerInput(item.key) {
                detectDragGestures(
                    onDragStart = {
                        state.beforeDrag?.invoke()
                        state.press(null)
                        pressed = false
                        draggingKey = item.key
                    },
                    onDrag = { change, dragAmount ->
                        if (draggingKey != item.key) return@detectDragGestures
                        val started = state.dragStart
                        if (started == null) return@detectDragGestures
                        if (state.dragMove == null) return@detectDragGestures
                        // First upward move past the slop arms the dock drag.
                        if (!isDockDragging) {
                            val moved = dragAmount.y
                            if (abs(moved) > touchSlop && -moved > abs(dragAmount.x) * 1.15f &&
                                !item.isFolder() && item.available
                            ) {
                                val location = IntArray(2)
                                view.getLocationOnScreen(location)
                                isDockDragging = started(item, location[0] + change.position.x, location[1] + change.position.y)
                                if (isDockDragging) {
                                    change.consume()
                                }
                            }
                        } else {
                            state.dragMove?.invoke(change.position.x, change.position.y)
                            change.consume()
                        }
                    },
                    onDragEnd = {
                        if (isDockDragging) state.dragEnd?.invoke(0f, 0f, true)
                        isDockDragging = false
                        draggingKey = null
                    },
                    onDragCancel = {
                        if (isDockDragging) state.dragEnd?.invoke(0f, 0f, false)
                        isDockDragging = false
                        draggingKey = null
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (item.isFolder()) {
            FolderPreview(item)
        } else {
            DrawableIcon(
                drawable = item.icon,
                contentDescription = null,
                modifier = Modifier.size(34.dp),
                cornerRadius = 11.dp,
            )
        }
    }
}

// The drag pipeline needs to know whether the current gesture owns the dock drag.
private var isDockDragging = false

@Composable
private fun FolderPreview(item: StageDock.Item) {
    val count = minOf(4, item.children.size)
    val columns = if (count < 2) 1 else 2
    val rows = if (count <= 2) 1 else 2
    val cell = if (count == 1) 18.dp else 12.dp
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (row in 0 until rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (col in 0 until columns) {
                    val index = row * columns + col
                    if (index < count) {
                        DrawableIcon(
                            drawable = item.children[index].icon,
                            contentDescription = null,
                            modifier = Modifier.size(cell).alpha(
                                if (item.children[index].available) 1f else 0.36f,
                            ),
                            cornerRadius = 4.dp,
                        )
                    } else {
                        Spacer(Modifier.size(cell))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .width(1.dp)
            .height(22.dp)
            .background(Color(0x220F172A)),
    )
}

@Composable
private fun DockDivider() {
    Box(modifier = Modifier.padding(horizontal = 2.dp).width(10.dp).height(48.dp)) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(1.dp)
                .height(22.dp)
                .background(Color(0x220F172A)),
        )
    }
}

@Composable
private fun DockActionButton(
    kind: WorkbenchIcon.Kind,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = FlatTheme.colors
    Box(
        modifier = Modifier
            .padding(start = 2.dp)
            .size(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) colors.accent else colors.surfaceSubtle)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .pointerInput(description) { detectTapGestures(onTap = { onClick() }) },
        contentAlignment = Alignment.Center,
    ) {
        FlatIcon(
            kind = kind,
            tint = if (active) colors.onAccent else colors.accent,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Screen-space rect of the tile that reported the gesture (for popover anchoring). */
private fun tileRect(view: android.view.View): android.graphics.Rect {
    val location = IntArray(2)
    view.getLocationOnScreen(location)
    return android.graphics.Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
}
