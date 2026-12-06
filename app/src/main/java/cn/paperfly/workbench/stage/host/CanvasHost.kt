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

