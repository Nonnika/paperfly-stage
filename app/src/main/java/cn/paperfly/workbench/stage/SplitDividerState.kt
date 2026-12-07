package cn.paperfly.workbench.stage

import androidx.compose.runtime.mutableStateOf

/**
 * Presentation of the split-divider handles for the focused card's pane layout.
 *
 * The stage calls [configure] whenever the layout changes; the Compose layer draws one handle per
 * adjacent pair and reports drag/tap gestures through [SplitDividerCallbacks]. All geometry
 * (divider positions, minimums) stays in [PaneLayout], shared with the stage.
 */
internal class SplitDividerState {
    data class Configuration(
        val cardId: String,
        val weights: List<Float>,
        val area: StageLayout.Bounds,
        val horizontal: Boolean,
        val gap: Float,
    )

    var configuration = mutableStateOf<Configuration?>(null)
        private set

    /** Index of the divider being dragged, -1 when idle. */
    var active = mutableStateOf(-1)
        private set

    /** Live weights shown in the drag HUD. */
    var preview = mutableStateOf<List<Float>>(emptyList())
        private set

    /** True once a drag has moved past the touch slop (shows the percentage HUD). */
    var moved = mutableStateOf(false)
        private set

    fun configure(cardId: String, weights: List<Float>, area: StageLayout.Bounds, horizontal: Boolean, gap: Float) {
        val current = configuration.value
        if (active.value >= 0 && current != null && !sameCard(current, cardId, weights, area, horizontal, gap)) {
            cancel()
        }
        configuration.value = Configuration(cardId, weights, area, horizontal, gap)
        if (active.value < 0) preview.value = weights
    }

    fun sameCard(
        current: Configuration,
        cardId: String,
        weights: List<Float>,
        area: StageLayout.Bounds,
        horizontal: Boolean,
        gap: Float,
    ): Boolean = current.cardId == cardId && current.weights == weights &&
        current.area.left == area.left && current.area.top == area.top &&
        current.area.right == area.right && current.area.bottom == area.bottom &&
        current.horizontal == horizontal && current.gap == gap

    fun hide() {
        configuration.value = null
    }

    fun beginDrag(index: Int) {
        val current = configuration.value ?: return
        active.value = index
        preview.value = current.weights
    }

    fun updatePreview(weights: List<Float>) {
        preview.value = weights
    }

    fun endDrag() {
        active.value = -1
        moved.value = false
    }

    fun cancel() {
        val current = configuration.value
        if (active.value < 0) return
        active.value = -1
        moved.value = false
        if (current != null) preview.value = current.weights
    }

    fun setMoved(value: Boolean) {
        moved.value = value
    }

    fun dragging(): Boolean = active.value >= 0
}

/** What the Compose handle layer needs from the stage. */
internal interface SplitDividerCallbacks {
    /** Called on ACTION_DOWN; the stage clears live reflow and prepares the preview. */
    fun begin(cardId: String)

    /** Called on every drag update with the moved weights. */
    fun preview(cardId: String, weights: List<Float>)

    /** Called when the drag ends; `commit` is false on cancel. */
    fun end(cardId: String, weights: List<Float>, commit: Boolean)

    /** Called when a handle is tapped: opens the split window menu. */
    fun edit(cardId: String, boundary: Int, horizontal: Boolean, anchorBounds: StageLayout.Bounds)
}
