package cn.paperfly.workbench

import cn.paperfly.workbench.stage.PortraitCompatibility
import cn.paperfly.workbench.stage.StageLayout
import org.junit.Test

import org.junit.Assert.*

class PortraitCompatibilityTest {
    @Test
    fun narrowFixedPortraitUsesItsActualWidthAndKeepsMemoryThroughResize() {
        val window = PortraitCompatibility.Window()
        assertTrue(
            window.observe(
                PortraitCompatibility.ActivityLayout(HOME, true, true, 704, 0, 1366, 808),
                2070,
                808,
            ),
        )
        assertTrue(window.isNarrowLetterbox(2070, 808, 520))
        val content = window.content(LANDSCAPE, 2070, 808)!!
        assertEquals(1228f, content.left, 0.01f)
        assertEquals(1890f, content.right, 0.01f)
        val size = window.canvas(LANDSCAPE, 520, true)!!
        assertTrue(size.portraitCompatibility)
        assertEquals(808, size.height)
        assertTrue(size.width in 660..662)
        assertTrue(size.width * 160 / size.density >= 360)
        assertFalse(
            window.observe(
                PortraitCompatibility.ActivityLayout(HOME, true, false, 0, 0, 0, 0),
                size.width,
                size.height,
            ),
        )
        assertNotNull(window.canvas(LANDSCAPE, 520, true))
        assertFalse(
            window.observe(
                PortraitCompatibility.ActivityLayout("example.app/.Search", true, false, 0, 0, 0, 0),
                size.width,
                size.height,
            ),
        )
        assertNotNull(window.canvas(LANDSCAPE, 520, true))
        assertTrue(PortraitCompatibility.needsMoreHeight(size.width, 520))
        assertNull(window.canvas(StageLayout.Bounds(0f, 0f, 2218f, 1280f), 520, true))
        assertNull(window.canvas(StageLayout.Bounds(0f, 0f, 984f, 2300f), 520, true))
    }

    @Test
    fun landscapePageAndUnprovenBoundsRespectTheExistingLayout() {
        val window = PortraitCompatibility.Window()
        window.observe(
            PortraitCompatibility.ActivityLayout(HOME, true, true, 704, 0, 1366, 808),
            2070,
            808,
        )
        assertTrue(
            window.observe(
                PortraitCompatibility.ActivityLayout("example.app/.Video", false, false, 0, 0, 0, 0),
                662,
                808,
            ),
        )
        assertNull(window.canvas(LANDSCAPE, 520, true))
        window.observe(
            PortraitCompatibility.ActivityLayout(HOME, true, true, -1, 0, 400, 808),
            2070,
            808,
        )
        assertFalse(window.isNarrowLetterbox(2070, 808, 520))
        assertNull(window.canvas(LANDSCAPE, 520, true))
    }

    @Test
    fun landscapeLetterboxClearsPortraitEvenWithAnUnchangedDeclaration() {
        val window = PortraitCompatibility.Window()
        window.observe(
            PortraitCompatibility.ActivityLayout(HOME, true, true, 704, 0, 1366, 808),
            2070,
            808,
        )
        assertNotNull(window.canvas(LANDSCAPE, 520, true))
        assertTrue(
            window.observe(
                PortraitCompatibility.ActivityLayout(HOME, true, true, 0, 218, 662, 590),
                662,
                808,
            ),
        )
        assertNull(window.canvas(LANDSCAPE, 520, true))
    }

    @Test
    fun portraitDisplayFitsWithoutStretchInWideCardOrSmallerPreview() {
        val normal = StageLayout.fitPortraitCanvas(LANDSCAPE, 662, 808, true)
        assertEquals(662f, normal.width(), 0.01f)
        assertEquals(808f, normal.height(), 0.01f)
        val preview = StageLayout.fitPortraitCanvas(StageLayout.Bounds(0f, 0f, 200f, 200f), 662, 808, true)
        assertEquals(662f / 808f, preview.width() / preview.height(), 0.001f)
    }

    companion object {
        private const val HOME = "example.app/.Home"
        private val LANDSCAPE = StageLayout.Bounds(524f, 27f, 2594f, 835f)
    }
}
