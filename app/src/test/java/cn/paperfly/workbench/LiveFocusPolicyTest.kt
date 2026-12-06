package cn.paperfly.workbench

import cn.paperfly.workbench.live.LiveFocusPolicy
import org.junit.Test

import org.junit.Assert.*

class LiveFocusPolicyTest {
    @Test
    fun workbenchDisplaysShareOneInputTarget() {
        val ownFocus = 1 shl 5
        val otherFlags = (1 shl 1) or (1 shl 3) or (1 shl 8)
        assertEquals(otherFlags, LiveFocusPolicy.withSharedFocus(otherFlags or ownFocus, ownFocus))
        assertEquals(otherFlags, LiveFocusPolicy.withSharedFocus(otherFlags, ownFocus))
        assertEquals(0, LiveFocusPolicy.withSharedFocus(0, 0))
    }

    @Test
    fun restoresTaskFocusabilityOnRedmiK80UltraWithAndroid17() {
        assertTrue(LiveFocusPolicy.restoreTaskFocusability("Xiaomi", "dali", 37))
        assertFalse(LiveFocusPolicy.restoreTaskFocusability("Xiaomi", "dali", 36))
        assertFalse(LiveFocusPolicy.restoreTaskFocusability("Xiaomi", "violin", 37))
        assertFalse(LiveFocusPolicy.restoreTaskFocusability("Honor", "dali", 37))
    }
}
