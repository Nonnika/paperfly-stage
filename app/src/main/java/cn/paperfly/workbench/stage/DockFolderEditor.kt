package cn.paperfly.workbench.stage

import android.app.Activity
import android.app.Dialog
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import cn.paperfly.workbench.R
import cn.paperfly.workbench.home.ui.AppPickerDialog
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.DockEntry
import cn.paperfly.workbench.model.WorkspaceOptions
import cn.paperfly.workbench.ui.FlatTextField
import cn.paperfly.workbench.ui.WorkbenchDialog
import java.util.function.Consumer
import java.util.function.Function
import java.util.function.Supplier

/** Edits a local shortcut selection, then applies a single workspace options change. */
internal class DockFolderEditor(
    private val activity: Activity,
    private val options: Supplier<WorkspaceOptions>,
    private val update: Consumer<WorkspaceOptions>,
    private val show: Consumer<Dialog>,
    private val label: Function<String, String>,
    private val recent: Supplier<List<String>>,
) {
    fun create(seed: String?, saved: Runnable) {
        if (seed != null && options.get().dockLocation(seed) == null &&
            options.get().dockAppCount() >= WorkspaceOptions.MAX_DOCK_APPS
        ) {
            limitReached()
            return
        }
        val initial = if (seed == null) emptyList() else listOf(seed)
        pick(initial) { selection -> name(null, selection, saved) }
    }

    fun edit(id: String, saved: Runnable) {
        val folder = options.get().dockEntry(id) ?: return
        pick(folder.members) { selection ->
            val current = options.get().dockEntry(id)
            if (current != null) {
                try {
                    update.accept(options.get().editDockFolder(id, current.name!!, selection))
                    saved.run()
                } catch (error: IllegalArgumentException) {
                    limitReached()
                }
            }
        }
    }

    fun rename(id: String, saved: Runnable) {
        val folder = options.get().dockEntry(id) ?: return
        name(folder, folder.members, saved)
    }

    private fun pick(initial: List<String>, confirmed: Consumer<List<String>>) {
        val selection = ArrayList(initial)
        val host = object : AppPickerDialog.Host {
            override fun selected(): List<AppPickerDialog.Item> {
                val items = ArrayList<AppPickerDialog.Item>()
                for (i in selection.indices) {
                    val component = selection[i]
                    items.add(AppPickerDialog.Item(i, component, label.apply(component), false, true, false, i, selection.size))
                }
                return items
            }

            override fun add(component: String) {
                val current = options.get()
                var newShortcuts = if (current.dockLocation(component) == null) 1 else 0
                for (selected in selection) {
                    if (current.dockLocation(selected) == null) newShortcuts++
                }
                if (current.dockAppCount() + newShortcuts > WorkspaceOptions.MAX_DOCK_APPS) {
                    limitReached()
                    return
                }
                val target = AppTarget(component)
                selection.removeAll { AppTarget(it).packageName == target.packageName }
                selection.add(target.component)
            }

            override fun remove(id: Int) {
                if (id >= 0 && id < selection.size) selection.removeAt(id)
            }

            override fun move(id: Int, delta: Int) {
                val to = id + delta
                if (id >= 0 && id < selection.size && to >= 0 && to < selection.size) {
                    java.util.Collections.swap(selection, id, to)
                }
            }

            override fun select(id: Int) {}
        }
        show.accept(
            AppPickerDialog(activity, host, { confirmed.accept(ArrayList(selection)) })
                .forFolder().recentApps(recent),
        )
    }

    private fun name(folder: DockEntry?, selection: List<String>, saved: Runnable) {
        val heading = activity.getString(if (folder == null) R.string.dock_folder_create else R.string.dock_folder_rename)
        val dialog = WorkbenchDialog(activity, heading, null, 400).panelSurface()
        dialog.setComposeContent {
            var value by remember { mutableStateOf(folder?.name ?: "") }
            var error by remember { mutableStateOf<String?>(null) }
            FlatTextField(
                value = value,
                onValueChange = {
                    value = it
                    if (error != null) error = null
                },
                placeholder = activity.getString(R.string.dock_folder_name_hint),
                error = error,
                modifier = Modifier.fillMaxWidth(),
            )
            dialog.setSaveHandler { commit ->
                val trimmed = value.trim()
                if (trimmed.isEmpty()) {
                    error = activity.getString(R.string.dock_folder_name_need)
                    return@setSaveHandler
                }
                val current = options.get()
                try {
                    if (folder == null) {
                        update.accept(current.createDockFolder(trimmed, selection))
                    } else {
                        val existing = current.dockEntry(folder.id)
                        if (existing == null) {
                            commit()
                            return@setSaveHandler
                        }
                        update.accept(current.editDockFolder(existing.id, trimmed, existing.members))
                    }
                    commit()
                    saved.run()
                } catch (ignored: IllegalArgumentException) {
                    error = activity.getString(R.string.dock_folder_name_invalid)
                }
            }
        }
        dialog.action(activity.getString(R.string.common_cancel), false) { dialog.dismiss() }
        dialog.action(activity.getString(R.string.common_save), true) {}
        show.accept(dialog)
    }

    private fun limitReached() {
        Toast.makeText(
            activity, "最多固定 " + WorkspaceOptions.MAX_DOCK_APPS + " 个应用", Toast.LENGTH_SHORT,
        ).show()
    }
}
