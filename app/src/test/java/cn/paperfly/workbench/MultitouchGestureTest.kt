package cn.paperfly.workbench

import cn.paperfly.workbench.stage.MultitouchGesture
import org.junit.Test

import org.junit.Assert.*

class MultitouchGestureTest {
    private fun gesture(x: Float, y: Float, r: Float, pointerCount: Int = 4): Int {
        val g = MultitouchGesture(64f)
        g.begin(400f, 400f, 200f, pointerCount)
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
        assertEquals(MultitouchGesture.HOME, gesture(400f, 400f, 90f, 4))
        assertEquals(MultitouchGesture.NONE, gesture(400f, 400f, 150f, 4))
    }

    @Test
    fun fiveFingerPinchOpensAppsOnMoveAndFinish() {
        assertEquals(MultitouchGesture.APPS, gesture(400f, 400f, 110f, 5))
        assertEquals(MultitouchGesture.NONE, gesture(400f, 400f, 160f, 5))

        val g = MultitouchGesture(64f)
        g.begin(400f, 400f, 200f, 5)
        assertEquals(MultitouchGesture.NONE, g.move(400f, 400f, 160f))
        assertEquals(MultitouchGesture.APPS, g.move(400f, 400f, 110f))
        assertEquals(MultitouchGesture.NONE, g.finish(400f, 400f, 90f))
    }

    @Test
    fun fourFingerMoveDoesNotTriggerApps() {
        val g = MultitouchGesture(64f)
        g.begin(400f, 400f, 200f, 4)
        assertEquals(MultitouchGesture.NONE, g.move(400f, 400f, 90f))
        assertEquals(MultitouchGesture.HOME, g.finish(400f, 400f, 90f))
    }

    @Test
    fun fiveFingerSwipeStillSwitchesWindows() {
        assertEquals(MultitouchGesture.NEXT, gesture(300f, 405f, 200f, 5))
        assertEquals(MultitouchGesture.PREVIOUS, gesture(500f, 405f, 200f, 5))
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
