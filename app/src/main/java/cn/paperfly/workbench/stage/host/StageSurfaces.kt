package cn.paperfly.workbench.stage.host

import android.os.Build
import android.os.Bundle
import cn.paperfly.workbench.stage.StagePresentation
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.select
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.window.AppWindow

internal fun StageScreen.stageSurfaceBlocksInput(window: AppWindow): Boolean =
    stageSurfaceResumePending || stageSurfaceFailures.contains(window.display)

internal fun StageScreen.retryStageWindow(target: AppWindow) {
    if (stageSurfaceResumePending || stageReclaimRunning) return
    if (StagePresentation.parkBackgroundSurfaces(
            Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT,
        )
    ) {
        restoreStageSurfaces(target, 0)
    } else {
        reconcileStageTasks(target, 0)
    }
}

internal fun StageScreen.finishStageRetryTarget(retryTarget: AppWindow?) {
    if (retryTarget == null || retryTarget.removed || retryTarget.closing) return
    if (stageSurfaceFailures.contains(retryTarget.display)) {
        stageSurfaceFailures.remove(retryTarget.display)
        railActivity.forget(retryTarget.display)
        retryTarget.activityPaused = false
        retryTarget.clearRailFrame()
        retryTarget.failed = true
        retryTarget.ready = false
        if (!parallelMode() && !slots.primaryCard(retryTarget.id)) select(retryTarget) else retryWindow(retryTarget)
    } else if (!parallelMode() && !slots.primaryCard(retryTarget.id)) {
        select(retryTarget)
    } else {
        focusCurrent()
    }
}

internal fun StageScreen.parkStageSurfaces() {
    stageReclaimPending = false
    stageReclaimRunning = false
    deferredStageSelection = null
    deferredStageSelectionAfter = null
    if (!StagePresentation.reclaimTasksAfterStop(ending, started, host.isChangingConfigurations) ||
        service == null ||
        !StagePresentation.parkBackgroundSurfaces(Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT)
    ) {
        return
    }
    stageSurfacesParked = true
    ++stageSurfaceGeneration
    val remote = service!!
    worker.execute {
        try {
            val result = remote.setLiveStagePresented(false, session)
            if (!result.getBoolean("success")) {
                android.util.Log.w("WorkbenchScene", "Unable to park workspace surfaces")
            }
        } catch (error: Exception) {
            android.util.Log.w("WorkbenchScene", "Workspace surface park failed", error)
        }
    }
}

internal fun StageScreen.snapshotStageTasks() {
    stageReclaimRunning = false
    if (!StagePresentation.reclaimTasksAfterStop(ending, started, host.isChangingConfigurations) ||
        service == null
    ) {
        return
    }
    stageReclaimPending = true
    ++stageSurfaceGeneration
    val remote = service!!
    worker.execute {
        try {
            remote.reconcileLiveStage(true, session)
        } catch (error: Exception) {
            android.util.Log.w("WorkbenchScene", "Workspace task snapshot failed", error)
        } catch (error: LinkageError) {
            android.util.Log.w("WorkbenchScene", "Workspace task snapshot failed", error)
        }
    }
}

internal fun StageScreen.restoreStageSurfaces(retryTarget: AppWindow?, attempt: Int) {
    if (ending || stopped || service == null) return
    stageSurfacesParked = false
    stageSurfaceResumePending = true
    val generation = ++stageSurfaceGeneration
    val remote = service!!
    worker.execute {
        var result: Bundle
        try {
            result = remote.setLiveStagePresented(true, session)
        } catch (error: Exception) {
            android.util.Log.w("WorkbenchScene", "Workspace surface resume failed", error)
            result = Bundle()
        }
        val reply = result
        main.post {
            if (ending || stopped || generation != stageSurfaceGeneration || remote != service) return@post
            if (reply.getBoolean("hostPending") && attempt < 3) {
                main.postDelayed({
                    if (!ending && !stopped && generation == stageSurfaceGeneration) {
                        restoreStageSurfaces(retryTarget, attempt + 1)
                    }
                }, 120)
                return@post
            }
            stageSurfaceResumePending = false
            stageSurfaceFailures.clear()
            if (!reply.getBoolean("success")) {
                val displays = reply.getIntArray("failedDisplays")
                if (displays != null && displays.isNotEmpty()) {
                    for (display in displays) stageSurfaceFailures.add(display)
                } else {
                    for (window in windows) if (window.display > 0) stageSurfaceFailures.add(window.display)
                }
            }
            for (window in windows) {
                if (stageSurfaceFailures.contains(window.display)) {
                    window.cover.showStatus("画面未接续 · 点按重试")
                } else {
                    window.showFrame()
                }
            }
            resumeStageUi()
            val deferred = deferredStageSelection
            val deferredAfter = deferredStageSelectionAfter
            deferredStageSelection = null
            deferredStageSelectionAfter = null
            if (deferred != null && !deferred.removed && !deferred.closing) select(deferred, deferredAfter)
            finishStageRetryTarget(retryTarget)
        }
    }
}

internal fun StageScreen.reconcileStageTasks(retryTarget: AppWindow?, attempt: Int) {
    if (ending || stopped || service == null) return
    stageReclaimPending = false
    stageReclaimRunning = true
    val generation = ++stageSurfaceGeneration
    val remote = service!!
    worker.execute {
        var result: Bundle
        try {
            result = remote.reconcileLiveStage(false, session)
        } catch (error: Exception) {
            android.util.Log.w("WorkbenchScene", "Workspace task reconcile failed", error)
            result = Bundle()
        } catch (error: LinkageError) {
            android.util.Log.w("WorkbenchScene", "Workspace task reconcile failed", error)
            result = Bundle()
        }
        val reply = result
        main.post {
            if (ending || stopped || generation != stageSurfaceGeneration || remote != service) return@post
            stageReclaimRunning = false
            if (reply.getBoolean("hostPending") && attempt < 3) {
                main.postDelayed({
                    if (!ending && !stopped && generation == stageSurfaceGeneration) {
                        reconcileStageTasks(retryTarget, attempt + 1)
                    }
                }, 120)
                return@post
            }
            stageSurfaceFailures.clear()
            reply.getIntArray("failedDisplays")?.let { failed ->
                for (display in failed) stageSurfaceFailures.add(display)
            }
            for (window in windows) {
                if (stageSurfaceFailures.contains(window.display)) {
                    window.cover.showStatus("画面未接续 · 点按重试")
                } else {
                    window.showFrame()
                }
            }
            val reclaimed = reply.getIntArray("reclaimedDisplays")
            if (reclaimed != null && reclaimed.isNotEmpty()) {
                focusCurrent()
                syncRailActivity()
            }
            finishStageRetryTarget(retryTarget)
        }
    }
}
