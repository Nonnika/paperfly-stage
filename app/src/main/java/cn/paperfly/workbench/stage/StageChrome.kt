package cn.paperfly.workbench.stage

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import cn.paperfly.workbench.stage.host.applyAppearance
import cn.paperfly.workbench.stage.host.returnHome
import cn.paperfly.workbench.stage.host.windowMenu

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

    if (chrome.toolbarVisible.value) {
        val widthDp = chrome.toolbarWidthDp.value
        val shiftDp = chrome.toolbarShiftPx.value / density
        Box(
            modifier = Modifier
                .offset(x = shiftDp.dp)
                .width(widthDp.dp),
        ) {
            StageControlsPill(
                layout = StageControlsLayout.forWidth(widthDp),
                appName = chrome.toolbarAppName.value,
                onBack = screen::returnHome,
                onMenu = screen::windowMenu,
                onSwitchMode = { screen.applyAppearance(screen.style, !screen.isParallelMode()) },
            )
        }
    }

    PortraitLayoutHintLayer(screen.portraitHint)
}
