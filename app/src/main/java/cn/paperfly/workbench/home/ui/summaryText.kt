package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.layout.size
import cn.paperfly.workbench.home.HomeAppAssets
import cn.paperfly.workbench.R
import cn.paperfly.workbench.model.WorkspaceDefinition

internal fun summaryText(
    definition: WorkspaceDefinition,
    assets: Map<String, HomeAppAssets.Entry>,
    context: android.content.Context,
): String {
    val total = definition.cards.sumOf { it.apps.size }
    if (assets.isEmpty() && total > 0) return context.getString(R.string.home_loading_apps)
    val labels = ArrayList<String>()
    for (card in definition.cards) {
        for (app in card.apps) {
            labels.add(assets[app.component]?.label ?: app.packageName)
        }
    }
    return labels.joinToString(" · ")
}
