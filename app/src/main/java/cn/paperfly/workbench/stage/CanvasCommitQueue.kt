package cn.paperfly.workbench.stage

/** Waits for a consumed frame at or after the timestamp reported by the resize path. */
internal class CanvasCommitQueue {
    private class Commit(@JvmField val size: CanvasSize, @JvmField val after: Long)

    private val pending = ArrayDeque<Commit>()
    private var interactionDeferred = false

    fun add(size: CanvasSize, frameAfterNanos: Long) {
        pending.addLast(Commit(size, frameAfterNanos))
    }

    fun ready(frameNanos: Long): CanvasSize? {
        var size: CanvasSize? = null
        while (pending.isNotEmpty() && frameNanos >= pending.first().after) size = pending.removeFirst().size
        if (pending.isEmpty()) interactionDeferred = false
        return size
    }

    // A static window can keep its last frame indefinitely. Release the UI wait without
    // treating that frame as a commit or dropping the eventual matching frame.
    fun deferInteraction(): Boolean {
        if (pending.isEmpty() || interactionDeferred) return false
        interactionDeferred = true
        return true
    }

    fun interactionDeferred(): Boolean = interactionDeferred

    fun clear() {
        pending.clear()
        interactionDeferred = false
    }
}
