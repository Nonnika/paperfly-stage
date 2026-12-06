package cn.paperfly.workbench.stage

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Distinguishes card taps, vertical browsing, direct inward merges and horizontal dismissal. */
internal class RailGesture(private val slop: Float) {
    private var startX = 0f
    private var startY = 0f
    @JvmField var dx = 0f
    @JvmField var dy = 0f
    @JvmField var axis = NONE

    fun begin(x: Float, y: Float) {
        startX = x
        startY = y
        dx = 0f
        dy = 0f
        axis = NONE
    }

    fun move(x: Float, y: Float) {
        dx = x - startX
        dy = y - startY
        if (axis != NONE) return
        if (max(abs(dx), abs(dy)) <= slop) return
        if (abs(dx) > abs(dy) * 1.3f) axis = HORIZONTAL
        else if (abs(dy) > abs(dx) * 1.1f) axis = VERTICAL
    }

    fun dismiss(cardWidth: Float, minimumDistance: Float, windowLeft: Float, windowRight: Float): Boolean {
        if (axis != HORIZONTAL) return false
        val distance = max(minimumDistance, cardWidth * .32f)
        val available = if (dx < 0) startX - windowLeft else windowRight - startX
        // Narrow phone rails may start closer to the edge than the ordinary swipe threshold.
        val reachableDistance = max(2 * slop, available * .8f)
        return abs(dx) >= min(distance, reachableDistance)
    }

    fun towardMain(railRight: Boolean): Boolean = axis == HORIZONTAL && if (railRight) dx < 0 else dx > 0

    fun mergeProgress(railWidth: Float, railRight: Boolean): Float {
        val inward = if (railRight) -dx else dx
        return max(0f, min(1f, inward / max(1f, railWidth)))
    }

    fun tap(): Boolean = axis == NONE && max(abs(dx), abs(dy)) <= slop

    companion object {
        const val NONE = 0
        const val HORIZONTAL = 1
        const val VERTICAL = 2
    }
}
