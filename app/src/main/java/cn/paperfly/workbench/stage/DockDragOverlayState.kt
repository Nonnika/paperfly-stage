package cn.paperfly.workbench.stage

import androidx.compose.runtime.mutableStateOf

/**
 * Presentation of the Dock drag overlay: the floating drag card and the morphing drop target.
 *
 * The old View ran its own Choreographer springs on Canvas paints. Compose owns animation now, so
 * the stage only publishes where things are and Compose springs toward them.
 */
internal class DockDragOverlayState {
    data class Card(
        val iconVersion: Int,
        val x: Float,
        val y: Float,
        val radiusDp: Float,
    )

    data class Target(val bounds: StageLayout.Bounds, val label: String?)

    var active = mutableStateOf(false)
        private set
    var card = mutableStateOf<Card?>(null)
        private set
    var dropTarget = mutableStateOf<Target?>(null)
        private set
    var addTarget = mutableStateOf<StageLayout.Bounds?>(null)
        private set

    /** Bump to replay the appear animation on a fresh drag. */
    var generation = mutableStateOf(0)
        private set

    fun begin(x: Float, y: Float, radiusDp: Float) {
        active.value = true
        generation.value++
        card.value = Card(generation.value, x, y, radiusDp)
        dropTarget.value = null
        addTarget.value = null
    }

    fun move(x: Float, y: Float) {
        if (!active.value) return
        val current = card.value ?: return
        card.value = current.copy(x = x, y = y)
    }

    fun setDropTarget(bounds: StageLayout.Bounds?, label: String?) {
        if (!active.value) return
        dropTarget.value = if (bounds == null) null else Target(bounds, label)
    }

    fun setAddTarget(bounds: StageLayout.Bounds?) {
        if (!active.value) return
        addTarget.value = bounds
    }

    fun commitTo(target: StageLayout.Bounds?) {
        // Compose animates the card into the target rectangle; the stage just ends its part.
        if (target != null) dropTarget.value = Target(target, null)
        commit()
    }

    fun cancelBack() = commit()

    fun commit() {
        active.value = false
        card.value = null
        dropTarget.value = null
        addTarget.value = null
    }

    fun isActive(): Boolean = active.value

    fun clearImmediate() = commit()
}
