package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.home.HomeAppAssets
import cn.paperfly.workbench.home.HomePresentation
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.FlatCard
import cn.paperfly.workbench.ui.FlatPrimaryButton
import cn.paperfly.workbench.ui.FlatSecondaryButton
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.FlatWorkbenchTheme

/**
 * 主页大卡片
 * <P>
 *     原作者我靠你妈，妈的草泥马用 AI 写出一坨屎
 *  @author Nonnika.Y
 */
@Composable
internal fun HomeHeroCard(
    compact: Boolean,
    wide: Boolean,
    state: HomeUiState,
    presentation: HomePresentation,
    actions: HomeActions,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val context = LocalContext.current
    val current = state.library?.current
    val empty = current != null && current.cards.isEmpty()
    val connect = presentation.connecting() && state.error == null
    val kickerText = stringResource(
        if (connect || empty || state.error != null) R.string.home_workspace else R.string.home_last,
    )
    val headlineText = stringResource(
        when {
            connect -> R.string.home_connect_title
            state.error != null -> R.string.home_error_title
            empty -> R.string.home_empty_title
            else -> R.string.home_continue_title
        },
    )
    val detailText = when {
        connect -> stringResource(R.string.home_activation_detail)
        state.error != null -> state.error
        current == null -> stringResource(R.string.home_loading)
        empty -> stringResource(
            if (state.library?.autoImportRecentApps == true) {
                R.string.home_empty_auto_import_detail
            } else {
                R.string.home_empty_detail
            },
        )
        else -> summaryText(current, state.assets, context)
    }
    val primaryLabel = stringResource(
        when {
            presentation.primaryOpening -> R.string.home_opening
            presentation.primary == HomePresentation.Primary.RETRY -> R.string.home_retry
            presentation.primary == HomePresentation.Primary.ACTIVATE -> R.string.home_activate_enter
            presentation.primary == HomePresentation.Primary.OPEN -> R.string.home_start
            presentation.primary == HomePresentation.Primary.LOADING -> R.string.home_loading
            else -> R.string.home_continue
        },
    )
    val primaryOnClick = {
        when (presentation.primary) {
            HomePresentation.Primary.RETRY -> actions.retry()
            HomePresentation.Primary.ACTIVATE -> actions.activate()
            HomePresentation.Primary.OPEN, HomePresentation.Primary.CONTINUE -> actions.resume()
            HomePresentation.Primary.LOADING -> Unit
        }
    }

    FlatCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        backgroundColor = c.surface,
        borderColor = c.border,
    ) {
        val textContent: @Composable (Modifier) -> Unit = { colMod ->
            Column(modifier = colMod) {
                Text(
                    text = kickerText,
                    color = c.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.3.sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = headlineText,
                    color = c.ink,
                    fontSize = if (compact) 24.sp else 28.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.6).sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = detailText,
                    color = c.inkMuted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    maxLines = if (state.error != null) 4 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (presentation.showWorkspace && current != null && !empty) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = countLabelText(current, context),
                        color = c.inkMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (!wide && presentation.showWorkspace && current != null && !empty) {
                    Spacer(Modifier.height(14.dp))
                    HeroAppStrip(definition = current, assets = state.assets)
                }
                Spacer(Modifier.height(20.dp))
                if (compact) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FlatPrimaryButton(
                            text = primaryLabel,
                            onClick = primaryOnClick,
                            enabled = presentation.primaryEnabled(),
                            iconKind = WorkbenchIcon.Kind.NEXT,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!state.authorized && state.shizukuQuickLabel != null) {
                            FlatSecondaryButton(
                                text = state.shizukuQuickLabel,
                                onClick = actions::shizukuQuickActivate,
                                enabled = !state.launching && !state.waitingShizuku,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (presentation.showRecent) {
                            FlatSecondaryButton(
                                text = stringResource(
                                    if (presentation.recentOpening) R.string.home_recent_loading else R.string.home_recent_action,
                                ),
                                onClick = actions::recent,
                                enabled = presentation.recentEnabled(),
                                iconKind = WorkbenchIcon.Kind.NEXT,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FlatPrimaryButton(
                            text = primaryLabel,
                            onClick = primaryOnClick,
                            enabled = presentation.primaryEnabled(),
                            iconKind = WorkbenchIcon.Kind.NEXT,
                        )
                        if (!state.authorized && state.shizukuQuickLabel != null) {
                            FlatSecondaryButton(
                                text = state.shizukuQuickLabel,
                                onClick = actions::shizukuQuickActivate,
                                enabled = !state.launching && !state.waitingShizuku,
                            )
                        }
                        if (presentation.showRecent) {
                            FlatSecondaryButton(
                                text = stringResource(
                                    if (presentation.recentOpening) R.string.home_recent_loading else R.string.home_recent_action,
                                ),
                                onClick = actions::recent,
                                enabled = presentation.recentEnabled(),
                                iconKind = WorkbenchIcon.Kind.NEXT,
                            )
                        }
                    }
                }
            }
        }

        if (wide && presentation.showWorkspace) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(26.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                textContent(Modifier.weight(1.08f))
                Spacer(Modifier.width(20.dp))
                FlatWorkspacePreviewCanvas(
                    definition = current,
                    assets = state.assets,
                    modifier = Modifier
                        .weight(1f)
                        .height(208.dp),
                )
            }
        } else {
            textContent(
                Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
            )
        }
    }
}

@Preview(name = "HomeHeroCard", showBackground = true, widthDp = 520, heightDp = 320)
@Composable
private fun HomeHeroCardPreview() {
    val messaging = AppTarget("com.google.android.apps.messaging/.ui.ConversationListActivity")
    val chrome = AppTarget("com.android.chrome/com.google.android.apps.chrome.Main")
    val maps = AppTarget("com.google.android.apps.maps/com.google.android.maps.MapsActivity")
    val library = WorkspaceLibrary(
        current = WorkspaceDefinition(
            id = WorkspaceDefinition.CURRENT_ID,
            name = "Weeknight",
            cards = listOf(
                WorkspaceCard("card-1", listOf(messaging, chrome), messaging.id),
                WorkspaceCard("card-2", listOf(maps), maps.id),
            ),
            style = WorkspaceStyle.DEFAULT,
        ),
        saved = emptyList(),
    )
    FlatWorkbenchTheme {
        Box(Modifier.padding(16.dp)) {
            HomeHeroCard(
                compact = false,
                wide = true,
                state = HomeUiState(
                    authorized = true,
                    workspaceLoaded = true,
                    library = library,
                    assets = mapOf(
                        messaging.component to HomeAppAssets.Entry("Messages", null),
                        chrome.component to HomeAppAssets.Entry("Chrome", null),
                        maps.component to HomeAppAssets.Entry("Maps", null),
                    ),
                ),
                presentation = HomePresentation.create(
                    authorized = true,
                    loaded = true,
                    launching = false,
                    recentLoading = false,
                    hasCurrent = true,
                    autoImportRecentApps = false,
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
                },
            )
        }
    }
}
