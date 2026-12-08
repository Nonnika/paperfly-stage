package cn.paperfly.workbench.home.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.home.data.HomeAppAssets
import cn.paperfly.workbench.home.domain.HomePresentation
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.UiMotion
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.ExpressiveLoadingIndicator
import cn.paperfly.workbench.ui.ExpressiveMorphingBackdrop
import cn.paperfly.workbench.ui.ExpressiveMotion
import cn.paperfly.workbench.ui.FlatIconButton
import cn.paperfly.workbench.ui.FlatSecondaryButton
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.FlatWorkbenchTheme
import cn.paperfly.workbench.ui.PulseStatusPill
import cn.paperfly.workbench.ui.ScallopCookieShape
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.flatReveal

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
            HomeScreen(state = state, actions = actions)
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

@Composable
internal fun HomeScreen(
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
private fun HomeScreenPreview() {
    FlatWorkbenchTheme {
        HomeScreen(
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

internal data class HomeUiState(
    val routing: Boolean = false,
    val waitingRoot: Boolean = false,
    val waitingShizuku: Boolean = false,
    val authorized: Boolean = false,
    val workspaceLoaded: Boolean = false,
    val launching: Boolean = false,
    val recentLoading: Boolean = false,
    val shizukuQuickLabel: String? = null,
    val library: WorkspaceLibrary? = null,
    val assets: Map<String, HomeAppAssets.Entry> = emptyMap(),
    val error: String? = null,
)

internal interface HomeActions {
    fun resume()
    fun recent()
    fun open(id: String)
    fun create()
    fun manage()
    fun activate()
    fun shizukuQuickActivate()
    fun help()
    fun retry()
    fun cancelRoot()
}

/** 这是主屏幕的 header
 * <p>
 *     提供了一些状态信息
 * @author Nonnika.Y
 */
@Composable
internal fun HomeHeader(
    compact: Boolean,
    authorized: Boolean,
    onActivate: () -> Unit,
    onHelp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val context = LocalContext.current
    val markDrawable = remember(context) { context.getDrawable(R.drawable.ic_workbench) }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(ScallopCookieShape(lobes = 8, amplitudeFraction = 0.08f))
                .background(c.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            DrawableIcon(
                drawable = markDrawable,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                cornerRadius = 9.dp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.home_name),
                color = c.ink,
                fontSize = if (compact) 23.sp else 27.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        PulseStatusPill(
            label = stringResource(if (authorized) R.string.home_ready else R.string.home_inactive),
            active = authorized,
            onClick = onActivate,
        )
        Spacer(Modifier.width(8.dp))
        FlatIconButton(
            kind = WorkbenchIcon.Kind.MORE,
            contentDescription = stringResource(R.string.home_help),
            onClick = onHelp,
            tint = c.onSecondaryContainer,
            containerColor = c.secondaryContainer,
            size = 42.dp,
            iconSize = 20.dp,
            cornerRadius = 21.dp,
        )
    }
}

@Preview(name = "HomeHeader", showBackground = true, widthDp = 420)
@Composable
private fun HomeHeaderPreview() {
    FlatWorkbenchTheme {
        Box(Modifier.padding(16.dp)) {
            HomeHeader(
                compact = false,
                authorized = true,
                onActivate = {},
                onHelp = {},
            )
        }
    }
}

@Composable
internal fun EntryLoadingOverlay(
    state: HomeUiState,
    onCancelRoot: () -> Unit,
) {
    val c = FlatTheme.colors
    val context = LocalContext.current
    val logoDrawable = remember(context) { context.getDrawable(R.drawable.ic_workbench) }
    val reveal = remember { Animatable(if (UiMotion.animatorsEnabled()) 0.92f else 1f) }
    LaunchedEffect(Unit) {
        if (UiMotion.animatorsEnabled()) {
            reveal.animateTo(1f, ExpressiveMotion.defaultSpatial())
        }
    }
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .graphicsLayer {
                    val s = reveal.value
                    scaleX = s
                    scaleY = s
                    alpha = ((s - 0.90f) / 0.10f).coerceIn(0f, 1f)
                }
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ExpressiveMorphingBackdrop(
                color = c.primaryContainer,
                size = 92.dp,
            ) {
                DrawableIcon(
                    drawable = logoDrawable,
                    contentDescription = null,
                    modifier = Modifier.size(54.dp),
                    cornerRadius = 16.dp,
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = stringResource(
                    when {
                        state.waitingRoot -> R.string.home_root_activating
                        state.waitingShizuku -> R.string.home_shizuku_activating
                        else -> R.string.home_entering_workspace
                    },
                ),
                color = c.ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(14.dp))
            ExpressiveLoadingIndicator(size = 38.dp)
            if (state.waitingRoot) {
                Spacer(Modifier.height(18.dp))
                FlatSecondaryButton(
                    text = "取消激活",
                    onClick = onCancelRoot,
                    height = 44.dp,
                )
            }
        }
    }
}
