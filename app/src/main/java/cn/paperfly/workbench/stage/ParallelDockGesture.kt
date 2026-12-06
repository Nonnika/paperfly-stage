package cn.paperfly.workbench.stage

import kotlin.math.abs

internal class ParallelDockGesture(
    private val directionThreshold: Float,
    private val revealThreshold: Float,
) {
    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var claimed = false

    fun begin(x: Float, y: Float) {
        downX = x
        downY = y
        tracking = true
        claimed = false
    }

    fun move(x: Float, y: Float): Boolean {
        if (!tracking) return false
        val dx = x - downX
        val dy = downY - y
        if (!claimed && dy >= revealThreshold && dy > abs(dx)) claimed = true
        if (!claimed && (abs(dx) >= directionThreshold || abs(dy) >= directionThreshold)) return false
        return claimed
    }

    fun claimed(): Boolean = claimed

    fun finish(): Boolean {
        val result = claimed
        tracking = false
        claimed = false
        return result
    }

    fun cancel() {
        tracking = false
        claimed = false
    }
}
