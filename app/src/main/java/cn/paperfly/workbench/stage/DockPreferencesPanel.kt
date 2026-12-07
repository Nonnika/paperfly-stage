package cn.paperfly.workbench.stage

import android.app.Activity
import android.app.Dialog
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import cn.paperfly.workbench.R
import cn.paperfly.workbench.home.AppPanel
import cn.paperfly.workbench.model.DockEntry
import cn.paperfly.workbench.model.WorkspaceOptions
import cn.paperfly.workbench.stage.host.dialogRefresher
import cn.paperfly.workbench.ui.DialogRow
import cn.paperfly.workbench.ui.DialogToggle
import cn.paperfly.workbench.ui.Divider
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
            activity, activity.getString(R.string.dock_prefs_title),
            activity.getString(if (parallel) R.string.dock_prefs_detail_parallel else R.string.dock_prefs_detail),
            420,
        ).panelSurface()
        var dockVisible = presentation.dockVisible.checked
        var dockAutoHide = presentation.dockAutoHide.checked
        dialog.setComposeContent {
            // Switches stay mounted and flip in place; rows rebuild via `display()`.
            DialogToggle(
                icon = WorkbenchIcon.Kind.DOCK,
                label = stringResource(R.string.dock_prefs_visible),
                detail = null,
                checked = dockVisible,
                onCheckedChange = {
                    dockVisible = it
                    update.accept(DockMenuPresentation(options.get(), parallel).toggleDockVisible())
                },
            )
            if (presentation.showsAutoHide) {
                DialogToggle(
                    icon = WorkbenchIcon.Kind.APPEARANCE,
                    label = stringResource(R.string.dock_prefs_auto_hide),
                    detail = stringResource(R.string.dock_prefs_auto_hide_hint),
                    checked = dockAutoHide,
                    onCheckedChange = {
                        dockAutoHide = it
                        update.accept(DockMenuPresentation(options.get(), parallel).toggleDockAutoHide())
                    },
                )
            }
            Divider()
            for (entry in current.dockEntries) {
                val title = if (entry.isFolder()) entry.name!! else label.apply(entry.component!!)
                val detail = if (entry.isFolder()) activity.getString(R.string.dock_prefs_apps_count, entry.members.size) else null
                DialogRow(
                    icon = if (entry.isFolder()) WorkbenchIcon.Kind.FOLDER else WorkbenchIcon.Kind.APPS,
                    label = title,
                    detail = detail,
                    danger = false,
                    onClick = { dialogRefresher { edit(entry.id) } },
                )
            }
            DialogRow(
                icon = WorkbenchIcon.Kind.FOLDER,
                label = stringResource(R.string.dock_prefs_new_folder),
                detail = null,
                danger = false,
                onClick = { dialogRefresher { folders.create(null) { display() } } },
            )
            if (current.dockAppCount() < WorkspaceOptions.MAX_DOCK_APPS) {
                DialogRow(
                    icon = WorkbenchIcon.Kind.PLUS,
                    label = stringResource(R.string.dock_prefs_add_apps),
                    detail = null,
                    danger = false,
                    onClick = { dialogRefresher { pick() } },
                )
            }
        }
        show.accept(dialog)
    }

    private fun edit(id: String) {
        val current = options.get()
        val entry: DockEntry = current.dockEntry(id) ?: return
        val index = current.dockEntries.indexOf(entry)
        val dialog = WorkbenchDialog(
            activity,
            if (entry.isFolder()) entry.name!! else label.apply(entry.component!!),
            null,
            320,
        ).panelSurface()
        if (index > 0) {
            dialog.row(WorkbenchIcon.Kind.BACK, activity.getString(R.string.dock_prefs_move_up), null, false, false) {
                change(options.get().moveDockEntry(id, -1))
            }
        }
        if (index + 1 < current.dockEntries.size) {
            dialog.row(WorkbenchIcon.Kind.NEXT, activity.getString(R.string.dock_prefs_move_down), null, false, false) {
                change(options.get().moveDockEntry(id, 1))
            }
        }
        if (entry.isFolder()) {
            dialog.row(WorkbenchIcon.Kind.APPS, activity.getString(R.string.dock_prefs_edit_folder), null, true, false) {
                folders.edit(id) { display() }
            }
            dialog.row(WorkbenchIcon.Kind.RENAME, activity.getString(R.string.dock_prefs_rename), null, true, false) {
                folders.rename(id) { display() }
            }
            dialog.row(
                WorkbenchIcon.Kind.REMOVE,
                activity.getString(R.string.dock_prefs_dissolve),
                activity.getString(R.string.dock_prefs_dissolve_hint),
                false, false,
            ) {
                change(options.get().dissolveDockFolder(id))
            }
        } else {
            dialog.row(WorkbenchIcon.Kind.CLOSE, activity.getString(R.string.dock_prefs_unpin), null, false, false) {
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
                        limitReached()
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

    private fun limitReached() {
        Toast.makeText(
            activity,
            activity.getString(R.string.dock_prefs_limit, WorkspaceOptions.MAX_DOCK_APPS),
            Toast.LENGTH_SHORT,
        ).show()
    }
}
