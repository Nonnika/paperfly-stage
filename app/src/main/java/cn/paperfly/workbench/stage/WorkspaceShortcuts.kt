package cn.paperfly.workbench.stage

import android.app.Activity
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.widget.Toast
import cn.paperfly.workbench.MainActivity
import cn.paperfly.workbench.R
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.model.WorkspaceDefinition

internal object WorkspaceShortcuts {
    const val EXTRA_ID = "workspace_id"

    @JvmStatic
    fun pin(activity: Activity, definition: WorkspaceDefinition) {
        val manager = activity.getSystemService(ShortcutManager::class.java)
        if (manager == null || !manager.isRequestPinShortcutSupported) {
            Toast.makeText(activity, "当前桌面不支持添加快捷方式", Toast.LENGTH_LONG).show()
            return
        }
        val shortcut = ShortcutInfo.Builder(activity, "workspace-" + definition.id)
            .setShortLabel(definition.name)
            .setIcon(Icon.createWithResource(activity, R.drawable.ic_workbench))
            .setIntent(
                Intent(activity, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(EXTRA_ID, definition.id),
            )
            .build()
        StageScreen.holdForPin()
        val accepted = manager.requestPinShortcut(shortcut, null)
        Toast.makeText(
            activity,
            if (accepted) "请在桌面提示中确认添加" else "桌面未接受添加请求",
            Toast.LENGTH_LONG,
        ).show()
    }

    @JvmStatic
    fun disable(activity: Activity, id: String) {
        activity.getSystemService(ShortcutManager::class.java)
            ?.disableShortcuts(listOf("workspace-" + id), "工作台组合已删除")
    }

    @JvmStatic
    fun rename(activity: Activity, definition: WorkspaceDefinition) {
        activity.getSystemService(ShortcutManager::class.java)?.updateShortcuts(
            listOf(
                ShortcutInfo.Builder(activity, "workspace-" + definition.id)
                    .setShortLabel(definition.name).build(),
            ),
        )
    }
}
