package cn.paperfly.workbench.stage.host

import android.content.ComponentName
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import cn.paperfly.workbench.R
import cn.paperfly.workbench.model.WorkspaceLibrary.PortraitChoice
import cn.paperfly.workbench.model.WorkspaceOptions
import cn.paperfly.workbench.stage.DockPopover
import cn.paperfly.workbench.stage.DockPreferencesPanel
import cn.paperfly.workbench.stage.StageDock
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.WindowCanvasPolicy
import cn.paperfly.workbench.stage.host.addApp
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.byId
import cn.paperfly.workbench.stage.host.groupChanged
import cn.paperfly.workbench.stage.host.newInstance
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.release
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.savePortraitChoice
import cn.paperfly.workbench.stage.host.select
import cn.paperfly.workbench.stage.host.showParallelSlotPicker
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi

internal fun StageScreen.pinApp(component: String, pinned: Boolean) {
    try {
        updateOptions(draft!!.snapshot().options.pin(component, pinned))
    } catch (error: IllegalArgumentException) {
        notice("最多固定 " + WorkspaceOptions.MAX_DOCK_APPS + " 个应用")
    }
}

internal fun StageScreen.pinnedInDock(component: String): Boolean {
    val entry = draft!!.snapshot().options.dockLocation(component)
    return entry != null && !entry.isFolder()
}

internal fun StageScreen.launcherActions(component: String) {
    val dialog = WorkbenchDialog(host, dockCatalog.get(component) {}.name, "Dock 应用", 320)
    dialog.row(WorkbenchIcon.Kind.APPS, "打开应用", null, false, false) { addApp(component) }
    val pinned = pinnedInDock(component)
    dialog.row(WorkbenchIcon.Kind.COLLECTION, if (pinned) "取消固定" else "固定到 Dock", null, false, false) {
        pinApp(component, !pinned)
    }
    showWorkbenchDialog(dialog)
}

internal fun StageScreen.dockSettings() {
    DockPreferencesPanel(
        host, { draft!!.snapshot().options }, { updateOptions(it) },
        { showWorkbenchDialog(it) }, { dockAppLabel(it) }, dockFolders, parallelMode(),
    ).display()
}

internal fun StageScreen.canShowDockPopover(anchor: View?): Boolean {
    val dockVisible = if (parallelMode()) presentation.parallelControlsVisible() else dockShown && presentation.showsDock()
    return !ending && !paused && draft != null && dockVisible && anchor != null &&
        anchor.isAttachedToWindow && activeDialog?.isShowing != true
}

internal fun StageScreen.selectDockItem(item: StageDock.Item, anchor: View) {
    if (!item.isFolder()) {
        activateDockApp(item)
        return
    }
    if (!canShowDockPopover(anchor)) return
    if (!dockPopover.isShowing()) keyboard.release(service, session)
    dockPopover.showFolder(anchor, item, { member ->
        dockPopover.dismiss()
        activateDockApp(member)
    }, { member, _ -> showDockActions(member, anchor) })
    updateDockHold()
}

internal fun StageScreen.activateDockApp(item: StageDock.Item) {
    if (ending || !item.available) return
    if (item.id >= 0) {
        val w = byId(item.id)
        val card = dockCard(w)
        if (card != null && w!!.available) {
            if (parallelMode() && parallelTiles.needsReplacementTarget(card.id)) {
                showParallelSlotPicker(w, null)
            } else {
                select(w) { arrange(true) }
            }
        }
    } else {
        item.component?.let { addApp(it) }
    }
    dockVisibility.reveal()
}

internal fun StageScreen.showDockMenu(
    anchor: View,
    name: String,
    icon: Drawable?,
    actions: List<DockPopover.Action>,
) {
    if (!canShowDockPopover(anchor)) return
    portraitHint.hide()
    if (!dockPopover.isShowing()) keyboard.release(service, session)
    dockPopover.showMenu(anchor, name, icon, actions)
    updateDockHold()
}

internal fun StageScreen.showDockActions(item: StageDock.Item, anchor: View) {
    if (!canShowDockPopover(anchor)) return
    val actions = ArrayList<DockPopover.Action>()
    if (item.isFolder()) {
        actions.add(DockPopover.Action(WorkbenchIcon.Kind.APPS, "编辑文件夹应用", false) {
            dockFolders.edit(item.folderId!!) {}
        })
        actions.add(DockPopover.Action(WorkbenchIcon.Kind.RENAME, "重命名", false) {
            dockFolders.rename(item.folderId!!) {}
        })
        actions.add(DockPopover.Action(WorkbenchIcon.Kind.REMOVE, "解散文件夹", false) {
            updateOptions(draft!!.snapshot().options.dissolveDockFolder(item.folderId!!))
        })
    } else {
        val card = dockCard(byId(item.id))
        if (item.running && card == null) return
        val location = draft!!.snapshot().options.dockLocation(item.component!!)
        val inFolder = location?.isFolder() == true
        actions.add(
            DockPopover.Action(
                WorkbenchIcon.Kind.FOLDER, if (inFolder) "移入其他文件夹" else "移入文件夹", false, false,
            ) { chooseDockFolder(item, anchor) },
        )
        val fixed = when {
            location == null -> "固定到 Dock"
            inFolder -> "移回 Dock 固定区"
            else -> "取消固定"
        }
        actions.add(DockPopover.Action(WorkbenchIcon.Kind.CHECK, fixed, false) { editDockPin(item.component!!) })
        if (!WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, item.component)) {
            actions.add(
                DockPopover.Action(
                    WorkbenchIcon.Kind.APPEARANCE, host.getString(R.string.portrait_menu_title), false, false,
                ) { showDockPortraitChoices(item, anchor) },
            )
        }
        if (card != null) {
            actions.add(DockPopover.Action(WorkbenchIcon.Kind.PLUS, "新建此应用窗口", false) {
                withDockWindow(item.id) { newInstance(it) }
            })
            if (card.apps.size > 1) {
                actions.add(DockPopover.Action(WorkbenchIcon.Kind.SPLIT, "移出分屏组", false) {
                    withDockWindow(item.id) { window ->
                        if (slots.detach(window.id)) groupChanged()
                    }
                })
            }
            actions.add(DockPopover.Action(WorkbenchIcon.Kind.CLOSE, "关闭此窗口", true) {
                withDockWindow(item.id) { remove(it) }
            })
        }
    }
    val icon = if (item.isFolder()) WorkbenchIcon(WorkbenchIcon.Kind.FOLDER, WorkbenchUi.MUTED) else item.icon
    showDockMenu(anchor, item.name, icon, actions)
}

internal fun StageScreen.showDockPortraitChoices(item: StageDock.Item, anchor: View) {
    val packageName = ComponentName.unflattenFromString(item.component!!)!!.packageName
    val window = byId(item.id)
    val portrait = (if (window == null) portraitChoices[host.packageName] else window.portraitChoice) ==
        PortraitChoice.PORTRAIT
    showDockMenu(
        anchor, host.getString(R.string.portrait_menu_title), item.icon,
        listOf(
            DockPopover.Action(
                if (portrait) WorkbenchIcon.Kind.APPEARANCE else WorkbenchIcon.Kind.CHECK,
                host.getString(R.string.portrait_follow_workbench), false,
            ) { savePortraitChoice(host.packageName, window, PortraitChoice.FOLLOW) },
            DockPopover.Action(
                if (portrait) WorkbenchIcon.Kind.CHECK else WorkbenchIcon.Kind.APPEARANCE,
                host.getString(R.string.portrait_prefer_window), false,
            ) { savePortraitChoice(host.packageName, window, PortraitChoice.PORTRAIT) },
        ),
    )
}

internal fun StageScreen.chooseDockFolder(item: StageDock.Item, anchor: View) {
    val options = draft!!.snapshot().options
    val location = options.dockLocation(item.component!!)
    val actions = ArrayList<DockPopover.Action>()
    for (entry in options.dockEntries) {
        if (entry.isFolder() && entry != location) {
            actions.add(DockPopover.Action(WorkbenchIcon.Kind.FOLDER, entry.name!!, false) {
                try {
                    updateOptions(draft!!.snapshot().options.moveToDockFolder(entry.id, item.component!!))
                } catch (error: IllegalArgumentException) {
                    dockPinLimit()
                }
            })
        }
    }
    actions.add(DockPopover.Action(WorkbenchIcon.Kind.PLUS, "新建文件夹", false) {
        dockFolders.create(item.component) {}
    })
    showDockMenu(anchor, "移入文件夹", WorkbenchIcon(WorkbenchIcon.Kind.FOLDER, WorkbenchUi.MUTED), actions)
}

internal fun StageScreen.editDockPin(component: String) {
    val options = draft!!.snapshot().options
    val location = options.dockLocation(component)
    try {
        updateOptions(
            if (location != null && location.isFolder()) {
                options.removeFromDockFolder(location.id, component)
            } else {
                options.pin(component, location == null)
            },
        )
    } catch (error: IllegalArgumentException) {
        dockPinLimit()
    }
}

internal fun StageScreen.dockPinLimit() {
    notice("最多固定 " + WorkspaceOptions.MAX_DOCK_APPS + " 个应用")
}

internal fun StageScreen.localLauncherActions(component: String?) {
    if (component != null) launcherActions(component)
}
