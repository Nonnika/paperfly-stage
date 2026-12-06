package cn.paperfly.workbench.stage

import kotlin.math.max

/** Session-only launch pacing. Owned by the UI thread; no Android or persistent state. */
internal class WindowLoadQueue<K> {
    private val pending = ArrayList<K>()
    private var active: K? = null
    private var opened = false
    private var frame = false
    private var cancelled = false
    private var deadline = 0L
    private var nextAt = 0L
    private var settle = SETTLE_MS

    fun add(key: K) {
        if (key != active && !pending.contains(key)) pending.add(key)
    }

    fun prioritize(key: K) {
        if (pending.remove(key)) pending.add(0, key)
    }

    fun next(now: Long): K? {
        if (active != null || pending.isEmpty() || now < nextAt) return null
        val key = pending.removeAt(0)
        active = key
        opened = false
        frame = false
        cancelled = false
        settle = SETTLE_MS
        return key
    }

    @JvmOverloads
    fun opened(key: K, now: Long, reusedTask: Boolean = false) {
        if (key != active) return
        opened = true
        deadline = now + FRAME_TIMEOUT_MS
        settle = if (reusedTask) REUSE_SETTLE_MS else SETTLE_MS
        if (frame || cancelled) finish(now)
    }

    fun frame(key: K, now: Long) {
        if (key != active) return
        frame = true
        if (opened) finish(now)
    }

    fun failed(key: K, now: Long) {
        if (key == active) finish(now) else pending.remove(key)
    }

    fun cancel(key: K, now: Long) {
        pending.remove(key)
        if (key != active) return
        cancelled = true
        // Keep the slot until the in-flight Binder call returns; cancellation cannot overlap launches.
        if (opened) finish(now)
    }

    fun clear(now: Long) {
        pending.clear()
        active?.let { cancel(it, now) }
    }

    fun expire(now: Long): K? {
        if (active == null || !opened || now < deadline) return null
        val expired = active
        finish(now)
        return expired
    }

    fun interaction(now: Long) {
        nextAt = max(nextAt, now + INTERACTION_MS)
    }

    fun busy(): Boolean = active != null || pending.isNotEmpty()

    private fun finish(now: Long) {
        active = null
        nextAt = max(nextAt, now + settle)
    }

    companion object {
        const val SETTLE_MS = 900L
        const val REUSE_SETTLE_MS = 180L
        const val FRAME_TIMEOUT_MS = 8000L
        const val INTERACTION_MS = 500L
    }
}
