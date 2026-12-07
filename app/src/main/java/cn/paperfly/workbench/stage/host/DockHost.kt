package cn.paperfly.workbench.stage.host

import android.content.ComponentName
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import cn.paperfly.workbench.R
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.window.AppWindow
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

internal fun StageScreen.refreshDock() {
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

internal fun StageScreen.dockAppItem(entry: DockModel.Entry): StageDock.Item {
    val w = byId(entry.id)
    val asset = if (w == null) dockCatalog.get(entry.component!!) { refreshDock() } else null
    val focus = if (parallelMode()) inputTarget() else null
    val tile = if (w == null) -1 else parallelTile(w)
    val members = if (tile < 0) 0 else slots.card(w!!.id)?.apps?.size ?: 0
    val selected = if (parallelMode()) w != null && w === focus else w != null && slots.primary() == w.id
    return StageDock.Item(
        entry.key, entry.id, entry.component,
        if (w == null) asset!!.name else w.name,
        if (w == null) asset!!.icon else w.icon,
        selected, entry.section,
        if (w == null) !asset!!.unavailable else w.available,
        tile + 1, members,
    )
}

internal fun StageScreen.dockAppLabel(component: String): String = dockCatalog.get(component) { refreshDock() }.name

internal fun StageScreen.recentAppsForPicker(): MutableList<String> {
    val recent = ArrayList<String>()
    draft?.snapshot()?.options?.recentApps?.let { recent.addAll(it) }
    recent.addAll(recentDockApps)
    return recent
}

internal fun StageScreen.updateDockHold() {
    dockVisibility.hold(
        paused || dockDragging || dock.pressing() || dockPopover.isShowing() ||
            splitDivider.dragging() || activeDialog?.isShowing == true,
    )
}

internal fun StageScreen.dismissDockInteraction() {
    dock.cancelPress()
    dockPopover.dismiss()
    dockDragging = false
    activeDockDragItem = null
    dock.setDragHidden(false)
    dockDragOverlay.clearImmediate()
    updateDockHold()
}

internal fun StageScreen.dockVisibilityChanged(visible: Boolean) {
    dockShown = visible
    refreshDock()
    arrange(true)
}

internal fun StageScreen.loadDockRecents() {
    if (ending || service == null) return
    dockRecents.load({ apps ->
        if (ending) return@load
        recentDockApps.clear()
        for (app in apps) {
            if (AppTarget(app).packageName != host.packageName) recentDockApps.add(app)
        }
        refreshDock()
        (activeDialog as? AppPanel)?.refreshRecents()
    }, { })
}

internal fun StageScreen.updateOptions(options: WorkspaceOptions) {
    val currentDraft = draft ?: return
    if (ending || options == currentDraft.snapshot().options) return
    currentDraft.options(options)
    refreshDock()
    queueWorkspaceSave()
}

internal fun StageScreen.dockCard(window: AppWindow?): WorkspaceCard? =
    if (window == null || window.closing || window.removed) null else slots.card(window.id)

internal fun StageScreen.withDockWindow(id: Int, action: Consumer<AppWindow>) {
    val w = byId(id)
    if (!ending && dockCard(w) != null) action.accept(w!!)
}


/** Reveal pill click: bring the Dock back. */
internal fun StageScreen.revealDock() {
    dockVisibility.reveal()
}

/** Dock pills for the parallel-mode controls (Compose layer entry points). */
internal fun StageScreen.openDockParallelLayout() {
    if (!parallelMode()) return
    if (parallelTiles.size() >= 2) showParallelLayoutPicker(dock.parallelLayoutAnchor()) else windowMenu()
}

internal fun StageScreen.exitDockParallel() {
    if (!parallelMode()) return
    applyAppearance(style, false)
}

internal fun StageScreen.openDockParallelMenu() {
    if (!parallelMode()) return
    windowMenu()
}
