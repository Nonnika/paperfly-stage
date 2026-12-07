package cn.paperfly.workbench.stage

import androidx.compose.runtime.mutableStateOf

/**
 * Presentation of the floating multi-task handle (bottom-left, drag to snap left/right).
 *
 * The old `ParallelDockHandle` ran its own Choreographer spring on View properties. The snap
 * decision (which edge, given fling velocity) is now computed by the stage and published here; the
 * Compose layer animates with its own spring.
 */
internal class ParallelHandleState {
    var visible = mutableStateOf(false)
        private set
    var snapRight = mutableStateOf(false)
        private set

    /** Extra bottom inset from system gesture areas, in px. */
    var bottomInset = mutableStateOf(12)
        private set

    /** Alpha while the fullscreen transition runs. */
    var alpha = mutableStateOf(.92f)
        private set

    fun update(visible: Boolean, snapRight: Boolean, bottomInset: Int, alpha: Float) {
        this.visible.value = visible
        this.snapRight.value = snapRight
        this.bottomInset.value = bottomInset
        this.alpha.value = alpha
    }
}
