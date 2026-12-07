package cn.paperfly.workbench.stage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The portrait-hint placement used to be computed inside a `LinearLayout` that positioned itself,
 * which made the "is there a usable gap?" rule impossible to test. It is now plain geometry on the
 * state object, so the edge cases are pinned here.
 */
class PortraitLayoutHintStateTest {

    private val outer = StageLayout.Bounds(0f, 0f, 1000f, 700f)

    @Test
    fun hidesWhenThereIsNoContentRect() {
        val state = PortraitLayoutHintState()
        val shown = state.place(outer, null, suggestFullscreen = false, density = 2f, onAccept = {}, onFollow = {})
        assertFalse(shown)
        assertFalse(state.isVisible)
    }

    @Test
    fun hidesWhenContentFillsTheWholeScene() {
        val state = PortraitLayoutHintState()
        val shown = state.place(outer, outer, suggestFullscreen = false, density = 2f, onAccept = {}, onFollow = {})
        assertFalse(shown)
        assertFalse(state.isVisible)
    }

    @Test
    fun placesInTheWiderGap() {
        val state = PortraitLayoutHintState()
        // Content pushed to the left: the right gap is the wide one.
        val content = StageLayout.Bounds(0f, 100f, 600f, 600f)
        val shown = state.place(outer, content, suggestFullscreen = false, density = 2f, onAccept = {}, onFollow = {})

        assertTrue(shown)
        assertTrue(state.isVisible)
        val placement = state.placement.value
        assertNotNull(placement)
        // 1000 - 600 = 400px of gap on a 2x density screen leaves room for the 190dp cap.
        assertTrue("notice should sit right of the content", placement!!.left >= 600f)
    }

    @Test
    fun hidesWhenTheGapIsNarrowerThanTheMinimum() {
        val state = PortraitLayoutHintState()
        // 40px gap at 2x density is 20dp: far below the 150dp minimum.
        val content = StageLayout.Bounds(0f, 0f, 960f, 700f)
        val shown = state.place(outer, content, suggestFullscreen = false, density = 2f, onAccept = {}, onFollow = {})
        assertFalse(shown)
        assertFalse(state.isVisible)
    }

    @Test
    fun acceptRunsTheActionAndHides() {
        val state = PortraitLayoutHintState()
        var accepted = 0
        state.place(
            outer, StageLayout.Bounds(0f, 0f, 600f, 600f), suggestFullscreen = true, density = 2f,
            onAccept = { accepted++ }, onFollow = {},
        )
        state.onAccept()
        assertTrue(state.isVisible.not())
        assertTrue("action must run exactly once", accepted == 1)
    }

    @Test
    fun hideDropsPendingActions() {
        val state = PortraitLayoutHintState()
        var followed = 0
        state.place(
            outer, StageLayout.Bounds(0f, 0f, 600f, 600f), suggestFullscreen = false, density = 2f,
            onAccept = {}, onFollow = { followed++ },
        )
        state.hide()
        state.onFollow()
        assertTrue("a hidden notice must not fire", followed == 0)
    }
}
