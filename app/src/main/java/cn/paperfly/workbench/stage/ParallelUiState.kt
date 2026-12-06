package cn.paperfly.workbench.stage

/**
 * Everything the parallel (multi-window grid) mode remembers between frames.
 *
 * These values used to be ~20 loose `var`s on the scene, which made it impossible to tell which of
 * them belonged to a drag in progress, which to a divider resize, and which to a Dock drop. Grouping
 * them documents the three interactions and lets the scene reset one of them without touching the
 * others.
 */
internal class ParallelUiState {
    /**
 * Which card currently owns keyboard/input focus in the grid, if any. Cards are opaque ids here so
 * this state stays testable on the JVM; the scene maps them to its window views.
 */
    var focusedId: Int? = null

    /** A card waiting to be placed: chosen from the picker, or added by a Dock drop. */
    var selectionId: Int? = null
    var selectionTargetCardId: String? = null
    var selectionIsDrop: Boolean = false
    var selectionAddedForDrop: Boolean = false

    /** The divider drag in progress: previewed fraction, committed fraction, and the axis. */
    var resizePreview = 0f
    var resizePending = 0f
    var resizeAxis: ParallelLayout.Axis? = null
    var resizeCommitted: ParallelLayout? = null
    var resizeFramePending = false
    var resizeReturn: android.animation.ValueAnimator? = null

    /** The Dock drop in progress: where it would land and which card it came from. */
    var dropTargetCardId: String? = null
    var dropSourceCardId: String? = null
    var dropLabel: String? = null
    var dropDebug = ""

    /** The tile drag in progress (moving a card between grid slots). */
    var dragId: Int? = null
    var dragCardId: String? = null
    var dragStartX = 0f
    var dragStartY = 0f
    var dragOrigin: StageLayout.Bounds? = null
    var insertPreviewSlot = -1

    /** True while switching into or out of parallel mode, so buffers get one extra pass. */
    var layoutChanged = false

    fun cancelSelection() {
        selectionId = null
        selectionTargetCardId = null
        selectionIsDrop = false
        selectionAddedForDrop = false
    }

    fun cancelDrop() {
        dropTargetCardId = null
        dropSourceCardId = null
        dropLabel = null
        dropDebug = ""
    }

    fun cancelTileDrag() {
        dragId = null
        dragCardId = null
        dragOrigin = null
        insertPreviewSlot = -1
    }
}
