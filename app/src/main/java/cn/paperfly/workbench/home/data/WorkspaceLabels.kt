package cn.paperfly.workbench.home.data

import android.content.ComponentName
import android.content.Context
import cn.paperfly.workbench.model.WorkspaceDefinition

internal object WorkspaceLabels {
    @JvmStatic
    fun apps(context: Context, definition: WorkspaceDefinition): List<String> {
        val packages = context.packageManager
        val result = ArrayList<String>()
        for (card in definition.cards) {
            for (app in card.apps) {
                val entry = AppLaunchEntries.find(packages, ComponentName.unflattenFromString(app.component))
                result.add(if (entry == null) app.packageName + "（暂不可用）" else AppLaunchEntries.label(packages, entry))
            }
        }
        return result
    }

    @JvmStatic
    fun summary(context: Context, definition: WorkspaceDefinition): String =
        android.text.TextUtils.join(" · ", apps(context, definition))
}
