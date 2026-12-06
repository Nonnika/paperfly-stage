package cn.paperfly.workbench.stage.window

import android.os.Build
import cn.paperfly.workbench.stage.CanvasSize

/**
 * A request to resize one live display, plus the facts the acknowledgement needs.
 *
 * Everything is captured when the request is built, so a response that arrives after the stage has
 * moved on can be recognised as stale instead of being applied to the wrong card state.
 */
internal class CanvasUpdate(
    @JvmField val window: AppWindow,
    /** The stage is mid parallel-layout switch: buffers will need a second pass. */
    parallelTransition: Boolean,
    fullscreenToggle: Boolean,
    /** A split divider drag is being committed for this card. */
    splitResizing: Boolean,
    /** The card is currently drawn as a split preview rather than at its committed size. */
    previewing: Boolean,
    parallelMode: Boolean,
    legacyFullscreenReversed: Boolean,
) {
    @JvmField val display = window.display
    @JvmField val frames = window.frames
    @JvmField val size = window.requestedCanvas
        ?: CanvasSize.nativeDisplay(window.canvasWidth, window.canvasHeight, window.canvasDensity)
    @JvmField val revision = window.canvasRevision
    @JvmField val splitResize = window.bufferEdge > 0 && splitResizing && previewing
    @JvmField val fullscreenFrame =
        fullscreenToggle && window.ready && window.requestedCanvas != null && window.activeSurface != null
    @JvmField val legacyFullscreen =
        fullscreenFrame && window.bufferEdge == 0 && Build.VERSION.SDK_INT == Build.VERSION_CODES.R
    // A second legacy reattach can still be drawing the interrupted system transition.
    @JvmField val previewSettleMs =
        if (legacyFullscreenReversed) LEGACY_FULLSCREEN_REVERSE_SETTLE_MS else LEGACY_FULLSCREEN_SETTLE_MS
    @JvmField val deferInteraction = fullscreenFrame || splitResize ||
        window.bufferEdge > 0 && (parallelMode || parallelTransition)

    companion object {
        internal const val LEGACY_FULLSCREEN_SETTLE_MS = 240L
        internal const val LEGACY_FULLSCREEN_REVERSE_SETTLE_MS = 720L
    }
}
