package cn.paperfly.workbench.stage.host

import cn.paperfly.workbench.StageActivity
import cn.paperfly.workbench.stage.window.LoadRunner

/** True when this display's surface could not be restored and the card shows a retry cover. */
internal fun StageActivity.surfaceFailed(display: Int): Boolean =
    stageSurfaceFailures.contains(display) || stageSurfaceResumePending

/** True while a split or parallel divider is being dragged. */
internal fun StageActivity.isDividerDragging(): Boolean =
    splitDivider.dragging() || parallelDividers.dragging()

/** True while the fullscreen transition still has to hand over its final frame. */
internal fun StageActivity.isWaitingForFullscreenLayout(): Boolean =
    fullscreenMotion.waitingForLayout()

/** Corner radius a card uses before its outline is explicitly synchronised. */
internal fun StageActivity.defaultCornerRadiusDp(windowId: Int): Float =
    if (parallelMode()) dp(10f).toFloat()
    else if (presentation.immersive() && slots.primaryCard(windowId)) 0f
    else dp(if (slots.primaryCard(windowId)) 18f else 14f).toFloat()

/** Opens (or rebinds) the live display behind one card when the load queue reaches it. */
internal fun StageActivity.windowLoadRunner(): LoadRunner = LoadRunner { request ->
    request.window.load = request
    startLoad(request)
}
