package cn.paperfly.workbench

import cn.paperfly.workbench.home.domain.HomePresentation
import org.junit.Test

import org.junit.Assert.*

class HomePresentationTest {
    @Test
    fun readyCurrentHasTwoDistinctEntries() {
        val value = HomePresentation.create(true, true, false, false, true, true, null)
        assertEquals(HomePresentation.Primary.CONTINUE, value.primary)
        assertTrue(value.showWorkspace)
        assertTrue(value.showRecent)
        assertTrue(value.primaryEnabled())
        assertTrue(value.recentEnabled())
    }

    @Test
    fun emptyShowsExplicitRecentEntryOnlyWhenAutomaticImportIsOff() {
        val disabled = HomePresentation.create(true, true, false, false, false, false, null)
        assertEquals(HomePresentation.Primary.OPEN, disabled.primary)
        assertTrue(disabled.recentEnabled())
        val enabled = HomePresentation.create(true, true, false, false, false, true, null)
        assertEquals(HomePresentation.Primary.OPEN, enabled.primary)
        assertFalse(enabled.showRecent)
    }

    @Test
    fun unauthorizedKeepsConfigurationButRoutesPrimaryToActivation() {
        val value = HomePresentation.create(false, true, false, false, true, false, null)
        assertEquals(HomePresentation.Primary.ACTIVATE, value.primary)
        assertFalse(value.showWorkspace)
        assertFalse(value.showRecent)
        assertTrue(value.actionsEnabled)
    }

    @Test
    fun loadingAndProgressDisableDuplicateActions() {
        assertEquals(
            HomePresentation.Primary.LOADING,
            HomePresentation.create(true, false, false, false, false, false, null).primary,
        )
        val opening = HomePresentation.create(true, true, true, false, true, false, null)
        assertTrue(opening.primaryOpening)
        assertFalse(opening.primaryEnabled())
        assertFalse(opening.actionsEnabled)
        val recent = HomePresentation.create(true, true, true, true, true, false, null)
        assertTrue(recent.recentOpening)
        assertFalse(recent.recentEnabled())
    }

    @Test
    fun failureOffersRetryWithoutOpeningContent() {
        val value = HomePresentation.create(true, false, false, false, false, false, "读取失败")
        assertEquals(HomePresentation.Primary.RETRY, value.primary)
        assertTrue(value.primaryEnabled())
        assertFalse(value.actionsEnabled)
        assertFalse(value.showRecent)
    }

    @Test
    fun connectionPrimaryChangesWithAuthorization() {
        assertTrue(HomePresentation.create(false, true, false, false, true, false, null).connecting())
        assertFalse(HomePresentation.create(true, true, false, false, true, false, null).connecting())
    }
}
