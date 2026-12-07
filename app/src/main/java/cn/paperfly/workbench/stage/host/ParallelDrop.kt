package cn.paperfly.workbench.stage.host

import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.stage.ParallelEdgeDrop
import cn.paperfly.workbench.stage.ParallelLayout
import cn.paperfly.workbench.stage.ParallelSession
import cn.paperfly.workbench.stage.StageDock
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.addTarget
import cn.paperfly.workbench.stage.host.cardName
import cn.paperfly.workbench.stage.host.hitsControl
import cn.paperfly.workbench.stage.host.localLauncherActions
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.windowActions
import cn.paperfly.workbench.stage.window.AppWindow
import kotlin.math.max

internal fun StageScreen.updateParallelDropHighlight(geometry: ParallelLayout?) {
    val insertion = ParallelSession.insertionSlot(parallelUi.dropTargetCardId ?: "")
    val drop = if (insertion >= 0) insertion else parallelTiles.indexOf(parallelUi.dropTargetCardId ?: "")
    val dropBounds = when {
        ParallelSession.ADD_NEW == parallelUi.dropTargetCardId -> parallelDropAddBounds()
        geometry == null || drop < 0 -> null
        else -> geometry.tile(drop)
    }
    val addBounds = if (parallelUi.dropSourceCardId == null || insertion >= 0) null else parallelDropAddBounds()
    if (dockDragOverlay.isActive()) {
        parallelDividers.showDropTarget(null, null)
        parallelDividers.showAddTarget(null)
        dockDragOverlay.setDropTarget(dropBounds, parallelUi.dropLabel)
        dockDragOverlay.setAddTarget(if (ParallelSession.ADD_NEW == parallelUi.dropTargetCardId) null else addBounds)
    } else {
        parallelDividers.showDropTarget(if (geometry == null || drop < 0) null else geometry.tile(drop), parallelUi.dropLabel)
        parallelDividers.showAddTarget(addBounds)
    }
    parallelWindowControls.update(
        if (insertion >= 0) null else geometry,
        parallelTiles.visibleCardIds(), parallelSlotNames(),
        parallelMode() && presentation.parallelControlsVisible(), focusedParallelTile(),
    )
}

internal fun StageScreen.handleParallelDockDrag(
    event: android.view.DragEvent,
    drag: StageDock.Drag,
    sourceWindow: AppWindow?,
): Boolean {
    var source = sourceWindow
    when (event.action) {
        android.view.DragEvent.ACTION_DRAG_STARTED -> {
            dockDragging = true
            parallelUi.dropSourceCardId = if (source == null) drag.component else slots.card(source.id)?.id
            parallelUi.dropDebug = "START source=$parallelUi.dropSourceCardId size=${parallelTiles.size()}"
            host.getSharedPreferences("workspace", android.content.Context.MODE_PRIVATE).edit()
                .putString("parallel_drop_debug", parallelUi.dropDebug).apply()
            return true
        }
        android.view.DragEvent.ACTION_DRAG_LOCATION -> {
            markParallelDragTravel(event, drag)
            val locationTarget = parallelDropCardAt(event.x, event.y)
            parallelUi.dropDebug = "LOC x=${event.x} y=${event.y} source=$parallelUi.dropSourceCardId " +
                "size=${parallelTiles.size()} target=$locationTarget"
            setParallelDropTarget(locationTarget)
            return true
        }
        android.view.DragEvent.ACTION_DRAG_EXITED -> {
            drag.moved = true
            parallelUi.dropDebug = "EXIT source=$parallelUi.dropSourceCardId"
            setParallelDropTarget(null)
            return true
        }
        android.view.DragEvent.ACTION_DROP -> {
            markParallelDragTravel(event, drag)
            val destination = parallelDropCardAt(event.x, event.y)
            parallelUi.dropDebug = "DROP x=${event.x} y=${event.y} source=$parallelUi.dropSourceCardId " +
                "size=${parallelTiles.size()} target=$destination"
            if (destination == null) return false
            val added = source == null
            if (added) source = addTarget(AppTarget(drag.component!!))
            val current = source ?: return false
            val card = slots.card(current.id) ?: return false
            if (card.id == destination) return false
            setParallelControlsVisible(false)
            requestParallelSelection(current, destination, true, added)
            return true
        }
        android.view.DragEvent.ACTION_DRAG_ENDED -> {
            dockDragging = false
            activeDockDragItem = null
            dock.setDragHidden(false)
            dockDragOverlay.clearImmediate()
            host.getSharedPreferences("workspace", android.content.Context.MODE_PRIVATE).edit()
                .putString("parallel_drop_debug", "$parallelUi.dropDebug END result=${event.result}").apply()
            syncParallelEdgeGesture()
            parallelUi.dropSourceCardId = null
            setParallelDropTarget(null)
            if (!drag.moved && !event.result) {
                setParallelControlsVisible(false)
                if (source != null) windowActions(source) else localLauncherActions(drag.component)
            }
            return true
        }
    }
    return true
}

internal fun StageScreen.markParallelDragTravel(event: android.view.DragEvent, drag: StageDock.Drag) {
    if (drag.moved) return
    scene.getLocationOnScreen(controlLocation)
    val screenX = controlLocation[0] + event.x
    val screenY = controlLocation[1] + event.y
    if (!hitsControl(dock.view, screenX, screenY)) drag.moved = true
}

internal fun StageScreen.parallelDropCardAt(x: Float, y: Float): String? {
    if (lastFrameNanos != 0L || resizing) return null
    scene.getLocationOnScreen(controlLocation)
    val screenX = controlLocation[0] + x
    val screenY = controlLocation[1] + y
    if (!dock.isDragHidden() && hitsControl(dock.view, screenX, screenY)) {
        return null
    }
    // The Compose handle occupies the bottom-left corner when visible.
    if (parallelTools.visible.value) {
        val density = host.resources.displayMetrics.density
        val handleLeft = if (parallelTools.snapRight.value) scene.width - (40 + 12) * density else 12f * density
        val handleTop = scene.height - (40 + parallelTools.bottomInset.value) * density
        if (screenX >= handleLeft && screenX <= handleLeft + 40 * density &&
            screenY >= handleTop && screenY <= handleTop + 40 * density
        ) {
            return null
        }
    }
    val source = parallelUi.dropSourceCardId
    if (source != null && parallelTiles.indexOf(source) < 0 &&
        parallelTiles.size() < ParallelSession.MAX_VISIBLE
    ) {
        val edge = ParallelEdgeDrop.at(x, y, scene.width, scene.height, host.resources.displayMetrics.density)
        if (edge != null) {
            return ParallelSession.insertionTarget(
                ParallelEdgeDrop.slot(
                    edge, x, y, scene.width, scene.height,
                    parallelTiles.size() + 1, presentation.parallelPairAxis(),
                ),
            )
        }
    }
    val add = parallelDropAddBounds()
    if (add != null && x >= add.left && x < add.right && y >= add.top && y < add.bottom) {
        return ParallelSession.ADD_NEW
    }
    val geometry = parallelLayout(false)
    for (w in windows) {
        val card = slots.card(w.id) ?: continue
        val index = parallelTiles.indexOf(card.id)
        if (index < 0 || w.closing) continue
        val tile = geometry.tile(index)
        if (x >= tile.left && x < tile.right && y >= tile.top && y < tile.bottom) return card.id
    }
    return null
}

internal fun StageScreen.parallelDropAddBounds(): StageLayout.Bounds? {
    if (parallelUi.dropSourceCardId == null || parallelTiles.size() >= ParallelSession.MAX_VISIBLE ||
        scene.width == 0
    ) {
        return null
    }
    val width = dp(150f).toFloat()
    val height = dp(44f).toFloat()
    val bottom = max(height, (scene.height - dock.view.height - dp(12f)).toFloat())
    val center = scene.width / 2f
    return StageLayout.Bounds(center - width / 2, bottom - height, center + width / 2, bottom)
}

internal fun StageScreen.parallelDropLabelFor(cardId: String?): String? {
    if (cardId == null || cardId == parallelUi.dropSourceCardId) return null
    if (ParallelSession.isInsertionTarget(cardId)) return "边缘分屏"
    if (ParallelSession.ADD_NEW == cardId) return "添加新格"
    if (parallelTiles.indexOf(parallelUi.dropSourceCardId ?: "") >= 0) return "交换位置"
    for (w in windows) if (slots.card(w.id)?.id == cardId) return "替换 " + cardName(w)
    return "替换"
}

internal fun StageScreen.setParallelDropTarget(cardId: String?) {
    parallelUi.dropTargetCardId = cardId
    parallelUi.dropLabel = parallelDropLabelFor(cardId)
    parallelUi.insertPreviewSlot = when {
        ParallelSession.isInsertionTarget(cardId) -> ParallelSession.insertionSlot(cardId)
        parallelSelection?.drop == true -> parallelUi.insertPreviewSlot
        else -> -1
    }
    applyParallelResizePreview()
}
