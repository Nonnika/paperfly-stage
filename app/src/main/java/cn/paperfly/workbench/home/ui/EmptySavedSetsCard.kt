package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.FlatCard
import cn.paperfly.workbench.ui.FlatPrimaryButton
import cn.paperfly.workbench.ui.FlatTheme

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
        cornerRadius = 18.dp,
        backgroundColor = c.surfaceMuted,
        borderColor = c.border,
    ) {
        if (compact) {
            Column(modifier = Modifier.padding(22.dp)) {
                EmptyIconBadge()
                Spacer(Modifier.height(12.dp))
                EmptySetCopy()
                Spacer(Modifier.height(16.dp))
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
                modifier = Modifier.padding(22.dp),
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
