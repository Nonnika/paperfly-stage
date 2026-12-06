package cn.paperfly.workbench.stage

/** Device-independent sizing for the parallel Dock and its edge handle. */
internal object ParallelControlsPresentation {
    private const val LABELLED_DOCK_MIN_WIDTH_DP = 840f

    @JvmStatic
    fun showsActionLabels(availableWidthDp: Float): Boolean =
        availableWidthDp.isFinite() && availableWidthDp >= LABELLED_DOCK_MIN_WIDTH_DP
}
