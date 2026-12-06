package cn.paperfly.workbench

import cn.paperfly.workbench.stage.StageMotion
import org.junit.Test

import org.junit.Assert.*

class StageMotionTest {
    @Test
    fun retargetPreservesPositionAndVelocity() {
        val m = StageMotion(0.0)
        m.target(1000.0)
        for (i in 0 until 7) m.step(1.0 / 60)
        val position = m.value
        val velocity = m.velocity
        m.target(0.0)
        assertEquals(position, m.value, 0.0)
        assertEquals(velocity, m.velocity, 0.0)
        for (i in 0 until 90) m.step(1.0 / 60)
        assertEquals(0.0, m.value, 0.0)
        assertEquals(0.0, m.velocity, 0.0)
    }

    @Test
    fun anUnchangedSlotDoesNotMove() {
        val m = StageMotion(145.0)
        m.target(145.0)
        assertFalse(m.step(0.016))
        assertEquals(145.0, m.value, 0.0)
    }

    @Test
    fun settledSwapHasContinuousIntermediateFrames() {
        val m = StageMotion(400.0)
        m.target(1800.0)
        var old = m.value
        var frames = 0
        while (m.step(1.0 / 120) && frames++ < 150) {
            assertTrue(m.value >= old)
            assertTrue(m.value <= 1800.0)
            old = m.value
        }
        assertTrue(frames > 20)
        assertTrue(frames < 100)
        assertEquals(1800.0, m.value, 0.0)
    }

    @Test
    fun sharedDecayStepMatchesSingleStepAndShortCircuitsWhenSettled() {
        val dt = 1.0 / 60.0
        val clamped = StageMotion.clampDt(dt)
        val decay = StageMotion.decayFor(clamped)

        val single = StageMotion(120.0)
        val shared = StageMotion(120.0)
        single.target(1450.0)
        shared.target(1450.0)

        for (frame in 0 until 120) {
            val a = single.step(dt)
            val b = shared.stepWithDecay(clamped, decay)
            assertEquals(a, b)
            assertEquals(single.value, shared.value, 0.0)
            assertEquals(single.velocity, shared.velocity, 0.0)
        }

        val settled = StageMotion(500.0)
        assertFalse(settled.step(0.016))
        assertFalse(settled.stepWithDecay(clamped, decay))
        assertEquals(500.0, settled.value, 0.0)
        assertEquals(0.0, settled.velocity, 0.0)
    }
}
