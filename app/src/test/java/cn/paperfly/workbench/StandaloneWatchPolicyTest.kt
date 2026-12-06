package cn.paperfly.workbench

import cn.paperfly.workbench.bridge.StandaloneWatchPolicy
import org.junit.Test

import org.junit.Assert.*

class StandaloneWatchPolicyTest {
    @Test
    fun detachedPollingKeepsFastDiscovery() {
        val policy = StandaloneWatchPolicy()
        assertEquals(1000L, policy.onSuccess(false))
        assertEquals(1000L, policy.onSuccess(false))
    }

    @Test
    fun attachedPollingUsesSteadyIntervalAndDetachRestoresDiscovery() {
        val policy = StandaloneWatchPolicy()
        assertEquals(5000L, policy.onSuccess(true))
        assertEquals(5000L, policy.onSuccess(true))
        assertEquals(1000L, policy.onSuccess(false))
    }

    @Test
    fun failuresUseBoundedExponentialBackoff() {
        val policy = StandaloneWatchPolicy()
        assertEquals(1000L, policy.onFailure())
        assertEquals(2000L, policy.onFailure())
        assertEquals(4000L, policy.onFailure())
        assertEquals(8000L, policy.onFailure())
        assertEquals(16000L, policy.onFailure())
        assertEquals(30000L, policy.onFailure())
        assertEquals(30000L, policy.onFailure())
    }

    @Test
    fun failureLogsAreRateLimited() {
        val policy = StandaloneWatchPolicy()
        policy.onFailure()
        assertTrue(policy.shouldLogFailure(1000L))
        policy.onFailure()
        assertFalse(policy.shouldLogFailure(30999L))
        policy.onFailure()
        assertTrue(policy.shouldLogFailure(31000L))
    }

    @Test
    fun successfulRecoveryResetsBackoffAndLogEpisode() {
        val policy = StandaloneWatchPolicy()
        policy.onFailure()
        assertTrue(policy.shouldLogFailure(1000L))
        policy.onFailure()
        policy.onFailure()
        assertEquals(5000L, policy.onSuccess(true))
        assertEquals(1000L, policy.onFailure())
        assertTrue(policy.shouldLogFailure(2000L))
        assertEquals(1000L, policy.onSuccess(false))
        assertEquals(1000L, policy.onFailure())
    }
}
