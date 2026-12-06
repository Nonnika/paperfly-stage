package cn.paperfly.workbench

import cn.paperfly.workbench.bridge.BridgeAccess
import org.junit.Test

import org.junit.Assert.*

class BridgeAccessTest {
    @Test
    fun acceptsMatchingShell() {
        assertTrue(BridgeAccess.accepts(2000, 9, 9))
    }

    @Test
    fun requiresMatchingVersionForRoot() {
        assertTrue(BridgeAccess.accepts(0, 9, 9))
        assertFalse(BridgeAccess.accepts(0, 8, 9))
        assertFalse(BridgeAccess.accepts(0, -1, 9))
    }

    @Test
    fun rejectsOrdinaryAppsIncludingOwner() {
        for (uid in intArrayOf(1000, 10001, 10252, 99001, -1)) {
            assertFalse(BridgeAccess.accepts(uid, 9, 9))
        }
    }

    @Test
    fun rejectsStaleOrMissingVersion() {
        assertFalse(BridgeAccess.accepts(2000, 8, 9))
        assertFalse(BridgeAccess.accepts(2000, -1, 9))
        assertFalse(BridgeAccess.accepts(2000, 0, 0))
    }
}
