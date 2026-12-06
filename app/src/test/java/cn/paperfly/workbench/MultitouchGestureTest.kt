package cn.paperfly.workbench

import org.junit.Assert.*
import org.junit.Test

class MultitouchGestureTest {
    private fun gesture(x: Float, y: Float, r: Float): Int {
        val g = MultitouchGesture(64f)
        g.begin(400f, 400f, 200f)
        return g.finish(x, y, r)
    }

    @Test
    fun directionRequiresDistanceAndDominance() {
        assertEquals(MultitouchGesture.NEXT, gesture(300f, 405f, 200f))
        assertEquals(MultitouchGesture.PREVIOUS, gesture(500f, 405f, 200f))
        assertEquals(MultitouchGesture.NONE, gesture(400f, 300f, 200f))
        assertEquals(MultitouchGesture.NONE, gesture(420f, 400f, 200f))
        assertEquals(MultitouchGesture.NONE, gesture(300f, 300f, 200f))
        assertEquals(MultitouchGesture.NONE, gesture(400f, 500f, 200f))
    }

    @Test
    fun pinchIsDistinctFromSwipe() {
        assertEquals(MultitouchGesture.HOME, gesture(400f, 400f, 90f))
        assertEquals(MultitouchGesture.NONE, gesture(400f, 400f, 150f))
    }

    @Test
    fun cancelAndFinishCannotRepeat() {
        val g = MultitouchGesture(64f)
        g.begin(100f, 100f, 200f)
        g.cancel()
        assertEquals(0, g.finish(0f, 100f, 200f))
        g.begin(100f, 100f, 200f)
        assertEquals(1, g.finish(0f, 100f, 200f))
        assertEquals(0, g.finish(0f, 100f, 200f))
    }
}
