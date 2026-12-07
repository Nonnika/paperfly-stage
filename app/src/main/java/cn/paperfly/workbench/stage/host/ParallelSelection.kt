package cn.paperfly.workbench.stage.host

import android.view.View
import cn.paperfly.workbench.stage.ParallelSession
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.StageScreen.ParallelSelection
import cn.paperfly.workbench.stage.host.addApp
import cn.paperfly.workbench.stage.host.applyAppearance
import cn.paperfly.workbench.stage.host.cardName
import cn.paperfly.workbench.stage.host.dockAppLabel
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.railNeedsResume
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.resumeRailCard
import cn.paperfly.workbench.stage.host.retryWindow
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.scheduleLoads
import cn.paperfly.workbench.stage.host.select
import cn.paperfly.workbench.stage.host.selectFromPicker
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon

internal fun StageScreen.showParallelSlotPicker(existing: AppWindow?, component: String?) {
    val incoming = if (existing != null) cardName(existing) else dockAppLabel(component!!)
    setParallelControlsVisible(false)
    parallelWindowControls.startSlotPick(
        incoming,
        onPick = { target: String ->
            previewParallelEdge(0f)
            if (existing != null) selectFromPicker(existing, target) else addApp(component!!, target)
        },
        onCancel = { previewParallelEdge(0f) },
    )
    previewParallelEdge(0f)
}

internal fun StageScreen.parallelWindowForCard(cardId: String): AppWindow? {
    for (w in windows) {
        val c = slots.card(w.id)
        if (c != null && c.id == cardId) return w
    }
    return null
}

internal fun StageScreen.showParallelTileMenu(cardId: String, anchor: View) {
    showParallelTileMenuAt(cardId, android.graphics.Rect(anchor.left, anchor.top, anchor.right, anchor.bottom))
}

internal fun StageScreen.showParallelTileMenuAt(cardId: String, anchorBounds: android.graphics.Rect) {
    val w = parallelWindowForCard(cardId) ?: return
    val title = cardName(w)
    val dialog = WorkbenchDialog(host, title, "格位操作", 300).anchoredTo(anchorBounds).panelSurface()
    dialog.row(WorkbenchIcon.Kind.FULLSCREEN, "放大查看", "切回工作台并聚焦此应用", false, false) {
        slots.select(w.id)
        applyAppearance(style, false)
    }
    dialog.row(WorkbenchIcon.Kind.SWITCH_MODE, "替换此格应用", "选择新应用放入当前格位", false, false) {
        pickApp(cardId)
    }
    if (parallelTiles.size() >= 2) {
        dialog.row(WorkbenchIcon.Kind.LAYOUT_GRID, "切换布局", "选择 2 / 3 / 4 窗排列方式", true, false) {
            showParallelLayoutPickerAt(anchorBounds)
        }
    }
    dialog.row(WorkbenchIcon.Kind.CLOSE, "关闭此窗口", "移出该应用，保留其他格位", false, true) {
        closeParallelCard(cardId)
    }
    showWorkbenchDialog(dialog)
}

internal fun StageScreen.parallelSlotNames(): List<String> {
    val names = ArrayList<String>()
    for (cardId in parallelTiles.visibleCardIds()) {
        var title = cardId
        for (w in windows) {
            if (slots.card(w.id)?.id == cardId) {
                title = cardName(w)
                break
            }
        }
        names.add(title)
    }
    return names
}

internal fun StageScreen.requestParallelSelection(w: AppWindow, targetCardId: String?) =
    requestParallelSelection(w, targetCardId, false, false)

internal fun StageScreen.requestParallelSelection(w: AppWindow, targetCardId: String?, drop: Boolean, addedForDrop: Boolean) {
    if (ending || w.removed || w.closing) return
    val selected = ParallelSelection(w, targetCardId, drop, addedForDrop)
    parallelSelection = selected
    resumeRailCard(w, {
        if (parallelSelection !== selected) return@resumeRailCard
        if (w.ready) {
            commitParallelSelection(selected)
            return@resumeRailCard
        }
        if (!drop && parallelTile(w) >= 0) {
            focusParallelWindow(w)
            applyParallelFrame()
            focusCurrent()
        }
        if (w.failed) {
            retryWindow(w)
            return@resumeRailCard
        }
        w.load?.let { loads.prioritize(it) }
        scheduleLoads()
        notice("正在打开 " + w.name)
    }, { if (parallelSelection === selected) parallelSelection = null })
}

internal fun StageScreen.failParallelSelection(w: AppWindow) {
    if (parallelSelection?.window !== w) return
    parallelSelection = null
    parallelUi.insertPreviewSlot = -1
    applyParallelResizePreview()
    notice("暂时无法打开 " + w.name)
}

internal fun StageScreen.commitParallelSelection(selected: ParallelSelection) {
    if (parallelSelection !== selected || !parallelMode()) return
    parallelSelection = null
    val w = selected.window
    if (w.removed || w.closing || !w.ready) return
    syncParallelTiles()
    val card = slots.card(w.id) ?: return
    if (selected.addedForDrop && ParallelSession.ADD_NEW != selected.targetCardId) {
        parallelTiles.conceal(card.id)
    }
    val revealed: Boolean
    if (selected.drop) {
        revealed = parallelTiles.drop(card.id, selected.targetCardId)
        parallelUi.insertPreviewSlot = -1
        if (!revealed) {
            applyParallelResizePreview()
            return
        }
    } else {
        revealed = parallelTiles.reveal(card.id, selected.targetCardId)
    }
    if (parallelTile(w) < 0) return
    focusParallelWindow(w)
    if (revealed) setParallelControlsVisible(false)
    if (revealed || layoutDirty) {
        liveReflow = true
        layoutDirty = true
        relayout(true)
    } else {
        applyParallelFrame()
    }
    focusCurrent()
    refreshDock()
    saveState()
    appPanel?.refresh()
    syncRailActivity()
}

internal fun StageScreen.parallelInputReady(w: AppWindow?): Boolean {
    return w != null && !w.removed && !w.closing && w.ready && w.display > 0 &&
        parallelTile(w) >= 0 && !railNeedsResume(w)
}
