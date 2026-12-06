package cn.paperfly.workbench.bridge

internal class StandaloneWatchPolicy {
    private var failures = 0
    private var failureLogStarted = false
    private var lastFailureLogMs = 0L

    fun onSuccess(attached: Boolean): Long {
        failures = 0
        failureLogStarted = false
        return if (attached) ATTACHED_DELAY_MS else DETACHED_DELAY_MS
    }

    fun onFailure(): Long {
        failures = minOf(failures + 1, MAX_FAILURES)
        return minOf(MAX_FAILURE_DELAY_MS, DETACHED_DELAY_MS shl (failures - 1))
    }

    fun shouldLogFailure(nowMs: Long): Boolean {
        if (failureLogStarted && nowMs - lastFailureLogMs < FAILURE_LOG_INTERVAL_MS) return false
        failureLogStarted = true
        lastFailureLogMs = nowMs
        return true
    }

    companion object {
        private const val DETACHED_DELAY_MS = 1000L
        private const val ATTACHED_DELAY_MS = 5000L
        private const val MAX_FAILURE_DELAY_MS = 30000L
        private const val FAILURE_LOG_INTERVAL_MS = 30000L
        private const val MAX_FAILURES = 6
    }
}
