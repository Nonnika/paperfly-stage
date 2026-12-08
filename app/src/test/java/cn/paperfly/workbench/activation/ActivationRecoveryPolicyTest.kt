package cn.paperfly.workbench.activation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivationRecoveryPolicyTest {
    @Test
    fun retriesAreSpacedOutAndStopAfterTheBudget() {
        val policy = ActivationRecoveryPolicy()
        assertEquals(0L, policy.nextDelayMs())
        assertTrue(policy.take())
        assertEquals(4_000L, policy.nextDelayMs())
        assertTrue(policy.take())
        assertEquals(15_000L, policy.nextDelayMs())
        assertTrue(policy.take())
        assertEquals(-1L, policy.nextDelayMs())
        assertFalse(policy.take())
    }

    @Test
    fun aSuccessfulConnectionRestoresTheBudget() {
        val policy = ActivationRecoveryPolicy()
        repeat(3) { assertTrue(policy.take()) }
        assertFalse(policy.take())
        policy.reset()
        assertEquals(0L, policy.nextDelayMs())
        assertTrue(policy.take())
    }
}
