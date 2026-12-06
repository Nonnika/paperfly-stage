package cn.paperfly.workbench.stage.window


/**
 * One request to attach a card's surface to a live application display.
 *
 * The stage queues these through [cn.paperfly.workbench.stage.WindowLoadQueue] so a burst of card
 * swaps does not open displays in parallel. Opening itself is performed by [LoadRunner]: keeping
 * the helper-process call out of this class means the queue stays testable on the JVM.
 */
internal class LoadRequest(
    @JvmField val window: AppWindow,
    @JvmField val texture: android.graphics.SurfaceTexture,
) {
    @JvmField var metadataGeneration = 0
    @JvmField var reusedTask = false

    fun start(runner: LoadRunner) {
        runner.open(this)
    }
}
