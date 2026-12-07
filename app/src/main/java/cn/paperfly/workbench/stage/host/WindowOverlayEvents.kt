package cn.paperfly.workbench.stage.host

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.positionChange
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.window.AppWindow

/**
 * Touch bridge between the Compose-rendered window overlays and the stage's gesture code.
 *
 * The old `RailAppBadge`/`WindowChrome` Views produced `MotionEvent`s; Compose reports offsets, so
 * these helpers build the same events the handlers already understand.
 */
internal fun StageScreen.onBadgeSelect(w: AppWindow) = select(w) { arrange(true) }

internal fun StageScreen.handleBadgePress(w: AppWindow, offset: Offset, density: Float) {
    // The rail gesture detector works in raw screen coordinates.
    val location = IntArray(2)
    scene.getLocationOnScreen(location)
    val event = android.view.MotionEvent.obtain(
        android.os.SystemClock.uptimeMillis(), android.os.SystemClock.uptimeMillis(),
        android.view.MotionEvent.ACTION_DOWN, location[0] + offset.x, location[1] + offset.y, 0,
    )
    try {
        handleRailTouch(w, event)
    } finally {
        event.recycle()
    }
}

internal fun StageScreen.onWindowChromeFocus(w: AppWindow) {
    select(w)
    // Anchor the accumulated drag position at the gesture's start.
    scene.getLocationOnScreen(controlLocation)
    windowDragRawX = controlLocation[0].toFloat()
    windowDragRawY = controlLocation[1].toFloat()
}

internal fun StageScreen.onWindowChromeDrag(
    w: AppWindow,
    change: androidx.compose.ui.input.pointer.PointerInputChange,
    density: Float,
    resize: Boolean,
) {
    // Synthesize a MOVE event at the pointer's screen position; `dragWindow` reads rawX/rawY.
    // Compose drag deltas arrive incrementally, so accumulate the position in the drag state.
    val delta = change.positionChange()
    val x = windowDragRawX + delta.x
    val y = windowDragRawY + delta.y
    windowDragRawX = x
    windowDragRawY = y
    val event = android.view.MotionEvent.obtain(
        android.os.SystemClock.uptimeMillis(), android.os.SystemClock.uptimeMillis(),
        android.view.MotionEvent.ACTION_MOVE, x, y, 0,
    )
    try {
        dragWindow(w, event, resize)
    } finally {
        event.recycle()
    }
}

/** Accumulated raw screen position of an in-progress chrome drag. */
private var windowDragRawX = 0f
private var windowDragRawY = 0f

internal fun StageScreen.onWindowChromeClose(w: AppWindow) {
    if (!ending && !w.removed) remove(w)
}
