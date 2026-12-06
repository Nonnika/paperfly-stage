package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.paperfly.workbench.home.HomeAppAssets
import cn.paperfly.workbench.model.WorkspaceDefinition
import kotlin.math.min
import cn.paperfly.workbench.ui.flatReveal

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
