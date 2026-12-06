package cn.paperfly.workbench.stage.host

import android.os.Build
import android.os.Bundle
import android.os.RemoteException
import android.widget.Toast
import cn.paperfly.workbench.IWorkbenchService
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.stage.window.CanvasUpdate
import cn.paperfly.workbench.stage.StageScreen.Companion.INTERACTION_FRAME_GRACE_MS
import cn.paperfly.workbench.stage.StageScreen.Companion.LEGACY_FULLSCREEN_PREVIEW_GRACE_MS
import cn.paperfly.workbench.live.LiveCanvasArea
import cn.paperfly.workbench.live.LiveCanvasPolicy
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceLibrary.PortraitChoice
import cn.paperfly.workbench.stage.CanvasSize
import cn.paperfly.workbench.stage.ParallelLayout
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.WindowCanvasPolicy
import cn.paperfly.workbench.stage.host.applyFrame
import cn.paperfly.workbench.stage.host.applyParallelWindowPose
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.canvasLayout
import cn.paperfly.workbench.stage.host.changed
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.layout
import cn.paperfly.workbench.stage.host.parallelLayout
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.parallelTile
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.stopAnimation
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.updateSplitDivider
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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
            legacyFullscreenReversed = w.fullscreenPreview != null,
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

internal fun StageScreen.resizeSurface(w: AppWindow, preserveDensity: Boolean, fullscreenCanvas: Boolean): Boolean =
    resizeSurface(w, preserveDensity, fullscreenCanvas, false)

internal fun StageScreen.resizeSurface(
    w: AppWindow,
    preserveDensity: Boolean,
    fullscreenCanvas: Boolean,
    deferFallback: Boolean,
): Boolean {
    // Only the primary card fills the scene in workspace fullscreen and adapts its canvas;
    // side cards keep their existing canvas and only letterbox inside the rail slot.
    val card = slots.card(w.id) ?: return false
    val tile = if (parallelMode()) parallelTiles.indexOf(card.id) else -1
    // A new open may need a canvas before a hidden parallel card can be shown.
    if (parallelMode() && tile < 0 && (w.qualityChosen || w.failed)) return false
    val canvas = if (tile >= 0) layout() else canvasLayout(fullscreenCanvas && slots.primaryCard(w.id))
    val cardCanvas = if (tile >= 0) parallelLayout(false).tile(tile) else canvas.canvasTarget(0, 0f)
    if (!w.failed || w.display >= 0) ensureCanvasQuality(w, cardCanvas)
    val pane = if (tile >= 0) {
        ParallelLayout.member(
            cardCanvas, memberIndex(w, card), card, dp(ParallelLayout.MEMBER_GUTTER_DP.toFloat()).toFloat(),
        )
    } else {
        memberInCard(w, card, canvas, cardCanvas)
    }
    val nativePixels = nativePixelCanvas(w)
    val paneWidth = max(1, if (nativePixels) floor(pane.width()).toInt() else pane.width().roundToInt())
    val paneHeight = max(1, if (nativePixels) floor(pane.height()).toInt() else pane.height().roundToInt())
    val cardWidth = max(1, if (nativePixels) floor(cardCanvas.width()).toInt() else cardCanvas.width().roundToInt())
    val cardHeight = max(1, if (nativePixels) floor(cardCanvas.height()).toInt() else cardCanvas.height().roundToInt())
    val displayDensity = host.resources.displayMetrics.densityDpi
    val portraitSize = if (!parallelMode() && w.portraitChoice == PortraitChoice.PORTRAIT) {
        w.portraitLayout.canvas(pane, displayDensity, nativePixels)
    } else {
        null
    }
    var size = portraitSize ?: if (nativePixels) {
        CanvasSize.nativePaneWithin(paneWidth, paneHeight, displayDensity, cardWidth, cardHeight)
    } else {
        CanvasSize.paneWithin(paneWidth, paneHeight, displayDensity, cardWidth, cardHeight)
    }
    val nativeBounds = host.windowManager.maximumWindowMetrics.bounds
    size = WindowCanvasPolicy.resolve(
        Build.MANUFACTURER, w.component, size,
        nativeBounds.width(), nativeBounds.height(), host.resources.displayMetrics.densityDpi,
    )
    val prior = w.requestedCanvas
    val previousWidth = if (prior == null) w.canvasWidth else prior.width
    val previousHeight = if (prior == null) w.canvasHeight else prior.height
    val previousDensity = if (prior == null) w.canvasDensity else prior.density
    val previousPortrait = if (prior == null) w.portraitCanvas else prior.portraitCompatibility
    if (preserveDensity && w.ready && w.bufferEdge > 0 && previousPortrait == size.portraitCompatibility) {
        size = size.preservingDensityOnExpansion(previousWidth, previousHeight, previousDensity)
    }
    val changed = !size.matches(previousWidth, previousHeight, previousDensity, previousPortrait)
    if (!changed && w.layoutParams != null) return false
    if (w.display < 0) {
        if (w.requested) {
            w.reflowAfterOpen = true
            return false
        }
        w.requestedCanvas = null
        w.applyCanvasSize(size)
    } else if (w.ready && (w.bufferEdge > 0 || deferFallback || prior != null ||
            tile >= 0 && preserveDensity || size.portraitCompatibility != previousPortrait)
    ) {
        w.canvasRevision++
        w.canvasCommits.clear()
        w.requestedCanvas = size
    } else if (preserveDensity) {
        w.requestedCanvas = size
    } else {
        w.applyCanvasSize(size)
    }
    return changed
}

internal fun StageScreen.memberInCard(
    w: AppWindow,
    card: WorkspaceCard,
    geometry: StageLayout,
    bounds: StageLayout.Bounds,
): StageLayout.Bounds {
    val placement = card.placements[w.windowId]
    return if (card.effectiveFreeform() && placement != null) {
        geometry.freeMember(bounds, placement)
    } else {
        geometry.member(bounds, memberIndex(w, card), card.weights, card.axis)
    }
}

internal fun StageScreen.memberBounds(w: AppWindow, cardBounds: StageLayout.Bounds): StageLayout.Bounds {
    var card = slots.card(w.id) ?: return cardBounds
    if (previewing(w)) card = splitPreview ?: card
    val placement = card.placements[w.windowId]
    if (card.effectiveFreeform() && placement != null) return layout().freeMember(cardBounds, placement)
    if (card.apps.size > 1) {
        val canvas = canvasLayout()
        val reference = canvas.canvasTarget(0, 0f)
        val member = canvas.member(reference, memberIndex(w, card), card.weights, card.axis)
        return if (presentation.workspaceFullscreen() && slots.primaryCard(w.id)) {
            StageLayout.mapMemberFill(cardBounds, reference, member)
        } else {
            StageLayout.mapMember(cardBounds, reference, member)
        }
    }
    return layout().member(cardBounds, memberIndex(w, card), card.weights, card.axis)
}

internal fun StageScreen.previewing(w: AppWindow): Boolean = slots.primaryCard(w.id) && sameSplitPreview(slots.card(w.id))

internal fun StageScreen.previewingMember(w: AppWindow): Boolean {
    if (!previewing(w)) return false
    if (w.requestedCanvas != null) return true
    val card = slots.card(w.id) ?: return false
    val preview = splitPreview ?: return false
    val index = memberIndex(w, card)
    if (index < 0 || index >= card.weights.size || index >= preview.weights.size) return false
    return abs(preview.weights[index] - card.weights[index]) > 1e-5f
}

internal fun StageScreen.sameSplitPreview(card: WorkspaceCard?): Boolean {
    val preview = splitPreview ?: return false
    return card != null && !card.effectiveFreeform() && preview.id == card.id &&
        preview.axis == card.axis && preview.apps == card.apps
}

internal fun StageScreen.memberIndex(w: AppWindow, card: WorkspaceCard): Int {
    for (i in card.apps.indices) if (card.apps[i].id == w.windowId) return i
    return 0
}

internal fun StageScreen.windowTarget(w: AppWindow): StageLayout.Bounds? = windowTarget(w, null)

internal fun StageScreen.ensureCanvasQuality(w: AppWindow, cardCanvas: StageLayout.Bounds) {
    if (w.qualityChosen) return
    val displayDensity = host.resources.displayMetrics.densityDpi
    val cardWidth = max(1, floor(cardCanvas.width()).toInt())
    val cardHeight = max(1, floor(cardCanvas.height()).toInt())
    val nativeFull = CanvasSize.nativePaneWithin(cardWidth, cardHeight, displayDensity, cardWidth, cardHeight)
    val legacyFull = CanvasSize.paneWithin(cardWidth, cardHeight, displayDensity, cardWidth, cardHeight)
    val bounds = host.windowManager.maximumWindowMetrics.bounds
    val stable = LiveCanvasPolicy.stableCanvasAllowed(
        Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT, w.packageName,
    )
    val edge = CanvasSize.stableBufferEdge(
        bounds.width(), bounds.height(), host.resources.displayMetrics.density, slots.size(), style,
    )
    var nativeCost = if (stable) (edge * edge).toLong() else (nativeFull.width * nativeFull.height).toLong()
    var legacyCost = if (stable) {
        (LiveCanvasArea.BUFFER_EDGE * LiveCanvasArea.BUFFER_EDGE).toLong()
    } else {
        (legacyFull.width * legacyFull.height).toLong()
    }
    if (WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, w.component)) {
        nativeCost = (bounds.width() * bounds.height()).toLong()
        legacyCost = nativeCost
    }
    w.nativePixels = canvasBudget.reserve(w.id, nativeCost, legacyCost)
    w.plannedBufferEdge = if (stable) {
        if (w.nativePixels) edge else LiveCanvasArea.BUFFER_EDGE
    } else {
        0
    }
    w.qualityChosen = true
}

internal fun StageScreen.nativePixelCanvas(w: AppWindow): Boolean = w.qualityChosen && w.nativePixels

internal fun StageScreen.presentCanvas(pane: StageLayout.Bounds, w: AppWindow, fill: Boolean): StageLayout.Bounds {
    if (w.portraitCanvas) {
        return StageLayout.fitPortraitCanvas(pane, w.canvasWidth, w.canvasHeight, nativePixelCanvas(w))
    }
    if (nativePixelCanvas(w) && StageLayout.fitsAtNativeScale(pane, w.canvasWidth, w.canvasHeight)) {
        return StageLayout.fitCanvasAtNativeScale(pane, w.canvasWidth, w.canvasHeight)
    }
    return if (fill) pane else StageLayout.fitCanvas(pane, w.canvasWidth, w.canvasHeight)
}

internal fun StageScreen.windowTarget(w: AppWindow, tiles: ParallelLayout?): StageLayout.Bounds? {
    if (tiles != null) {
        val index = parallelTile(w)
        if (index >= 0) {
            val card = slots.card(w.id) ?: return null
            val pane = ParallelLayout.member(
                tiles.tile(index), memberIndex(w, card), card,
                dp(ParallelLayout.MEMBER_GUTTER_DP.toFloat()).toFloat(),
            )
            return if (WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, w.component)) {
                StageLayout.fitCanvas(pane, w.canvasWidth, w.canvasHeight)
            } else {
                presentCanvas(pane, w, true)
            }
        }
    }
    val pane = memberBounds(w, target(slots.slotOf(w.id)))
    if (previewingMember(w)) {
        return if (w.portraitCanvas) {
            StageLayout.fitPortraitCanvas(pane, w.canvasWidth, w.canvasHeight, nativePixelCanvas(w))
        } else {
            pane
        }
    }
    val card = slots.card(w.id) ?: return pane
    val fill = slots.primaryCard(w.id) && !card.effectiveFreeform() &&
        !WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, w.component) &&
        (presentation.workspaceFullscreen() && !w.fullscreenCanvasFailed ||
            w.requestedCanvas != null && card.id == fullscreenContentCard)
    return presentCanvas(pane, w, fill)
}

internal fun StageScreen.canvasSettling(): Boolean {
    for (w in windows) {
        if ((!parallelMode() || parallelTile(w) >= 0) &&
            (w.fullscreenPreview != null ||
                w.requestedCanvas != null && !w.canvasCommits.interactionDeferred())
        ) {
            return true
        }
    }
    return false
}

internal fun StageScreen.finishSplitPreview() {
    if (!splitCommitting || resizing || splitDivider.dragging()) return
    for (w in windows) if (w.requestedCanvas != null && previewing(w)) return
    splitCommitting = false
    if (splitPreview != null) {
        splitPreview = null
        arrange(true)
    }
}

internal fun StageScreen.computeCardBounds(card: WorkspaceCard, out: FloatArray) {
    var left = Float.POSITIVE_INFINITY
    var top = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var bottom = Float.NEGATIVE_INFINITY
    for (i in windows.indices) {
        val member = windows[i]
        if (slots.card(member.id) !== card) continue
        val x = (member.x.value + member.sweep.value).toFloat()
        val y = (member.y.value + member.sweepY.value).toFloat()
        left = min(left, x)
        top = min(top, y)
        right = max(right, (x + member.width.value).toFloat())
        bottom = max(bottom, (y + member.height.value).toFloat())
    }
    out[0] = left
    out[1] = top
    out[2] = right
    out[3] = bottom
}

internal fun StageScreen.currentCardBounds(w: AppWindow): StageLayout.Bounds {
    val card = slots.card(w.id)
        ?: return StageLayout.Bounds(
            Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY,
        )
    computeCardBounds(card, groupBoundsScratch)
    return StageLayout.Bounds(groupBoundsScratch[0], groupBoundsScratch[1], groupBoundsScratch[2], groupBoundsScratch[3])
}

internal fun StageScreen.cardMembers(w: AppWindow): List<AppWindow> {
    val result = ArrayList<AppWindow>()
    val card = slots.card(w.id) ?: return result
    for (member in windows) if (slots.card(member.id) === card) result.add(member)
    return result
}

internal fun StageScreen.cardName(w: AppWindow): String {
    val card = slots.card(w.id) ?: return w.name
    val snapshot = draft?.snapshot()
    if (namingDefinition !== snapshot || namingCount != windows.size) {
        namingDefinition = snapshot
        namingCount = windows.size
        cardNames.clear()
        snapshot?.cards?.forEach { item ->
            val names = ArrayList<String>()
            for (app in item.apps) {
                for (member in windows) if (member.windowId == app.id) names.add(member.name)
            }
            cardNames[item.id] = android.text.TextUtils.join(" + ", names)
        }
    }
    return cardNames[card.id] ?: w.name
}
