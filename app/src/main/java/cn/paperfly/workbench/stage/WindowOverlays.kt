package cn.paperfly.workbench.stage

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.stage.host.handleBadgePress
import cn.paperfly.workbench.stage.host.onBadgeSelect
import cn.paperfly.workbench.stage.host.onWindowChromeClose
import cn.paperfly.workbench.stage.host.onWindowChromeDrag
import cn.paperfly.workbench.stage.host.onWindowChromeFocus
import cn.paperfly.workbench.stage.host.onWindowChromeRelease
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchIcon

/**
 * Draws every live window's rail badge and freeform chrome from [WindowOverlayState] snapshots.
 *
 * Touch events are forwarded to the same host callbacks the old Views used, so the gesture code in
 * the stage hosts is unchanged. Drag deltas are reported through synthetic coordinates because the
 * handlers reason in raw screen pixels.
 */
@Composable
internal fun WindowOverlaysLayer(screen: StageScreen) {
    val density = LocalDensity.current.density
    Box(modifier = Modifier.fillMaxSize()) {
        for (w in screen.windows) {
            // Frozen frame while a fullscreen resize re-rasterizes the canvas.
            FullscreenPreview(w)
            val overlay = w.overlay
            if (overlay.badgeVisible.value) {
                BadgeView(screen, w, density)
            }
            if (overlay.chromeVisible.value) {
                ChromeView(screen, w, density)
            }
        }
    }
}

@Composable
private fun FullscreenPreview(w: cn.paperfly.workbench.stage.window.AppWindow) {
    val bitmap = w.fullscreenPreviewBitmap ?: return
    val version = w.fullscreenPreviewVersion
    val image = bitmap.asImageBitmap()
    androidx.compose.foundation.Image(
        bitmap = image,
        contentDescription = null,
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        modifier = Modifier
            .offset(x = (w.x.value / LocalDensity.current.density).dp, y = (w.y.value / LocalDensity.current.density).dp)
            .size(
                (w.width.value / LocalDensity.current.density).dp,
                (w.height.value / LocalDensity.current.density).dp,
            )
            .background(Color(0xFF27303D)),
    )
}

@Composable
private fun BadgeView(screen: StageScreen, w: cn.paperfly.workbench.stage.window.AppWindow, density: Float) {
    val overlay = w.overlay
    val size = (overlay.badgeSize.value / density).dp
    val paused = overlay.badgePaused.value
    val description = "切换到" + overlay.badgeName.value + if (paused) "，已暂停，点按恢复" else ""
    Box(
        modifier = Modifier
            .offset(x = (overlay.badgeX.value / density).dp, y = (overlay.badgeY.value / density).dp)
            .size(size)
            .alpha(overlay.badgeAlpha.value)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .pointerInput(w.id, overlay.badgeIconVersion.value) {
                detectTapGestures(
                    onPress = { screen.handleBadgePress(w, it, density) },
                    onTap = { screen.onBadgeSelect(w) },
                )
            },
    ) {
        DrawableIcon(
            drawable = w.icon,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 13.dp,
        )
        if (overlay.badgeMembers.value > 1) {
            val colors = FlatTheme.colors
            Text(
                text = overlay.badgeMembers.value.toString(),
                color = colors.onAccent,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 3.dp, y = (-3).dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .wrapContentSize(Alignment.Center),
            )
        }
    }
}

@Composable
private fun ChromeView(screen: StageScreen, w: cn.paperfly.workbench.stage.window.AppWindow, density: Float) {
    val overlay = w.overlay
    val colors = FlatTheme.colors
    val name = overlay.chromeName.value
    val width = (overlay.chromeWidth.value / density).dp
    val closeLabel = stringResource(R.string.stage_window_close, name)
    val moveLabel = stringResource(R.string.stage_window_move, name)
    val resizeLabel = stringResource(R.string.stage_window_resize, name)
    Row(
        modifier = Modifier
            .offset(
                x = (overlay.chromeX.value / density).dp,
                y = (overlay.chromeY.value / density).dp,
            )
            .width(width)
            .height(30.dp)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh.copy(alpha = 0.92f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(width = 20.dp, height = 4.dp)
                .clip(CircleShape)
                .background(colors.inkMuted.copy(alpha = 0.35f)),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = name,
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = moveLabel }
                .pointerInput(w.id) {
                    // Title drag moves the window; the host distinguishes a tap from a drag.
                    detectDragGestures(
                        onDragStart = { screen.onWindowChromeFocus(w, it, resize = false) },
                        onDrag = { change, _ -> screen.onWindowChromeDrag(w, change, resize = false) },
                        onDragEnd = { screen.onWindowChromeRelease(w, resize = false, cancel = false) },
                        onDragCancel = { screen.onWindowChromeRelease(w, resize = false, cancel = true) },
                    )
                },
        )
        Box(
            modifier = Modifier
                .padding(end = 3.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(colors.dangerSoft)
                .semantics {
                    contentDescription = closeLabel
                    role = Role.Button
                }
                .pointerInput(w.id) {
                    detectTapGestures(onTap = { screen.onWindowChromeClose(w) })
                },
            contentAlignment = Alignment.Center,
        ) {
            FlatIcon(WorkbenchIcon.Kind.CLOSE, tint = colors.danger, modifier = Modifier.size(14.dp))
        }
    }
    // Resize grip sits just below the chrome's right corner.
    Box(
        modifier = Modifier
            .offset(
                x = ((overlay.chromeX.value + overlay.chromeWidth.value) / density).dp - 32.dp,
                y = ((overlay.chromeY.value) / density).dp + 30.dp,
            )
            .size(32.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.secondaryContainer.copy(alpha = 0.92f))
            .semantics {
                contentDescription = resizeLabel
                role = Role.Button
            }
            .pointerInput(w.id) {
                detectDragGestures(
                    onDragStart = { screen.onWindowChromeFocus(w, it, resize = true) },
                    onDrag = { change, _ -> screen.onWindowChromeDrag(w, change, resize = true) },
                    onDragEnd = { screen.onWindowChromeRelease(w, resize = true, cancel = false) },
                    onDragCancel = { screen.onWindowChromeRelease(w, resize = true, cancel = true) },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        FlatIcon(WorkbenchIcon.Kind.RESIZE, tint = colors.onSecondaryContainer, modifier = Modifier.size(16.dp))
    }
}
