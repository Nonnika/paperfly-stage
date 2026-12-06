package cn.paperfly.workbench.stage.host

import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.RemoteException
import android.os.SystemClock
import android.widget.Toast
import cn.paperfly.workbench.R
import cn.paperfly.workbench.MainActivity
import cn.paperfly.workbench.StageActivity
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.StageActivity.Companion.PORTRAIT_PROBE_INTERVAL_MS
import cn.paperfly.workbench.stage.window.LoadRequest
import cn.paperfly.workbench.bridge.BridgeState
import cn.paperfly.workbench.home.AppCatalog
import cn.paperfly.workbench.home.AppLaunchEntries
import cn.paperfly.workbench.live.LiveCanvasPolicy
import cn.paperfly.workbench.live.MemorySamplingPolicy
import cn.paperfly.workbench.stage.StagePresentation
import cn.paperfly.workbench.stage.host.addTarget
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.dismissDockInteraction
import cn.paperfly.workbench.stage.host.finishSplitPreview
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.loadAppIcon
import cn.paperfly.workbench.stage.host.loadDockRecents
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.parallelEdgeAvailable
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.renderMemory
import cn.paperfly.workbench.stage.host.resizeSurface
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.scheduleMemory
import cn.paperfly.workbench.stage.host.select
import cn.paperfly.workbench.stage.host.stopAnimation
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.updateDockHold
import cn.paperfly.workbench.stage.host.updateTitle

internal fun StageActivity.connect() {
    if (ending) return
    val connected = BridgeState.service()
    if (connected == null || (started && service!!.asBinder() != connected.asBinder())) {
        notice("服务已断开 · 返回 App 后重新激活")
        if (started) {
            Toast.makeText(this, "连接已断开，应用已交还系统，请重新激活", Toast.LENGTH_LONG).show()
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
        scene.post { if (started && !ending) AppCatalog.get(this).prewarm() }
        if (windows.isEmpty()) pickApp()
    }
}

internal fun StageActivity.scheduleLoads() {
    main.removeCallbacks(loadTick)
    if (!ending && !stopped && !stageSurfaceResumePending && loads.busy()) main.postDelayed(loadTick, 100)
}

internal fun StageActivity.advanceLoads() {
    if (ending || stopped || stageSurfaceResumePending) return
    val now = SystemClock.uptimeMillis()
    loads.expire(now)?.let { expired ->
        if (!expired.window.removed && expired.window.frames == 0) {
            expired.window.cover.showStatus("正在等待画面 · 点按查看")
            android.util.Log.w("WorkbenchLoad", "FRAME_TIMEOUT ${expired.window.component}")
            recoverFirstFrame(expired)
        }
    }
    if (!paused && !resizing && !externalPicker && activeDialog?.isShowing != true) {
        loads.next(now)?.start(windowLoadRunner())
    }
    scheduleLoads()
}

internal fun StageActivity.recoverFirstFrame(request: LoadRequest) {
    val window = request.window
    if (!request.reusedTask || window.activeSurface !== request.texture || !window.ready ||
        window.closing || window.display <= 0 || window.bufferEdge != 0 || paused || externalPicker ||
        activeDialog?.isShowing == true ||
        !LiveCanvasPolicy.needsTaskRevealTransition(Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT)
    ) {
        return
    }
    val remote = service ?: return
    val display = window.display
    worker.execute {
        try {
            if (remote.recoverLiveWindowFrame(display, session)) main.post { focusCurrent() }
        } catch (failure: RemoteException) {
            android.util.Log.w("WorkbenchLoad", "Unable to recover the first frame", failure)
        } catch (failure: RuntimeException) {
            android.util.Log.w("WorkbenchLoad", "Unable to recover the first frame", failure)
        }
    }
}

internal fun StageActivity.changed() {
    refreshDock()
    memoryGeneration++
    saveState()
    appPanel?.refresh()
    renderMemory()
    if (presentation.immersive() || layoutDirty) main.post { relayout() }
    scheduleMemory(MemorySamplingPolicy.Trigger.CHANGED, false)
    syncRailActivity()
}

internal fun StageActivity.leave() {
    if (ending) return
    ending = true
    release()
    finish()
}

internal fun StageActivity.returnHome() {
    if (ending) return
    startActivity(
        Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SHOW_HOME, true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    )
    leave()
    if (Build.VERSION.SDK_INT >= 34) {
        overrideActivityTransition(android.app.Activity.OVERRIDE_TRANSITION_CLOSE, android.R.anim.fade_in, android.R.anim.fade_out)
    } else {
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }
}

internal fun StageActivity.release() {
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

internal fun StageActivity.resumeStageUi() {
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

internal fun StageActivity.stageSurfaceBlocksInput(window: AppWindow): Boolean =
    stageSurfaceResumePending || stageSurfaceFailures.contains(window.display)

internal fun StageActivity.retryStageWindow(target: AppWindow) {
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

internal fun StageActivity.finishStageRetryTarget(retryTarget: AppWindow?) {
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

internal fun StageActivity.parkStageSurfaces() {
    stageReclaimPending = false
    stageReclaimRunning = false
    deferredStageSelection = null
    deferredStageSelectionAfter = null
    if (!StagePresentation.reclaimTasksAfterStop(ending, started, isChangingConfigurations) ||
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

internal fun StageActivity.snapshotStageTasks() {
    stageReclaimRunning = false
    if (!StagePresentation.reclaimTasksAfterStop(ending, started, isChangingConfigurations) ||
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

internal fun StageActivity.restoreStageSurfaces(retryTarget: AppWindow?, attempt: Int) {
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

internal fun StageActivity.reconcileStageTasks(retryTarget: AppWindow?, attempt: Int) {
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

internal fun StageActivity.packageChanged(packageName: String) {
    if (ending) return
    dockCatalog.invalidate()
    loadDockRecents()
    refreshDock()
    val packages = packageManager
    for (w in ArrayList(windows)) {
        if (w.packageName != packageName) continue
        val generation = ++w.metadataGeneration
        icons.execute {
            val info = AppLaunchEntries.find(packages, ComponentName.unflattenFromString(w.component))
            val readyToRetry = info != null
            val label = if (readyToRetry) {
                AppLaunchEntries.label(packages, info!!)
            } else {
                packageName + " · 暂不可用"
            }
            val title = label + if (w.additionalInstance) " · 新窗口" else ""
            val loadedIcon = if (readyToRetry) loadAppIcon(info!!) else null
            main.post {
                if (ending || w.removed || generation != w.metadataGeneration) return@post
                w.available = readyToRetry
                w.name = title
                w.chrome.name(title)
                w.cover.name(title)
                w.contentDescription = "应用窗口：$title"
                namingDefinition = null
                if (loadedIcon != null) {
                    w.badge.icon.setImageDrawable(loadedIcon)
                    w.cover.icon(loadedIcon)
                }
                if (!readyToRetry) {
                    w.cancelTouch()
                    w.load?.let { loads.cancel(it, SystemClock.uptimeMillis()) }
                    w.failed = true
                    w.ready = false
                    w.cover.showStatus("应用暂不可用 · 配置已保留")
                } else if (w.failed) {
                    retryWindow(w)
                }
                updateTitle()
                refreshDock()
                arrange(false)
            }
        }
    }
}

internal fun StageActivity.retryWindow(w: AppWindow) {
    if (ending || w.removed || w.activeSurface == null || w.retrying || !w.available) return
    val remote = service
    if (w.failed && w.display >= 0 && remote != null) {
        w.retrying = true
        val display = w.display
        worker.execute {
            var closed = false
            try {
                closed = "会话已结束" != remote.closeLiveWindow(display, session)
            } catch (ignored: Exception) {
            }
            val completed = closed
            main.post {
                w.retrying = false
                if (ending || w.removed) return@post
                if (!completed) {
                    w.cover.showStatus("连接中断 · 点按重试")
                    return@post
                }
                w.display = -1
                w.requested = false
                w.frames = 0
                if (w.canvasCommits.interactionDeferred()) {
                    // This is a fresh producer. Open it at the current layout instead of
                    // applying a frame condition that belonged to the released display.
                    w.canvasRevision++
                    w.canvasCommits.clear()
                    w.requestedCanvas = null
                    w.cover.showStatus("正在接续")
                    resizeSurface(w, false, presentation.workspaceFullscreen())
                    finishSplitPreview()
                }
                enqueueRetry(w)
            }
        }
    } else {
        enqueueRetry(w)
    }
}

internal fun StageActivity.enqueueRetry(w: AppWindow) {
    if (w.activeSurface == null || ending || w.removed || !w.available) return
    w.load?.let { loads.cancel(it, SystemClock.uptimeMillis()) }
    w.failed = false
    val request = LoadRequest(w, w.activeSurface!!)
    w.load = request
    loads.add(request)
    loads.prioritize(request)
    scheduleLoads()
}
