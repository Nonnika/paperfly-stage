package cn.paperfly.workbench.stage.host

import android.os.Bundle
import android.view.MotionEvent
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.stage.StageScreen.Companion.active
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

internal fun StageScreen.railCard(w: AppWindow?): RailActivityPolicy.Card? {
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

internal fun StageScreen.railNeedsResume(w: AppWindow?): Boolean {
    val card = w?.let { slots.card(it.id) } ?: return false
    for (member in windows) {
        if (slots.card(member.id) === card && railActivity.inactive(member.display)) return true
    }
    return false
}

internal fun StageScreen.railCards(): List<RailActivityPolicy.Card> {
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

internal fun StageScreen.railActivitySettled(): Boolean {
    return started && !ending && !paused && !stopped && !externalPicker && !restoring && !animating &&
        lastFrameNanos == 0L && !resizing && !canvasSettling() && !layoutDirty && !railGesture.dragArmed &&
        !railGesture.tracking && !dockDragging && pendingSelection == -1 &&
        (splitPreview == null || splitCommitting && !splitDivider.dragging()) &&
        activeDialog?.isShowing != true
}

internal fun StageScreen.syncRailActivity() {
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

internal fun StageScreen.updateRailPausedVisuals() {
    for (w in windows) w.activityPaused = railActivity.isPaused(w.display)
    applyFrame()
}

internal fun StageScreen.enqueueRailActivity(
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

internal fun StageScreen.retainRailFrames(members: List<AppWindow>): Boolean {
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

internal fun StageScreen.resumeRailCard(w: AppWindow, resumed: Runnable?, cancelled: Runnable?) {
    railActivityFailed = false
    val request = railActivity.resume(railCard(w)!!)
    if (request == null) resumed?.run() else enqueueRailActivity(request, resumed, cancelled)
}

internal fun StageScreen.railTop(): Float = layout().railTop()

internal fun StageScreen.sceneGap(): Int = layout().gap()

internal fun StageScreen.railBottom(): Float = layout().railBottom()

internal fun StageScreen.railWidth(): Float = layout().railWidth()

internal fun StageScreen.railEntries(): Int = layout().railEntries()

internal fun StageScreen.clampRail() {
    railGesture.offset = layout().clampOffset(railGesture.offset)
}

internal fun StageScreen.target(slot: Int): StageLayout.Bounds = layout().target(slot, railGesture.offset)

internal fun StageScreen.beginRailDrag(direct: Boolean) {
    val side = railGesture.cardId?.let { id -> windows.firstOrNull { it.id == id } } ?: return
    if (!railGesture.tracking || railGesture.dragArmed) return
    railGesture.dragArmed = true
    railGesture.dragDirect = direct
    main.removeCallbacks(armRailDrag)
    for (member in cardMembers(side)) member.railDragging = true
    side.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
}

internal fun StageScreen.handleRailTouch(window: AppWindow?, event: MotionEvent): Boolean {
    if (ending || resizing) return false
    var action = event.actionMasked
    if (action == MotionEvent.ACTION_DOWN) {
        if (window == null || window.closing || slots.primaryCard(window.id)) return false
        scene.getLocationOnScreen(controlLocation)
        val localY = event.rawY - controlLocation[1]
        if (localY < railTop() || localY > railBottom()) return false
        railGesture.cardId = window.id
        railGesture.tracking = true
        railGesture.gestureOffset = railGesture.offset
        railGesture.gestureWidth = target(slots.slotOf(window.id)).width()
        val decor = host.window.decorView
        decor.getLocationOnScreen(controlLocation)
        railGesture.windowLeft = controlLocation[0].toFloat()
        railGesture.windowRight = railGesture.windowLeft + decor.width
        railGesture.detector!!.begin(event.rawX, event.rawY)
        railGesture.dragArmed = false
        railGesture.dragDirect = false
        main.removeCallbacks(armRailDrag)
        main.postDelayed(armRailDrag, 450)
        return true
    }
    if (!railGesture.tracking) return true
    if (action == MotionEvent.ACTION_POINTER_DOWN) action = MotionEvent.ACTION_CANCEL
    railGesture.detector!!.move(event.rawX, event.rawY)
    if (action == MotionEvent.ACTION_MOVE && !railGesture.dragArmed && railGesture.cardId != null &&
        railGesture.detector!!.towardMain(style.railRight)
    ) {
        beginRailDrag(true)
    }
    if (action == MotionEvent.ACTION_MOVE) {
        val side = railGesture.cardId?.let { id -> windows.firstOrNull { it.id == id } }
        if (railGesture.dragArmed && side != null) {
            val progress = railGesture.detector!!.mergeProgress(railWidth(), style.railRight)
            val sideCard = slots.card(side.id)
            if (sideCard != null) {
                val flatGroup = sideCard.effectiveFreeform()
                val tilt = if (flatGroup) 0f else sideTilt()
                val targetTilt = (tilt * (1 - progress)).toDouble()
                val dx = railGesture.detector!!.dx.toDouble()
                val dy = railGesture.detector!!.dy.toDouble()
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
        if (!railGesture.detector!!.tap()) main.removeCallbacks(armRailDrag)
        if (railGesture.detector!!.axis == RailGesture.VERTICAL) {
            railGesture.offset = railGesture.gestureOffset - railGesture.detector!!.dy
            arrange(false)
        } else if (railGesture.detector!!.axis == RailGesture.HORIZONTAL && side != null) {
            val sideCard = slots.card(side.id)
            if (sideCard != null) {
                val dx = railGesture.detector!!.dx.toDouble()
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
        if (railGesture.dragArmed) {
            val dragged = railGesture.cardId?.let { id -> windows.firstOrNull { it.id == id } }
            val direct = railGesture.dragDirect
            railGesture.dragArmed = false
            railGesture.dragDirect = false
            railGesture.tracking = false
            railGesture.cardId = null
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
                    railGesture.detector!!.dismiss(railGesture.gestureWidth, dp(54f).toFloat(), railGesture.windowLeft, railGesture.windowRight)
                ) {
                    for (member in members) {
                        member.railDragging = false
                        member.closing = true
                        member.sweep.target((sign(railGesture.detector!!.dx) * (railGesture.gestureWidth + dp(100f))).toDouble())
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
        val chosen = railGesture.cardId?.let { id -> windows.firstOrNull { it.id == id } }
        railGesture.tracking = false
        railGesture.cardId = null
        if (chosen != null) {
            if (action == MotionEvent.ACTION_UP &&
                railGesture.detector!!.dismiss(railGesture.gestureWidth, dp(54f).toFloat(), railGesture.windowLeft, railGesture.windowRight)
            ) {
                for (member in cardMembers(chosen)) {
                    member.closing = true
                    member.sweep.target((sign(railGesture.detector!!.dx) * (railGesture.gestureWidth + dp(100f))).toDouble())
                }
                startAnimation()
            } else if (action == MotionEvent.ACTION_UP && railGesture.detector!!.tap()) {
                chosen.performClick()
            } else {
                for (member in cardMembers(chosen)) member.sweep.target(0.0)
                startAnimation()
            }
        }
        if (railGesture.detector!!.axis == RailGesture.VERTICAL) saveState()
        adaptFullscreenPrimary()
    }
    return true
}

internal fun StageScreen.presentedRailTop(): Float = fullscreenMotion.railTop(railTop())

internal fun StageScreen.presentedRailBottom(): Float = fullscreenMotion.railBottom(railBottom())
