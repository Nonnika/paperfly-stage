package cn.paperfly.workbench

import cn.paperfly.workbench.stage.StageFullscreenMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StageFullscreenMotionTest {
    @Test
    fun sceneInsetChangeKeepsRailEdgesInTheSameScreenPosition() {
        val motion = StageFullscreenMotion()
        motion.begin(true, 12, 24, 56f, 400f)
        assertEquals(12, motion.shiftX(0))
        assertEquals(24, motion.shiftY(0))
        motion.layoutApplied(motion.shiftY(0), 8f, 420f)

        assertEquals(80f, motion.railTop(8f), 0f)
        assertEquals(424f, motion.railBottom(420f), 0f)
        assertTrue(motion.step(0.016))
        assertTrue(motion.railTop(8f) < 80f)
        for (frame in 0 until 120) {
            if (!motion.active()) break
            motion.step(0.016)
        }
        assertFalse(motion.active())
        assertEquals(8f, motion.railTop(8f), 0f)
        assertEquals(420f, motion.railBottom(420f), 0f)
        assertEquals(1f, motion.progress(), 0f)
    }

    @Test
    fun reversingMidflightPreservesTheCurrentScreenPoseAndOpacity() {
        val motion = StageFullscreenMotion()
        motion.begin(true, 12, 24, 56f, 400f)
        motion.layoutApplied(motion.shiftY(0), 8f, 420f)
        motion.step(0.04)
        val visibleTop = motion.railTop(8f)
        val visibleBottom = motion.railBottom(420f)
        val progress = motion.progress()

        motion.begin(false, 0, 0, 8f, 420f)
        motion.layoutApplied(motion.shiftY(24), 56f, 400f)

        assertEquals(visibleTop, motion.railTop(56f) + 24f, 0.001f)
        assertEquals(visibleBottom, motion.railBottom(400f) + 24f, 0.001f)
        assertEquals(progress, motion.progress(), 0f)
        for (frame in 0 until 120) {
            if (!motion.active()) break
            motion.step(0.016)
        }
        assertFalse(motion.active())
        assertEquals(0f, motion.progress(), 0f)
    }

    @Test
    fun settlingWhileBackgroundedDoesNotReplayWhenLayoutReturns() {
        val motion = StageFullscreenMotion()
        motion.begin(true, 12, 24, 56f, 400f)
        motion.finish()

        assertFalse(motion.layoutApplied(motion.shiftY(0), 8f, 420f))
        assertFalse(motion.active())
        assertEquals(1f, motion.progress(), 0f)
        assertEquals(8f, motion.railTop(8f), 0f)
    }
}
