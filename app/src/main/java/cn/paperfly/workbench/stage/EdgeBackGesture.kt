package cn.paperfly.workbench.stage

import kotlin.math.abs
import kotlin.math.max

/** Right-edge fallback when the device does not take ownership of the back gesture. */
internal class EdgeBackGesture(
    private val slop: Float,
    private val edgeWidth: Float,
    private val distance: Float,
) {
    private var startX = 0f
    private var startY = 0f
    private var inward = 0f
    private var vertical = 0f
    private var tracking = false
    private var claimed = false

    fun begin(x: Float, y: Float, width: Float, height: Float, corner: Float): Boolean {
        cancel()
        tracking = width > 0 && x >= width - edgeWidth && x < width && y >= corner && y < height - corner
        startX = x
        startY = y
        return tracking
    }

    fun move(x: Float, y: Float) {
        if (!tracking) return
        inward = startX - x
        vertical = abs(y - startY)
        if (claimed) return
        if (inward < -slop || (vertical > slop && vertical >= max(0f, inward))) {
            tracking = false
            return
        }
        if (inward > slop && inward > vertical * 1.5f) claimed = true
    }

    fun tracking(): Boolean = tracking

    fun claimed(): Boolean = claimed

    fun progress(): Float = max(0f, minOf(1f, inward / distance))

    fun finish(x: Float, y: Float): Boolean {
        move(x, y)
        val commit = tracking && claimed && inward >= distance && inward > vertical * 1.5f
        cancel()
        return commit
    }

    fun cancel() {
        tracking = false
        claimed = false
        inward = 0f
        vertical = 0f
    }
}
