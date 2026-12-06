package cn.paperfly.workbench.stage.host

import android.os.Build
import android.os.RemoteException
import android.os.SystemClock
import cn.paperfly.workbench.live.LiveCanvasPolicy
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.window.LoadRequest

internal fun StageScreen.scheduleLoads() {
    main.removeCallbacks(loadTick)
    if (!ending && !stopped && !stageSurfaceResumePending && loads.busy()) main.postDelayed(loadTick, 100)
}

internal fun StageScreen.advanceLoads() {
    if (ending || stopped || stageSurfaceResumePending) return
    val now = SystemClock.uptimeMillis()
    loads.expire(now)?.let { expired ->
        if (!expired.window.removed && expired.window.frames == 0) {
            expired.window.cover.showStatus("正在等待画面 · 点按查看")
            android.util.Log.w("WorkbenchLoad", "FRAME_TIMEOUT ${expired.window.component}")
            recoverFirstFrame(expired)
        }
    }
    if (!paused && !resizing && !externalPicker && activeDialog?.isShowing != true) {
        loads.next(now)?.start(windowLoadRunner())
    }
    scheduleLoads()
}

internal fun StageScreen.recoverFirstFrame(request: LoadRequest) {
    val window = request.window
    if (!request.reusedTask || window.activeSurface !== request.texture || !window.ready ||
        window.closing || window.display <= 0 || window.bufferEdge != 0 || paused || externalPicker ||
        activeDialog?.isShowing == true ||
        !LiveCanvasPolicy.needsTaskRevealTransition(Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT)
    ) {
        return
    }
    val remote = service ?: return
    val display = window.display
    worker.execute {
        try {
            if (remote.recoverLiveWindowFrame(display, session)) main.post { focusCurrent() }
        } catch (failure: RemoteException) {
            android.util.Log.w("WorkbenchLoad", "Unable to recover the first frame", failure)
        } catch (failure: RuntimeException) {
            android.util.Log.w("WorkbenchLoad", "Unable to recover the first frame", failure)
        }
    }
}
