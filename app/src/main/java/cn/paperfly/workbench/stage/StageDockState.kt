package cn.paperfly.workbench.stage

import androidx.compose.runtime.mutableStateOf

/**
 * Presentation of the Dock pill: the shortcut tiles, the parallel-mode controls, and the press/drag
 * state of the tile under the pointer.
 *
 * The old `StageDock` was a `LinearLayout` with `HorizontalScrollView`, hand-measured widths, and a
 * per-tile touch machine that decided tap vs long-press vs drag-to-split. All of that is Compose now
 * (`DockLayer`); this object only carries what the stage publishes and what the stage needs back.
 */
internal class StageDockState {
    var items = mutableStateOf<List<StageDock.Item>>(emptyList())
        private set

    /** Key of the tile that is currently expanded (active app). */
    var selectedKey = mutableStateOf<String?>(null)
        private set

    var revealed = mutableStateOf(true)
        private set

    /** True while a dock drag is in flight (the pill fades down). */
    var dragHidden = mutableStateOf(false)
        private set

    var interactive = mutableStateOf(true)
        private set

    /** Parallel-mode control buttons. */
    var showParallelMenu = mutableStateOf(false)
        private set
    var showParallelExit = mutableStateOf(false)
        private set
    var showParallelLayout = mutableStateOf(false)
        private set

    /** Key of a tile under finger; used by `dock.pressing()` to hold the reveal. */
    var pressedKey = mutableStateOf<String?>(null)
        private set

    fun render(items: List<StageDock.Item>) {
        this.items.value = items
        selectedKey.value = items.firstOrNull { it.selected }?.key
    }

    fun setRevealed(visible: Boolean) {
        revealed.value = visible
    }

    fun setDragHidden(hidden: Boolean) {
        dragHidden.value = hidden
    }

    fun setInteractive(value: Boolean) {
        interactive.value = value
    }

    fun parallelControls(exit: Boolean, menu: Boolean, layout: Boolean) {
        showParallelExit.value = exit
        showParallelMenu.value = menu
        showParallelLayout.value = layout
    }

    fun press(key: String?) {
        pressedKey.value = key
    }

    fun pressing(): Boolean = pressedKey.value != null

    fun cancelPress() {
        pressedKey.value = null
    }

    // Callbacks the stage installs; the Compose tile layer reports gestures through them.
    var select: ((StageDock.Item, android.graphics.Rect) -> Unit)? = null
    var menu: ((StageDock.Item, android.graphics.Rect) -> Unit)? = null
    var add: (() -> Unit)? = null
    var beforeDrag: (() -> Unit)? = null
    var pressChanged: (() -> Unit)? = null
    var dragStart: ((StageDock.Item, Float, Float) -> Boolean)? = null
    var dragMove: ((Float, Float) -> Unit)? = null
    var dragEnd: ((Float, Float, Boolean) -> Unit)? = null
}
