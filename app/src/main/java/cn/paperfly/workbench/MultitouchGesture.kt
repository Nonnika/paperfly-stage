package cn.paperfly.workbench

import kotlin.math.abs

/** Four/five-finger intent, independent of Android and window identities. */
internal class MultitouchGesture(private val threshold: Float) {
    private var x = 0f
    private var y = 0f
    private var radius = 0f
    private var active = false

    fun begin(x: Float, y: Float, radius: Float) {
        this.x = x
        this.y = y
        this.radius = radius
        active = true
    }

    fun finish(x: Float, y: Float, radius: Float): Int {
        if (!active) return NONE
        active = false
        val dx = x - this.x
        val dy = y - this.y
        if (this.radius >= threshold && radius < this.radius * .55f) return HOME
        if (abs(dx) >= threshold && abs(dx) > abs(dy) * 1.4f) return if (dx < 0) NEXT else PREVIOUS
        return NONE
    }

    fun cancel() {
        active = false
    }

    companion object {
        const val NONE = 0
        const val NEXT = 1
        const val PREVIOUS = 2
        const val HOME = 4
    }
}
