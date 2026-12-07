package cn.paperfly.workbench.stage.host

import android.view.View
import cn.paperfly.workbench.stage.ParallelLayout
import cn.paperfly.workbench.stage.ParallelLayoutPicker
import cn.paperfly.workbench.stage.ParallelSession
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.cancelPresentationTouches
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.inputTarget
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.release
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.window.AppWindow
import kotlin.math.min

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
    // Handle is Compose now; keep the last snap side unless it was never set.
    parallelTools.update(shown, parallelTools.snapRight.value, parallelTools.bottomInset.value, .92f)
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

internal fun StageScreen.loadParallelLayoutPrefs() {
    val prefs = host.getSharedPreferences("parallel_layout_prefs", android.content.Context.MODE_PRIVATE)
    for (count in 2..4) {
        val saved = ParallelLayout.Preset.byName(prefs.getString("layout_$count", null), count)
        if (saved != null) presentation.restoreParallelPreset(count, saved)
    }
}

internal fun StageScreen.showParallelPairLayout() {
    showParallelLayoutPicker(if (parallelMode() && dock.view.isShown) dock.parallelLayoutAnchor() else null)
}

internal fun StageScreen.showParallelLayoutPicker(anchor: View?) {
    showParallelLayoutPickerAt(
        if (anchor != null) android.graphics.Rect(anchor.left, anchor.top, anchor.right, anchor.bottom) else null,
    )
}

internal fun StageScreen.showParallelLayoutPickerAt(anchorBounds: android.graphics.Rect?) {
    val count = parallelTiles.size()
    if (!parallelMode() || count < 2 || count > 4) return
    val current = parallelLayout(false).preset()
    ParallelLayoutPicker.show(host, anchorBounds, count, current, { showWorkbenchDialog(it) }, { preset ->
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
