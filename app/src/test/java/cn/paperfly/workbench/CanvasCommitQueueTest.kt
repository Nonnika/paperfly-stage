package cn.paperfly.workbench

import cn.paperfly.workbench.stage.CanvasCommitQueue
import cn.paperfly.workbench.stage.CanvasSize
import org.junit.Test

import org.junit.Assert.*

class CanvasCommitQueueTest {
    @Test
    fun oldFramesKeepTheirGeometryUntilResizeHasDrawn() {
        val queue = CanvasCommitQueue()
        val wide = CanvasSize.nativeDisplay(1600, 1200, 300)
        queue.add(wide, 200)
        assertNull(queue.ready(150))
        assertNull(queue.ready(199))
        assertSame(wide, queue.ready(200))
        assertNull(queue.ready(201))
    }

    @Test
    fun consecutiveClosesCommitEachMatchingFrame() {
        val queue = CanvasCommitQueue()
        val two = CanvasSize.nativeDisplay(1200, 1500, 300)
        val one = CanvasSize.nativeDisplay(1920, 1200, 240)
        queue.add(two, 200)
        queue.add(one, 300)
        assertSame(two, queue.ready(250))
        assertNull(queue.ready(299))
        assertSame(one, queue.ready(310))
    }

    @Test
    fun consumerMaySkipAnIntermediateFrame() {
        val queue = CanvasCommitQueue()
        val latest = CanvasSize.nativeDisplay(1920, 1200, 240)
        queue.add(CanvasSize.nativeDisplay(1200, 1500, 300), 200)
        queue.add(latest, 300)
        assertSame(latest, queue.ready(350))
        assertNull(queue.ready(400))
    }

    @Test
    fun callbackCanArriveAfterItsFrame() {
        val queue = CanvasCommitQueue()
        val size = CanvasSize.nativeDisplay(600, 1200, 200)
        assertNull(queue.ready(500))
        queue.add(size, 400)
        assertSame(size, queue.ready(500))
    }

    @Test
    fun newerRequestDropsGeometryFromAnObsoleteFrame() {
        val queue = CanvasCommitQueue()
        val latest = CanvasSize.nativeDisplay(1000, 1400, 300)
        queue.add(CanvasSize.nativeDisplay(1400, 1000, 300), 200)
        queue.clear()
        queue.add(latest, 300)
        assertNull(queue.ready(250))
        assertSame(latest, queue.ready(300))
    }

    @Test
    fun deferringInteractionKeepsTheRealFrameFence() {
        val queue = CanvasCommitQueue()
        val size = CanvasSize.nativeDisplay(800, 1200, 200)
        assertFalse(queue.deferInteraction())
        queue.add(size, 200)
        assertFalse(queue.interactionDeferred())
        assertTrue(queue.deferInteraction())
        assertFalse(queue.deferInteraction())
        assertNull(queue.ready(199))
        assertTrue(queue.interactionDeferred())
        assertSame(size, queue.ready(200))
        assertFalse(queue.interactionDeferred())
    }

    @Test
    fun newRequestHasItsOwnInteractionWait() {
        val queue = CanvasCommitQueue()
        val first = CanvasSize.nativeDisplay(800, 1200, 200)
        val second = CanvasSize.nativeDisplay(900, 1200, 200)
        queue.add(first, 200)
        queue.deferInteraction()
        queue.clear()
        queue.add(second, 300)
        assertFalse(queue.interactionDeferred())
        assertNull(queue.ready(250))
        assertSame(second, queue.ready(300))
    }
}
