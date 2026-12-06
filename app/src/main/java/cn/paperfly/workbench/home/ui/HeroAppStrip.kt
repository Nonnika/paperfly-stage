package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import cn.paperfly.workbench.home.HomeAppAssets
import cn.paperfly.workbench.model.WorkspaceDefinition

@Composable
internal fun HeroAppStrip(
    definition: WorkspaceDefinition,
    assets: Map<String, HomeAppAssets.Entry>,
) {
    val apps = remember(definition) {
        definition.cards.flatMap { it.apps }.take(5)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        apps.forEach { app ->
            FramedAppIcon(app = app, assets = assets, size = 38.dp)
        }
    }
}
