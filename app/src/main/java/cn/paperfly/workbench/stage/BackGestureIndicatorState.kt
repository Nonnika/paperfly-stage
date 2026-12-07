package cn.paperfly.workbench.stage

import androidx.compose.runtime.mutableStateOf

/**
 * Presentation of the right-edge back gesture indicator: an elastic droplet emerging from the edge
 * with an arrow that turns cobalt once the gesture is armed.
 *
 * The gesture detector ([EdgeBackGesture]) is pure logic and stays; only its indicator drawing and
 * retract animation move to Compose.
 */
internal class BackGestureIndicatorState {
    var visible = mutableStateOf(false)
        private set

    /** Vertical position of the droplet, in scene pixels. */
    var y = mutableStateOf(0f)
        private set

    /** 0..1.35; >= 1 means armed. */
    var progress = mutableStateOf(0f)
        private set

    fun show(y: Float, progress: Float) {
        this.y.value = y
        this.progress.value = progress.coerceIn(0f, 1.35f)
        visible.value = true
    }

    fun retract() {
        if (!visible.value) return
        visible.value = false
        progress.value = 0f
    }

    fun hideImmediate() {
        visible.value = false
        progress.value = 0f
    }
}
