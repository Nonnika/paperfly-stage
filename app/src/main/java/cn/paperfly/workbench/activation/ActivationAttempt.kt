package cn.paperfly.workbench.activation

import java.util.concurrent.atomic.AtomicBoolean

/** Local activation operations share one slot until their work has stopped. */
internal object ActivationAttempt {
    private val RUNNING = AtomicBoolean()

    @JvmStatic
    fun acquire(): Boolean = RUNNING.compareAndSet(false, true)

    @JvmStatic
    fun release() {
        RUNNING.set(false)
    }
}
