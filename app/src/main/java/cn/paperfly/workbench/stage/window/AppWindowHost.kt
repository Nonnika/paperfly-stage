package cn.paperfly.workbench.stage.window

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.MotionEvent
import cn.paperfly.workbench.model.WorkspaceLibrary.PortraitChoice

/** The stage decisions [AppWindow] needs. Implemented by the stage screen; never by the card. */
internal interface AppWindowHost {
    val context: android.content.Context
    fun logicalWidth(): Int
    fun logicalHeight(): Int
    fun density(): Int
    fun densityPx(): Float
    fun dp(value: Float): Int
    fun portraitChoice(packageName: String): PortraitChoice?
    fun defaultCornerRadiusDp(windowId: Int): Float
    fun isPrimaryCard(windowId: Int): Boolean
    fun railStaysActive(windowId: Int): Boolean
    fun isCanvasResizing(): Boolean
    fun isSurfaceFailed(display: Int): Boolean
    fun isEnding(): Boolean
    fun isPausedOrStopped(): Boolean
    fun isWaitingForFullscreenLayout(): Boolean
    fun isDividerDragging(): Boolean
    fun onCardSelected(window: AppWindow)
    fun onCardCloseRequested(window: AppWindow)
    fun onBadgeTouch(window: AppWindow, event: MotionEvent): Boolean
    fun onCardTouch(window: AppWindow, event: MotionEvent): Boolean
    fun onWindowDrag(window: AppWindow, event: MotionEvent, resize: Boolean)
    fun onGenericMotion(window: AppWindow, event: MotionEvent): Boolean
    fun onSurfaceReady(window: AppWindow, surface: SurfaceTexture)
    fun onSurfaceFrame(window: AppWindow, surface: SurfaceTexture)
    fun cancelLoad(request: LoadRequest)
    fun forwardTouch(window: AppWindow, event: MotionEvent)
    fun arrange(animate: Boolean)
    fun applyFrame()
    fun onSplitPreviewFinished()
    fun onFullscreenPreviewCleared()
}
