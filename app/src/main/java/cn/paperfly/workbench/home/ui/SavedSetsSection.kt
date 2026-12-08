package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.home.data.HomeAppAssets
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.ui.FlatCard
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatPrimaryButton
import cn.paperfly.workbench.ui.FlatSecondaryButton
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.ScallopCookieShape
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.flatReveal
import cn.paperfly.workbench.ui.flatSpringPress
import kotlin.math.min

@Composable
internal fun SavedSetsSectionHeader(
    compact: Boolean,
    hasSaved: Boolean,
    actionsEnabled: Boolean,
    onManage: () -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val controls: @Composable () -> Unit = {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlatSecondaryButton(
                text = stringResource(R.string.home_manage),
                onClick = onManage,
                enabled = actionsEnabled,
                height = 42.dp,
                cornerRadius = 21.dp,
            )
            if (hasSaved) {
                val createDesc = stringResource(R.string.home_new_accessibility)
                FlatSecondaryButton(
                    text = stringResource(R.string.home_new),
                    onClick = onCreate,
                    enabled = actionsEnabled,
                    iconKind = WorkbenchIcon.Kind.PLUS,
                    height = 42.dp,
                    cornerRadius = 21.dp,
                    modifier = Modifier.semantics { contentDescription = createDesc },
                )
            }
        }
    }

    if (compact) {
        Column(modifier = modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.home_sets),
                color = c.ink,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.home_saved_hint),
                color = c.inkMuted,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(12.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                controls()
            }
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_sets),
                    color = c.ink,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.home_saved_hint),
                    color = c.inkMuted,
                    fontSize = 13.sp,
                )
            }
            controls()
        }
    }
}

@Composable
internal fun SavedSetsGrid(
    saved: List<WorkspaceDefinition>,
    columns: Int,
    assets: Map<String, HomeAppAssets.Entry>,
    authorized: Boolean,
    actionsEnabled: Boolean,
    onOpen: (String) -> Unit,
    onActivate: () -> Unit,
) {
    val rows = remember(saved, columns) { saved.chunked(columns) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        rows.forEachIndexed { rowIdx, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                rowItems.forEachIndexed { colIdx, definition ->
                    val index = rowIdx * columns + colIdx
                    SavedSetCard(
                        definition = definition,
                        assets = assets,
                        authorized = authorized,
                        enabled = actionsEnabled,
                        onClick = { if (authorized) onOpen(definition.id) else onActivate() },
                        modifier = Modifier
                            .weight(1f)
                            .flatReveal(delayMillis = min(300, 120 + index * 40), offsetYDp = 14f),
                    )
                }
                repeat(columns - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun SavedSetCard(
    definition: WorkspaceDefinition,
    assets: Map<String, HomeAppAssets.Entry>,
    authorized: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val context = LocalContext.current
    val apps = remember(definition) { definition.cards.flatMap { it.apps } }
    val cardDesc = stringResource(R.string.home_set_open, definition.name, apps.size)

    FlatCard(
        modifier = modifier
            .semantics { contentDescription = cardDesc }
            .flatSpringPress(pressedScale = 0.965f, enabled = enabled, role = Role.Button, onClick = onClick),
        cornerRadius = 26.dp,
        backgroundColor = c.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    apps.take(4).forEach { app ->
                        AppIcon(app = app, assets = assets, size = 38.dp)
                    }
                    if (apps.size > 4) {
                        Box(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(CircleShape)
                                .background(c.surfaceContainerHigh)
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "+${apps.size - 4}",
                                color = c.inkMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(c.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    FlatIcon(kind = WorkbenchIcon.Kind.NEXT, tint = c.ink, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = definition.name,
                color = c.ink,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = summaryText(definition, assets, context),
                color = c.inkMuted,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (authorized) c.secondaryContainer else c.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = countLabelText(definition, context) + if (!authorized) " · 点击激活" else "",
                    color = if (authorized) c.onSecondaryContainer else c.onPrimaryContainer,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
internal fun EmptySavedSetsCard(
    compact: Boolean,
    enabled: Boolean,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val createDesc = stringResource(R.string.home_new_accessibility)
    FlatCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 28.dp,
        backgroundColor = c.surfaceContainer,
    ) {
        if (compact) {
            Column(modifier = Modifier.padding(24.dp)) {
                EmptyIconBadge()
                Spacer(Modifier.height(14.dp))
                EmptySetCopy()
                Spacer(Modifier.height(18.dp))
                FlatPrimaryButton(
                    text = stringResource(R.string.home_new),
                    onClick = onCreate,
                    enabled = enabled,
                    iconKind = WorkbenchIcon.Kind.PLUS,
                    modifier = Modifier.semantics { contentDescription = createDesc },
                )
            }
        } else {
            Row(
                modifier = Modifier.padding(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EmptyIconBadge()
                Spacer(Modifier.width(18.dp))
                Box(modifier = Modifier.weight(1f)) {
                    EmptySetCopy()
                }
                Spacer(Modifier.width(18.dp))
                FlatPrimaryButton(
                    text = stringResource(R.string.home_new),
                    onClick = onCreate,
                    enabled = enabled,
                    iconKind = WorkbenchIcon.Kind.PLUS,
                    modifier = Modifier.semantics { contentDescription = createDesc },
                )
            }
        }
    }
}

@Composable
internal fun EmptySetCopy() {
    val c = FlatTheme.colors
    Column {
        Text(
            text = stringResource(R.string.home_sets_empty),
            color = c.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = stringResource(R.string.home_sets_detail),
            color = c.inkMuted,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
    }
}

@Composable
internal fun EmptyIconBadge() {
    val c = FlatTheme.colors
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(ScallopCookieShape(lobes = 8, amplitudeFraction = 0.085f))
            .background(c.tertiaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        FlatIcon(
            kind = WorkbenchIcon.Kind.COLLECTION,
            tint = c.onTertiaryContainer,
            modifier = Modifier.size(24.dp),
        )
    }
}
