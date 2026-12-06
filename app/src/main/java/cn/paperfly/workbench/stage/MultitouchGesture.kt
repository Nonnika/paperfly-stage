package cn.paperfly.workbench.stage

import kotlin.math.abs

/** Four/five-finger intent, independent of Android and window identities. */
internal class MultitouchGesture(private val threshold: Float) {
    private var x = 0f
    private var y = 0f
    private var radius = 0f
    private var pointers = 0
    private var active = false

    fun begin(x: Float, y: Float, radius: Float) {
        begin(x, y, radius, 4)
    }

    fun begin(x: Float, y: Float, radius: Float, pointerCount: Int) {
        this.x = x
        this.y = y
        this.radius = radius
        this.pointers = pointerCount
        active = true
    }

    fun move(x: Float, y: Float, radius: Float): Int {
        if (!active) return NONE
        if (pointers >= 5 && this.radius >= threshold && radius < this.radius * .62f) {
            active = false
            return APPS
        }
        return NONE
    }

    fun finish(x: Float, y: Float, radius: Float): Int {
        if (!active) return NONE
        active = false
        val dx = x - this.x
        val dy = y - this.y
        val pinchFactor = if (pointers >= 5) .62f else .55f
        if (this.radius >= threshold && radius < this.radius * pinchFactor) {
            return if (pointers >= 5) APPS else HOME
        }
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
        const val APPS = 5
    }
}
