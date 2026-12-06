package cn.paperfly.workbench

import cn.paperfly.workbench.stage.CanvasBudget
import org.junit.Test

import org.junit.Assert.*

class CanvasBudgetTest {
    @Test
    fun windowsKeepTheirInitialQualityWithinTheSession() {
        val budget = CanvasBudget(1000)
        assertTrue(budget.reserve(1, 600, 300))
        assertTrue(budget.reserve(1, 600, 300))
        assertFalse(budget.reserve(2, 600, 300))
        assertFalse(budget.reserve(2, 600, 300))
    }

    @Test
    fun removingAWindowReleasesOnlyItsReservation() {
        val budget = CanvasBudget(1000)
        assertTrue(budget.reserve(1, 600, 300))
        assertFalse(budget.reserve(2, 600, 300))
        budget.release(1)
        assertTrue(budget.reserve(3, 600, 300))
        budget.release(1)
        assertTrue(budget.reserve(3, 600, 300))
    }

    @Test
    fun firstWindowCanAlwaysOpenWhenItsNativeBufferExceedsTheBudget() {
        val budget = CanvasBudget(1000)
        assertTrue(budget.reserve(1, 1200, 300))
        assertFalse(budget.reserve(2, 600, 300))
    }

    @Test
    fun releasingAFailedWindowFreesBudgetForRetryAndLaterWindows() {
        val budget = CanvasBudget(1000)
        assertTrue(budget.reserve(1, 600, 300))
        budget.release(1)
        assertTrue(budget.reserve(2, 600, 300))
        assertFalse(budget.reserve(1, 600, 300))
    }
}
