package cn.paperfly.workbench

import cn.paperfly.workbench.home.domain.EntryRoute
import org.junit.Test

import org.junit.Assert.*

class EntryRouteTest {
    @Test
    fun launcherWaitsForActivationAndConfiguration() {
        val r = EntryRoute(true)
        assertFalse(r.take(true, false, true, false, false))
        assertFalse(r.take(true, true, false, false, false))
        assertTrue(r.take(true, true, true, false, false))
        assertFalse(r.take(true, true, true, false, false))
    }

    @Test
    fun deliberateHomeSurvivesRefreshAndLauncherArmsNextEntry() {
        val r = EntryRoute(true)
        r.launch(true)
        assertFalse(r.take(true, true, true, false, false))
        r.launch(false)
        assertTrue(r.take(true, true, true, false, false))
    }

    @Test
    fun backgroundAndBusyCallbacksCannotNavigate() {
        val r = EntryRoute(true)
        assertFalse(r.take(false, true, true, false, false))
        assertFalse(r.take(true, true, true, true, false))
        assertTrue(r.pending())
        assertTrue(r.take(true, true, true, false, false))
    }

    @Test
    fun shortcutTakesPrecedenceAndFailureCanStayOnHome() {
        val r = EntryRoute(true)
        assertFalse(r.take(true, true, true, false, true))
        r.stayHome()
        assertFalse(r.take(true, true, true, false, false))
    }

    @Test
    fun restoredExplicitHomeDoesNotLoopBackToStage() {
        val before = EntryRoute(true)
        before.launch(true)
        val recreated = EntryRoute(before.pending())
        assertFalse(recreated.take(true, true, true, false, false))
    }
}
