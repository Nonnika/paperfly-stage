package cn.paperfly.workbench

import cn.paperfly.workbench.stage.UiMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiMotionTest {
    @Test
    fun underdampedSpringOvershootsAndSettlesCleanly() {
        val spring = UiMotion.Spring(0.0, UiMotion.BOUNCY, 0.05)
        spring.target(500.0)
        var maxSeen = 0.0
        var frames = 0
        while (spring.step(1.0 / 120.0) && frames < 400) {
            if (spring.value > maxSeen) maxSeen = spring.value
            frames++
        }
        assertTrue("Underdamped BOUNCY spring should overshoot target slightly", maxSeen > 500.0)
        assertTrue("Spring should settle well within 400 frames at 120Hz", frames < 300)
        assertFalse(spring.moving())
        assertEquals(500.0, spring.value, 0.0)
        assertEquals(0.0, spring.velocity, 0.0)
    }

    @Test
    fun criticallyDampedSpringApproachesMonotonicallyWithoutOvershoot() {
        val spring = UiMotion.Spring(100.0, UiMotion.Spec(400.0, 1.0), 0.05)
        spring.target(900.0)
        var previous = spring.value
        var frames = 0
        while (spring.step(1.0 / 60.0) && frames < 200) {
            assertTrue("Critically damped spring must not move backwards", spring.value >= previous)
            assertTrue("Critically damped spring must not overshoot", spring.value <= 900.0)
            previous = spring.value
            frames++
        }
        assertEquals(900.0, spring.value, 0.0)
        assertEquals(0.0, spring.velocity, 0.0)
    }

    @Test
    fun overdampedSpringSettlesWithoutOvershoot() {
        val spring = UiMotion.Spring(0.0, UiMotion.Spec(300.0, 1.35), 0.05)
        spring.target(400.0)
        var previous = spring.value
        var frames = 0
        while (spring.step(1.0 / 60.0) && frames < 300) {
            assertTrue(spring.value >= previous)
            assertTrue(spring.value <= 400.0)
            previous = spring.value
            frames++
        }
        assertEquals(400.0, spring.value, 0.0)
        assertEquals(0.0, spring.velocity, 0.0)
    }

    @Test
    fun retargetingMidFlightPreservesPositionAndVelocity() {
        val spring = UiMotion.Spring(0.0, UiMotion.SNAPPY, 0.05)
        spring.target(1000.0)
        for (i in 0 until 6) spring.step(1.0 / 60.0)
        val pos = spring.value
        val vel = spring.velocity
        assertTrue(pos > 0.0)
        assertTrue(vel > 0.0)

        spring.target(0.0)
        assertEquals(pos, spring.value, 0.0)
        assertEquals(vel, spring.velocity, 0.0)

        var frames = 0
        while (spring.step(1.0 / 60.0) && frames < 300) frames++
        assertEquals(0.0, spring.value, 0.0)
        assertEquals(0.0, spring.velocity, 0.0)
    }

    @Test
    fun largeDtIsClampedAndZeroDeltaShortCircuits() {
        val settled = UiMotion.Spring(250.0, UiMotion.SMOOTH)
        assertFalse(settled.step(0.016))
        assertEquals(250.0, settled.value, 0.0)

        val clamped = UiMotion.Spring(0.0, UiMotion.BOUNCY)
        clamped.target(100.0)
        assertTrue(clamped.step(10.0))
        assertTrue("Clamped dt must not explode spring position", clamped.value.isFinite() && clamped.value < 200.0)
    }
}
