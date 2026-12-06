package cn.paperfly.workbench.stage.host

import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.windowTarget

internal fun StageScreen.beginParallelTileDrag(cardId: String, rawX: Float, rawY: Float) {
    val w = parallelWindowForCard(cardId)
    if (w == null || !parallelMode() || resizing || scene.width == 0) return
    for (item in windows) item.cancelTouch()
    val geometry = parallelLayout(false)
    val origin = windowTarget(w, geometry) ?: return
    parallelUi.dragId = w.id
    parallelUi.dragCardId = cardId
    parallelUi.dragStartX = rawX
    parallelUi.dragStartY = rawY
    parallelUi.dragOrigin = origin
    parallelUi.dropSourceCardId = cardId
    dockDragging = true
    setParallelControlsVisible(false)
    w.translationZ = dp(52f).toFloat()
    w.alpha = .94f
    moveParallelTileDrag(rawX, rawY)
}

internal fun StageScreen.moveParallelTileDrag(rawX: Float, rawY: Float) {
    val w = parallelUi.dragId?.let { id -> windows.firstOrNull { it.id == id } } ?: return
    val origin = parallelUi.dragOrigin ?: return
    val scale = .92f
    val scaledW = origin.width() * scale
    val scaledH = origin.height() * scale
    val insetX = (origin.width() - scaledW) / 2f
    val insetY = (origin.height() - scaledH) / 2f
    val dx = rawX - parallelUi.dragStartX
    val dy = rawY - parallelUi.dragStartY
    w.x.snap((origin.left + insetX + dx).toDouble())
    w.y.snap((origin.top + insetY + dy).toDouble())
    w.width.snap(scaledW.toDouble())
    w.height.snap(scaledH.toDouble())
    applyParallelWindowPose(w)
    scene.getLocationOnScreen(controlLocation)
    val sx = rawX - controlLocation[0]
    val sy = rawY - controlLocation[1]
    var target = parallelDropCardAt(sx, sy)
    if (target != null && target == parallelUi.dragCardId) target = null
    setParallelDropTarget(target)
}

internal fun StageScreen.endParallelTileDrag(rawX: Float, rawY: Float, commit: Boolean) {
    val w = parallelUi.dragId
    val sourceCardId = parallelUi.dragCardId
    val destination = parallelUi.dropTargetCardId
    parallelUi.dragId = null
    parallelUi.dragCardId = null
    parallelUi.dragOrigin = null
    parallelUi.dropSourceCardId = null
    dockDragging = false
    activeDockDragItem = null
    dock.setDragHidden(false)
    dockDragOverlay.clearImmediate()
    setParallelDropTarget(null)
    parallelUi.dragId?.let { id -> windows.firstOrNull { it.id == id } }?.alpha = 1f
    if (commit && sourceCardId != null && destination != null && destination != sourceCardId &&
        parallelTiles.place(sourceCardId, destination)
    ) {
        liveReflow = true
        layoutDirty = true
        relayout(true)
        return
    }
    arrange(true)
}
