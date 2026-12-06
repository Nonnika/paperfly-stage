package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import cn.paperfly.workbench.home.HomeAppAssets
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.ui.FlatCard
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.flatSpringPress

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
            .flatSpringPress(pressedScale = 0.972f, enabled = enabled, role = Role.Button, onClick = onClick),
        cornerRadius = 18.dp,
        backgroundColor = c.surface,
        borderColor = c.border,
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
                        FramedAppIcon(app = app, assets = assets, size = 38.dp)
                    }
                    if (apps.size > 4) {
                        Box(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.surfaceSubtle)
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "+${apps.size - 4}",
                                color = c.inkMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                FlatIcon(kind = WorkbenchIcon.Kind.NEXT, tint = c.inkMuted, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = definition.name,
                color = c.ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = summaryText(definition, assets, context),
                color = c.inkMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = countLabelText(definition, context) + if (!authorized) " · 点击激活" else "",
                color = c.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
