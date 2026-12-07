package cn.paperfly.workbench.stage

import androidx.compose.runtime.mutableStateOf

/**
 * Presentation of the multi-task window controls: grabber bars on top of each tile (tap = menu,
 * drag = move the live window), focus highlight, and the slot-pick overlay used when a new app
 * needs a tile.
 *
 * The stage publishes the geometry from [ParallelLayout]; the Compose layer draws and gestures.
 */
internal class ParallelControlsState {
    var layout = mutableStateOf<ParallelLayout?>(null)
        private set
    var cardIds = mutableStateOf<List<String>>(emptyList())
        private set
    var names = mutableStateOf<List<String>>(emptyList())
        private set
    var show = mutableStateOf(false)
        private set
    var focused = mutableStateOf(-1)
        private set

    // Slot pick overlay
    var picking = mutableStateOf(false)
        private set
    var pickPrompt = mutableStateOf("")
        private set
    var onPick = mutableStateOf<((String) -> Unit)?>(null)
        private set
    var onCancelPick = mutableStateOf<(() -> Unit)?>(null)
        private set

    /** Tile drag in progress (a grabber being dragged across the grid). */
    var dragging = mutableStateOf(false)
        private set
    var activeDragSlot = mutableStateOf(-1)
        private set

    fun update(
        geometry: ParallelLayout?,
        cardIds: List<String>,
        names: List<String>,
        show: Boolean,
        focused: Int,
    ) {
        layout.value = geometry
        this.cardIds.value = cardIds
        this.names.value = names
        this.show.value = show
        this.focused.value = focused
        if (picking.value && (geometry == null || cardIds.isEmpty())) cancelPick(notify = false)
    }

    fun startSlotPick(incomingAppName: String?, onPick: (String) -> Unit, onCancel: () -> Unit) = startPick(incomingAppName, onPick, onCancel)

    private fun startPick(incomingAppName: String?, onPick: (String) -> Unit, onCancel: () -> Unit) {
        picking.value = true
        pickPrompt.value = if (incomingAppName.isNullOrEmpty()) {
            "轻点要替换的窗口"
        } else {
            "轻点要替换的窗口，放入「$incomingAppName」"
        }
        this.onPick.value = onPick
        onCancelPick.value = onCancel
    }

    fun cancelPick(notify: Boolean): Boolean {
        if (!picking.value) return false
        picking.value = false
        val cancel = onCancelPick.value
        onPick.value = null
        onCancelPick.value = null
        if (notify) cancel?.invoke()
        return true
    }

    fun pick(cardId: String) {
        val callback = onPick.value ?: return
        cancelPick(notify = false)
        callback(cardId)
    }

    fun isPickingSlot(): Boolean = picking.value

    fun setDragging(slot: Int) {
        dragging.value = slot >= 0
        activeDragSlot.value = slot
    }
}
