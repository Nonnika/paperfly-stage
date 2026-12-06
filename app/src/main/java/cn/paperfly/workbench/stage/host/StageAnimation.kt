package cn.paperfly.workbench.stage.host

import android.view.Choreographer
import android.view.View
import android.widget.FrameLayout
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.StageMotion
import cn.paperfly.workbench.stage.StagePresentation
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.adaptFullscreenPrimary
import cn.paperfly.workbench.stage.host.applyParallelFrame
import cn.paperfly.workbench.stage.host.canvasSettling
import cn.paperfly.workbench.stage.host.computeCardBounds
import cn.paperfly.workbench.stage.host.finishFullscreenChrome
import cn.paperfly.workbench.stage.host.finishFullscreenContent
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.presentedRailBottom
import cn.paperfly.workbench.stage.host.presentedRailTop
import cn.paperfly.workbench.stage.host.previewing
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.railBottom
import cn.paperfly.workbench.stage.host.railTop
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.stepFullscreenChrome
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.target
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal fun StageScreen.startAnimation() {
    if (animating || ending) return
    portraitHint.hide()
    if (lastFrameNanos == 0L) animationFrames = 0
    animating = true
    Choreographer.getInstance().postFrameCallback(animation)
}

internal fun StageScreen.animateFrame(time: Long) {
    if (!animating || ending) return
    animating = false
    // A commit that stalls the first frame must not advance the spring by the whole stall:
    // the first frame after startAnimation only presents the current pose.
    val dt = if (lastFrameNanos == 0L) 0.0 else (time - lastFrameNanos) / 1e9
    lastFrameNanos = time
    val clampedDt = StageMotion.clampDt(dt)
    val decay = StageMotion.decayFor(clampedDt)
    var moving = false
    animationFrames++
    finishedWindows.clear()
    for (i in windows.indices) {
        val w = windows[i]
        var windowMoving = w.x.stepWithDecay(clampedDt, decay)
        windowMoving = w.y.stepWithDecay(clampedDt, decay) or windowMoving
        windowMoving = w.width.stepWithDecay(clampedDt, decay) or windowMoving
        windowMoving = w.height.stepWithDecay(clampedDt, decay) or windowMoving
        windowMoving = w.tilt.stepWithDecay(clampedDt, decay) or windowMoving
        val swiping = w.sweep.stepWithDecay(clampedDt, decay)
        windowMoving = swiping or windowMoving
        windowMoving = w.sweepY.stepWithDecay(clampedDt, decay) or windowMoving
        moving = moving or windowMoving
        if (w.railDragging && !windowMoving) w.railDragging = false
        if (w.closing && !swiping) finishedWindows.add(w)
    }
    moving = stepFullscreenChrome(dt) or moving
    if (!moving) finishFullscreenContent()
    applyFrame()
    if (finishedWindows.isNotEmpty()) {
        for (i in finishedWindows.indices) remove(finishedWindows[i])
        finishedWindows.clear()
    }
    if (moving) {
        startAnimation()
    } else if (!animating) {
        lastFrameNanos = 0
        if (!resizing && !canvasSettling()) liveReflow = false
        adaptFullscreenPrimary()
        if (parallelMode()) applyParallelFrame() else updateSplitDivider()
        saveState()
        syncRailActivity()
    }
}

internal fun StageScreen.stopAnimation() {
    animating = false
    lastFrameNanos = 0
    finishFullscreenChrome()
    Choreographer.getInstance().removeFrameCallback(animation)
}

internal fun StageScreen.applyFrame() {
    if (splitPreview != null || railGesture.tracking || windowDrag.windowId != null || parallelMode()) portraitHint.hide()
    if (parallelMode()) {
        applyParallelFrame()
        return
    }
    val frameLayout = layout()
    val railTop = presentedRailTop()
    val railBottom = presentedRailBottom()
    val horizon = (railTop + railBottom) / 2f
    val iconMode = iconRail()
    val immersive = presentation.immersive()
    val primaryId = slots.primary()
    val iconBadgeSize = if (iconMode) frameLayout.railBadgeSize().roundToInt() else dp(30f)
    val primaryRadiusPx = if (immersive) 0f else dp(18f).toFloat()
    val sideRadiusPx = dp(14f).toFloat()
    val badgeOffsetPx = dp(2f)
    val dp1 = dp(1f)
    val dp4 = dp(4f).toFloat()
    val dp12 = dp(12f).toFloat()
    val dp24 = dp(24f).toFloat()
    val dp40 = dp(40f).toFloat()
    val dp44 = dp(44f).toFloat()
    val dp50 = dp(50f).toFloat()
    for (i in windows.indices) {
        val w = windows[i]
        w.parallelHidden = false
        val card = slots.card(w.id) ?: continue
        val primaryCard = slots.primaryCard(w.id)
        val side = !primaryCard
        val iconCard = side && iconMode
        val sharedSplit = side && card.apps.size > 1 && !card.effectiveFreeform() && !iconCard
        val hasGroupBounds = card.apps.size > 1 && sharedSplit
        if (hasGroupBounds) computeCardBounds(card, groupBoundsScratch)
        val visible = true
        // INVISIBLE/GONE detaches a TextureView's SurfaceTexture. Icon-only rail cards keep
        // their live target attached and transparent while the badge remains interactive.
        var baseZ = if (primaryCard) {
            dp12 + dp24 * (card.placements[w.windowId]?.order ?: 0) / max(1, card.apps.size)
        } else {
            dp4
        }
        if (primaryId == w.id) baseZ = dp40
        if (w.railDragging) baseZ = dp44
        if (w.translationZ != baseZ) w.translationZ = baseZ
        val chromeVisible = primaryCard && card.effectiveFreeform()
        val nextChromeVisibility = if (chromeVisible) View.VISIBLE else View.GONE
        if (w.chrome.visibility != nextChromeVisibility) w.chrome.visibility = nextChromeVisibility
        if (chromeVisible) {
            w.chrome.position(
                (w.x.value + w.sweep.value).toFloat(),
                (w.y.value + w.sweepY.value).toFloat(),
                w.width.value.toFloat(), w.height.value.toFloat(),
                baseZ + dp1,
            )
        }
        val nextA11y = if (!iconCard && !(side && w.activityPaused)) {
            View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        } else {
            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        if (w.importantForAccessibility != nextA11y) w.importantForAccessibility = nextA11y
        var width = w.width.value.toFloat()
        var height = w.height.value.toFloat()
        if (width <= 0 || height <= 0) continue
        var x = (w.x.value + w.sweep.value).toFloat()
        var y = (w.y.value + w.sweepY.value).toFloat()
        if (card.id == fullscreenContentCard && !previewing(w)) {
            // The pane follows the layout spring. Its live image still has the aspect ratio
            // of the last committed buffer until the new one is presented.
            val contentScale = min(width / w.canvasWidth, height / w.canvasHeight)
            val fittedW = w.canvasWidth * contentScale
            val fittedH = w.canvasHeight * contentScale
            x += (width - fittedW) / 2f
            y += (height - fittedH) / 2f
            width = fittedW
            height = fittedH
        }
        if (previewing(w)) {
            w.pose.applyBounds(w, x, y, width, height, w.canvasWidth, w.canvasHeight)
        } else if (sharedSplit && hasGroupBounds) {
            val gw = groupBoundsScratch[2] - groupBoundsScratch[0]
            val pivotX = if (style.railRight) groupBoundsScratch[2] else groupBoundsScratch[0]
            w.pose.applyWindow(
                w, x, y, width, height, w.canvasWidth, w.canvasHeight, w.tilt.value.toFloat(),
                horizon, gw, pivotX,
            )
        } else {
            w.pose.applyWindow(
                w, x, y, width, height, w.canvasWidth, w.canvasHeight,
                w.tilt.value.toFloat(), horizon,
            )
        }
        w.syncOutline(if (side) sideRadiusPx else primaryRadiusPx)
        w.specularRim.setIntensity(if (immersive && primaryCard) 0f else if (side) 0.72f else 1f)
        val settledSide = side && !w.railDragging && abs(w.width.value - w.width.target) < 1
        if (settledSide) {
            val scaleY = height / w.canvasHeight
            val top = max(0, min(w.canvasWidth, ceil((railTop - y) / scaleY).toInt()))
            val bottom = max(top, min(w.canvasHeight, floor((railBottom - y) / scaleY).toInt()))
            w.setClipRect(0, top, w.canvasWidth, bottom)
        } else {
            w.clearClipRect()
        }
        val alpha = if (w.railDragging) {
            1f
        } else {
            1f - min(.96f, abs(w.sweep.value).toFloat() / max(dp40, w.width.value.toFloat() + dp50))
        }
        val nextAlpha = StagePresentation.previewAlpha(alpha, visible, iconCard, side && w.activityPaused)
        if (w.alpha != nextAlpha) w.alpha = nextAlpha
        w.badge.setPausedDescription(StagePresentation.describesRailPause(visible, side, iconCard, w.activityPaused))
        val nextBadgeAlpha = if (iconCard) alpha else (alpha * min(1f, abs(w.tilt.value).toFloat() / StageLayout.SIDE_YAW))
        if (w.badge.alpha != nextBadgeAlpha) w.badge.alpha = nextBadgeAlpha
        val representative = slots.representative(w.id) == w.id
        val split = card.apps.size > 1
        val badgeLayout = w.badge.layoutParams as FrameLayout.LayoutParams
        if (badgeLayout.width != iconBadgeSize || badgeLayout.height != iconBadgeSize) {
            badgeLayout.width = iconBadgeSize
            badgeLayout.height = iconBadgeSize
            w.badge.layoutParams = badgeLayout
        }
        var badgeX: Float
        var badgeY: Float
        if (iconCard && split) {
            val badgeBounds = frameLayout.target(slots.slotOf(w.id), railGesture.offset)
            badgeX = badgeBounds.left + (badgeBounds.width() - iconBadgeSize) / 2
            badgeY = badgeBounds.top + (badgeBounds.height() - iconBadgeSize) / 2
        } else {
            if (split && hasGroupBounds) {
                val scale = width / w.canvasWidth
                val scaleY = height / w.canvasHeight
                w.badgeAnchor[0] = (groupBoundsScratch[0] - x) / scale
                w.badgeAnchor[1] = (groupBoundsScratch[3] - y) / scaleY
                if (w.badge.alpha != alpha) w.badge.alpha = alpha
            } else {
                w.badgeAnchor[0] = if (iconCard) w.canvasWidth / 2f else 0f
                w.badgeAnchor[1] = if (iconCard) w.canvasHeight / 2f else w.canvasHeight.toFloat()
            }
            w.matrix.mapPoints(w.badgeAnchor)
            badgeX = w.left + w.badgeAnchor[0] + badgeOffsetPx
            badgeY = w.top + w.badgeAnchor[1] - iconBadgeSize
            if (iconCard) {
                badgeX = w.left + w.badgeAnchor[0] - iconBadgeSize / 2f
                badgeY = w.top + w.badgeAnchor[1] - iconBadgeSize / 2f
            }
        }
        val nextBadgeVisibility =
            if (representative && side && badgeY >= railTop && badgeY + iconBadgeSize <= railBottom) {
                View.VISIBLE
            } else {
                View.INVISIBLE
            }
        if (w.badge.visibility != nextBadgeVisibility) w.badge.visibility = nextBadgeVisibility
        if (w.badge.translationX != badgeX) w.badge.translationX = badgeX
        if (w.badge.translationY != badgeY) w.badge.translationY = badgeY
    }
    parallelDividers.showDropTarget(null, null)
    parallelDividers.showAddTarget(null)
    parallelDividers.update(null, .5f, .5f, .5f)
    parallelWindowControls.update(null, emptyList(), emptyList(), false, -1)
    updateSplitDivider()
}
