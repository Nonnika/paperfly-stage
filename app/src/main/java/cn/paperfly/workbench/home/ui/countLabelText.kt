package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.layout.size
import cn.paperfly.workbench.R
import cn.paperfly.workbench.model.WorkspaceDefinition

internal fun countLabelText(definition: WorkspaceDefinition, context: android.content.Context): String {
    val total = definition.cards.sumOf { it.apps.size }
    val split = definition.cards.any { it.apps.size > 1 }
    return context.getString(if (split) R.string.home_split_count else R.string.home_apps_count, total)
}
