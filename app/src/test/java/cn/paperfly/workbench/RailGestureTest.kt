package cn.paperfly.workbench

import cn.paperfly.workbench.stage.RailGesture
import org.junit.Test

import org.junit.Assert.*

class RailGestureTest {
    @Test
    fun smallMovementRemainsTap() {
        val g = RailGesture(8f)
        g.begin(100f, 100f)
        g.move(105f, 104f)
        assertTrue(g.tap())
        assertFalse(g.dismiss(200f, 54f, 0f, 400f))
    }

    @Test
    fun eitherDirectionCanDismiss() {
        for (direction in intArrayOf(-1, 1)) {
            val g = RailGesture(8f)
            g.begin(100f, 100f)
            g.move(100f + direction * 90f, 103f)
            assertTrue(g.dismiss(200f, 54f, 0f, 400f))
            assertFalse(g.tap())
        }
    }

    @Test
    fun verticalScrollCannotBecomeDismissalWhenFingerDrifts() {
        val g = RailGesture(8f)
        g.begin(100f, 100f)
        g.move(104f, 125f)
        g.move(250f, 300f)
        assertEquals(RailGesture.VERTICAL, g.axis)
        assertFalse(g.dismiss(200f, 54f, 0f, 400f))
    }

    @Test
    fun shortHorizontalDragIsNotTapOrDismissal() {
        val g = RailGesture(8f)
        g.begin(100f, 100f)
        g.move(125f, 101f)
        assertEquals(RailGesture.HORIZONTAL, g.axis)
        assertFalse(g.tap())
        assertFalse(g.dismiss(200f, 54f, 0f, 400f))
    }

    @Test
    fun ambiguousDiagonalDoesNotTriggerTap() {
        val g = RailGesture(8f)
        g.begin(100f, 100f)
        g.move(130f, 130f)
        assertFalse(g.tap())
        assertFalse(g.dismiss(200f, 54f, 0f, 400f))
    }

    @Test
    fun inwardMovementCanStartMergeWithoutLongPress() {
        val left = RailGesture(8f)
        left.begin(100f, 100f)
        left.move(125f, 102f)
        assertTrue(left.towardMain(false))
        assertFalse(left.towardMain(true))
        val right = RailGesture(8f)
        right.begin(300f, 100f)
        right.move(275f, 102f)
        assertTrue(right.towardMain(true))
        assertFalse(right.towardMain(false))
    }

    @Test
    fun outwardAndVerticalMovementStayOutsideMerge() {
        val outward = RailGesture(8f)
        outward.begin(100f, 100f)
        outward.move(75f, 102f)
        assertFalse(outward.towardMain(false))
        val vertical = RailGesture(8f)
        vertical.begin(100f, 100f)
        vertical.move(102f, 130f)
        assertFalse(vertical.towardMain(false))
    }

    @Test
    fun mergeProgressIsDirectionalAndBounded() {
        val g = RailGesture(8f)
        g.begin(100f, 100f)
        g.move(250f, 102f)
        assertEquals(0.75f, g.mergeProgress(200f, false), 0.0001f)
        assertEquals(0f, g.mergeProgress(200f, true), 0.0001f)
        g.move(500f, 102f)
        assertEquals(1f, g.mergeProgress(200f, false), 0.0001f)
    }

    @Test
    fun portraitSwipeCanDismissBeforeReachingEitherScreenEdge() {
        for (direction in intArrayOf(-1, 1)) {
            val gesture = RailGesture(26f)
            val start = if (direction < 0) 132 else 1148
            gesture.begin(start.toFloat(), 1180f)
            gesture.move((start + direction * 65).toFloat(), 1182f)
            assertFalse(gesture.dismiss(217f, 176f, 0f, 1280f))
            gesture.move((start + direction * 117).toFloat(), 1183f)
            assertTrue(gesture.dismiss(217f, 176f, 0f, 1280f))
        }
    }

    @Test
    fun plentifulRoomKeepsOrdinaryThresholdAndEdgeTapsKeepSlopProtection() {
        val gesture = RailGesture(8f)
        gesture.begin(260f, 100f)
        gesture.move(200f, 100f)
        assertFalse(gesture.dismiss(220f, 70f, 0f, 400f))
        gesture.move(189f, 100f)
        assertTrue(gesture.dismiss(220f, 70f, 0f, 400f))

        gesture.begin(13f, 100f)
        gesture.move(1f, 100f)
        assertFalse(gesture.dismiss(220f, 70f, 0f, 400f))
    }
}
