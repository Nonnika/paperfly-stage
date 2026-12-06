package cn.paperfly.workbench

import cn.paperfly.workbench.stage.RailActivityPolicy
import org.junit.Test

import org.junit.Assert.*

class RailActivityPolicyTest {
    private fun card(id: String, primary: Boolean, ready: Boolean, vararg displays: Int): RailActivityPolicy.Card =
        card(id, primary, ready, ready, *displays)

    private fun card(
        id: String,
        primary: Boolean,
        ready: Boolean,
        pauseReady: Boolean,
        vararg displays: Int,
    ): RailActivityPolicy.Card = RailActivityPolicy.Card(id, primary, ready, pauseReady, displays)

    private fun cards(vararg cards: RailActivityPolicy.Card): List<RailActivityPolicy.Card> = cards.toList()

    private fun complete(policy: RailActivityPolicy, request: RailActivityPolicy.Request?) {
        assertNotNull(request)
        assertTrue(policy.complete(request, true))
    }

    @Test
    fun sideWithoutFirstFrameStaysLive() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val gate = RailActivityPolicy.FrameGate()
        val side = card("side", false, true, gate.pauseReady(0), 20)
        assertNull(policy.sync(cards(card("main", true, true, 10), side), true))
        assertFalse(policy.isPaused(20))
    }

    @Test
    fun skippedPauseKeepsTheWholeCardLiveWhenItsPreviewCannotBeRead() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val main = card("main", true, true, 10)
        val side = card("side", false, true, 20, 21)
        val pending = policy.sync(cards(main, side), true)
        assertTrue(policy.inactive(20))
        assertTrue(policy.inactive(21))

        policy.cancelUndispatchedPause(pending)

        assertFalse(policy.inactive(20))
        assertFalse(policy.inactive(21))
        assertNull(policy.sync(cards(main, card("side", false, true, false, 20, 21)), true))
        assertNotNull(policy.sync(cards(main, side), true))
    }

    @Test
    fun pausedSurfaceWithZeroFramesCanResume() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val gate = RailActivityPolicy.FrameGate()
        val main = card("main", true, true, 10)
        complete(policy, policy.sync(cards(main, card("side", false, true, gate.pauseReady(1), 20)), true))
        val rebuilt = card("side", false, true, gate.pauseReady(0), 20)
        val resume = policy.resume(rebuilt)
        assertNotNull("pauseReady 只限制自动暂停，不能阻断 Surface 重建后的主动恢复", resume)
        assertTrue(resume!!.active())
        assertArrayEquals(intArrayOf(20), resume.displays())
        assertTrue(policy.complete(resume, true))
        assertFalse(policy.isPaused(20))
    }

    @Test
    fun resizeFrameArrivalAllowsOneAutomaticPauseSync() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val gate = RailActivityPolicy.FrameGate()
        val main = card("main", true, true, 10)
        gate.resizeResumed(12, 12)
        val waiting = card("side", false, true, gate.pauseReady(12), 20)
        assertNull("本次 resize 后没有新帧时保持实时", policy.sync(cards(main, waiting), true))
        assertTrue("首个有效新帧只请求一次策略同步", gate.onFrame(13))
        val arrived = card("side", false, true, gate.pauseReady(13), 20)
        val pause = policy.sync(cards(main, arrived), true)
        assertNotNull(pause)
        assertFalse(pause!!.active())
        assertFalse("后续普通帧不能重复触发暂停 Binder", gate.onFrame(14))
    }

    @Test
    fun frameBeforeResizeCallbackAllowsPauseWithoutAnotherFrame() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val gate = RailActivityPolicy.FrameGate()
        gate.resizeResumed(12, 13)
        assertTrue("回调前已经到达的新帧必须满足本次门槛", gate.pauseReady(13))
        val pause = policy.sync(
            cards(card("main", true, true, 10), card("side", false, true, gate.pauseReady(13), 20)),
            true,
        )
        assertNotNull("不能重复等待下一帧", pause)
        assertFalse(pause!!.active())
        assertFalse("没有待帧门槛时不产生额外同步", gate.onFrame(14))
    }

    @Test
    fun staticWindowAfterResizeRemainsLive() {
        val gate = RailActivityPolicy.FrameGate()
        gate.resizeResumed(8, 8)
        assertFalse(gate.pauseReady(8))
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        assertNull(
            policy.sync(cards(card("main", true, true, 10), card("side", false, true, gate.pauseReady(8), 20)), true),
        )
    }

    @Test
    fun defaultKeepsRailLiveWithoutServiceRequests() {
        val policy = RailActivityPolicy()
        assertTrue(policy.keepActive())
        assertNull(policy.sync(cards(card("main", true, true, 10), card("side", false, true, 20)), true))
    }

    @Test
    fun settledSideCardPausesAsOneWholeCardDisplayArray() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        assertNull(policy.sync(cards(card("main", true, true, 10, 11), card("side", false, true, 20, 21)), false))
        val request = policy.sync(cards(card("main", true, true, 10, 11), card("side", false, true, 20, 21)), true)
        assertNotNull(request)
        assertFalse(request!!.active())
        assertArrayEquals(intArrayOf(20, 21), request.displays())
        complete(policy, request)
        assertTrue(policy.isPaused(20))
        assertTrue(policy.isPaused(21))
        assertFalse(policy.isPaused(10))
        assertFalse(policy.isPaused(11))
        assertNull(policy.sync(cards(card("main", true, true, 10, 11), card("side", false, true, 20, 21)), true))
    }

    @Test
    fun pausedCardThatBecomesPrimaryResumesBeforeOldPrimaryPauses() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val oldMain = card("old", true, true, 10, 11)
        val newMain = card("new", false, true, 20, 21)
        complete(policy, policy.sync(cards(oldMain, newMain), true))
        val resume = policy.sync(cards(card("new", true, true, 20, 21), card("old", false, true, 10, 11)), true)
        assertNotNull(resume)
        assertTrue(resume!!.active())
        assertArrayEquals(intArrayOf(20, 21), resume.displays())
        complete(policy, resume)
        val pause = policy.sync(cards(card("new", true, true, 20, 21), card("old", false, true, 10, 11)), true)
        assertNotNull(pause)
        assertFalse(pause!!.active())
        assertArrayEquals(intArrayOf(10, 11), pause.displays())
        complete(policy, pause)
        assertFalse(policy.isPaused(20))
        assertFalse(policy.isPaused(21))
    }

    @Test
    fun selectionResumesWholeCardBeforeOriginalSelectCanRun() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val side = card("side", false, true, 20, 21)
        complete(policy, policy.sync(cards(card("main", true, true, 10), side), true))
        val resume = policy.resume(side)
        assertNotNull(resume)
        assertTrue(resume!!.active())
        assertArrayEquals(intArrayOf(20, 21), resume.displays())
        assertTrue(policy.complete(resume, true))
        assertFalse(policy.isPaused(20))
        assertFalse(policy.isPaused(21))
    }

    @Test
    fun selectingSideDuringInflightPauseStillQueuesResume() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val side = card("side", false, true, 20)
        val pause = policy.sync(cards(card("main", true, true, 10), side), true)
        val resume = policy.resume(side)
        assertNotNull(resume)
        assertTrue(resume!!.active())
        assertFalse(policy.complete(pause, true))
        assertTrue(policy.complete(resume, true))
        assertFalse(policy.isPaused(20))
    }

    @Test
    fun rapidSelectionAndImmediateNewerActionRejectLateContinuation() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val first = card("first", false, true, 20)
        val second = card("second", false, true, 30)
        val main = card("main", true, true, 10)
        complete(policy, policy.sync(cards(main, first, second), true))
        val old = policy.resume(first)
        assertNull(policy.resume(main))
        assertFalse(policy.complete(old, true))
        val newer = policy.resume(second)
        val latest = policy.resume(first)
        assertFalse(policy.complete(newer, true))
        assertTrue(policy.complete(latest, true))
    }

    @Test
    fun structuralChangeInvalidatesLateSelectionOrMerge() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val side = card("side", false, true, 20)
        complete(policy, policy.sync(cards(card("main", true, true, 10), side), true))
        val pending = policy.resume(side)
        policy.invalidate()
        assertFalse(policy.complete(pending, true))
    }

    @Test
    fun failedResumeKeepsPausedStateSoExistingPrimaryStaysUsable() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val side = card("side", false, true, 20)
        complete(policy, policy.sync(cards(card("main", true, true, 10), side), true))
        val resume = policy.resume(side)
        assertTrue(policy.complete(resume, false))
        assertTrue(policy.isPaused(20))
    }

    @Test
    fun failedPauseDoesNotHideCardOrClaimPaused() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val pause = policy.sync(cards(card("main", true, true, 10), card("side", false, true, 20)), true)
        assertTrue(policy.complete(pause, false))
        assertFalse(policy.isPaused(20))
    }

    @Test
    fun dragIntoPrimaryUsesSameWholeCardResumeBarrier() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val dragged = card("dragged", false, true, 20, 21)
        complete(policy, policy.sync(cards(card("main", true, true, 10), dragged), true))
        val beforeMerge = policy.resume(dragged)
        assertNotNull(beforeMerge)
        assertTrue(beforeMerge!!.active())
        assertArrayEquals(intArrayOf(20, 21), beforeMerge.displays())
        assertTrue(policy.complete(beforeMerge, true))
    }

    @Test
    fun unreadyCardWaitsForReadyBeforePauseDecision() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        assertNull(policy.sync(cards(card("main", true, true, 10), card("side", false, false, 20)), true))
        assertFalse(policy.isPaused(20))
        val ready = policy.sync(cards(card("main", true, true, 10), card("side", false, true, 20)), true)
        assertNotNull(ready)
        assertFalse(ready!!.active())
    }

    @Test
    fun enablingKeepActiveResumesPreviouslyPausedCards() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val state = cards(card("main", true, true, 10), card("side", false, true, 20))
        complete(policy, policy.sync(state, true))
        policy.setKeepActive(true)
        val resume = policy.sync(state, true)
        assertNotNull(resume)
        assertTrue(resume!!.active())
        assertArrayEquals(intArrayOf(20), resume.displays())
        complete(policy, resume)
        assertNull(policy.sync(state, true))
    }

    @Test
    fun resizeResumeClearsOnlyThatDisplayAndRemovalForgetsState() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        complete(policy, policy.sync(cards(card("main", true, true, 10), card("side", false, true, 20, 21)), true))
        policy.resumed(20)
        assertFalse(policy.isPaused(20))
        assertTrue(policy.isPaused(21))
        policy.forget(21)
        assertFalse(policy.isPaused(21))
    }

    @Test
    fun stalePauseSuccessRefreshesVisualsWithoutRunningContinuation() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val main = card("main", true, true, 10)
        val side = card("side", false, true, 20)
        val state = cards(main, side)
        val pause = policy.sync(state, true)
        assertNotNull(pause)
        assertNull(policy.resume(main))
        val completion = policy.finish(pause, true)
        assertFalse(completion.current())
        assertTrue("过期暂停成功也必须按 policy 刷新假实时画面", completion.refreshVisuals())
        assertTrue(policy.isPaused(20))
        assertNull("后续 sync 不再产生请求，不能依赖它修复视觉", policy.sync(state, true))
    }

    @Test
    fun pausedPromotionResumesBeforeSettledAndBlocksInputUntilSuccess() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val side = card("side", false, true, 20)
        complete(policy, policy.sync(cards(card("main", true, true, 10), side), true))
        val promoted = card("side", true, true, 20)
        assertTrue(policy.inactive(20))
        assertTrue(policy.needsResume(promoted))
        val resume = policy.sync(cards(promoted), false)
        assertNotNull("主卡提升不能等待动画 settled", resume)
        assertTrue(resume!!.active())
        assertTrue("恢复成功前继续阻断焦点和输入", policy.needsResume(promoted))
        assertTrue(policy.finish(resume, true).current())
        assertFalse(policy.needsResume(promoted))
        assertFalse(policy.inactive(20))
    }

    @Test
    fun pausingPromotionResumesImmediatelyAndTapCanRetryFailure() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val side = card("side", false, true, 20)
        val pause = policy.sync(cards(card("main", true, true, 10), side), true)
        assertNotNull(pause)
        val promoted = card("side", true, true, 20)
        assertTrue("pausing 同样是不活动状态", policy.inactive(20))
        assertTrue(policy.needsResume(promoted))
        val resume = policy.sync(cards(promoted), false)
        assertNotNull("暂停中的新主卡必须立即建立恢复屏障", resume)
        assertTrue(resume!!.active())
        assertFalse(policy.finish(pause, true).current())
        assertTrue(policy.needsResume(promoted))
        assertTrue(policy.finish(resume, false).current())
        assertTrue("失败保留新主卡现场且继续禁止输入", policy.needsResume(promoted))
        val retry = policy.resume(promoted)
        assertNotNull("下一次点按显式重试", retry)
        assertTrue(retry!!.active())
        assertTrue(policy.finish(retry, true).current())
        assertFalse(policy.needsResume(promoted))
    }

    @Test
    fun pauseFailureRequiresRecoveryEvenWithKeepActiveAndFailureIsNotSuccess() {
        val policy = RailActivityPolicy()
        policy.setKeepActive(false)
        val side = card("side", false, true, 20)
        val state = cards(card("main", true, true, 10), side)
        val pause = policy.sync(state, true)
        assertNotNull(pause)
        val failed = policy.finish(pause, false)
        assertTrue(failed.current())
        assertFalse(failed.refreshVisuals())
        policy.setKeepActive(true)
        val recovery = policy.sync(state, true)
        assertNotNull("暂停结果未知时即使 keepActive=true 也必须主动恢复", recovery)
        assertTrue(recovery!!.active())
        assertTrue(policy.needsResume(side))
        assertTrue(policy.inactive(20))
        assertTrue("当前恢复失败由 UI 失败闩锁阻止自动重试", policy.finish(recovery, false).current())
        assertTrue("失败不能清除未知态", policy.needsResume(side))
        val retry = policy.resume(side)
        assertNotNull(retry)
        assertTrue(retry!!.active())
        assertTrue(policy.finish(retry, true).current())
        assertFalse(policy.needsResume(side))
        assertFalse(policy.inactive(20))
        assertNull(policy.sync(state, true))
    }
}
