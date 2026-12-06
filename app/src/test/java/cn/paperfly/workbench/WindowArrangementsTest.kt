package cn.paperfly.workbench

import cn.paperfly.workbench.model.WindowArrangements
import org.junit.Test

import cn.paperfly.workbench.model.*
import org.junit.Assert.*

class WindowArrangementsTest {
    @Test
    fun tilePresetsStayInBoundsWithoutOverlapInEitherOrientation() {
        for (horizontal in booleanArrayOf(true, false)) {
            for (count in 1..36) {
                for (i in 0 until count) {
                    val a = WindowArrangements.tile(i, count, horizontal)
                    assertTrue(a.x + a.width <= 1.0001f)
                    assertTrue(a.y + a.height <= 1.0001f)
                    for (j in 0 until i) {
                        val b = WindowArrangements.tile(j, count, horizontal)
                        assertTrue(
                            a.x + a.width <= b.x + 0.0001f ||
                                b.x + b.width <= a.x + 0.0001f ||
                                a.y + a.height <= b.y + 0.0001f ||
                                b.y + b.height <= a.y + 0.0001f,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun halvesMeetAtMiddle() {
        val left = WindowArrangements.half(false, true)
        val right = WindowArrangements.half(true, true)
        assertEquals(left.width, right.x, 0f)
        assertEquals(1f, right.x + right.width, 0f)
        val bottom = WindowArrangements.half(true, false)
        assertEquals(0.5f, bottom.y, 0f)
        assertEquals(1f, bottom.width, 0f)
    }
}
