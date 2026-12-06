package cn.paperfly.workbench

import cn.paperfly.workbench.BridgeSource.NONE
import cn.paperfly.workbench.BridgeSource.ROOT
import cn.paperfly.workbench.BridgeSource.SHELL
import cn.paperfly.workbench.BridgeSource.SHIZUKU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeSourceTest {
    @Test
    fun standaloneSourcesComeFromPrivilegedUids() {
        assertEquals(SHELL, BridgeSource.standalone(2000))
        assertEquals(ROOT, BridgeSource.standalone(0))
        assertEquals(NONE, BridgeSource.standalone(1000))
        assertEquals(NONE, BridgeSource.standalone(10000))
    }

    @Test
    fun pendingShizukuRequestReservesAnEmptyBridge() {
        assertTrue(NONE.allowsStandaloneAttach(SHELL, false))
        assertTrue(NONE.allowsStandaloneAttach(ROOT, false))
        assertFalse(NONE.allowsStandaloneAttach(SHIZUKU, false))
        assertFalse(NONE.allowsStandaloneAttach(NONE, false))
        assertFalse(NONE.allowsStandaloneAttach(SHELL, true))
        assertFalse(NONE.allowsStandaloneAttach(ROOT, true))
        assertTrue(NONE.allowsShizukuAttach(true))
        assertFalse(NONE.allowsShizukuAttach(false))
    }

    @Test
    fun activeSourceRejectsReplacementByEveryChannel() {
        for (current in arrayOf(SHELL, ROOT, SHIZUKU)) {
            assertFalse(current.allowsStandaloneAttach(SHELL, false))
            assertFalse(current.allowsStandaloneAttach(ROOT, false))
            assertFalse(current.allowsShizukuAttach(true))
        }
    }
}
