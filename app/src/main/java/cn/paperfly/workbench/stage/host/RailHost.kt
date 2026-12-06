package cn.paperfly.workbench.stage.host

import android.os.Bundle
import android.view.MotionEvent
import cn.paperfly.workbench.StageActivity
import cn.paperfly.workbench.StageActivity.AppWindow
import cn.paperfly.workbench.StageActivity.Companion.active
import cn.paperfly.workbench.stage.RailActivityPolicy
import cn.paperfly.workbench.stage.RailGesture
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.host.adaptFullscreenPrimary
import cn.paperfly.workbench.stage.host.applyFrame
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.canvasSettling
import cn.paperfly.workbench.stage.host.cardMembers
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.groupChanged
import cn.paperfly.workbench.stage.host.layout
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.sideTilt
import cn.paperfly.workbench.stage.host.startAnimation
import kotlin.math.sign

internal fun StageActivity.railCard(w: AppWindow?): RailActivityPolicy.Card? {
    val card = w?.let { slots.card(it.id) } ?: return null
    val members = cardMembers(w)
    val displays = IntArray(members.size)
    var count = 0
    var ready = true
    var pauseReady = true
    for (member in members) {
        ready = ready && member.ready && !member.removed && !member.closing && member.display > 0
        pauseReady = pauseReady && member.requestedCanvas == null && !member.railPreviewUnavailable &&
            member.pauseFrameGate.pauseReady(member.frames)
        if (member.display > 0) displays[count++] = member.display
    }
    val cardReady = ready && count == members.size
    return RailActivityPolicy.Card(
        card.id, slots.primaryCard(w.id), cardReady, cardReady && pauseReady,
        displays.copyOf(count),
    )
}

internal fun StageActivity.railNeedsResume(w: AppWindow?): Boolean {
    val card = w?.let { slots.card(it.id) } ?: return false
    for (member in windows) {
        if (slots.card(member.id) === card && railActivity.inactive(member.display)) return true
    }
    return false
}

internal fun StageActivity.railCards(): List<RailActivityPolicy.Card> {
    val result = ArrayList<RailActivityPolicy.Card>()
    for (i in 0 until slots.size()) {
        for (w in windows) {
            if (slots.slotOf(w.id) == i && slots.representative(w.id) == w.id) {
                railCard(w)?.let { result.add(it) }
            }
        }
    }
    return result
}

internal fun StageActivity.railActivitySettled(): Boolean {
    return started && !ending && !paused && !stopped && !externalPicker && !restoring && !animating &&
        lastFrameNanos == 0L && !resizing && !canvasSettling() && !layoutDirty && !railDragArmed &&
        !trackingRail && !dockDragging && pendingSelection == -1 &&
        (splitPreview == null || splitCommitting && !splitDivider.dragging()) &&
        activeDialog?.isShowing != true
}

internal fun StageActivity.syncRailActivity() {
    if (railActivityFailed || railActivityCalls != 0 || ending || stageSurfaceResumePending ||
        service == null || draft == null
    ) {
        return
    }
    if (parallelMode() && (!started || paused || stopped || externalPicker)) return
    for (w in windows) {
        if (w.railPreviewHeldForResize && !railActivity.inactive(w.display) &&
            (railActivity.effectiveKeepActive() || slots.primaryCard(w.id))
        ) {
            w.awaitRailFrame(w.railPreviewAfter)
        }
    }
    val request = railActivity.sync(railCards(), railActivitySettled())
    if (request != null) {
        enqueueRailActivity(request, if (request.active()) ({ focusCurrent() }) else null, null)
    }
}

internal fun StageActivity.updateRailPausedVisuals() {
    for (w in windows) w.activityPaused = railActivity.isPaused(w.display)
    applyFrame()
}

internal fun StageActivity.enqueueRailActivity(
    request: RailActivityPolicy.Request,
    resumed: Runnable?,
    cancelled: Runnable?,
) {
    val remote = service
    if (remote == null) {
        val current = railActivity.complete(request, false)
        if (current) {
            railActivityFailed = true
            notice("恢复侧栏失败，请重试")
            cancelled?.run()
        }
        return
    }
    val displays = request.displays()
    val members = ArrayList<AppWindow>()
    for (display in displays) {
        for (w in windows) {
            if (w.display == display) {
                members.add(w)
                break
            }
        }
    }
    if (!request.active() && !retainRailFrames(members)) {
        railActivity.cancelUndispatchedPause(request)
        main.post { syncRailActivity() }
        return
    }
    railActivityCalls++
    worker.execute {
        val requestedAt = System.nanoTime()
        var result: Bundle
        try {
            result = remote.setLiveWindowsActive(displays, request.active(), session) ?: Bundle()
        } catch (error: Exception) {
            result = Bundle().apply { putString("detail", error.toString()) }
        }
        val response = result
        main.post {
            val success = response.getBoolean("success")
            val completion = railActivity.finish(request, success)
            val current = completion.current()
            railActivityCalls--
            if (ending) return@post
            // A successful resume or a rolled-back pause can start producing real frames again.
            val mayBeLive = if (request.active()) success else !success
            if (mayBeLive) {
                for (w in members) if (!w.removed) w.awaitRailFrame(requestedAt)
            }
            if (completion.refreshVisuals()) updateRailPausedVisuals()
            if (current && success) {
                resumed?.run()
            } else if (current) {
                railActivityFailed = true
                notice(if (request.active()) "恢复侧栏失败，请重试" else "暂停侧栏失败，已保留当前画面")
                cancelled?.run()
            } else {
                cancelled?.run()
            }
            if (railActivityCalls == 0) syncRailActivity()
        }
    }
}

internal fun StageActivity.retainRailFrames(members: List<AppWindow>): Boolean {
    val captured = ArrayList<AppWindow>()
    for (w in members) {
        if (w.activityPaused) continue
        if (!w.retainRailFrame()) {
            for (member in captured) member.clearRailFrame()
            return false
        }
        captured.add(w)
    }
    return true
}

internal fun StageActivity.resumeRailCard(w: AppWindow, resumed: Runnable?, cancelled: Runnable?) {
    railActivityFailed = false
    val request = railActivity.resume(railCard(w)!!)
    if (request == null) resumed?.run() else enqueueRailActivity(request, resumed, cancelled)
}

internal fun StageActivity.railTop(): Float = layout().railTop()

internal fun StageActivity.sceneGap(): Int = layout().gap()

internal fun StageActivity.railBottom(): Float = layout().railBottom()

internal fun StageActivity.railWidth(): Float = layout().railWidth()

internal fun StageActivity.railEntries(): Int = layout().railEntries()

internal fun StageActivity.clampRail() {
    railOffset = layout().clampOffset(railOffset)
}

internal fun StageActivity.target(slot: Int): StageLayout.Bounds = layout().target(slot, railOffset)

internal fun StageActivity.beginRailDrag(direct: Boolean) {
    val side = touchedSide ?: return
    if (!trackingRail || railDragArmed) return
    railDragArmed = true
    railDragDirect = direct
    main.removeCallbacks(armRailDrag)
    for (member in cardMembers(side)) member.railDragging = true
    side.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
}

internal fun StageActivity.handleRailTouch(window: AppWindow?, event: MotionEvent): Boolean {
    if (ending || resizing) return false
    var action = event.actionMasked
    if (action == MotionEvent.ACTION_DOWN) {
        if (window == null || window.closing || slots.primaryCard(window.id)) return false
        scene.getLocationOnScreen(controlLocation)
        val localY = event.rawY - controlLocation[1]
        if (localY < railTop() || localY > railBottom()) return false
        touchedSide = window
        trackingRail = true
        gestureOffset = railOffset
        gestureWidth = target(slots.slotOf(window.id)).width()
        val decor = this@handleRailTouch.window.decorView
        decor.getLocationOnScreen(controlLocation)
        gestureWindowLeft = controlLocation[0].toFloat()
        gestureWindowRight = gestureWindowLeft + decor.width
        railGesture!!.begin(event.rawX, event.rawY)
        railDragArmed = false
        railDragDirect = false
        main.removeCallbacks(armRailDrag)
        main.postDelayed(armRailDrag, 450)
        return true
    }
    if (!trackingRail) return true
    if (action == MotionEvent.ACTION_POINTER_DOWN) action = MotionEvent.ACTION_CANCEL
    railGesture!!.move(event.rawX, event.rawY)
    if (action == MotionEvent.ACTION_MOVE && !railDragArmed && touchedSide != null &&
        railGesture!!.towardMain(style.railRight)
    ) {
        beginRailDrag(true)
    }
    if (action == MotionEvent.ACTION_MOVE) {
        val side = touchedSide
        if (railDragArmed && side != null) {
            val progress = railGesture!!.mergeProgress(railWidth(), style.railRight)
            val sideCard = slots.card(side.id)
            if (sideCard != null) {
                val flatGroup = sideCard.effectiveFreeform()
                val tilt = if (flatGroup) 0f else sideTilt()
                val targetTilt = (tilt * (1 - progress)).toDouble()
                val dx = railGesture!!.dx.toDouble()
                val dy = railGesture!!.dy.toDouble()
                for (i in windows.indices) {
                    val member = windows[i]
                    if (slots.card(member.id) !== sideCard) continue
                    member.sweep.snap(dx)
                    member.sweepY.snap(dy)
                    member.tilt.snap(targetTilt)
                }
            }
            applyFrame()
            return true
        }
        if (!railGesture!!.tap()) main.removeCallbacks(armRailDrag)
        if (railGesture!!.axis == RailGesture.VERTICAL) {
            railOffset = gestureOffset - railGesture!!.dy
            arrange(false)
        } else if (railGesture!!.axis == RailGesture.HORIZONTAL && side != null) {
            val sideCard = slots.card(side.id)
            if (sideCard != null) {
                val dx = railGesture!!.dx.toDouble()
                val dragZ = dp(22f).toFloat()
                for (i in windows.indices) {
                    val member = windows[i]
                    if (slots.card(member.id) !== sideCard) continue
                    member.sweep.snap(dx)
                    member.translationZ = dragZ
                }
            }
            applyFrame()
        }
    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        main.removeCallbacks(armRailDrag)
        if (railDragArmed) {
            val dragged = touchedSide
            val direct = railDragDirect
            railDragArmed = false
            railDragDirect = false
            trackingRail = false
            touchedSide = null
            if (dragged != null) {
                val members = cardMembers(dragged)
                scene.getLocationOnScreen(controlLocation)
                val x = event.rawX - controlLocation[0]
                val drop = action == MotionEvent.ACTION_UP &&
                    (if (style.railRight) x < scene.width - railWidth() else x > railWidth())
                if (drop) {
                    resumeRailCard(dragged, {
                        for (member in members) {
                            member.sweep.target(0.0)
                            member.sweepY.target(0.0)
                        }
                        liveReflow = true
                        slots.mergeIntoPrimary(dragged.id)
                        groupChanged()
                    }, {
                        for (member in members) {
                            member.sweep.target(0.0)
                            member.sweepY.target(0.0)
                        }
                        arrange(true)
                    })
                } else if (action == MotionEvent.ACTION_UP && direct &&
                    railGesture!!.dismiss(gestureWidth, dp(54f).toFloat(), gestureWindowLeft, gestureWindowRight)
                ) {
                    for (member in members) {
                        member.railDragging = false
                        member.closing = true
                        member.sweep.target((sign(railGesture!!.dx) * (gestureWidth + dp(100f))).toDouble())
                        member.sweepY.target(0.0)
                    }
                    startAnimation()
                } else {
                    for (member in members) {
                        member.sweep.target(0.0)
                        member.sweepY.target(0.0)
                    }
                    arrange(true)
                }
            }
            return true
        }
        val chosen = touchedSide
        trackingRail = false
        touchedSide = null
        if (chosen != null) {
            if (action == MotionEvent.ACTION_UP &&
                railGesture!!.dismiss(gestureWidth, dp(54f).toFloat(), gestureWindowLeft, gestureWindowRight)
            ) {
                for (member in cardMembers(chosen)) {
                    member.closing = true
                    member.sweep.target((sign(railGesture!!.dx) * (gestureWidth + dp(100f))).toDouble())
                }
                startAnimation()
            } else if (action == MotionEvent.ACTION_UP && railGesture!!.tap()) {
                chosen.performClick()
            } else {
                for (member in cardMembers(chosen)) member.sweep.target(0.0)
                startAnimation()
            }
        }
        if (railGesture!!.axis == RailGesture.VERTICAL) saveState()
        adaptFullscreenPrimary()
    }
    return true
}

internal fun StageActivity.presentedRailTop(): Float = fullscreenMotion.railTop(railTop())

internal fun StageActivity.presentedRailBottom(): Float = fullscreenMotion.railBottom(railBottom())
