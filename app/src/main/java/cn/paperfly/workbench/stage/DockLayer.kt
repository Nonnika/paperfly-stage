package cn.paperfly.workbench.stage

import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import cn.paperfly.workbench.stage.host.exitDockParallel
import cn.paperfly.workbench.stage.host.openDockParallelLayout
import cn.paperfly.workbench.stage.host.openDockParallelMenu
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.ExpressiveMotion
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchIcon
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlin.math.abs

/**
 * The Dock pill: Kyant0 Liquid Glass backdrop over live stage windows, with a pinned left
 * Applications List launcher, horizontally scrolling shortcuts with section dividers, and the
 * parallel-mode layout/exit/menu buttons.
 *
 * [DockCornerRadius] is shared by the pill and the Applications List button, and [DockInset] is the
 * padding on every side, so the button sits in an even ring inside a matching corner.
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
            ExpressiveMotion.defaultSpatial()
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

    val scene = screen.scene as? StageScene
    val fallbackFill = colors.surfaceContainerHigh
    val liquidBackdrop = rememberCanvasBackdrop {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (scene != null && scene.hasDockBackdrop(native)) {
                scene.drawDockBackdrop(native)
            } else {
                drawRect(fallbackFill)
            }
        }
    }
    val glassSurfaceTint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (colors.dark) colors.surfaceContainerHigh.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.22f)
    } else {
        colors.surfaceContainerHigh.copy(alpha = 0.90f)
    }
    val highlightAlpha = if (colors.dark) 0.55f else 0.88f
    val shadowAlpha = if (colors.dark) 0.38f else 0.16f

    Row(
        modifier = Modifier
            .height(56.dp)
            .alpha(alpha)
            .drawBackdrop(
                backdrop = liquidBackdrop,
                shape = { RoundedCornerShape(DockCornerRadius) },
                effects = {
                    vibrancy()
                    blur(12f.dp.toPx())
                    lens(
                        refractionHeight = 14f.dp.toPx(),
                        refractionAmount = 28f.dp.toPx(),
                        depthEffect = true,
                        chromaticAberration = true,
                    )
                },
                highlight = {
                    Highlight(
                        width = 0.75.dp,
                        blurRadius = 1.dp,
                        alpha = highlightAlpha,
                    )
                },
                shadow = {
                    Shadow(
                        radius = 20.dp,
                        offset = DpOffset(0.dp, 6.dp),
                        color = Color.Black.copy(alpha = shadowAlpha),
                    )
                },
                onDrawSurface = { drawRect(glassSurfaceTint) },
            )
            .padding(DockInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        DockAppsButton(
            onClick = { state.add?.invoke() ?: screen.pickApp() },
        )
        val items = state.items.value
        if (items.isNotEmpty()) {
            SectionDivider()
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .horizontalScroll(scroll),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
    }
}

@Composable
private fun DockAppsButton(onClick: () -> Unit) {
    val colors = FlatTheme.colors
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "appsButtonScale",
    )
    val radius by animateDpAsState(
        targetValue = if (pressed) 13.dp else DockCornerRadius,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "appsButtonCorner",
    )
    val containerColor = colors.primaryContainer.copy(alpha = if (colors.dark) 0.78f else 0.86f)
    Box(
        modifier = Modifier
            .size(DockButtonSize)
            .scale(scale)
            .clip(RoundedCornerShape(radius))
            .background(containerColor)
            .semantics {
                contentDescription = "应用程序列表"
                role = Role.Button
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { onClick() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        FlatIcon(
            kind = WorkbenchIcon.Kind.APPS,
            tint = colors.onPrimaryContainer,
            modifier = Modifier.size(20.dp),
        )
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
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "tilePress",
    )
    val tileRadius by animateDpAsState(
        targetValue = if (pressed) 12.dp else 18.dp,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "tileMorph",
    )
    val description = when {
        item.isFolder() -> "${item.name} · 文件夹 · ${item.children.size} 个应用"
        item.id < 0 -> "打开 ${item.name}"
        else -> "切换 ${item.name}"
    } + if (item.available) "" else " · 暂不可用"

    Box(
        modifier = Modifier
            .height(DockButtonSize)
            .width(DockButtonSize)
            .scale(pressScale)
            .clip(RoundedCornerShape(tileRadius))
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
        if (item.selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 2.dp)
                    .size(width = 12.dp, height = 3.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
            )
        }
    }
}

// The drag pipeline needs to know whether the current gesture owns the dock drag.
private var isDockDragging = false

/** Matches the Applications List button's resting corner so the pill ends and the button agree. */
private val DockCornerRadius = 22.dp

/** One button footprint; the pill is this plus [DockInset] on every side. */
private val DockButtonSize = 44.dp

/** Even breathing room around every Dock control, including the pill edge. */
private val DockInset = 6.dp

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
    val colors = FlatTheme.colors
    Box(
        modifier = Modifier
            .padding(horizontal = DockInset)
            .width(1.dp)
            .height(22.dp)
            .background(colors.outlineVariant.copy(alpha = 0.55f)),
    )
}

@Composable
private fun DockDivider() {
    val colors = FlatTheme.colors
    Box(modifier = Modifier.padding(horizontal = 2.dp).width(10.dp).height(48.dp)) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(1.dp)
                .height(22.dp)
                .background(colors.outlineVariant.copy(alpha = 0.55f)),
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
    var pressed by remember(description) { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "actionScale",
    )
    Box(
        modifier = Modifier
            .size(DockButtonSize)
            .scale(scale)
            .clip(CircleShape)
            .background(if (active) colors.accent.copy(alpha = 0.92f) else colors.secondaryContainer.copy(alpha = 0.82f))
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .pointerInput(description) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { onClick() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        FlatIcon(
            kind = kind,
            tint = if (active) colors.onAccent else colors.onSecondaryContainer,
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
