package cn.paperfly.workbench.stage

import androidx.compose.runtime.mutableStateOf
import cn.paperfly.workbench.stage.ParallelLayout.Axis

/**
 * Presentation of the multi-task gutter handles and drop-target highlights, published by the stage
 * and rendered by [ParallelDividersLayer].
 *
 * The old `ParallelDividers` View drew everything on a Canvas and hand-routed touches by axis; the
 * geometry (divider positions and hit paddings) stays in [ParallelLayout], so the stage keeps full
 * authority over where the seams are.
 */
internal class ParallelDividersState {
    var layout = mutableStateOf<ParallelLayout?>(null)
        private set

    /** Live fractions shown while a handle is dragged. */
    var fractions = mutableStateOf(floatArrayOf(.5f, .5f, .5f, 2f / 3f, 2f / 3f))
        private set

    var dropTarget = mutableStateOf<StageLayout.Bounds?>(null)
        private set
    var dropLabel = mutableStateOf<String?>(null)
        private set
    var addTarget = mutableStateOf<StageLayout.Bounds?>(null)
        private set

    /** Axis currently being dragged, null when idle. */
    var active = mutableStateOf<Axis?>(null)
        private set

    fun update(geometry: ParallelLayout?, fractions: FloatArray) {
        layout.value = geometry
        this.fractions.value = fractions
    }

    fun hide() {
        update(null, floatArrayOf(.5f, .5f, .5f, 2f / 3f, 2f / 3f))
        showDropTarget(null, null)
        showAddTarget(null)
    }

    fun showDropTarget(bounds: StageLayout.Bounds?, label: String?) {
        dropTarget.value = bounds
        dropLabel.value = label
    }

    fun showAddTarget(bounds: StageLayout.Bounds?) {
        addTarget.value = bounds
    }

    fun setActive(axis: Axis?) {
        active.value = axis
    }

    /** True while a gutter is being dragged. */
    fun dragging(): Boolean = active.value != null

    /** Cancels an in-progress drag. */
    fun cancel() {
        active.value = null
    }
}

/** What the Compose gutter layer needs from the stage. */
internal interface ParallelDividerCallbacks {
    /** Starts a resize; false when the stage cannot resize right now. */
    fun begin(axis: Axis): Boolean

    /** Live update with the new scene coordinate along the axis. */
    fun move(axis: Axis, sceneCoordinate: Float)

    /** Ends the resize; `commit` is false on cancel. */
    fun end(commit: Boolean)

    /** Keyboard/accessibility step. */
    fun step(axis: Axis, direction: Int)

    /** Double-tap reset to the preset default. */
    fun reset(axis: Axis)
}
