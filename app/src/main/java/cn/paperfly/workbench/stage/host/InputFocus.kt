package cn.paperfly.workbench.stage.host

import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import cn.paperfly.workbench.home.ShortcutsPanel
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.parallelInputReady
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.parallelTile
import cn.paperfly.workbench.stage.host.railNeedsResume
import cn.paperfly.workbench.stage.host.select
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.stageSurfaceBlocksInput
import cn.paperfly.workbench.stage.window.AppWindow
import kotlin.math.max

internal fun StageScreen.primary(): AppWindow? {
    for (w in windows) if (w.id == slots.primary()) return w
    return null
}

internal fun StageScreen.inputTarget(): AppWindow? {
    val current = primary()
    if (!parallelMode()) return current
    val focus = parallelUi.focusedId?.let { id -> windows.firstOrNull { it.id == id } }
    if (focus != null && parallelTile(focus) >= 0) return if (parallelInputReady(focus)) focus else null
    if (parallelInputReady(current)) return current
    for (w in windows) if (parallelInputReady(w)) return w
    return null
}

internal fun StageScreen.focusInputTarget() {
    val w = inputTarget()
    try {
        val remote = service ?: return
        if (w != null && w.ready && !stageSurfaceBlocksInput(w) && !railNeedsResume(w)) {
            remote.focusLiveWindow(w.display, session)
        } else {
            remote.focusLiveWindow(0, session)
        }
    } catch (error: Exception) {
        notice("输入连接中断")
    }
}

internal fun StageScreen.focusPicker() {
    try {
        service?.focusLiveWindow(0, session)
    } catch (ignored: Exception) {
    }
}

internal fun StageScreen.sendBack() = sendBack(inputTarget())

internal fun StageScreen.sendBack(w: AppWindow?) {
    if (w == null || w.removed || w.closing || !w.ready || stageSurfaceBlocksInput(w) ||
        railNeedsResume(w) || service == null
    ) {
        return
    }
    w.cancelTouch()
    host.getSharedPreferences("workspace", android.content.Context.MODE_PRIVATE).edit()
        .putInt("back_requests", ++backRequests).putInt("back_display", w.display).apply()
    val remote = service!!
    val display = w.display
    worker.execute {
        try {
            val result = remote.backLiveWindow(display, session)
            main.post {
                if (!ending) {
                    focusCurrent()
                    if (!result.getBoolean("success")) {
                        Toast.makeText(host, "返回未完成，请重试", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        } catch (error: Exception) {
            main.post { if (!ending) notice("返回连接中断") }
        }
    }
}

internal fun StageScreen.backFromGesture() {
    if (parallelWindowControls.cancelPick(true)) return
    if (dockPopover.dismiss()) return
    val dialog = activeDialog
    if (dialog != null && dialog.isShowing) {
        host.getSharedPreferences("workspace", android.content.Context.MODE_PRIVATE).edit()
            .putString("last_back_event", "DIALOG_BACK").apply()
        dialog.onBackPressed()
    } else {
        setParallelControlsVisible(false)
        sendBack()
    }
}

internal fun StageScreen.dispatchStageTouch(event: MotionEvent): Boolean {
    val gestures = touchGestures ?: return dispatchBackTouch(event)
    return gestures.dispatch(event, dispatchBackTouchPredicate)
}

internal fun StageScreen.hitsControl(control: View?, x: Float, y: Float): Boolean {
    if (control == null || !control.isShown) return false
    control.getLocationOnScreen(controlLocation)
    return x >= controlLocation[0] && x < controlLocation[0] + control.width &&
        y >= controlLocation[1] && y < controlLocation[1] + control.height
}

internal fun StageScreen.dispatchBackTouch(event: MotionEvent): Boolean =
    backGesture.dispatch(event, superDispatchTouchPredicate)

internal fun StageScreen.cycleWindow(reverse: Boolean) {
    if (windows.isEmpty()) return
    val index = max(0, windows.indexOf(inputTarget()))
    val next = (index + (if (reverse) -1 else 1) + windows.size) % windows.size
    select(windows[next]) { arrange(true) }
}

internal fun StageScreen.showShortcuts() {
    ShortcutsPanel.show(host, touchGesturesEnabled, { touchGesturesEnabled = !touchGesturesEnabled }, {
        showWorkbenchDialog(it)
    })
}

internal fun StageScreen.genericMotion(w: AppWindow, e: MotionEvent): Boolean {
    if (ending || !w.ready || w.removed || w.closing || w.inputResize != null ||
        w.fullscreenPreviewBitmap != null || stageSurfaceBlocksInput(w) || railNeedsResume(w)
    ) {
        return false
    }
    val remote = service ?: return false
    if (if (parallelMode()) parallelTile(w) < 0 else !slots.primaryCard(w.id)) return false
    return try {
        remote.liveTouch(w.display, e, session)
        true
    } catch (error: Exception) {
        false
    }
}
