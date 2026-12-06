package cn.paperfly.workbench

import cn.paperfly.workbench.stage.LayoutEngine
import kotlin.math.abs
import org.junit.Test

import org.junit.Assert.*

/** Checks layout properties instead of duplicating the placement algorithm. */
class LayoutEngineTest {
    @Test
    fun allLayoutsFitPhoneAndTabletInBothOrientations() {
        val screens = arrayOf(intArrayOf(1080, 2400), intArrayOf(2400, 1080), intArrayOf(2136, 3200), intArrayOf(3200, 2136))
        for (screen in screens) {
            for (count in 1..3) {
                for (mode in 0..2) {
                    val bounds = LayoutEngine.calculate(
                        screen[0], screen[1],
                        24, 96, 30, 72, count, mode,
                    )
                    assertValidLayout(bounds, count, 24, 96, screen[0] - 30, screen[1] - 72)
                }
            }
        }
    }

    @Test
    fun oneAppUsesSameInsetAreaRegardlessOfLayout() {
        val baseline = LayoutEngine.calculate(1080, 2400, 0, 100, 0, 80, 1, 0)[0]
        for (mode in 1..2) {
            assertArrayEquals(
                baseline,
                LayoutEngine.calculate(1080, 2400, 0, 100, 0, 80, 1, mode)[0],
            )
        }
        assertTrue(baseline[0] > 0)
        assertTrue(baseline[1] > 100)
        assertTrue(baseline[2] < 1080)
        assertTrue(baseline[3] < 2320)
    }

    @Test
    fun parallelLayoutHasEqualHeightAndAlmostEqualWidths() {
        val bounds = LayoutEngine.calculate(1081, 2400, 7, 90, 13, 45, 3, 0)
        for (i in 1 until bounds.size) {
            assertEquals(bounds[0][1], bounds[i][1])
            assertEquals(bounds[0][3], bounds[i][3])
            assertTrue(abs(width(bounds[0]) - width(bounds[i])) <= 1)
            assertTrue(bounds[i - 1][2] < bounds[i][0])
        }
    }

    @Test
    fun rowLayoutHasEqualWidthAndAlmostEqualHeights() {
        val bounds = LayoutEngine.calculate(2400, 1081, 7, 41, 13, 19, 3, 2)
        for (i in 1 until bounds.size) {
            assertEquals(bounds[0][0], bounds[i][0])
            assertEquals(bounds[0][2], bounds[i][2])
            assertTrue(abs(height(bounds[0]) - height(bounds[i])) <= 1)
            assertTrue(bounds[i - 1][3] < bounds[i][1])
        }
    }

    @Test
    fun focusLayoutKeepsPrimaryLargestAndAdaptsToOrientation() {
        val portrait = LayoutEngine.calculate(1080, 2400, 0, 90, 0, 60, 3, 1)
        val landscape = LayoutEngine.calculate(2400, 1080, 0, 60, 0, 45, 3, 1)
        for (i in 1..2) {
            assertTrue(area(portrait[0]) > area(portrait[i]))
            assertTrue(area(landscape[0]) > area(landscape[i]))
            assertTrue("Portrait auxiliaries should sit below primary", portrait[0][3] < portrait[i][1])
            assertTrue("Landscape auxiliaries should sit beside primary", landscape[0][2] < landscape[i][0])
        }
    }

    @Test
    fun minimumUsableAreaStillProducesNonemptyNonoverlappingWindows() {
        for (count in 1..3) {
            for (mode in 0..2) {
                val bounds = LayoutEngine.calculate(220, 280, 50, 80, 50, 80, count, mode)
                assertValidLayout(bounds, count, 50, 80, 170, 200)
            }
        }
    }

    @Test
    fun extremeLegalDimensionsDoNotOverflowCoordinates() {
        // Keeps intermediate arithmetic safe even if display metadata is unexpectedly large.
        for (count in 1..3) {
            for (mode in 0..2) {
                val bounds = LayoutEngine.calculate(
                    Int.MAX_VALUE, Int.MAX_VALUE,
                    12, 48, 24, 96, count, mode,
                )
                assertValidLayout(bounds, count, 12, 48, Int.MAX_VALUE - 24, Int.MAX_VALUE - 96)
            }
        }
    }

    @Test
    fun rejectsInvalidAppCountsAndLayoutModes() {
        for (count in intArrayOf(Int.MIN_VALUE, -1, 0, 4, Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) {
                LayoutEngine.calculate(1080, 2400, 0, 0, 0, 0, count, 0)
            }
        }
        for (mode in intArrayOf(Int.MIN_VALUE, -1, 3, Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) {
                LayoutEngine.calculate(1080, 2400, 0, 0, 0, 0, 1, mode)
            }
        }
    }

    @Test
    fun rejectsInvalidScreenAndInsetsWithoutArithmeticWraparound() {
        val invalid = arrayOf(
            intArrayOf(0, 2400, 0, 0, 0, 0),
            intArrayOf(1080, -1, 0, 0, 0, 0),
            intArrayOf(1080, 2400, -1, 0, 0, 0),
            intArrayOf(1080, 2400, 0, -1, 0, 0),
            intArrayOf(1080, 2400, 0, 0, -1, 0),
            intArrayOf(1080, 2400, 0, 0, 0, -1),
            intArrayOf(119, 2400, 0, 0, 0, 0),
            intArrayOf(1080, 119, 0, 0, 0, 0),
            intArrayOf(1080, 2400, 500, 0, 500, 0),
            intArrayOf(1080, 2400, Int.MAX_VALUE, 0, Int.MAX_VALUE, 0),
            intArrayOf(1080, 2400, 0, Int.MAX_VALUE, 0, Int.MAX_VALUE),
            intArrayOf(Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, 0, 1, 0),
        )
        for (v in invalid) {
            assertThrows(IllegalArgumentException::class.java) {
                LayoutEngine.calculate(v[0], v[1], v[2], v[3], v[4], v[5], 2, 0)
            }
        }
    }

    private fun assertValidLayout(
        bounds: Array<IntArray>,
        count: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        assertEquals(count, bounds.size)
        for (window in bounds) {
            assertEquals(4, window.size)
            assertTrue("Window starts inside usable display", window[0] >= left && window[1] >= top)
            assertTrue("Window ends inside usable display", window[2] <= right && window[3] <= bottom)
            assertTrue("Window has positive width", window[2] > window[0])
            assertTrue("Window has positive height", window[3] > window[1])
        }
        for (i in bounds.indices) {
            for (j in i + 1 until bounds.size) {
                val a = bounds[i]
                val b = bounds[j]
                assertTrue(
                    "Windows must not overlap",
                    a[2] <= b[0] || b[2] <= a[0] || a[3] <= b[1] || b[3] <= a[1],
                )
            }
        }
    }

    private fun width(bounds: IntArray): Long = bounds[2].toLong() - bounds[0]
    private fun height(bounds: IntArray): Long = bounds[3].toLong() - bounds[1]
    private fun area(bounds: IntArray): Long = width(bounds) * height(bounds)
}
