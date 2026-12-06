package cn.paperfly.workbench

import cn.paperfly.workbench.stage.StageGeometry
import org.junit.Test

import org.junit.Assert.*

class StageGeometryTest {
    @Test
    fun mainWindowLeavesRailAndSystemBarsClear() {
        val bounds = StageGeometry.primary(2304, 1440, 120, 30, 390, 1f)
        assertTrue(bounds[0] > 390)
        assertTrue(bounds[1] > 120)
        assertTrue(bounds[2] < 2304)
        assertTrue(bounds[3] < 1410)
    }

    @Test
    fun scaledSurfaceEndsAtTheSamePhysicalPosition() {
        val unscaled = StageGeometry.primary(2304, 1440, 120, 30, 390, 1f)
        val scaled = StageGeometry.primary(2304, 1440, 120, 30, 390, 0.76f)
        assertEquals(unscaled[0], scaled[0])
        assertEquals(unscaled[1], scaled[1])
        assertEquals(unscaled[2].toDouble(), scaled[0] + (scaled[2] - scaled[0]) * 0.76, 1.0)
        assertEquals(unscaled[3].toDouble(), scaled[1] + (scaled[3] - scaled[1]) * 0.76, 1.0)
    }

    @Test
    fun portraitKeepsAnInteractivePrimaryRegion() {
        val rect = StageGeometry.primary(1080, 2400, 80, 100, 205, 1f)
        assertTrue(rect[2] - rect[0] > 700)
        assertTrue(rect[3] - rect[1] > 2000)
    }

    @Test
    fun rejectsImpossibleOrNonfiniteGeometry() {
        assertThrows(IllegalArgumentException::class.java) { StageGeometry.primary(320, 600, 0, 0, 280, 1f) }
        assertThrows(IllegalArgumentException::class.java) { StageGeometry.primary(1080, 2400, 0, 0, 200, Float.NaN) }
        assertThrows(IllegalArgumentException::class.java) { StageGeometry.primary(1080, 2400, 0, 0, 200, 0.1f) }
    }

    @Test
    fun allowsSwitchingBetweenFullAndFreeformOnly() {
        assertTrue(StageGeometry.isolated(7, 7, 0, 0, 0, 1, 1, intArrayOf(7)))
        assertTrue(StageGeometry.isolated(7, 7, 0, 0, 0, 1, 5, intArrayOf(7)))
        for (mode in intArrayOf(0, 2, 6, 102)) {
            assertFalse(StageGeometry.isolated(7, 7, 0, 0, 0, 1, mode, intArrayOf(7)))
        }
    }

    @Test
    fun refusesOtherUsersDisplaysHomeAndSharedTasks() {
        assertFalse(StageGeometry.isolated(7, 7, 0, 10, 0, 1, 5, intArrayOf(7)))
        assertFalse(StageGeometry.isolated(7, 7, 1, 0, 0, 1, 5, intArrayOf(7)))
        assertFalse(StageGeometry.isolated(7, 7, 0, 0, 0, 2, 1, intArrayOf(7)))
        assertFalse(StageGeometry.isolated(7, 7, 0, 0, 0, 1, 5, intArrayOf(7, 9)))
        assertFalse(StageGeometry.isolated(7, 7, 0, 0, 0, 1, 5, null))
    }

    @Test
    fun refusesStaleIds() {
        assertFalse(StageGeometry.isolated(8, 7, 0, 0, 0, 1, 5, intArrayOf(8)))
        assertFalse(StageGeometry.isolated(7, 7, 0, 0, 0, 1, 5, intArrayOf(8)))
    }
}
