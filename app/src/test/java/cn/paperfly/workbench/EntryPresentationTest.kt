package cn.paperfly.workbench

import cn.paperfly.workbench.home.domain.EntryPresentation
import org.junit.Test

import org.junit.Assert.*

class EntryPresentationTest {
    @Test
    fun automaticEntryHidesHomeWhileConnectionCanStillAttach() {
        assertTrue(EntryPresentation.hideHome(true, false, false, false, false))
    }

    @Test
    fun connectedAutomaticEntryNeverExposesHome() {
        assertTrue(EntryPresentation.hideHome(true, true, false, true, false))
        assertTrue(EntryPresentation.hideHome(true, false, false, true, false))
    }

    @Test
    fun disconnectedFallbackEventuallyShowsConnectionHome() {
        assertFalse(EntryPresentation.hideHome(true, true, false, false, false))
    }

    @Test
    fun explicitHomeIsNeverHiddenByAutomaticRecovery() {
        assertFalse(EntryPresentation.hideHome(false, false, false, false, false))
        assertFalse(EntryPresentation.hideHome(false, false, false, true, false))
        assertFalse(EntryPresentation.hideHome(false, true, false, false, true))
    }

    @Test
    fun stageRoutingKeepsHomeHidden() {
        assertTrue(EntryPresentation.hideHome(false, false, true, false, false))
    }

    @Test
    fun rootAttemptExtendsReconnectWaitUntilItFinishes() {
        assertTrue(EntryPresentation.hideHome(true, true, false, false, true))
        assertFalse(EntryPresentation.hideHome(true, true, false, false, false))
        assertTrue(EntryPresentation.hideHome(true, true, false, true, false))
    }
}
