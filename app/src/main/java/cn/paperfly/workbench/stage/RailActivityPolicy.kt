package cn.paperfly.workbench.stage

/** Keeps side displays paused or live without touching card ownership or persisted configuration. */
internal class RailActivityPolicy {
    class Card @JvmOverloads constructor(
        @JvmField val id: String,
        @JvmField val primary: Boolean,
        @JvmField val ready: Boolean,
        @JvmField val pauseReady: Boolean = ready,
        displays: IntArray,
    ) {
        private val displays = displays.clone()

        fun displays(): IntArray = displays.clone()
    }

    class FrameGate {
        private var waitingAfter = -1

        fun resizeResumed(requestFrames: Int, currentFrames: Int) {
            if (currentFrames <= requestFrames) waitingAfter = maxOf(waitingAfter, requestFrames)
        }

        fun pauseReady(frames: Int): Boolean = frames > 0 && (waitingAfter < 0 || frames > waitingAfter)

        fun onFrame(frames: Int): Boolean {
            if (waitingAfter < 0 || frames <= waitingAfter) return false
            waitingAfter = -1
            return true
        }
    }

    class Request(
        @JvmField val generation: Long,
        @JvmField val cardId: String,
        private val active: Boolean,
        displays: IntArray,
    ) {
        private val displays = displays.clone()

        fun active(): Boolean = active

        fun displays(): IntArray = displays.clone()
    }

    class Completion(private val current: Boolean, private val refreshVisuals: Boolean) {
        fun current(): Boolean = current

        fun refreshVisuals(): Boolean = refreshVisuals
    }

    private val paused = HashSet<Int>()
    private val pausing = HashSet<Int>()
    private val resumeRequired = HashSet<Int>()
    private var keepActive = true
    private var interactive = false
    private var generation = 0L
    private var signature = ""

    fun keepActive(): Boolean = keepActive

    fun effectiveKeepActive(): Boolean = keepActive || interactive

    fun setKeepActive(value: Boolean) {
        if (keepActive != value) {
            keepActive = value
            generation++
        }
    }

    fun setInteractive(value: Boolean) {
        if (interactive != value) {
            interactive = value
            generation++
        }
    }

    fun sync(cards: List<Card>, settled: Boolean): Request? {
        val known = HashSet<Int>()
        val next = StringBuilder()
        for (card in cards) {
            next.append(card.id).append(':').append(card.primary).append(':')
                .append(card.ready).append(':').append(card.pauseReady).append(':')
            for (display in card.displays()) {
                known.add(display)
                next.append(display).append(',')
            }
            next.append(';')
        }
        paused.retainAll(known)
        pausing.retainAll(known)
        resumeRequired.retainAll(known)
        val value = next.toString()
        if (signature != value) {
            signature = value
            generation++
        }
        for (card in cards) {
            if (card.primary && eligible(card) && needsResume(card)) return request(card, true)
        }
        if (!settled && !interactive) return null
        if (effectiveKeepActive()) {
            for (card in cards) if (eligible(card) && needsResume(card)) return request(card, true)
            return null
        }
        for (card in cards) {
            if (!card.primary && eligible(card) && card.pauseReady && needsPause(card)) return request(card, false)
        }
        return null
    }

    fun resume(card: Card): Request? {
        val token = ++generation
        if (!eligible(card)) return null
        if (!effectiveKeepActive() && !card.primary || needsResume(card)) {
            return Request(token, card.id, true, card.displays())
        }
        return null
    }

    fun finish(request: Request?, success: Boolean): Completion {
        if (request == null) return Completion(false, false)
        for (display in request.displays()) {
            pausing.remove(display)
            if (success) {
                resumeRequired.remove(display)
                if (request.active()) paused.remove(display) else paused.add(display)
            } else {
                resumeRequired.add(display)
                if (!request.active()) paused.remove(display)
            }
        }
        return Completion(request.generation == generation, success)
    }

    fun complete(request: Request?, success: Boolean): Boolean = finish(request, success).current()

    fun cancelUndispatchedPause(request: Request?) {
        request?.let { for (display in it.displays()) pausing.remove(display) }
    }

    fun isPaused(display: Int): Boolean = paused.contains(display)

    fun inactive(display: Int): Boolean =
        paused.contains(display) || pausing.contains(display) || resumeRequired.contains(display)

    fun invalidate() {
        generation++
    }

    fun resumed(display: Int) {
        if (paused.remove(display) or pausing.remove(display) or resumeRequired.remove(display)) generation++
    }

    fun forget(display: Int) {
        if (paused.remove(display) or pausing.remove(display) or resumeRequired.remove(display)) generation++
    }

    fun needsResume(card: Card?): Boolean {
        if (card == null) return false
        return card.displays().any { inactive(it) }
    }

    private fun eligible(card: Card?): Boolean = card != null && card.ready && card.displays().isNotEmpty()

    private fun needsPause(card: Card): Boolean = card.displays().any { !inactive(it) }

    private fun request(card: Card, active: Boolean): Request {
        val request = Request(++generation, card.id, active, card.displays())
        if (!active) for (display in request.displays()) pausing.add(display)
        return request
    }
}
