package cn.paperfly.workbench

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.MotionEvent
import cn.paperfly.workbench.model.WorkspaceLibrary.PortraitChoice
import cn.paperfly.workbench.stage.host.applyFrame
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.defaultCornerRadiusDp
import cn.paperfly.workbench.stage.host.updateSplitDivider
import cn.paperfly.workbench.stage.host.dispatchStageTouch
import cn.paperfly.workbench.stage.host.dragWindow
import cn.paperfly.workbench.stage.host.finishSplitPreview
import cn.paperfly.workbench.stage.host.genericMotion
import cn.paperfly.workbench.stage.host.handleTouch
import cn.paperfly.workbench.stage.host.handleRailTouch
import cn.paperfly.workbench.stage.host.isDividerDragging
import cn.paperfly.workbench.stage.host.isWaitingForFullscreenLayout
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.select
import cn.paperfly.workbench.stage.host.surfaceFailed
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.window.AppWindowHost
import cn.paperfly.workbench.stage.host.forward
import cn.paperfly.workbench.stage.host.scheduleLoads
import cn.paperfly.workbench.stage.host.syncRailActivity

/**
 * Connects [AppWindow] views to the stage implementation.
 *
 * The card contract is deliberately narrow and framework only (context, sizes, input, gestures).
 * Whatever the stage decides is still implemented by the existing stage functions, so this bridge
 * adds a readable seam without duplicating behaviour.
 */
internal class StageWindowHostBridge(
    private val stage: StageScreen,
) : AppWindowHost {
    override val context: Context get() = stage.context

    override fun logicalWidth(): Int = stage.logicalWidth

    override fun logicalHeight(): Int = stage.logicalHeight

    override fun density(): Int = stage.density

    override fun densityPx(): Float = stage.resources.displayMetrics.density

    override fun dp(value: Float): Int = stage.dp(value)

    override fun portraitChoice(packageName: String): PortraitChoice? = stage.portraitChoices[packageName]

    override fun defaultCornerRadiusDp(windowId: Int): Float =
        if (stage.parallelMode()) stage.dp(10f).toFloat()
        else if (stage.presentation.immersive() && stage.slots.primaryCard(windowId)) 0f
        else stage.dp(if (stage.slots.primaryCard(windowId)) 18f else 14f).toFloat()

    override fun isPrimaryCard(windowId: Int): Boolean = stage.slots.primaryCard(windowId)

    override fun railStaysActive(windowId: Int): Boolean = stage.railActivity.effectiveKeepActive()

    override fun isCanvasResizing(): Boolean = stage.resizing

    override fun isSurfaceFailed(display: Int): Boolean = stage.surfaceFailed(display)

    override fun isEnding(): Boolean = stage.ending

    override fun isPausedOrStopped(): Boolean = stage.paused || stage.stopped

    override fun isWaitingForFullscreenLayout(): Boolean = stage.fullscreenMotion.waitingForLayout()

    override fun isDividerDragging(): Boolean = stage.isDividerDragging()

    override fun onCardSelected(window: AppWindow) = stage.select(window)

    override fun onCardCloseRequested(window: AppWindow) {
        stage.remove(window)
    }

    override fun onBadgeTouch(window: AppWindow, event: MotionEvent): Boolean = stage.handleRailTouch(window, event)

    override fun onCardTouch(window: AppWindow, event: MotionEvent): Boolean = stage.handleTouch(window, event)

    override fun onWindowDrag(window: AppWindow, event: MotionEvent, resize: Boolean) =
        stage.dragWindow(window, event, resize)

    override fun onGenericMotion(window: AppWindow, event: MotionEvent): Boolean = stage.genericMotion(window, event)

    override fun onSurfaceReady(window: AppWindow, surface: SurfaceTexture) = surfaceReady(window, surface)

    override fun onSurfaceFrame(window: AppWindow, surface: SurfaceTexture) = surfaceFrame(window, surface)

    override fun cancelLoad(request: cn.paperfly.workbench.stage.window.LoadRequest) =
        stage.loads.cancel(request, android.os.SystemClock.uptimeMillis())

    override fun forwardTouch(window: AppWindow, event: MotionEvent) = stage.forward(window, event)

    override fun arrange(animate: Boolean) = stage.arrange(animate)

    override fun applyFrame() = stage.applyFrame()

    override fun onSplitPreviewFinished() = stage.finishSplitPreview()

    override fun onFullscreenPreviewCleared() {
        stage.updateSplitDivider()
    }

    private fun surfaceReady(window: AppWindow, surface: SurfaceTexture) {
        window.activeSurface = surface
        window.frames = 0
        window.railPreviewUnavailable = false
        surface.setDefaultBufferSize(
            if (window.bufferEdge > 0) window.bufferEdge else window.canvasWidth,
            if (window.bufferEdge > 0) window.bufferEdge else window.canvasHeight,
        )
        if (stage.service == null || stage.ending) return
        window.load?.let { stage.loads.cancel(it, android.os.SystemClock.uptimeMillis()) }
        val request = cn.paperfly.workbench.stage.window.LoadRequest(window, surface)
        window.load = request
        stage.loads.add(request)
        if (stage.slots.primary() == window.id || stage.pendingSelection == window.id ||
            stage.parallelSelection?.window === window
        ) {
            stage.loads.prioritize(request)
        }
        window.cover.showStatus("正在打开 · 轻点优先加载")
        stage.scheduleLoads()
    }

    private fun surfaceFrame(window: AppWindow, surface: SurfaceTexture) {
        window.frames++
        val pauseFrameArrived = window.pauseFrameGate.onFrame(window.frames)
        window.commitCanvasFrame()
        window.revealFullscreenFrame()
        window.revealRailFrame()
        window.load?.let { stage.loads.frame(it, android.os.SystemClock.uptimeMillis()) }
        window.showFrame()
        if (pauseFrameArrived) {
            window.railPreviewUnavailable = false
            // TextureView delivers this callback while drawing. Capture afterwards.
            stage.main.post { stage.syncRailActivity() }
        }
        if (window.frames == 1) android.util.Log.i("WorkbenchLoad", "FRAME id=${window.id} ${window.component}")
    }
}
