package cn.paperfly.workbench.stage.host

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.view.Choreographer
import android.view.View
import cn.paperfly.workbench.stage.ParallelLayout
import cn.paperfly.workbench.stage.ParallelLayout.Axis
import cn.paperfly.workbench.stage.ParallelSession
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.updateSplitDivider
import cn.paperfly.workbench.stage.host.windowTarget
import cn.paperfly.workbench.stage.window.AppWindow
import kotlin.math.min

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
