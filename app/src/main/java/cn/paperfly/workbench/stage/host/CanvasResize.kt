package cn.paperfly.workbench.stage.host

import android.os.Bundle
import android.os.RemoteException
import android.widget.Toast
import cn.paperfly.workbench.IWorkbenchService
import cn.paperfly.workbench.stage.CanvasSize
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.StageScreen.Companion.INTERACTION_FRAME_GRACE_MS
import cn.paperfly.workbench.stage.StageScreen.Companion.LEGACY_FULLSCREEN_PREVIEW_GRACE_MS
import cn.paperfly.workbench.stage.host.applyFrame
import cn.paperfly.workbench.stage.host.applyParallelWindowPose
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.layout
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.parallelTile
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.stopAnimation
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.updateSplitDivider
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.stage.window.CanvasUpdate

internal fun StageScreen.resizeCanvas(
    size: CanvasSize,
    animate: Boolean,
    fullscreenCanvas: Boolean,
    primaryOnly: Boolean,
    selectedWindows: List<AppWindow>? = null,
) {
    val liveSplit = splitPreview != null
    val keepLive = liveSplit || liveReflow || animate || parallelMode()
    val wholeScene = !primaryOnly && selectedWindows == null
    val fullscreenToggle = applyingFullscreenLayout
    val alignFullscreenCanvas = primaryOnly || fullscreenToggle || selectedWindows != null
    val parallelTransition = parallelUi.layoutChanged
    if (wholeScene) {
        parallelUi.layoutChanged = false
        for (w in ArrayList(windows)) if (w.closing) remove(w)
    }
    val oldWidth = logicalWidth
    val oldHeight = logicalHeight
    val oldDensity = density
    logicalWidth = size.width
    logicalHeight = size.height
    density = size.density
    if (wholeScene) {
        railGesture.tracking = false
        railGesture.cardId = null
        if (!liveReflow && !animate) stopAnimation()
    }
    val changedWindows = ArrayList<AppWindow>()
    for (w in windows) {
        if (primaryOnly && (!slots.primaryCard(w.id) || w.closing)) continue
        if (selectedWindows != null && !selectedWindows.contains(w)) continue
        if (!animate || !w.railDragging) {
            w.sweep.snap(0.0)
            w.sweepY.snap(0.0)
            w.railDragging = false
        }
        if (resizeSurface(w, liveReflow, fullscreenCanvas, alignFullscreenCanvas)) {
            w.cancelTouch()
            changedWindows.add(w)
        }
    }
    val remote = service
    if (remote == null || windows.isEmpty()) {
        splitPreview = null
        return
    }
    // Card removal and rail reflow need new positions, but usually leave every app canvas
    // unchanged. Keep their live frames visible and avoid even a no-op resize request.
    val updates = ArrayList<CanvasUpdate>()
    for (w in changedWindows) {
        if (w.display < 0) continue
        val update = CanvasUpdate(
            w, parallelTransition, fullscreenToggle,
            splitResizing = splitCommitting && previewing(w),
            previewing = previewing(w),
            parallelMode = parallelMode(),
            legacyFullscreenReversed = w.fullscreenPreviewBitmap != null,
        )
        if (update.legacyFullscreen) w.retainFullscreenFrame(update) else w.clearFullscreenPreview()
        if (update.fullscreenFrame && w.bufferEdge == 0) {
            // Let the display's resize traversal see the new buffer size while the View
            // still represents the last consumed frame.
            w.activeSurface?.setDefaultBufferSize(update.size.width, update.size.height)
        }
        w.inputResize = update
        updates.add(update)
    }
    if (updates.isEmpty()) {
        if (!splitCommitting) splitPreview = null
        return
    }
    resizing = true
    val generation = ++canvasGeneration
    for (w in changedWindows) {
        if (w.ready && !keepLive && !fullscreenToggle) w.cover.showStatus("正在调整窗口")
    }
    worker.execute {
        var success = true
        for (update in updates) {
            var resized: Bundle
            try {
                resized = resizeLiveCanvas(remote, update)
            } catch (error: Exception) {
                resized = Bundle.EMPTY
            }
            success = resized.getBoolean("success") && success
            val response = resized
            main.post { canvasResized(update, response, alignFullscreenCanvas) }
        }
        val allSucceeded = success
        main.post {
            if (ending || generation != canvasGeneration) return@post
            resizing = false
            if (!allSucceeded) {
                if (!fullscreenToggle) {
                    logicalWidth = oldWidth
                    logicalHeight = oldHeight
                    density = oldDensity
                    for (update in updates) {
                        if (update.window.requestedCanvas === update.size) update.window.requestedCanvas = null
                    }
                    if (wholeScene) for (w in windows) if (w.bufferEdge == 0) resizeSurface(w, false, false)
                }
                Toast.makeText(
                    host,
                    if (fullscreenToggle) "部分应用未能调整窗口尺寸" else "应用方向调整失败，请退出后重新进入",
                    Toast.LENGTH_LONG,
                ).show()
            }
            for (w in windows) w.showFrame()
            arrange((liveReflow || animate) && (!fullscreenToggle || !paused && !stopped))
            saveState()
            focusCurrent()
            finishSplitPreview()
            syncRailActivity()
        }
    }
}

internal fun StageScreen.resizeLiveCanvas(remote: IWorkbenchService, update: CanvasUpdate): Bundle {
    val size = update.size
    if (update.legacyFullscreen) {
        try {
            return remote.resizeLiveWindowForFullscreen(update.display, size.width, size.height, size.density, session)
        } catch (ignored: RemoteException) {
            // A helper retained from a previous build can still handle an ordinary resize.
        }
    }
    return remote.resizeLiveWindow(update.display, size.width, size.height, size.density, session)
}

internal fun StageScreen.canvasResized(update: CanvasUpdate, resized: Bundle, alignFullscreenCanvas: Boolean) {
    val w = update.window
    if (!ending && !w.removed && w.display == update.display) {
        if (resized.getBoolean("resumed")) {
            w.resumeRailFrameForResize(resized.getLong("frameAfterNanos", System.nanoTime()))
            w.pauseFrameGate.resizeResumed(update.frames, w.frames)
            railActivity.resumed(update.display)
            w.activityPaused = false
            railActivityFailed = false
            applyFrame()
            main.post { syncRailActivity() }
        }
        if (update.revision == w.canvasRevision) {
            val success = resized.getBoolean("success")
            if (success && (w.bufferEdge > 0 || update.fullscreenFrame)) {
                val frameAfter = resized.getLong("frameAfterNanos")
                w.canvasCommits.add(update.size, frameAfter)
                w.commitCanvasFrame()
                if (w.fullscreenPreviewUpdate === update) {
                    w.fullscreenPreviewAfter =
                        (if (frameAfter > 0) frameAfter else System.nanoTime()) + update.previewSettleMs * 1_000_000L
                    w.revealFullscreenFrame()
                    main.postDelayed({
                        if (w.fullscreenPreviewUpdate === update) w.clearFullscreenPreview()
                    }, update.previewSettleMs + LEGACY_FULLSCREEN_PREVIEW_GRACE_MS)
                }
                if (update.deferInteraction && w.requestedCanvas === update.size) {
                    main.postDelayed({ deferCanvasInteraction(update) }, INTERACTION_FRAME_GRACE_MS)
                }
            } else if (w.requestedCanvas === update.size) {
                if (success && w.bufferEdge == 0 && !update.fullscreenFrame) {
                    if (alignFullscreenCanvas) {
                        w.layoutCanvas(update.size)
                        applyFrame()
                    } else {
                        w.applyCanvasSize(update.size)
                    }
                    if (parallelMode() && parallelTile(w) >= 0) {
                        w.layout(w.left, w.top, w.left + w.canvasWidth, w.top + w.canvasHeight)
                        applyParallelWindowPose(w)
                    }
                }
                if (update.fullscreenFrame) {
                    w.fullscreenCanvasFailed = true
                    w.sizeRenderTarget()
                }
                w.requestedCanvas = null
                if (w.fullscreenPreviewUpdate === update) w.clearFullscreenPreview()
            }
        }
    }
    if (w.inputResize === update && (!update.fullscreenFrame || w.requestedCanvas !== update.size)) {
        w.inputResize = null
    }
}

internal fun StageScreen.deferCanvasInteraction(update: CanvasUpdate) {
    val w = update.window
    if (ending || w.removed || w.display != update.display || w.canvasRevision != update.revision ||
        w.requestedCanvas !== update.size
    ) {
        return
    }
    if (w.canvasCommits.deferInteraction()) {
        if (w.inputResize === update) w.inputResize = null
        val transition = when {
            update.fullscreenFrame -> "FULLSCREEN"
            update.splitResize -> "SPLIT"
            else -> "PARALLEL"
        }
        android.util.Log.i(
            "WorkbenchScene", "${transition}_FRAME_DEFERRED display=${update.display} revision=${update.revision}",
        )
        updateSplitDivider()
        syncRailActivity()
    }
}
