package cn.paperfly.workbench.stage.host

import android.os.SystemClock
import android.widget.Toast
import cn.paperfly.workbench.bridge.BridgeState
import cn.paperfly.workbench.home.data.AppCatalog
import cn.paperfly.workbench.live.MemorySamplingPolicy
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.StageScreen.Companion.PORTRAIT_PROBE_INTERVAL_MS
import cn.paperfly.workbench.stage.host.addTarget
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.dismissDockInteraction
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.loadDockRecents
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.parallelEdgeAvailable
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.renderMemory
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.scheduleMemory
import cn.paperfly.workbench.stage.host.stopAnimation
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.updateDockHold

internal fun StageScreen.connect() {
    if (ending) return
    val connected = BridgeState.service()
    val current = service
    if (connected == null || (started && current != null && current.asBinder() != connected.asBinder())) {
        notice("服务已断开 · 返回 App 后重新激活")
        if (started) {
            Toast.makeText(host, "连接已断开，应用已交还系统，请重新激活", Toast.LENGTH_LONG).show()
            leave()
        }
        return
    }
    service = connected
    val currentDraft = draft ?: return
    if (!started && scene.width == 0) {
        scene.post { connect() }
        return
    }
    if (!started) {
        started = true
        restoring = true
        try {
            initial?.forEach { addTarget(it) }
        } finally {
            restoring = false
        }
        loadDockRecents()
        arrange(false)
        changed()
        scene.post { if (started && !ending) AppCatalog.get(host).prewarm() }
        if (windows.isEmpty()) pickApp()
    }
}

internal fun StageScreen.changed() {
    refreshDock()
    memoryGeneration++
    saveState()
    appPanel?.refresh()
    renderMemory()
    if (presentation.immersive() || layoutDirty) main.post { relayout() }
    scheduleMemory(MemorySamplingPolicy.Trigger.CHANGED, false)
    syncRailActivity()
}

/**
 * Tears the scene down.
 *
 * The Activity stays alive because it also hosts the home screen, so ending the scene always has to
 * ask the host to show home again; otherwise a helper disconnect would leave a frozen scene on
 * screen (the old two-Activity build got that for free from `finish()`).
 */

/**
 * Tears the scene down.
 *
 * The Activity stays alive because it also hosts the home screen, so ending the scene always has to
 * ask the host to show home again; otherwise a helper disconnect would leave a frozen scene on
 * screen (the old two-Activity build got that for free from `finish()`).
 */
internal fun StageScreen.leave() {
    if (ending) return
    ending = true
    release()
    released = true
    screenHost?.onStageLeave()
}

/** Goes back to the home screen of the same Activity. */

/** Goes back to the home screen of the same Activity. */
internal fun StageScreen.returnHome() {
    if (ending) {
        screenHost?.onStageLeave()
        return
    }
    leave()
}

internal fun StageScreen.release() {
    dismissDockInteraction()
    main.removeCallbacks(portraitTick)
    portraitHint.hide()
    railActivity.invalidate()
    keyboard.release(service, session)
    stopAnimation()
    main.removeCallbacks(armRailDrag)
    loads.clear(SystemClock.uptimeMillis())
    main.removeCallbacks(loadTick)
    main.removeCallbacks(memoryTick)
    saveState()
    activeDialog?.let { if (it.isShowing) it.dismiss() }
    for (w in windows) w.cancelTouch()
    val remote = service
    if (remote != null && !worker.isShutdown) {
        worker.execute {
            try {
                remote.closeLiveStage(session)
            } catch (ignored: Exception) {
            }
        }
    }
}

internal fun StageScreen.resumeStageUi() {
    if (paused || ending) return
    main.removeCallbacks(portraitTick)
    main.postDelayed(portraitTick, PORTRAIT_PROBE_INTERVAL_MS)
    updateDockHold()
    if (!imagePicking) externalPicker = false
    parallelEdgeGesture.updateExclusion(parallelEdgeAvailable())
    if (started) {
        if (!animating) {
            liveReflow = false
            arrange(false)
        }
        main.post { focusCurrent() }
        scheduleLoads()
        scheduleMemory(MemorySamplingPolicy.Trigger.OPEN, false)
        loadDockRecents()
        syncRailActivity()
    }
}
