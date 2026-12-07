package cn.paperfly.workbench.stage.host

import android.view.View
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.stage.ParallelSession
import cn.paperfly.workbench.stage.StageDock
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.addTarget
import cn.paperfly.workbench.stage.host.byId
import cn.paperfly.workbench.stage.host.cardName
import cn.paperfly.workbench.stage.host.groupChanged
import cn.paperfly.workbench.stage.host.handleParallelDockDrag
import cn.paperfly.workbench.stage.host.hitsControl
import cn.paperfly.workbench.stage.host.parallelDropAddBounds
import cn.paperfly.workbench.stage.host.parallelDropCardAt
import cn.paperfly.workbench.stage.host.parallelLayout
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.railBottom
import cn.paperfly.workbench.stage.host.railTop
import cn.paperfly.workbench.stage.host.railWidth
import cn.paperfly.workbench.stage.host.requestParallelSelection
import cn.paperfly.workbench.stage.host.resumeRailCard
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.stage.host.setParallelDropTarget
import cn.paperfly.workbench.stage.host.syncParallelEdgeGesture
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.window.AppWindow

internal fun StageScreen.beginDockDrag(item: StageDock.Item, anchor: View, rawX: Float, rawY: Float): Boolean {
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
        parallelUi.dropSourceCardId = if (source == null) item.component else slots.card(source.id)?.id
    }
    dragIconSnapshot = item.icon
    dockDragOverlay.begin(sceneX, sceneY, if (parallelMode()) 10f else 16f)
    moveDockDrag(rawX, rawY)
    return true
}

internal fun StageScreen.moveDockDrag(rawX: Float, rawY: Float) {
    val item = activeDockDragItem ?: return
    if (!dockDragging) return
    scene.getLocationOnScreen(controlLocation)
    val sx = rawX - controlLocation[0]
    val sy = rawY - controlLocation[1]
    dockDragOverlay.move(sx, sy)
    if (parallelMode()) {
        if (!hitsControl(dock.view, rawX, rawY)) dock.setDragHidden(true)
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

internal fun StageScreen.endDockDrag(rawX: Float, rawY: Float, commit: Boolean) {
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
        parallelUi.dropSourceCardId = null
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

internal fun StageScreen.handleDockDrag(event: android.view.DragEvent): Boolean {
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
