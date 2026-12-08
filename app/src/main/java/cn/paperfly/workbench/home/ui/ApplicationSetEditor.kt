package cn.paperfly.workbench.home.ui

import android.app.Activity
import android.app.Dialog
import android.content.ComponentName
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import cn.paperfly.workbench.R
import cn.paperfly.workbench.data.WorkspacePersistence
import cn.paperfly.workbench.home.data.AppLaunchEntries
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.ui.FlatTextField
import cn.paperfly.workbench.ui.WorkbenchDialog
import java.util.function.Consumer
import kotlin.math.abs

/** Select an application set without starting apps or changing the current workbench. */
internal class ApplicationSetEditor(
    private val activity: Activity,
    style: WorkspaceStyle,
    private val show: Consumer<Dialog>,
    private val saved: Runnable,
) {
    private val selection = WorkspaceDraft(
        WorkspaceDefinition(WorkspaceDefinition.CURRENT_ID, "新应用组合", emptyList(), style),
    )
    private val ids = HashMap<String, Int>()
    private var nextId = 0

    fun display() {
        val panel = AppPickerDialog(
            activity,
            object : AppPickerDialog.Host {
                override fun selected(): List<AppPickerDialog.Item> {
                    val result = ArrayList<AppPickerDialog.Item>()
                    val apps = selection.components()
                    val packages = activity.packageManager
                    for (i in apps.indices) {
                        val component = apps[i]
                        val entry = AppLaunchEntries.find(packages, ComponentName.unflattenFromString(component))
                        val label = if (entry == null) component else AppLaunchEntries.label(packages, entry)
                        val id = ids.getOrPut(component) { nextId++ }
                        result.add(AppPickerDialog.Item(id, component, label, i == 0, true, false, i, apps.size))
                    }
                    return result
                }

                override fun add(component: String) {
                    selection.add(component)
                }

                override fun remove(id: Int) {
                    component(id)?.let { selection.remove(it) }
                }

                override fun select(id: Int) {
                    val component = component(id) ?: return
                    val apps = selection.components().toMutableList()
                    val index = apps.indexOf(component)
                    if (index > 0) {
                        java.util.Collections.swap(apps, 0, index)
                        selection.orderVisible(apps)
                    }
                }

                override fun move(id: Int, delta: Int) {
                    val component = component(id) ?: return
                    val apps = selection.components().toMutableList()
                    val from = apps.indexOf(component)
                    val to = from + delta
                    if (abs(delta) == 1 && from >= 0 && to >= 0 && to < apps.size) {
                        java.util.Collections.swap(apps, from, to)
                        selection.orderVisible(apps)
                    }
                }
            },
            Runnable { name() },
        )
        show.accept(panel)
    }

    private fun component(id: Int): String? = ids.entries.firstOrNull { it.value == id }?.key

    private fun name() {
        if (activity.isFinishing || activity.isDestroyed) return
        val dialog = WorkbenchDialog(
            activity, activity.getString(R.string.home_save_set_title),
            activity.getString(R.string.home_save_set_detail, selection.components().size), 400,
        )
        dialog.setComposeContent {
            var name by remember { mutableStateOf("") }
            var error by remember { mutableStateOf<String?>(null) }
            FlatTextField(
                value = name,
                onValueChange = {
                    name = it
                    if (error != null) error = null
                },
                placeholder = activity.getString(R.string.home_save_set_hint),
                error = error,
                imeAction = ImeAction.Done,
                modifier = Modifier.fillMaxWidth(),
            )
            dialog.setSaveHandler { commit ->
                val trimmed = name.trim()
                if (trimmed.isEmpty()) {
                    error = activity.getString(R.string.home_save_set_need_name)
                    return@setSaveHandler
                }
                commit()
                WorkspacePersistence.get(activity).saveAs(
                    selection.snapshot(), trimmed,
                    { _ ->
                        if (activity.isFinishing || activity.isDestroyed) return@saveAs
                        Toast.makeText(activity, R.string.home_save_set_done, Toast.LENGTH_SHORT).show()
                        saved.run()
                    },
                    { message ->
                        if (activity.isFinishing || activity.isDestroyed) return@saveAs
                        error = message
                    },
                )
            }
        }
        dialog.action(activity.getString(R.string.common_cancel), false) { dialog.dismiss() }
        dialog.action(activity.getString(R.string.common_save), true) {}
        show.accept(dialog)
    }
}
