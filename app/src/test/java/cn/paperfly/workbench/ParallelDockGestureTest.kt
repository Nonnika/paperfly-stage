package cn.paperfly.workbench

import cn.paperfly.workbench.stage.ParallelDockGesture
import org.junit.Test

import org.junit.Assert.*

class ParallelDockGestureTest {
    @Test
    fun upwardSwipeClaimsAndRevealsTheDock() {
        val gesture = ParallelDockGesture(8f, 28f)
        gesture.begin(100f, 200f)
        assertFalse(gesture.move(100f, 190f))
        assertTrue(gesture.move(102f, 160f))
        assertTrue(gesture.claimed())
        assertTrue(gesture.finish())
        assertFalse(gesture.claimed())
    }

    @Test
    fun tapAndHorizontalScrollDoNotReveal() {
        val tap = ParallelDockGesture(8f, 28f)
        tap.begin(100f, 200f)
        assertFalse(tap.move(102f, 198f))
        assertFalse(tap.finish())

        val horizontal = ParallelDockGesture(8f, 28f)
        horizontal.begin(100f, 200f)
        assertFalse(horizontal.move(150f, 198f))
        assertFalse(horizontal.finish())
    }

    @Test
    fun downwardSwipeAndCancelDoNotReveal() {
        val down = ParallelDockGesture(8f, 28f)
        down.begin(100f, 100f)
        assertFalse(down.move(100f, 160f))
        assertFalse(down.finish())

        val cancelled = ParallelDockGesture(8f, 28f)
        cancelled.begin(100f, 200f)
        assertTrue(cancelled.move(100f, 160f))
        cancelled.cancel()
        assertFalse(cancelled.claimed())
        assertFalse(cancelled.finish())
    }
}
