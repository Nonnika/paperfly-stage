package cn.paperfly.workbench.stage

import cn.paperfly.workbench.model.WindowPlacement

/**
 * A freeform window being dragged or resized inside the scene.
 *
 * The original placement is remembered so a cancelled drag can restore the exact rectangle the user
 * started from, instead of the last preview frame.
 */
internal class WindowDragState {
    /** The card being moved, addressed by its window id so this state stays platform free. */
    var windowId: Int? = null
    var original: WindowPlacement? = null
    var offsetX = 0f
    var offsetY = 0f
    var resizing = false

    fun clear() {
        windowId = null
        original = null
        resizing = false
    }
}

/**
 * A rail (side card) swipe: which card is being pulled out, how far it travelled, and the bounds the
 * gesture started inside. Cleared as soon as the swipe is committed or cancelled.
 */
internal class RailGestureState {
    /** Detector for tap vs drag on the rail; created once the window is attached. */
    var detector: RailGesture? = null

    /** The rail card being pulled out, addressed by its window id. */
    var cardId: Int? = null
    var tracking = false
    var dragArmed = false
    var dragDirect = false
    var offset = 0f
    var gestureOffset = 0f
    var gestureWidth = 0f
    var windowLeft = 0f
    var windowRight = 0f

    fun clearTracking() {
        cardId = null
        tracking = false
        dragArmed = false
        dragDirect = false
    }
}
