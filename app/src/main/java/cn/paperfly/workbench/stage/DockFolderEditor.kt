package cn.paperfly.workbench.stage

import android.app.Activity
import android.app.Dialog
import android.widget.EditText
import android.widget.Toast
import cn.paperfly.workbench.home.AppPanel
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.DockEntry
import cn.paperfly.workbench.model.WorkspaceOptions
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchUi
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
        val host = object : AppPanel.Host {
            override fun selected(): List<AppPanel.Item> {
                val items = ArrayList<AppPanel.Item>()
                for (i in selection.indices) {
                    val component = selection[i]
                    items.add(AppPanel.Item(i, component, label.apply(component), false, true, false, i, selection.size))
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
            AppPanel(activity, host, { confirmed.accept(ArrayList(selection)) })
                .forFolder().recentApps(recent),
        )
    }

    private fun name(folder: DockEntry?, selection: List<String>, saved: Runnable) {
        val heading = if (folder == null) "新建文件夹" else "重命名文件夹"
        val dialog = WorkbenchDialog(activity, heading, null, 400).panelSurface()
        val input: EditText = WorkbenchUi.input(dialog.context, "文件夹名称")
        input.background = WorkbenchUi.field(dialog.context, 12f)
        input.isSingleLine = true
        input.contentDescription = "文件夹名称"
        if (folder != null) {
            input.setText(folder.name)
            input.setSelection(input.length())
        }
        dialog.body.addView(input)
        dialog.action("取消", false) { dialog.dismiss() }
        dialog.action("保存", true) {
            val value = input.text.toString().trim()
            if (value.isEmpty()) {
                input.error = "请输入文件夹名称"
                return@action
            }
            val current = options.get()
            try {
                if (folder == null) {
                    update.accept(current.createDockFolder(value, selection))
                } else {
                    val existing = current.dockEntry(folder.id)
                    if (existing == null) {
                        dialog.dismiss()
                        return@action
                    }
                    update.accept(current.editDockFolder(existing.id, value, existing.members))
                }
                dialog.runAfterDismiss(saved)
            } catch (error: IllegalArgumentException) {
                input.error = "请检查文件夹名称与固定应用数量"
            }
        }
        show.accept(dialog)
    }

    private fun limitReached() {
        Toast.makeText(
            activity, "最多固定 " + WorkspaceOptions.MAX_DOCK_APPS + " 个应用", Toast.LENGTH_SHORT,
        ).show()
    }
}
