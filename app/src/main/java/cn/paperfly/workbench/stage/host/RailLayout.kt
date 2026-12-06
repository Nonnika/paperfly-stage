package cn.paperfly.workbench.stage.host

import android.os.Bundle
import cn.paperfly.workbench.stage.RailActivityPolicy
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.StageScreen.Companion.active
import cn.paperfly.workbench.stage.host.applyFrame
import cn.paperfly.workbench.stage.host.canvasSettling
import cn.paperfly.workbench.stage.host.cardMembers
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.layout
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.window.AppWindow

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

internal fun StageScreen.presentedRailTop(): Float = fullscreenMotion.railTop(railTop())

internal fun StageScreen.presentedRailBottom(): Float = fullscreenMotion.railBottom(railBottom())
