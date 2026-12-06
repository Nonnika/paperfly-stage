package cn.paperfly.workbench

import cn.paperfly.workbench.stage.EdgeBackGesture
import org.junit.Test

import org.junit.Assert.*

class EdgeBackGestureTest {
    private fun gesture(): EdgeBackGesture = EdgeBackGesture(8f, 24f, 56f)

    @Test
    fun rightEdgeCommitsAfterRelease() {
        val g = gesture()
        assertTrue(g.begin(998f, 400f, 1000f, 800f, 40f))
        g.move(970f, 402f)
        assertTrue(g.claimed())
        assertTrue(g.finish(920f, 405f))
        assertFalse(g.tracking())
    }

    @Test
    fun interiorSwipeStaysWithApp() {
        val g = gesture()
        assertFalse(g.begin(970f, 400f, 1000f, 800f, 40f))
        assertFalse(g.finish(800f, 400f))
    }

    @Test
    fun verticalScrollLocksOutBack() {
        val g = gesture()
        g.begin(999f, 400f, 1000f, 800f, 40f)
        g.move(996f, 430f)
        g.move(800f, 432f)
        assertFalse(g.claimed())
        assertFalse(g.finish(800f, 432f))
    }

    @Test
    fun shortAndReturnedDragsDoNotCommit() {
        val g = gesture()
        g.begin(999f, 400f, 1000f, 800f, 40f)
        assertFalse(g.finish(980f, 400f))
        g.begin(999f, 400f, 1000f, 800f, 40f)
        g.move(900f, 400f)
        assertTrue(g.claimed())
        assertFalse(g.finish(993f, 400f))
    }

    @Test
    fun systemOrMultitouchCancellationCannotCommit() {
        val g = gesture()
        g.begin(999f, 400f, 1000f, 800f, 40f)
        g.move(900f, 400f)
        g.cancel()
        assertFalse(g.finish(800f, 400f))
    }

    @Test
    fun diagonalAndOutwardMovesDoNotCommit() {
        val g = gesture()
        g.begin(999f, 400f, 1000f, 800f, 40f)
        assertFalse(g.finish(930f, 460f))
        g.begin(980f, 400f, 1000f, 800f, 40f)
        g.move(995f, 400f)
        assertFalse(g.finish(800f, 400f))
    }

    @Test
    fun excludesSystemCornersAndUsesCurrentWindowSize() {
        val g = gesture()
        assertFalse(g.begin(999f, 20f, 1000f, 800f, 40f))
        assertFalse(g.begin(999f, 790f, 1000f, 800f, 40f))
        assertTrue(g.begin(1438f, 900f, 1440f, 2304f, 40f))
        assertTrue(g.finish(1350f, 900f))
        assertFalse(g.begin(1438f, 900f, 2304f, 1440f, 40f))
        assertTrue(g.begin(2302f, 900f, 2304f, 1440f, 40f))
        assertTrue(g.finish(2200f, 900f))
    }
}
