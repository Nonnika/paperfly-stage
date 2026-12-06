package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.FlatSecondaryButton
import cn.paperfly.workbench.ui.FlatTheme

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
                height = 40.dp,
                cornerRadius = 11.dp,
            )
            if (hasSaved) {
                val createDesc = stringResource(R.string.home_new_accessibility)
                FlatSecondaryButton(
                    text = stringResource(R.string.home_new),
                    onClick = onCreate,
                    enabled = actionsEnabled,
                    iconKind = WorkbenchIcon.Kind.PLUS,
                    height = 40.dp,
                    cornerRadius = 11.dp,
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
                fontSize = 21.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.home_saved_hint),
                color = c.inkMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(10.dp))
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
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.home_saved_hint),
                    color = c.inkMuted,
                    fontSize = 12.sp,
                )
            }
            controls()
        }
    }
}
