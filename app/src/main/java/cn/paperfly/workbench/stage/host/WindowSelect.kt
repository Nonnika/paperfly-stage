package cn.paperfly.workbench.stage.host

import android.os.SystemClock
import android.widget.Toast
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.cardName
import cn.paperfly.workbench.stage.host.changed
import cn.paperfly.workbench.stage.host.finishSplitPreview
import cn.paperfly.workbench.stage.host.focusInputTarget
import cn.paperfly.workbench.stage.host.focusPicker
import cn.paperfly.workbench.stage.host.focusedParallelCardId
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.railNeedsResume
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.release
import cn.paperfly.workbench.stage.host.requestParallelSelection
import cn.paperfly.workbench.stage.host.resumeRailCard
import cn.paperfly.workbench.stage.host.retryStageWindow
import cn.paperfly.workbench.stage.host.retryWindow
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.scheduleLoads
import cn.paperfly.workbench.stage.host.stageSurfaceBlocksInput
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.window.AppWindow

internal fun StageScreen.select(w: AppWindow) = select(w, null)

internal fun StageScreen.select(w: AppWindow, after: Runnable?) {
    if (ending || w.removed || w.closing) return
    if (stageSurfaceBlocksInput(w)) {
        if (stageSurfaceResumePending) {
            deferredStageSelection = w
            deferredStageSelectionAfter = after
        } else {
            retryStageWindow(w)
        }
        return
    }
    if (parallelMode()) {
        requestParallelSelection(w, focusedParallelCardId())
        return
    }
    resumeRailCard(w, { if (!parallelMode()) selectNow(w, after) }, null)
}

internal fun StageScreen.selectNow(w: AppWindow, after: Runnable?) {
    if (ending || w.removed || w.closing) return
    keyboard.release(service, session)
    draft?.options(draft!!.snapshot().options.remember(w.component))
    if (!w.ready) {
        saveState()
        arrange(true)
        refreshDock()
        pendingSelection = w.id
        if (w.failed) {
            retryWindow(w)
            return
        }
        w.load?.let { loads.prioritize(it) }
        scheduleLoads()
        notice("正在打开 " + w.name)
        syncRailActivity()
        return
    }
    pendingSelection = -1
    for (other in windows) other.cancelTouch()
    val wasPrimary = slots.primaryCard(w.id)
    val selected = slots.select(w.id)
    if (selected) {
        presentation.deferPrimaryCanvas(wasPrimary)
        arrange(true)
        if (!wasPrimary) finishSplitPreview()
        android.util.Log.i(
            "WorkbenchScene", "SELECT id=${w.id} display=${w.display} at=${SystemClock.uptimeMillis()}",
        )
    }
    focusCurrent()
    updateTitle()
    refreshDock()
    saveState()
    appPanel?.refresh()
    after?.run()
    syncRailActivity()
}

internal fun StageScreen.notice(message: String) {
    if (!ending) Toast.makeText(host, message, Toast.LENGTH_SHORT).show()
}

internal fun StageScreen.updateTitle() {
    for (w in windows) if (w.id == slots.primary()) chrome.toolbarName(cardName(w))
}

internal fun StageScreen.remove(w: AppWindow) {
    if (w.removed) return
    if (parallelSelection?.window === w) parallelSelection = null
    if (parallelUi.focusedId == w.id) {
        keyboard.release(service, session)
        parallelUi.focusedId = null
    }
    val previousPrimary = slots.primary()
    stageSurfaceFailures.remove(w.display)
    if (deferredStageSelection === w) {
        deferredStageSelection = null
        deferredStageSelectionAfter = null
    }
    railActivity.invalidate()
    railActivity.forget(w.display)
    railActivityFailed = false
    liveReflow = true
    w.clearRailFrame()
    w.removed = true
    w.load?.let { loads.cancel(it, SystemClock.uptimeMillis()) }
    w.cancelTouch()
    canvasBudget.release(w.id)
    windows.remove(w)
    slots.remove(w.id)
    layoutDirty = true
    scene.removeView(w)
    scene.removeView(w.badge)
    scene.removeView(w.chrome)
    if (pendingSelection == w.id) pendingSelection = -1
    if (railGesture.cardId == w.id) {
        railGesture.cardId = null
        railGesture.tracking = false
    }
    val remote = service
    if (remote != null && w.display >= 0) {
        worker.execute {
            try {
                remote.closeLiveWindow(w.display, session)
            } catch (ignored: Exception) {
            } finally {
                main.post { focusCurrent() }
            }
        }
    }
    val promoted = primary()
    arrange(true)
    if (promoted != null && promoted.id != previousPrimary && railNeedsResume(promoted)) {
        resumeRailCard(promoted, { focusCurrent() }, null)
    } else {
        focusCurrent()
    }
    changed()
}

internal fun StageScreen.focusCurrent() {
    if (ending || externalPicker || paused || stopped || stageSurfaceResumePending) return
    if (activeDialog?.isShowing == true) focusPicker() else focusInputTarget()
}
