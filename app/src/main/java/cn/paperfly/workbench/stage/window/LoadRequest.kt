package cn.paperfly.workbench.stage.window

import android.graphics.SurfaceTexture
import cn.paperfly.workbench.stage.window.AppWindow

/**
 * One request to attach [texture] to a live application display.
 *
 * The stage queues these through [cn.paperfly.workbench.stage.WindowLoadQueue] so a burst of card
 * swaps does not open displays in parallel. Opening itself is performed by [LoadRunner]: keeping
 * the helper-process call out of this class means the queue stays testable on the JVM.
 */
internal class LoadRequest(
    @JvmField val window: AppWindow,
    @JvmField val texture: SurfaceTexture,
) {
    @JvmField var metadataGeneration = 0
    @JvmField var reusedTask = false

    fun start(runner: LoadRunner) {
        runner.open(this)
    }
}

/** The stage-owned operation that actually opens or rebinds the live display. */
internal fun interface LoadRunner {
    fun open(request: LoadRequest)
}

/** Outcome of a finished [LoadRequest], reported back from the helper thread. */
internal class LoadResult(
    @JvmField val request: LoadRequest,
    @JvmField val success: Boolean,
    @JvmField val reusedTask: Boolean,
    @JvmField val displayId: Int,
    @JvmField val bufferEdge: Int,
    @JvmField val detail: String?,
    @JvmField val userMessage: String?,
)
