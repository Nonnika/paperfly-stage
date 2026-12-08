package cn.paperfly.workbench.stage

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme

/**
 * The Dock popover panel: an action list (with a separator before the first destructive row) or an
 * open folder's app grid.
 *
 * Position, dismissal outside the panel, and the frosted backdrop still belong to `DockPopover`,
 * which needs the scene's real coordinates and display lists.
 */
@Composable
internal fun DockPopoverLayer(popover: DockPopover) {
    val state = popover.state
    val colors = FlatTheme.colors

    val actionCallback = state.onAction
    val menu = state.menu.value
    if (menu != null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surfaceContainerHigh.copy(alpha = 0.96f))
                .padding(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = menu.headline,
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .height(1.dp)
                    .background(colors.outlineVariant.copy(alpha = 0.55f)),
            )
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                var previousDanger = false
                menu.actions.forEach { action ->
                    if (action.danger && !previousDanger) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .height(1.dp)
                                .background(colors.outlineVariant.copy(alpha = 0.55f)),
                        )
                    }
                    previousDanger = action.danger
                    MenuRow(action, actionCallback)
                }
            }
        }
    }

    var folder = state.folder.value
    if (folder != null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(colors.surfaceContainerHigh.copy(alpha = 0.96f))
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Text(
                text = folder.name,
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .semantics { contentDescription = folder.name },
            )
            FolderGrid(folder, state.onSelect, state.onTileMenu, state.icons)
        }
    }
}

@Composable
private fun MenuRow(action: DockPopoverState.Action, onAction: ((String) -> Unit)?) {
    val colors = FlatTheme.colors
    val badgeBg = if (action.danger) colors.dangerSoft else colors.primaryContainer
    val tint = if (action.danger) colors.onErrorContainer else colors.onPrimaryContainer
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .semantics {
                contentDescription = action.label
                role = Role.Button
            }
            .pointerInput(action.label) {
                detectTapGestures(onTap = { onAction?.invoke(action.label) })
            }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(badgeBg),
            contentAlignment = Alignment.Center,
        ) {
            FlatIcon(action.icon, tint = tint, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = action.label,
            color = if (action.danger) colors.danger else colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FolderGrid(
    folder: DockPopoverState.Folder,
    selectCallback: ((String) -> Unit)?,
    menuCallback: ((String) -> Unit)?,
    icons: Map<String, android.graphics.drawable.Drawable?>,
) {
    val columns = if (folder.tiles.size == 4) 2 else minOf(3, maxOf(1, folder.tiles.size))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        folder.tiles.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                row.forEach { tile ->
                    FolderTile(tile, selectCallback, menuCallback, icons)
                }
            }
        }
    }
}

@Composable
private fun FolderTile(
    tile: DockPopoverState.Tile,
    selectCallback: ((String) -> Unit)?,
    menuCallback: ((String) -> Unit)?,
    icons: Map<String, android.graphics.drawable.Drawable?>,
) {
    val colors = FlatTheme.colors
    Column(
        modifier = Modifier
            .width(96.dp)
            .semantics {
                contentDescription = tile.name + if (tile.available) "" else " · 暂不可用"
                role = Role.Button
            }
            .pointerInput(tile.key) {
                detectTapGestures(
                    onTap = { selectCallback?.invoke(tile.key) },
                    onLongPress = { menuCallback?.invoke(tile.key) },
                )
            }
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DrawableIcon(
            drawable = icons[tile.key],
            contentDescription = null,
            modifier = Modifier.size(44.dp),
            cornerRadius = 12.dp,
        )
        Box(
            modifier = Modifier
                .padding(top = 4.dp)
                .size(width = 12.dp, height = 3.dp)
                .clip(CircleShape)
                .background(if (tile.selected) colors.accent else Color.Transparent),
        )
        Text(
            text = tile.name,
            color = if (tile.available) colors.ink else colors.inkMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}
