package cn.paperfly.workbench.stage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The navigation pill used to decide "which buttons fit" inside a View with mutable flags and a
 * `fit(width)` call. The rule is now a pure function, so it is pinned here instead of relying on
 * screenshots of three tablet widths.
 */
class StageControlsLayoutTest {

    @Test
    fun narrowRailShowsOnlyMenu() {
        val layout = StageControlsLayout.forWidth(widthDp = 60f)
        assertFalse(layout.showBack)
        assertFalse(layout.showMode)
        assertFalse(layout.showLabel)
    }

    @Test
    fun modeSwitchAppearsBeforeBack() {
        // 112dp is where the mode switch joins; back needs a second 48dp button.
        val modeOnly = StageControlsLayout.forWidth(widthDp = 80f)
        assertFalse(modeOnly.showMode)
        val withMode = StageControlsLayout.forWidth(widthDp = 112f)
        assertTrue(withMode.showMode)
    }

    @Test
    fun backAppearsOnceTwoButtonsFit() {
        val noBack = StageControlsLayout.forWidth(widthDp = 96f)
        assertFalse(noBack.showBack)
        val withBack = StageControlsLayout.forWidth(widthDp = 98f)
        assertTrue(withBack.showBack)
    }

    @Test
    fun wideRailShowsAllThreeControls() {
        val layout = StageControlsLayout.forWidth(widthDp = 190f)
        assertTrue(layout.showBack)
        assertTrue(layout.showMode)
    }

    @Test
    fun labelOnlyAppearsWhenThereIsRoomToSpare() {
        val tight = StageControlsLayout.forWidth(widthDp = 150f, menuLabelWidthDp = 30f)
        val roomy = StageControlsLayout.forWidth(widthDp = 260f, menuLabelWidthDp = 30f)
        assertFalse(tight.showLabel)
        assertTrue(roomy.showLabel)
    }

    @Test
    fun actionsNeverCollapseBelowTheirTapTarget() {
        for (width in intArrayOf(60, 90, 120, 160, 220)) {
            val layout = StageControlsLayout.forWidth(width.toFloat())
            assertTrue("action width at $width", layout.actionWidthDp >= 32f)
            assertTrue("menu width at $width", layout.menuWidthDp >= 34f)
        }
    }
}
