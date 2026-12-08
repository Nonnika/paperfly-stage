package cn.paperfly.workbench.activation

/**
 * Rate limits automatic reconnects after the helper channel drops.
 *
 * A shell helper killed by the system, or a Shizuku UserService that followed the app process to
 * death, looks exactly like "authorization lost" to the home screen. Instead of waiting for the user
 * to open the activation screen again, the app retries the last working method a few times at
 * growing intervals, then stops and leaves the decision to the user.
 */
internal class ActivationRecoveryPolicy {
    private var attempts = 0

    fun reset() {
        attempts = 0
    }

    /** False once the budget for this foreground session is spent. */
    fun take(): Boolean {
        if (attempts >= MAX_ATTEMPTS) return false
        attempts++
        return true
    }

    /** How long to wait before the next attempt; negative means there is none. */
    fun nextDelayMs(): Long = when (attempts) {
        0 -> 0L
        1 -> FIRST_RETRY_MS
        2 -> SECOND_RETRY_MS
        else -> NONE
    }

    private companion object {
        private const val NONE = -1L
        private const val MAX_ATTEMPTS = 3
        private const val FIRST_RETRY_MS = 4_000L
        private const val SECOND_RETRY_MS = 15_000L
    }
}
