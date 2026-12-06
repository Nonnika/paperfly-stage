package cn.paperfly.workbench

import cn.paperfly.workbench.live.MemorySamplingPolicy
import org.junit.Test

import org.junit.Assert.*

class MemorySamplingPolicyTest {
    private fun assertNoSchedule(policy: MemorySamplingPolicy) {
        for (trigger in MemorySamplingPolicy.Trigger.values()) {
            assertEquals(MemorySamplingPolicy.NONE, policy.delay(trigger, false))
            assertEquals(MemorySamplingPolicy.NONE, policy.delay(trigger, true))
        }
    }

    @Test
    fun closedPanelDoesNotSampleRenderOrSchedule() {
        val policy = MemorySamplingPolicy()
        policy.update(false, false, false)
        assertFalse(policy.active())
        assertNoSchedule(policy)
    }

    @Test
    fun openingSamplesImmediatelyAndCompletionRepeatsEvery15Seconds() {
        val policy = MemorySamplingPolicy()
        policy.update(true, false, false)
        assertTrue(policy.active())
        assertEquals(0L, policy.delay(MemorySamplingPolicy.Trigger.OPEN, false))
        assertEquals(15000L, policy.delay(MemorySamplingPolicy.Trigger.COMPLETE, false))
    }

    @Test
    fun changesUseTheExistingShortRefreshDelay() {
        val policy = MemorySamplingPolicy()
        policy.update(true, false, false)
        assertEquals(1200L, policy.delay(MemorySamplingPolicy.Trigger.CHANGED, false))
        assertEquals(1200L, policy.delay(MemorySamplingPolicy.Trigger.COMPLETE, true))
    }

    @Test
    fun closingBeforeCompletionDoesNotRestartThePeriod() {
        val policy = MemorySamplingPolicy()
        policy.update(true, false, false)
        assertEquals(0L, policy.delay(MemorySamplingPolicy.Trigger.OPEN, false))
        policy.update(false, false, false)
        assertFalse(policy.active())
        assertEquals(MemorySamplingPolicy.NONE, policy.delay(MemorySamplingPolicy.Trigger.COMPLETE, false))
        assertEquals(MemorySamplingPolicy.NONE, policy.delay(MemorySamplingPolicy.Trigger.COMPLETE, true))
    }

    @Test
    fun stoppedVisiblePanelWaitsForResume() {
        val policy = MemorySamplingPolicy()
        policy.update(true, true, false)
        assertFalse(policy.active())
        assertNoSchedule(policy)
        policy.update(true, false, false)
        assertTrue(policy.active())
        assertEquals(0L, policy.delay(MemorySamplingPolicy.Trigger.OPEN, false))
    }

    @Test
    fun endingVisiblePanelCannotRestartSampling() {
        val policy = MemorySamplingPolicy()
        policy.update(true, false, true)
        assertFalse(policy.active())
        assertNoSchedule(policy)
    }

    @Test
    fun busyLoaderRetriesOnlyWhilePanelIsActive() {
        val policy = MemorySamplingPolicy()
        policy.update(true, false, false)
        assertEquals(1500L, policy.delay(MemorySamplingPolicy.Trigger.LOAD_BUSY, false))
        policy.update(true, true, false)
        assertEquals(MemorySamplingPolicy.NONE, policy.delay(MemorySamplingPolicy.Trigger.LOAD_BUSY, false))
        policy.update(false, false, false)
        assertEquals(MemorySamplingPolicy.NONE, policy.delay(MemorySamplingPolicy.Trigger.LOAD_BUSY, false))
    }

    @Test
    fun summaryAloneSamplesImmediatelyAndPeriodically() {
        val policy = MemorySamplingPolicy()
        policy.update(true, false, false, false)
        assertTrue(policy.active())
        assertEquals(0L, policy.delay(MemorySamplingPolicy.Trigger.OPEN, false))
        assertEquals(15000L, policy.delay(MemorySamplingPolicy.Trigger.COMPLETE, false))
    }

    @Test
    fun detailAloneKeepsSamplingAfterSummaryCloses() {
        val policy = MemorySamplingPolicy()
        policy.update(true, false, false, false)
        policy.update(false, true, false, false)
        assertTrue(policy.active())
        assertEquals(15000L, policy.delay(MemorySamplingPolicy.Trigger.COMPLETE, false))
    }

    @Test
    fun closingTheLastOfBothPanelsStopsAllScheduling() {
        val policy = MemorySamplingPolicy()
        policy.update(true, true, false, false)
        assertTrue(policy.active())
        policy.update(false, false, false, false)
        assertFalse(policy.active())
        assertNoSchedule(policy)
    }

    @Test
    fun summaryCannotOverrideStoppedOrEndingState() {
        val policy = MemorySamplingPolicy()
        policy.update(true, false, true, false)
        assertFalse(policy.active())
        assertNoSchedule(policy)
        policy.update(true, false, false, true)
        assertFalse(policy.active())
        assertNoSchedule(policy)
    }
}
