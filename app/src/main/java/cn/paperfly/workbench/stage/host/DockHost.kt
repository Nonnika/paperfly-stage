package cn.paperfly.workbench.stage.host

import android.content.ComponentName
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import cn.paperfly.workbench.R
import cn.paperfly.workbench.StageActivity
import cn.paperfly.workbench.StageActivity.AppWindow
import cn.paperfly.workbench.home.AppPanel
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceLibrary.PortraitChoice
import cn.paperfly.workbench.model.WorkspaceOptions
import cn.paperfly.workbench.stage.DockModel
import cn.paperfly.workbench.stage.DockPopover
import cn.paperfly.workbench.stage.DockPreferencesPanel
import cn.paperfly.workbench.stage.ParallelSession
import cn.paperfly.workbench.stage.StageDock
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.WindowCanvasPolicy
import cn.paperfly.workbench.stage.host.addApp
import cn.paperfly.workbench.stage.host.addTarget
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.byId
import cn.paperfly.workbench.stage.host.cardName
import cn.paperfly.workbench.stage.host.groupChanged
import cn.paperfly.workbench.stage.host.handleParallelDockDrag
import cn.paperfly.workbench.stage.host.hitsControl
import cn.paperfly.workbench.stage.host.inputTarget
import cn.paperfly.workbench.stage.host.newInstance
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.parallelDropAddBounds
import cn.paperfly.workbench.stage.host.parallelDropCardAt
import cn.paperfly.workbench.stage.host.parallelLayout
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.parallelTile
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.queueWorkspaceSave
import cn.paperfly.workbench.stage.host.railBottom
import cn.paperfly.workbench.stage.host.railTop
import cn.paperfly.workbench.stage.host.railWidth
import cn.paperfly.workbench.stage.host.release
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.renderFullscreenChrome
import cn.paperfly.workbench.stage.host.requestParallelSelection
import cn.paperfly.workbench.stage.host.resumeRailCard
import cn.paperfly.workbench.stage.host.savePortraitChoice
import cn.paperfly.workbench.stage.host.select
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.stage.host.setParallelDropTarget
import cn.paperfly.workbench.stage.host.showParallelSlotPicker
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.syncParallelEdgeGesture
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.updateStageControls
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.function.Consumer

internal fun StageActivity.refreshDock() {
    if (draft == null) return
    val options = draft!!.snapshot().options
    val parallel = parallelMode()
    if (parallel) {
        dockShown = options.dockVisible
    } else {
        dockVisibility.configure(options.dockVisible, options.dockAutoHide)
        dockShown = dockVisibility.visible()
    }
    val dockAvailable = if (parallel) presentation.parallelControlsVisible() else presentation.showsDock()
    val showDock = dockAvailable && (parallel || dockShown)
    if (!showDock) dismissDockInteraction()
    updateDockHold()
    dock.showParallelExit(parallel, parallelTiles.size() >= 2)
    if (parallel) {
        dock.setRevealed(showDock)
        dock.setChromeInteractive(showDock)
        dockReveal.visibility = View.GONE
    } else {
        renderFullscreenChrome()
    }
    updateStageControls()
    val items = ArrayList<StageDock.Item>()
    if (!parallel || options.dockVisible) {
        val running = ArrayList<DockModel.Window>()
        for (w in windows) running.add(DockModel.Window(w.id, w.component))
        val recent = recentAppsForPicker()
        recent.removeAll { dockCatalog.get(it) { refreshDock() }.unavailable }
        for (entry in DockModel.entries(options, running, recent)) {
            if (entry.fixed?.isFolder() == true) {
                val children = ArrayList<StageDock.Item>()
                for (member in entry.children) children.add(dockAppItem(member))
                items.add(StageDock.Item(entry.fixed.id, entry.fixed.name!!, children))
            } else {
                items.add(dockAppItem(entry))
            }
        }
        if (parallel) {
            items.sortWith { a, b ->
                if ((a.slot > 0) != (b.slot > 0)) (if (a.slot > 0) -1 else 1)
                else if (a.slot > 0 && b.slot > 0) a.slot.compareTo(b.slot) else 0
            }
        }
    }
    dock.render(
        items,
        { item, anchor ->
            val w = byId(item.id)
            if (parallelMode() && !item.isFolder() && (w == null || parallelTile(w) < 0)) {
                setParallelControlsVisible(false)
            }
            selectDockItem(item, anchor)
        },
        { item, anchor -> showDockActions(item, anchor) },
        { pickApp() },
    )
    dockHasItems = items.isNotEmpty()
    if (!parallel) renderFullscreenChrome()
    if (dockPopover.isShowing()) {
        for (item in items) if (item.isFolder()) dockPopover.refreshFolder(item)
    }
}

internal fun StageActivity.dockAppItem(entry: DockModel.Entry): StageDock.Item {
    val w = byId(entry.id)
    val asset = if (w == null) dockCatalog.get(entry.component!!) { refreshDock() } else null
    val focus = if (parallelMode()) inputTarget() else null
    val tile = if (w == null) -1 else parallelTile(w)
    val members = if (tile < 0) 0 else slots.card(w!!.id)?.apps?.size ?: 0
    val selected = if (parallelMode()) w != null && w === focus else w != null && slots.primary() == w.id
    return StageDock.Item(
        entry.key, entry.id, entry.component,
        if (w == null) asset!!.name else w.name,
        if (w == null) asset!!.icon else w.badge.icon.drawable,
        selected, entry.section,
        if (w == null) !asset!!.unavailable else w.available,
        tile + 1, members,
    )
}

internal fun StageActivity.dockAppLabel(component: String): String = dockCatalog.get(component) { refreshDock() }.name

internal fun StageActivity.recentAppsForPicker(): MutableList<String> {
    val recent = ArrayList<String>()
    draft?.snapshot()?.options?.recentApps?.let { recent.addAll(it) }
    recent.addAll(recentDockApps)
    return recent
}

internal fun StageActivity.updateDockHold() {
    dockVisibility.hold(
        paused || dockDragging || dock.pressing() || dockPopover.isShowing() ||
            splitDivider.dragging() || activeDialog?.isShowing == true,
    )
}

internal fun StageActivity.dismissDockInteraction() {
    dock.cancelPress()
    dockPopover.dismiss()
    dockDragging = false
    activeDockDragItem = null
    dock.setDragHidden(false)
    dockDragOverlay.clearImmediate()
    updateDockHold()
}

internal fun StageActivity.pinApp(component: String, pinned: Boolean) {
    try {
        updateOptions(draft!!.snapshot().options.pin(component, pinned))
    } catch (error: IllegalArgumentException) {
        notice("最多固定 " + WorkspaceOptions.MAX_DOCK_APPS + " 个应用")
    }
}

internal fun StageActivity.pinnedInDock(component: String): Boolean {
    val entry = draft!!.snapshot().options.dockLocation(component)
    return entry != null && !entry.isFolder()
}

internal fun StageActivity.launcherActions(component: String) {
    val dialog = WorkbenchDialog(this, dockCatalog.get(component) {}.name, "Dock 应用", 320)
    dialog.row(WorkbenchIcon.Kind.APPS, "打开应用", null, false, false) { addApp(component) }
    val pinned = pinnedInDock(component)
    dialog.row(WorkbenchIcon.Kind.COLLECTION, if (pinned) "取消固定" else "固定到 Dock", null, false, false) {
        pinApp(component, !pinned)
    }
    showWorkbenchDialog(dialog)
}

internal fun StageActivity.dockVisibilityChanged(visible: Boolean) {
    dockShown = visible
    refreshDock()
    arrange(true)
}

internal fun StageActivity.loadDockRecents() {
    if (ending || service == null) return
    dockRecents.load({ apps ->
        if (ending) return@load
        recentDockApps.clear()
        for (app in apps) {
            if (AppTarget(app).packageName != packageName) recentDockApps.add(app)
        }
        refreshDock()
        (activeDialog as? AppPanel)?.refreshRecents()
    }, { })
}

internal fun StageActivity.updateOptions(options: WorkspaceOptions) {
    val currentDraft = draft ?: return
    if (ending || options == currentDraft.snapshot().options) return
    currentDraft.options(options)
    refreshDock()
    queueWorkspaceSave()
}

internal fun StageActivity.dockSettings() {
    DockPreferencesPanel(
        this, { draft!!.snapshot().options }, { updateOptions(it) },
        { showWorkbenchDialog(it) }, { dockAppLabel(it) }, dockFolders, parallelMode(),
    ).display()
}

internal fun StageActivity.canShowDockPopover(anchor: View?): Boolean {
    val dockVisible = if (parallelMode()) presentation.parallelControlsVisible() else dockShown && presentation.showsDock()
    return !ending && !paused && draft != null && dockVisible && anchor != null &&
        anchor.isAttachedToWindow && activeDialog?.isShowing != true
}

internal fun StageActivity.selectDockItem(item: StageDock.Item, anchor: View) {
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

internal fun StageActivity.activateDockApp(item: StageDock.Item) {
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

internal fun StageActivity.showDockMenu(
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

internal fun StageActivity.showDockActions(item: StageDock.Item, anchor: View) {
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
                    WorkbenchIcon.Kind.APPEARANCE, getString(R.string.portrait_menu_title), false, false,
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

internal fun StageActivity.showDockPortraitChoices(item: StageDock.Item, anchor: View) {
    val packageName = ComponentName.unflattenFromString(item.component!!)!!.packageName
    val window = byId(item.id)
    val portrait = (if (window == null) portraitChoices[packageName] else window.portraitChoice) ==
        PortraitChoice.PORTRAIT
    showDockMenu(
        anchor, getString(R.string.portrait_menu_title), item.icon,
        listOf(
            DockPopover.Action(
                if (portrait) WorkbenchIcon.Kind.APPEARANCE else WorkbenchIcon.Kind.CHECK,
                getString(R.string.portrait_follow_workbench), false,
            ) { savePortraitChoice(packageName, window, PortraitChoice.FOLLOW) },
            DockPopover.Action(
                if (portrait) WorkbenchIcon.Kind.CHECK else WorkbenchIcon.Kind.APPEARANCE,
                getString(R.string.portrait_prefer_window), false,
            ) { savePortraitChoice(packageName, window, PortraitChoice.PORTRAIT) },
        ),
    )
}

internal fun StageActivity.dockCard(window: AppWindow?): WorkspaceCard? =
    if (window == null || window.closing || window.removed) null else slots.card(window.id)

internal fun StageActivity.withDockWindow(id: Int, action: Consumer<AppWindow>) {
    val w = byId(id)
    if (!ending && dockCard(w) != null) action.accept(w!!)
}

internal fun StageActivity.chooseDockFolder(item: StageDock.Item, anchor: View) {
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

internal fun StageActivity.editDockPin(component: String) {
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

internal fun StageActivity.dockPinLimit() {
    notice("最多固定 " + WorkspaceOptions.MAX_DOCK_APPS + " 个应用")
}

internal fun StageActivity.beginDockDrag(item: StageDock.Item, anchor: View, rawX: Float, rawY: Float): Boolean {
    if (ending || paused || item.isFolder() || !item.available || scene.width == 0) return false
    if (!parallelMode() && (!dockShown || !presentation.showsDock())) return false
    for (w in windows) w.cancelTouch()
    dockDragging = true
    activeDockDragItem = item
    updateDockHold()
    scene.getLocationOnScreen(controlLocation)
    val sceneX = rawX - controlLocation[0]
    val sceneY = rawY - controlLocation[1]
    val anchorLoc = IntArray(2)
    anchor.getLocationOnScreen(anchorLoc)
    val anchorX = (anchorLoc[0] - controlLocation[0] + anchor.width / 2).toFloat()
    val anchorY = (anchorLoc[1] - controlLocation[1] + anchor.height / 2).toFloat()
    if (parallelMode()) {
        val source = byId(item.id)
        parallelDropSourceId = if (source == null) item.component else slots.card(source.id)?.id
    }
    dockDragOverlay.begin(item.icon, anchorX, anchorY, sceneX, sceneY, if (parallelMode()) 10f else 16f)
    moveDockDrag(rawX, rawY)
    return true
}

internal fun StageActivity.moveDockDrag(rawX: Float, rawY: Float) {
    val item = activeDockDragItem ?: return
    if (!dockDragging) return
    scene.getLocationOnScreen(controlLocation)
    val sx = rawX - controlLocation[0]
    val sy = rawY - controlLocation[1]
    dockDragOverlay.move(sx, sy)
    if (parallelMode()) {
        if (!hitsControl(dock, rawX, rawY)) dock.setDragHidden(true)
        setParallelDropTarget(parallelDropCardAt(sx, sy))
        return
    }
    if (sy > scene.height - dp(72f)) {
        dockDragOverlay.setDropTarget(null, null)
        return
    }
    val dragged = byId(item.id)
    val inRail = if (style.railRight) sx > scene.width - railWidth() else sx < railWidth()
    if (inRail) {
        var candidateHit: AppWindow? = null
        var hitBounds: StageLayout.Bounds? = null
        for (candidate in windows) {
            if (candidate !== dragged && !candidate.closing && !slots.primaryCard(candidate.id)) {
                val b = target(slots.slotOf(candidate.id))
                if (sy >= b.top && sy <= b.bottom) {
                    candidateHit = candidate
                    hitBounds = b
                    break
                }
            }
        }
        val hit = candidateHit
        if (hit != null) {
            dockDragOverlay.setDropTarget(hitBounds, "加入 " + cardName(hit) + " 分组")
        } else if (dragged != null && slots.primaryCard(dragged.id) &&
            (slots.card(dragged.id)?.apps?.size ?: 0) > 1
        ) {
            val rl = if (style.railRight) scene.width - railWidth() + dp(8f) else dp(8f).toFloat()
            dockDragOverlay.setDropTarget(
                StageLayout.Bounds(rl, railTop(), rl + railWidth() - dp(16f), railBottom()), "移至侧栏",
            )
        } else {
            dockDragOverlay.setDropTarget(null, null)
        }
        return
    }
    val mainWindow = primary()
    if (mainWindow != null && (dragged == null || !slots.primaryCard(dragged.id))) {
        val label = if (slots.card(mainWindow.id)?.apps?.size == 1) {
            "与 " + cardName(mainWindow) + " 分屏"
        } else {
            "加入主分屏"
        }
        dockDragOverlay.setDropTarget(target(0), label)
    } else {
        dockDragOverlay.setDropTarget(null, null)
    }
}

internal fun StageActivity.endDockDrag(rawX: Float, rawY: Float, commit: Boolean) {
    if (!dockDragging) return
    val item = activeDockDragItem
    activeDockDragItem = null
    scene.getLocationOnScreen(controlLocation)
    val sx = rawX - controlLocation[0]
    val sy = rawY - controlLocation[1]
    if (parallelMode()) {
        val destination = if (commit && item != null) parallelDropCardAt(sx, sy) else null
        dock.setDragHidden(false)
        val geometry = parallelLayout(true)
        val insertion = ParallelSession.insertionSlot(destination ?: "")
        val drop = if (insertion >= 0) insertion else parallelTiles.indexOf(destination ?: "")
        val commitBounds = when {
            ParallelSession.ADD_NEW == destination -> parallelDropAddBounds()
            geometry == null || drop < 0 -> null
            else -> geometry.tile(drop)
        }
        dockDragging = false
        parallelDropSourceId = null
        setParallelDropTarget(null)
        syncParallelEdgeGesture()
        updateDockHold()
        if (destination == null || item == null) {
            dockDragOverlay.cancelBack()
            return
        }
        var source = byId(item.id)
        val added = source == null
        if (added) {
            if (dockCatalog.get(item.component!!) { refreshDock() }.unavailable) {
                dockDragOverlay.cancelBack()
                return
            }
            source = addTarget(AppTarget(item.component))
        }
        if (source == null) {
            dockDragOverlay.cancelBack()
            return
        }
        val card = slots.card(source.id)
        if (card == null || card.id == destination) {
            dockDragOverlay.cancelBack()
            return
        }
        dockDragOverlay.commitTo(commitBounds)
        setParallelControlsVisible(false)
        requestParallelSelection(source, destination, true, added)
        return
    }
    dock.setDragHidden(false)
    dockDragging = false
    updateDockHold()
    if (!commit || item == null || sy > scene.height - dp(72f)) {
        dockDragOverlay.cancelBack()
        return
    }
    var window = byId(item.id)
    if (item.id >= 0 && (dockCard(window) == null || !window!!.available)) {
        dockDragOverlay.cancelBack()
        return
    }
    val inRail = if (style.railRight) sx > scene.width - railWidth() else sx < railWidth()
    var destination = if (inRail) null else primary()
    var commitBounds = if (inRail) null else target(0)
    if (inRail) {
        for (candidate in windows) {
            if (candidate !== window && !candidate.closing && !slots.primaryCard(candidate.id)) {
                val bounds = target(slots.slotOf(candidate.id))
                if (sy >= bounds.top && sy <= bounds.bottom) {
                    destination = candidate
                    commitBounds = bounds
                    break
                }
            }
        }
    }
    val valid = if (inRail) {
        destination != null ||
            (window != null && slots.primaryCard(window.id) && (slots.card(window.id)?.apps?.size ?: 0) > 1)
    } else {
        destination != null && (window == null || !slots.primaryCard(window.id))
    }
    if (!valid) {
        dockDragOverlay.cancelBack()
        return
    }
    val added = window == null
    if (added) {
        if (dockCatalog.get(item.component!!) { refreshDock() }.unavailable) {
            dockDragOverlay.cancelBack()
            return
        }
        window = addTarget(AppTarget(item.component))
        if (window == null) {
            dockDragOverlay.cancelBack()
            return
        }
    }
    dockDragOverlay.commitTo(commitBounds)
    val dragged = window
    val targetWindow = destination
    val apply = Runnable {
        if (ending || paused || dragged.removed || dragged.closing ||
            targetWindow != null && (targetWindow.removed || targetWindow.closing)
        ) {
            return@Runnable
        }
        if (inRail) {
            if (targetWindow == null) slots.detach(dragged.id) else slots.moveMember(dragged.id, targetWindow.id)
        } else if (targetWindow != null && slots.primaryCard(targetWindow.id) &&
            !slots.primaryCard(dragged.id)
        ) {
            slots.moveMember(dragged.id, targetWindow.id)
        }
        if (added) pendingSelection = dragged.id
        groupChanged()
    }
    resumeRailCard(dragged, {
        if (targetWindow != null && slots.card(targetWindow.id) !== slots.card(dragged.id)) {
            resumeRailCard(targetWindow, apply, null)
        } else {
            apply.run()
        }
    }, null)
}

internal fun StageActivity.handleDockDrag(event: android.view.DragEvent): Boolean {
    val local = event.localState
    if (local !is StageDock.Drag || ending) return false
    val window = byId(local.id)
    if (parallelMode()) return handleParallelDockDrag(event, local, window)
    val action = event.action
    if (action == android.view.DragEvent.ACTION_DRAG_ENDED) {
        dockDragging = false
        updateDockHold()
        return true
    }
    if (paused || !dockShown || !presentation.showsDock()) return false
    if (action == android.view.DragEvent.ACTION_DRAG_STARTED) {
        dockDragging = true
        updateDockHold()
        return true
    }
    if (!dockDragging) return false
    if (action != android.view.DragEvent.ACTION_DROP) return true
    if (event.y > scene.height - dp(72f)) return false
    var window2 = window
    if (local.id >= 0 && (dockCard(window2) == null || !window2!!.available)) return false
    val added = window2 == null
    if (added) {
        if (dockCatalog.get(local.component!!) { refreshDock() }.unavailable) return false
        window2 = addTarget(AppTarget(local.component))
        if (window2 == null) return false
    }
    val dragged = window2
    val inRail = if (style.railRight) event.x > scene.width - railWidth() else event.x < railWidth()
    var destination = if (inRail) null else primary()
    if (inRail) {
        for (candidate in windows) {
            if (candidate !== dragged && !candidate.closing && !slots.primaryCard(candidate.id)) {
                val bounds = target(slots.slotOf(candidate.id))
                if (event.y >= bounds.top && event.y <= bounds.bottom) {
                    destination = candidate
                    break
                }
            }
        }
    }
    val targetWindow = destination
    val apply = Runnable {
        if (ending || paused || dragged.removed || dragged.closing ||
            targetWindow != null && (targetWindow.removed || targetWindow.closing)
        ) {
            return@Runnable
        }
        if (inRail) {
            if (targetWindow == null) slots.detach(dragged.id) else slots.moveMember(dragged.id, targetWindow.id)
        } else if (targetWindow != null && slots.primaryCard(targetWindow.id) &&
            !slots.primaryCard(dragged.id)
        ) {
            slots.moveMember(dragged.id, targetWindow.id)
        }
        if (added) pendingSelection = dragged.id
        groupChanged()
    }
    resumeRailCard(dragged, {
        if (targetWindow != null && slots.card(targetWindow.id) !== slots.card(dragged.id)) {
            resumeRailCard(targetWindow, apply, null)
        } else {
            apply.run()
        }
    }, null)
    return true
}

internal fun StageActivity.localLauncherActions(component: String?) {
    if (component != null) launcherActions(component)
}
