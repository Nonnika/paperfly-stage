package cn.paperfly.workbench

import cn.paperfly.workbench.stage.WindowLoadQueue
import org.junit.Test

import org.junit.Assert.*

class WindowLoadQueueTest {
    @Test
    fun reusedTaskWaitsForFrameThenUsesShortSettle() {
        val q = WindowLoadQueue<String>()
        q.add("warm")
        q.add("cold")
        q.add("next")
        q.next(0)
        q.opened("warm", 20, true)
        assertNull(q.next(1000))
        q.frame("warm", 1200)
        assertNull(q.next(1379))
        assertEquals("cold", q.next(1380))
        q.opened("cold", 1400, false)
        q.frame("cold", 1500)
        assertNull(q.next(2399))
        assertEquals("next", q.next(2400))
    }

    @Test
    fun reusedEarlyFrameStillWaitsForRpcAndUserInteraction() {
        val q = WindowLoadQueue<String>()
        q.add("a")
        q.add("b")
        q.next(0)
        q.frame("a", 10)
        assertNull(q.next(2000))
        q.opened("a", 2100, true)
        q.interaction(2200)
        assertNull(q.next(2699))
        assertEquals("b", q.next(2700))
    }

    @Test
    fun cancelledReusedTaskCannotOverlapOrReleaseAnotherRequest() {
        val q = WindowLoadQueue<String>()
        q.add("a")
        q.add("b")
        q.add("c")
        q.next(0)
        q.cancel("a", 50)
        assertNull(q.next(10000))
        q.opened("a", 10000, true)
        assertNull(q.next(10179))
        assertEquals("b", q.next(10180))
        q.frame("a", 10190)
        q.opened("a", 10200, true)
        assertNull(q.next(20000))
        q.opened("b", 20100, true)
        assertEquals("b", q.expire(28100))
        assertEquals("c", q.next(28280))
    }

    @Test
    fun waitsForBothRpcAndFrameThenSettles() {
        val q = WindowLoadQueue<String>()
        q.add("main")
        q.add("side")
        assertEquals("main", q.next(0))
        q.opened("main", 100)
        assertNull(q.next(2000))
        q.frame("main", 2100)
        assertNull(q.next(2999))
        assertEquals("side", q.next(3000))
    }

    @Test
    fun firstFrameBeforeRpcDoesNotOverlap() {
        val q = WindowLoadQueue<String>()
        q.add("a")
        q.add("b")
        q.next(0)
        q.frame("a", 10)
        assertNull(q.next(5000))
        q.opened("a", 5000)
        assertEquals("b", q.next(5900))
    }

    @Test
    fun missingFrameTimesOutWithoutBlockingOtherApps() {
        val q = WindowLoadQueue<String>()
        q.add("a")
        q.add("b")
        q.next(0)
        q.opened("a", 100)
        assertNull(q.expire(8099))
        assertEquals("a", q.expire(8100))
        assertEquals("b", q.next(9000))
    }

    @Test
    fun failureAdvancesAndLateFramesCannotCompleteNextLaunch() {
        val q = WindowLoadQueue<String>()
        q.add("a")
        q.add("b")
        q.add("c")
        q.next(0)
        q.failed("a", 100)
        assertEquals("b", q.next(1000))
        q.frame("a", 1100)
        q.opened("b", 1200)
        assertNull(q.next(5000))
    }

    @Test
    fun selectedWaitingAppHasPriority() {
        val q = WindowLoadQueue<String>()
        q.add("main")
        q.add("b")
        q.add("c")
        q.next(0)
        q.prioritize("c")
        q.failed("main", 100)
        assertEquals("c", q.next(1000))
        q.failed("c", 1100)
        assertEquals("b", q.next(2000))
    }

    @Test
    fun cancelInFlightStillWaitsForRpc() {
        val q = WindowLoadQueue<String>()
        q.add("a")
        q.add("b")
        q.next(0)
        q.cancel("a", 100)
        assertNull(q.next(20000))
        q.opened("a", 20000)
        assertEquals("b", q.next(20900))
    }

    @Test
    fun clearDoesNotLaunchOldPendingAndNewSessionWaitsForOldRpc() {
        val q = WindowLoadQueue<String>()
        q.add("a")
        q.add("old")
        q.next(0)
        q.clear(100)
        q.add("new")
        assertNull(q.next(500))
        q.failed("a", 600)
        assertEquals("new", q.next(1500))
        q.failed("new", 1600)
        assertFalse(q.busy())
    }

    @Test
    fun touchDefersPendingLaunchAndRemovedAppNeverStarts() {
        val q = WindowLoadQueue<String>()
        q.add("removed")
        q.add("b")
        q.cancel("removed", 0)
        q.interaction(1000)
        assertNull(q.next(1499))
        assertEquals("b", q.next(1500))
    }
}
