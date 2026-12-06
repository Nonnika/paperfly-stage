package cn.paperfly.workbench

import cn.paperfly.workbench.stage.RailLayout
import org.junit.Test

import org.junit.Assert.*

class RailLayoutTest {
    @Test
    fun smallListCentersAndCannotScroll() {
        assertEquals(100f, RailLayout.itemTop(0, 2, 150f, 500f, 100f), 0.01f)
        assertEquals(0f, RailLayout.maxOffset(2, 150f, 500f), 0.01f)
    }

    @Test
    fun longListRetainsReadableSizeAndCanReachLastItem() {
        val max = RailLayout.maxOffset(11, 140f, 560f)
        assertEquals(980f, max, 0.01f)
        assertEquals(420f, RailLayout.itemTop(10, 11, 140f, 560f, max), 0.01f)
    }

    @Test
    fun removingAtEndClampsScrollInsteadOfLosingAllWindows() {
        assertEquals(140f, RailLayout.clamp(800f, 5, 140f, 560f), 0.01f)
        assertEquals(0f, RailLayout.clamp(800f, 1, 140f, 560f), 0.01f)
    }

    @Test
    fun negativeOrExcessScrollStaysWithinBounds() {
        assertEquals(0f, RailLayout.clamp(-80f, 8, 140f, 560f), 0.01f)
        assertEquals(560f, RailLayout.clamp(900f, 8, 140f, 560f), 0.01f)
    }
}
