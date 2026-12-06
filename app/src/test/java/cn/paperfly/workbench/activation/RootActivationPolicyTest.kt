package cn.paperfly.workbench.activation

import cn.paperfly.workbench.activation.RootActivationPolicy.Result.*
import org.junit.Assert.*
import org.junit.Test

class RootActivationPolicyTest {
    @Test
    fun rootVirtualDisplayNeedsAndroid14AndPrimaryUser() {
        assertFalse(RootActivationPolicy.supported(33, true))
        assertTrue(RootActivationPolicy.supported(34, true))
        assertTrue(RootActivationPolicy.supported(37, true))
        assertFalse(RootActivationPolicy.supported(37, false))
    }

    @Test
    fun automaticLaunchRequiresPriorVerifiedRootAndEnabledPreference() {
        val policy = RootActivationPolicy()
        assertFalse(policy.canStartAutomatically(true, false, false))
        assertFalse(policy.canStartAutomatically(false, true, false))
        assertFalse(policy.canStartAutomatically(true, true, true))
        assertTrue(policy.canStartAutomatically(true, true, false))
    }

    @Test
    fun oneAutomaticAttemptPerAppProcess() {
        val policy = RootActivationPolicy()
        assertTrue(policy.canStartAutomatically(true, true, false))
        policy.automaticStarted()
        assertFalse(policy.canStartAutomatically(true, true, false))
        assertTrue(RootActivationPolicy().canStartAutomatically(true, true, false))
    }

    @Test
    fun bootstrapDistinguishesWrongUidAndLaunchFailureFromManagerFailure() {
        assertNull(RootActivationPolicy.launchFailure(0))
        assertEquals(NOT_ROOT, RootActivationPolicy.launchFailure(41))
        assertEquals(START_FAILED, RootActivationPolicy.launchFailure(42))
        assertEquals(AUTHORIZATION_FAILED, RootActivationPolicy.launchFailure(1))
    }

    @Test
    fun activationSlotRejectsConcurrentLaunchUntilReleased() {
        assertTrue(ActivationAttempt.acquire())
        try {
            assertFalse(ActivationAttempt.acquire())
        } finally {
            ActivationAttempt.release()
        }
        assertTrue(ActivationAttempt.acquire())
        ActivationAttempt.release()
    }
}
