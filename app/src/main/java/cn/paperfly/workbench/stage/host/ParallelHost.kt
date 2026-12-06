package cn.paperfly.workbench.stage.host

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.view.Choreographer
import android.view.View
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.stage.StageScreen.ParallelSelection
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.stage.ParallelEdgeDrop
import cn.paperfly.workbench.stage.ParallelLayout
import cn.paperfly.workbench.stage.ParallelLayout.Axis
import cn.paperfly.workbench.stage.ParallelLayoutPicker
import cn.paperfly.workbench.stage.ParallelSession
import cn.paperfly.workbench.stage.StageDock
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.host.addApp
import cn.paperfly.workbench.stage.host.addTarget
import cn.paperfly.workbench.stage.host.applyAppearance
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.cancelPresentationTouches
import cn.paperfly.workbench.stage.host.cardName
import cn.paperfly.workbench.stage.host.dockAppLabel
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.hitsControl
import cn.paperfly.workbench.stage.host.inputTarget
import cn.paperfly.workbench.stage.host.localLauncherActions
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.railNeedsResume
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.release
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.resumeRailCard
import cn.paperfly.workbench.stage.host.retryWindow
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.scheduleLoads
import cn.paperfly.workbench.stage.host.select
import cn.paperfly.workbench.stage.host.selectFromPicker
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.updateSplitDivider
import cn.paperfly.workbench.stage.host.windowActions
import cn.paperfly.workbench.stage.host.windowTarget
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import kotlin.math.max
import kotlin.math.min

internal fun StageScreen.showParallelSlotPicker(existing: AppWindow?, component: String?) {
    val incoming = if (existing != null) cardName(existing) else dockAppLabel(component!!)
    setParallelControlsVisible(false)
    parallelWindowControls.startSlotPick(incoming, { target ->
        previewParallelEdge(0f)
        if (existing != null) selectFromPicker(existing, target) else addApp(component!!, target)
    }, { previewParallelEdge(0f) })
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
    val w = parallelWindowForCard(cardId) ?: return
    val title = cardName(w)
    val dialog = WorkbenchDialog(host, title, "格位操作", 300).anchoredTo(anchor).panelSurface()
    dialog.row(WorkbenchIcon.Kind.FULLSCREEN, "放大查看", "切回工作台并聚焦此应用", false, false) {
        slots.select(w.id)
        applyAppearance(style, false)
    }
    dialog.row(WorkbenchIcon.Kind.SWITCH_MODE, "替换此格应用", "选择新应用放入当前格位", false, false) {
        pickApp(cardId)
    }
    if (parallelTiles.size() >= 2) {
        dialog.row(WorkbenchIcon.Kind.LAYOUT_GRID, "切换布局", "选择 2 / 3 / 4 窗排列方式", true, false) {
            showParallelLayoutPicker(anchor)
        }
    }
    dialog.row(WorkbenchIcon.Kind.CLOSE, "关闭此窗口", "移出该应用，保留其他格位", false, true) {
        closeParallelCard(cardId)
    }
    showWorkbenchDialog(dialog)
}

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

internal fun StageScreen.onParallelModeChanged() {
    parallelSelection = null
    parallelUi.dropTargetCardId = null
    parallelUi.dropSourceCardId = null
    parallelUi.insertPreviewSlot = -1
    parallelUi.focusedId = null
    parallelTiles.clear()
    if (parallelMode()) {
        syncParallelTiles()
        notice("轻点悬浮球打开 Dock，可拖动贴边")
    }
    keyboard.release(service, session)
    cancelPresentationTouches()
    railActivityFailed = false
    railActivity.setInteractive(parallelMode())
    focusCurrent()
    syncRailActivity()
}

internal fun StageScreen.focusedParallelCardId(): String? {
    val focus = parallelUi.focusedId
    val card = slots.card(focus ?: slots.primary())
    return parallelTiles.replacementTarget(card?.id)
}

internal fun StageScreen.focusedParallelTile(): Int = parallelTiles.indexOf(focusedParallelCardId() ?: "")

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

internal fun StageScreen.focusParallelWindow(w: AppWindow) {
    if (parallelUi.focusedId == w.id) return
    val previous = parallelUi.focusedId?.let { id -> windows.firstOrNull { it.id == id } } ?: inputTarget()
    keyboard.release(service, session)
    if (previous != null && previous !== w) previous.cancelTouch()
    parallelUi.focusedId = w.id
    refreshDock()
}

internal fun StageScreen.parallelMode(): Boolean = presentation.parallelMode()

internal fun StageScreen.syncParallelTiles() {
    parallelTiles.sync(slots.activeCardIds())
}

internal fun StageScreen.parallelTile(w: AppWindow): Int {
    val card = slots.card(w.id)
    val actual = if (card == null) -1 else parallelTiles.indexOf(card.id)
    val count = min(
        ParallelSession.MAX_VISIBLE,
        parallelTiles.size() + (if (parallelUi.insertPreviewSlot >= 0) 1 else 0),
    )
    return ParallelSession.displayedSlot(actual, parallelUi.insertPreviewSlot, count)
}

internal fun StageScreen.canResizeParallel(): Boolean {
    return parallelMode() && scene.width > 0 && !ending && !paused && !stopped && !externalPicker &&
        parallelUi.resizeAxis == null && !animating && !railGesture.tracking && !dockDragging &&
        activeDialog?.isShowing != true && !splitDivider.dragging()
}

internal fun StageScreen.beginParallelResize(axis: Axis): Boolean {
    if (!canResizeParallel()) return false
    for (i in windows.indices) windows[i].cancelTouch()
    parallelUi.resizeAxis = axis
    parallelUi.resizeCommitted = parallelLayout(false)
    parallelUi.resizePending = presentation.parallelFraction(axis)
    parallelUi.resizePreview = parallelUi.resizePending
    return true
}

internal fun StageScreen.displayedFraction(axis: Axis): Float =
    if (parallelUi.resizeAxis == axis) parallelUi.resizePreview else presentation.parallelFraction(axis)

internal fun StageScreen.displayedFractions(preview: Boolean, out: FloatArray = FloatArray(Axis.entries.size)): FloatArray {
    for (axis in Axis.entries) {
        out[axis.ordinal] =
            if (preview) displayedFraction(axis) else presentation.parallelFraction(axis)
    }
    return out
}

internal fun StageScreen.parallelLayout(preview: Boolean): ParallelLayout {
    val count = min(
        ParallelSession.MAX_VISIBLE,
        parallelTiles.size() + (if (parallelUi.insertPreviewSlot >= 0) 1 else 0),
    )
    return ParallelLayout(
        scene.width, scene.height, host.resources.displayMetrics.density, count,
        displayedFractions(preview, parallelFractionsScratch),
        presentation.parallelPairAxis(), presentation.parallelPreset(count),
    )
}

internal fun StageScreen.previewParallelResize(axis: Axis, coordinate: Float) {
    val committed = parallelUi.resizeCommitted ?: parallelLayout(false).also { parallelUi.resizeCommitted = it }
    val next = committed.constrainedFraction(axis, committed.fractionFor(axis, coordinate))
    if (next == parallelUi.resizePending) return
    parallelUi.resizePending = next
    if (parallelUi.resizeFramePending) return
    parallelUi.resizeFramePending = true
    Choreographer.getInstance().postFrameCallback(parallelResizeFrame)
}

internal fun StageScreen.applyParallelResizePreview() {
    val geometry = parallelLayout(true)
    for (i in windows.indices) {
        val w = windows[i]
        if (w.id == parallelUi.dragId || parallelTile(w) < 0) continue
        val pane = windowTarget(w, geometry) ?: continue
        if (w.x.value == pane.left.toDouble() && w.y.value == pane.top.toDouble() &&
            w.width.value == pane.width().toDouble() && w.height.value == pane.height().toDouble()
        ) {
            continue
        }
        w.x.snap(pane.left.toDouble())
        w.y.snap(pane.top.toDouble())
        w.width.snap(pane.width().toDouble())
        w.height.snap(pane.height().toDouble())
        applyParallelWindowPose(w)
    }
    updateParallelDividers(geometry)
}

internal fun StageScreen.stopParallelResizeFrame() {
    if (!parallelUi.resizeFramePending) return
    Choreographer.getInstance().removeFrameCallback(parallelResizeFrame)
    parallelUi.resizeFramePending = false
}

internal fun StageScreen.finishParallelResize(commit: Boolean) {
    stopParallelResizeFrame()
    parallelUi.resizeCommitted = null
    val axis = parallelUi.resizeAxis ?: return
    val saved = presentation.parallelFraction(axis)
    if (commit) {
        parallelUi.resizeAxis = null
        if (!applyParallelFraction(axis, parallelUi.resizePending, false) && parallelUi.resizePreview != saved) {
            applyParallelResizePreview()
        }
    } else if (parallelUi.resizePreview == saved) {
        parallelUi.resizeAxis = null
    } else {
        val animator = ValueAnimator.ofFloat(parallelUi.resizePreview, saved)
        animator.duration = 160
        animator.interpolator = android.view.animation.DecelerateInterpolator()
        animator.addUpdateListener {
            parallelUi.resizePreview = it.animatedValue as Float
            applyParallelResizePreview()
        }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                parallelUi.resizeReturn = null
                parallelUi.resizeAxis = null
            }
        })
        parallelUi.resizeReturn = animator
        animator.start()
    }
}

internal fun StageScreen.cancelParallelResize() {
    parallelDividers.cancel()
    parallelUi.resizeCommitted = null
    val animator = parallelUi.resizeReturn ?: return
    animator.cancel()
    applyParallelResizePreview()
}

internal fun StageScreen.applyParallelFraction(axis: Axis, fraction: Float, animate: Boolean): Boolean {
    if (!presentation.setParallelFraction(axis, fraction)) return false
    liveReflow = true
    layoutDirty = true
    relayout(animate)
    return true
}

internal fun StageScreen.applyParallelFrame() {
    val parallelZ = dp(4f).toFloat()
    for (i in windows.indices) {
        val w = windows[i]
        if (w.badge.visibility != View.INVISIBLE) w.badge.visibility = View.INVISIBLE
        if (w.chrome.visibility != View.GONE) w.chrome.visibility = View.GONE
        w.parallelHidden = parallelTile(w) < 0
        val nextA11y = if (w.parallelHidden) {
            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        } else {
            View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
        if (w.importantForAccessibility != nextA11y) w.importantForAccessibility = nextA11y
        if (w.id == parallelUi.dragId) {
            applyParallelWindowPose(w)
            continue
        }
        val hoverDim = dockDragging && parallelUi.dropTargetCardId != null &&
            !ParallelSession.isInsertionTarget(parallelUi.dropTargetCardId) &&
            ParallelSession.ADD_NEW != parallelUi.dropTargetCardId &&
            slots.card(w.id)?.id == parallelUi.dropTargetCardId
        val nextAlpha = if (w.parallelHidden) 0f else if (hoverDim) .82f else 1f
        if (w.alpha != nextAlpha) w.alpha = nextAlpha
        if (w.parallelHidden) {
            // TextureView keeps its attached buffer while another card occupies the tile.
            val parkedX = (-scene.width - w.canvasWidth).toFloat()
            if (w.translationX != parkedX) w.translationX = parkedX
            continue
        }
        if (w.translationZ != parallelZ) w.translationZ = parallelZ
        w.clearClipRect()
        applyParallelWindowPose(w)
    }
    updateParallelDividers(if (lastFrameNanos == 0L) parallelLayout(true) else null)
    updateSplitDivider()
}

internal fun StageScreen.applyParallelWindowPose(w: AppWindow) {
    if (w.width.value > 0 && w.height.value > 0) {
        w.pose.applyBounds(
            w, w.x.value.toFloat(), w.y.value.toFloat(),
            w.width.value.toFloat(), w.height.value.toFloat(), w.canvasWidth, w.canvasHeight,
        )
    }
    w.syncOutline(dp(10f).toFloat())
    w.specularRim.setIntensity(0.78f)
}

internal fun StageScreen.updateParallelDividers(geometry: ParallelLayout?) {
    updateParallelDropHighlight(geometry)
    parallelDividers.update(geometry, displayedFractions(true, parallelFractionsScratch))
}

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

internal fun StageScreen.parallelInputReady(w: AppWindow?): Boolean {
    return w != null && !w.removed && !w.closing && w.ready && w.display > 0 &&
        parallelTile(w) >= 0 && !railNeedsResume(w)
}

internal fun StageScreen.setParallelControlsVisible(visible: Boolean) {
    if (!presentation.setParallelControlsVisible(visible)) return
    refreshDock()
    updateParallelDropHighlight(if (lastFrameNanos == 0L) parallelLayout(true) else null)
    host.getSharedPreferences("workspace", android.content.Context.MODE_PRIVATE).edit()
        .putBoolean("live_parallel_controls_collapsed", !visible).apply()
}

internal fun StageScreen.toggleParallelEdge() {
    if (!parallelMode()) return
    presentation.toggleParallelEdge()
    if (presentation.parallelEdgeHidden()) {
        setParallelControlsVisible(false)
        notice("已隐藏触动条，从左侧中段向右滑唤出")
    } else {
        notice("已恢复左侧触动条")
    }
    previewParallelEdge(0f)
    syncParallelEdgeGesture()
    host.getSharedPreferences("workspace", android.content.Context.MODE_PRIVATE).edit()
        .putBoolean("live_parallel_edge_hidden", presentation.parallelEdgeHidden()).apply()
}

internal fun StageScreen.parallelEdgeAvailable(): Boolean = false

internal fun StageScreen.syncParallelEdgeGesture() {
    parallelEdgeGesture.cancel()
    parallelEdgeGesture.updateExclusion(false)
}

internal fun StageScreen.previewParallelEdge(progress: Float) {
    parallelEdgeProgress = 0f
    val shown = parallelMode() && !presentation.parallelControlsVisible() &&
        parallelUi.dragId == null && !parallelWindowControls.isPickingSlot()
    parallelTools.visibility = if (shown) View.VISIBLE else View.GONE
    parallelTools.alpha = .92f
}

internal fun StageScreen.setParallelPairAxis(axis: Int) {
    if (!parallelMode() || !presentation.setParallelPairAxis(axis)) return
    setParallelControlsVisible(false)
    cancelPresentationTouches()
    liveReflow = true
    layoutDirty = true
    relayout(true)
}

internal fun StageScreen.closeParallelCard(cardId: String) {
    for (w in ArrayList(windows)) if (slots.card(w.id)?.id == cardId) remove(w)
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
    if (!hitsControl(dock, screenX, screenY)) drag.moved = true
}

internal fun StageScreen.parallelDropCardAt(x: Float, y: Float): String? {
    if (lastFrameNanos != 0L || resizing) return null
    scene.getLocationOnScreen(controlLocation)
    val screenX = controlLocation[0] + x
    val screenY = controlLocation[1] + y
    if ((!dock.isDragHidden() && hitsControl(dock, screenX, screenY)) ||
        hitsControl(parallelTools, screenX, screenY)
    ) {
        return null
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
    val bottom = max(height, (scene.height - dock.height - dp(12f)).toFloat())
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

internal fun StageScreen.loadParallelLayoutPrefs() {
    val prefs = host.getSharedPreferences("parallel_layout_prefs", android.content.Context.MODE_PRIVATE)
    for (count in 2..4) {
        val saved = ParallelLayout.Preset.byName(prefs.getString("layout_$count", null), count)
        if (saved != null) presentation.restoreParallelPreset(count, saved)
    }
}

internal fun StageScreen.showParallelPairLayout() {
    showParallelLayoutPicker(if (parallelMode() && dock.isShown) dock.parallelLayoutAnchor() else null)
}

internal fun StageScreen.showParallelLayoutPicker(anchor: View?) {
    val count = parallelTiles.size()
    if (!parallelMode() || count < 2 || count > 4) return
    val current = parallelLayout(false).preset()
    ParallelLayoutPicker.show(host, anchor, count, current, { showWorkbenchDialog(it) }, { preset ->
        if (!parallelMode() || parallelTiles.size() != count) return@show
        host.getSharedPreferences("parallel_layout_prefs", android.content.Context.MODE_PRIVATE).edit()
            .putString("layout_$count", preset.name).apply()
        if (count == 2) {
            presentation.setParallelPairAxis(
                if (preset == ParallelLayout.Preset.PAIR_TOP_BOTTOM) {
                    ParallelLayout.PAIR_STACKED
                } else {
                    ParallelLayout.PAIR_SIDE_BY_SIDE
                },
            )
        }
        if (!presentation.setParallelPreset(count, preset)) return@show
        setParallelControlsVisible(false)
        liveReflow = true
        layoutDirty = true
        relayout(true)
    })
}
