package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.tooling.preview.Preview
import cn.paperfly.workbench.home.HomePresentation
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.FlatWorkbenchTheme
import cn.paperfly.workbench.ui.flatReveal

@Composable
internal fun HomeComposeScreen(
    state: HomeUiState,
    actions: HomeActions,
) {
    val c = FlatTheme.colors
    val scroll = rememberScrollState()
    val currentLibrary = state.library
    val currentDef = currentLibrary?.current
    val hasCurrent = currentDef != null && currentDef.cards.isNotEmpty()
    val autoImportRecent = currentLibrary?.autoImportRecentApps == true
    val presentation = remember(
        state.authorized,
        state.workspaceLoaded,
        state.launching,
        state.recentLoading,
        hasCurrent,
        autoImportRecent,
        state.error,
    ) {
        HomePresentation.create(
            state.authorized,
            state.workspaceLoaded,
            state.launching,
            state.recentLoading,
            hasCurrent,
            autoImportRecent,
            state.error,
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll),
        contentAlignment = Alignment.TopCenter,
    ) {
        val availableWidth = this.maxWidth
        val compact = availableWidth < 540.dp
        val wide = availableWidth >= 820.dp
        val horizontalPad = if (compact) 18.dp else if (wide) 36.dp else 28.dp

        Column(
            modifier = Modifier
                .widthIn(max = 1080.dp)
                .fillMaxWidth()
                .padding(horizontal = horizontalPad, vertical = 22.dp),
        ) {
            HomeHeader(
                compact = compact,
                authorized = state.authorized,
                onActivate = actions::activate,
                onHelp = actions::help,
                modifier = Modifier.flatReveal(delayMillis = 0, offsetYDp = 8f),
            )
            Spacer(Modifier.height(22.dp))
            HomeHeroCard(
                compact = compact,
                wide = availableWidth >= 660.dp,
                state = state,
                presentation = presentation,
                actions = actions,
                modifier = Modifier.flatReveal(delayMillis = 45, offsetYDp = 12f),
            )
            Spacer(Modifier.height(28.dp))
            SavedSetsSectionHeader(
                compact = compact,
                hasSaved = currentLibrary != null && currentLibrary.saved.isNotEmpty(),
                actionsEnabled = presentation.actionsEnabled,
                onManage = actions::manage,
                onCreate = actions::create,
                modifier = Modifier.flatReveal(delayMillis = 85, offsetYDp = 8f),
            )
            Spacer(Modifier.height(16.dp))
            when {
                currentLibrary == null -> {
                    Text(
                        text = stringResource(R.string.home_loading),
                        color = c.inkMuted,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
                currentLibrary.saved.isEmpty() -> {
                    EmptySavedSetsCard(
                        compact = compact,
                        enabled = presentation.actionsEnabled,
                        onCreate = actions::create,
                        modifier = Modifier.flatReveal(delayMillis = 120, offsetYDp = 12f),
                    )
                }
                else -> {
                    val columns = when {
                        availableWidth >= 900.dp -> 3
                        availableWidth >= 560.dp -> 2
                        else -> 1
                    }
                    SavedSetsGrid(
                        saved = currentLibrary.saved,
                        columns = columns,
                        assets = state.assets,
                        authorized = state.authorized,
                        actionsEnabled = presentation.actionsEnabled,
                        onOpen = actions::open,
                        onActivate = actions::activate,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeComposeScreenPreview() {
    FlatWorkbenchTheme {
        HomeComposeScreen(
            state = HomeUiState(
                authorized = false,
                workspaceLoaded = true,
                library = WorkspaceLibrary(
                    current = WorkspaceDefinition(
                        id = WorkspaceDefinition.CURRENT_ID,
                        name = "Draft",
                        cards = emptyList(),
                        style = WorkspaceStyle.DEFAULT
                    ),
                    saved = emptyList()
                )
            ),
            actions = object : HomeActions {
                override fun resume() {}
                override fun recent() {}
                override fun open(id: String) {}
                override fun create() {}
                override fun manage() {}
                override fun activate() {}
                override fun shizukuQuickActivate() {}
                override fun help() {}
                override fun retry() {}
                override fun cancelRoot() {}
            }
        )
    }
}
