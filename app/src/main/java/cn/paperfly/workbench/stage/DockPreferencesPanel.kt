package cn.paperfly.workbench.stage

import android.app.Activity
import android.app.Dialog
import android.widget.Toast
import cn.paperfly.workbench.home.AppPanel
import cn.paperfly.workbench.model.DockEntry
import cn.paperfly.workbench.model.WorkspaceOptions
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import java.util.function.Consumer
import java.util.function.Function
import java.util.function.Supplier

/** Settings for the fixed shortcuts and the Dock display policy. */
internal class DockPreferencesPanel @JvmOverloads constructor(
    private val activity: Activity,
    private val options: Supplier<WorkspaceOptions>,
    private val update: Consumer<WorkspaceOptions>,
    private val show: Consumer<Dialog>,
    private val label: Function<String, String>,
    private val folders: DockFolderEditor,
    private val parallel: Boolean = false,
) {
    fun display() {
        val current = options.get()
        val presentation = DockMenuPresentation(current, parallel)
        val dialog = WorkbenchDialog(
            activity, "Dock 设置",
            if (parallel) "长按图标管理，拖到目标窗口可替换或并入" else "长按图标管理，按住向上拖入分屏",
            420,
        ).panelSurface()
        dialog.switchRow(
            WorkbenchIcon.Kind.DOCK, presentation.dockVisible.label, null,
            presentation.dockVisible.checked,
        ) { change(DockMenuPresentation(options.get(), parallel).toggleDockVisible()) }
        if (presentation.showsAutoHide) {
            dialog.switchRow(
                WorkbenchIcon.Kind.APPEARANCE, presentation.dockAutoHide.label, "点底部把手再次显示",
                presentation.dockAutoHide.checked,
            ) { change(DockMenuPresentation(options.get(), parallel).toggleDockAutoHide()) }
        }
        dialog.divider()
        for (entry in current.dockEntries) {
            val title = if (entry.isFolder()) entry.name!! else label.apply(entry.component!!)
            val detail = if (entry.isFolder()) entry.members.size.toString() + " 个应用" else null
            dialog.row(
                if (entry.isFolder()) WorkbenchIcon.Kind.FOLDER else WorkbenchIcon.Kind.APPS,
                title, detail, true, false,
            ) { edit(entry.id) }
        }
        dialog.row(WorkbenchIcon.Kind.FOLDER, "新建文件夹", null, true, false) {
            folders.create(null) { display() }
        }
        if (current.dockAppCount() < WorkspaceOptions.MAX_DOCK_APPS) {
            dialog.row(WorkbenchIcon.Kind.PLUS, "添加固定应用", null, true, false) { pick() }
        }
        show.accept(dialog)
    }

    private fun edit(id: String) {
        val current = options.get()
        val entry: DockEntry = current.dockEntry(id) ?: return
        val index = current.dockEntries.indexOf(entry)
        val dialog = WorkbenchDialog(
            activity, if (entry.isFolder()) entry.name!! else label.apply(entry.component!!), null, 320,
        ).panelSurface()
        if (index > 0) {
            dialog.row(WorkbenchIcon.Kind.BACK, "向前移", null, false, false) {
                change(options.get().moveDockEntry(id, -1))
            }
        }
        if (index + 1 < current.dockEntries.size) {
            dialog.row(WorkbenchIcon.Kind.NEXT, "向后移", null, false, false) {
                change(options.get().moveDockEntry(id, 1))
            }
        }
        if (entry.isFolder()) {
            dialog.row(WorkbenchIcon.Kind.APPS, "编辑文件夹应用", null, true, false) {
                folders.edit(id) { display() }
            }
            dialog.row(WorkbenchIcon.Kind.RENAME, "重命名", null, true, false) {
                folders.rename(id) { display() }
            }
            dialog.row(WorkbenchIcon.Kind.REMOVE, "解散文件夹", "成员回到 Dock 固定区", false, false) {
                change(options.get().dissolveDockFolder(id))
            }
        } else {
            dialog.row(WorkbenchIcon.Kind.CLOSE, "取消固定", null, false, false) {
                change(options.get().pin(entry.component!!, false))
            }
        }
        show.accept(dialog)
    }

    private fun change(value: WorkspaceOptions) {
        update.accept(value)
        display()
    }

    private fun pick() {
        val panel = AppPanel(
            activity,
            object : AppPanel.Host {
                override fun selected(): List<AppPanel.Item> {
                    val pins = options.get().pinnedApps
                    val items = ArrayList<AppPanel.Item>()
                    for (i in pins.indices) {
                        val component = pins[i]
                        items.add(AppPanel.Item(i, component, label.apply(component), false, true, false, i, pins.size))
                    }
                    return items
                }

                override fun add(component: String) {
                    val current = options.get()
                    val location = current.dockLocation(component)
                    try {
                        update.accept(
                            if (location != null && location.isFolder()) {
                                current.removeFromDockFolder(location.id, component)
                            } else {
                                current.pin(component, true)
                            },
                        )
                    } catch (error: IllegalArgumentException) {
                        Toast.makeText(
                            activity, "最多固定 " + WorkspaceOptions.MAX_DOCK_APPS + " 个应用", Toast.LENGTH_SHORT,
                        ).show()
                    }
                }

                override fun remove(id: Int) {
                    val current = options.get()
                    if (id >= 0 && id < current.pinnedApps.size) {
                        update.accept(current.pin(current.pinnedApps[id], false))
                    }
                }

                override fun move(id: Int, delta: Int) {
                    val current = options.get()
                    if (id >= 0 && id < current.pinnedApps.size) {
                        val entry = current.dockLocation(current.pinnedApps[id])
                        if (entry != null) update.accept(current.moveDockEntry(entry.id, delta))
                    }
                }

                override fun select(id: Int) {}
            },
        ).forPins()
        show.accept(panel)
    }
}
