package cn.paperfly.workbench.home.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import cn.paperfly.workbench.ui.FlatTheme

@Composable
internal fun HomeEntryRoot(
    state: HomeUiState,
    actions: HomeActions,
) {
    val c = FlatTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.canvas)
            .safeDrawingPadding(),
    ) {
        AnimatedVisibility(
            visible = !state.routing,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(150)),
        ) {
            HomeComposeScreen(state = state, actions = actions)
        }
        AnimatedVisibility(
            visible = state.routing,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(150)),
        ) {
            EntryLoadingOverlay(state = state, onCancelRoot = actions::cancelRoot)
        }
    }
}
