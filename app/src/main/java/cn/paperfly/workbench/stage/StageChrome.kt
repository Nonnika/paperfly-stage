package cn.paperfly.workbench.stage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.stage.host.returnHome
import cn.paperfly.workbench.stage.host.revealDock
import cn.paperfly.workbench.stage.host.windowMenu
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.flatSpringPress

/**
 * Chrome drawn above the live cards: the navigation pill and the portrait hint.
 *
 * Each child reads its presentation from [StageChromeState], which only the stage logic writes, and
 * reports actions straight back. No layout decisions live here: the stage already owns geometry
 * because it has to agree with the rectangles it hands to the helper process.
 */
@Composable
internal fun StageChrome(screen: StageScreen) {
    val density = LocalDensity.current.density
    val chrome = screen.chrome

    Box(modifier = Modifier.fillMaxSize()) {
        ChromeContent(screen, density)
    }
}

@Composable
private fun BoxScope.ChromeContent(screen: StageScreen, density: Float) {
    val chrome = screen.chrome

    if (chrome.toolbarVisible.value) {
        val shiftDp = chrome.toolbarShiftPx.value / density
        // The chrome view spans the whole window, while the scene starts below the system bars.
        // Inset the pill by the same insets so the back button never sits under the status bar.
        val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        Box(
            modifier = Modifier
                .offset(x = shiftDp.dp)
                .windowInsetsPadding(safeInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            StageControlsPill(screen, onBack = screen::returnHome)
        }
    }

    RestoreButton(screen)
    DockRevealPill(screen)
    BackGestureIndicatorLayer(screen)
    LoadingCoverLayer(screen)
    WindowOverlaysLayer(screen)
    SplitDividerLayer(screen)
    ParallelDividersLayer(screen)
    ParallelControlsLayer(screen)
    ParallelHandleLayer(screen)
    DockDragOverlayLayer(screen)

    PortraitLayoutHintLayer(screen.portraitHint)
}

/** The "菜单" corner button for immersive fullscreen. */
@Composable
private fun BoxScope.RestoreButton(screen: StageScreen) {
    val chrome = screen.chrome
    val density = LocalDensity.current.density
    if (!chrome.restoreVisible.value) return
    val colors = FlatTheme.colors
    val (insetLeft, insetBottom) = screen.chromeRestoreInsets
    val description = stringResource(R.string.stage_show_menu)
    Box(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .offset(
                x = (chrome.restoreShiftPx.value / density).dp + (insetLeft / density).dp,
                y = -(insetBottom / density).dp,
            )
            .alpha(chrome.restoreAlpha.value)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh.copy(alpha = 0.92f))
            .semantics { contentDescription = description }
            .flatSpringPress(pressedScale = 0.94f, role = Role.Button, onClick = screen::windowMenu)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Text(
            text = stringResource(R.string.stage_menu),
            color = colors.ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** The bottom "显示 Dock" pill shown when the Dock is hidden automatically. */
@Composable
private fun BoxScope.DockRevealPill(screen: StageScreen) {
    val chrome = screen.chrome
    val density = LocalDensity.current.density
    if (!chrome.dockRevealVisible.value) return
    val colors = FlatTheme.colors
    val interactive = chrome.interactive.value
    val revealLabel = stringResource(R.string.stage_show_dock)
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .offset(y = -6.dp)
            .offset(x = (chrome.dockRevealShiftPx.value / density).dp)
            .alpha(chrome.dockRevealAlpha.value)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh.copy(alpha = 0.92f))
            .semantics { contentDescription = revealLabel }
            .flatSpringPress(
                pressedScale = 0.94f,
                enabled = interactive,
                role = Role.Button,
                onClick = { if (interactive) screen.revealDock() },
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = stringResource(R.string.stage_show_dock),
            color = colors.ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
