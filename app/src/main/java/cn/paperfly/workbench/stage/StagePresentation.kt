package cn.paperfly.workbench.stage

import cn.paperfly.workbench.live.LiveCanvasPolicy

/** Transient presentation only. Never changes card ownership, focus, order or saved configuration. */
internal class StagePresentation {
    private var workspaceFullscreen = false
    private var primaryCanvasRequested = false
    private var parallelMode = false
    private var parallelControlsVisible = false
    private var parallelEdgeHidden = false
    private var parallelPairAxis = ParallelLayout.PAIR_AUTO
    private val parallelPresets = arrayOfNulls<ParallelLayout.Preset>(5)
    private val parallelFractions = floatArrayOf(.5f, .5f, .5f, 2f / 3f, 2f / 3f)

    fun workspaceFullscreen(): Boolean = workspaceFullscreen

    fun immersive(): Boolean = workspaceFullscreen

    fun showsDock(): Boolean = !workspaceFullscreen

    fun parallelMode(): Boolean = parallelMode

    fun parallelControlsVisible(): Boolean = parallelMode && parallelControlsVisible

    fun setParallelControlsVisible(visible: Boolean): Boolean {
        if (!parallelMode || parallelControlsVisible == visible) return false
        parallelControlsVisible = visible
        return true
    }

    fun parallelEdgeHidden(): Boolean = parallelEdgeHidden

    fun toggleParallelEdge() {
        parallelEdgeHidden = !parallelEdgeHidden
    }

    fun parallelFraction(axis: ParallelLayout.Axis): Float = parallelFractions[axis.ordinal]

    fun parallelPairAxis(): Int = parallelPairAxis

    fun setParallelPairAxis(axis: Int): Boolean {
        if (axis < ParallelLayout.PAIR_AUTO || axis > ParallelLayout.PAIR_STACKED || parallelPairAxis == axis) return false
        parallelPairAxis = axis
        return true
    }

    fun parallelPreset(tileCount: Int): ParallelLayout.Preset? =
        if (tileCount in 2..4) parallelPresets[tileCount] else null

    fun setParallelPreset(tileCount: Int, preset: ParallelLayout.Preset?): Boolean {
        if (tileCount < 2 || tileCount > 4) return false
        if (preset != null && preset.tileCount != tileCount) return false
        if (parallelPresets[tileCount] == preset) return false
        parallelPresets[tileCount] = preset
        resetFractionsFor(preset)
        return true
    }

    fun restoreParallelPreset(tileCount: Int, preset: ParallelLayout.Preset?) {
        if (tileCount < 2 || tileCount > 4) return
        if (preset != null && preset.tileCount != tileCount) return
        parallelPresets[tileCount] = preset
    }

    fun resetFractionsFor(preset: ParallelLayout.Preset?) {
        for (axis in ParallelLayout.Axis.entries) {
            parallelFractions[axis.ordinal] = ParallelLayout.defaultFraction(preset, axis)
        }
    }

    fun setParallelMode(enabled: Boolean): Boolean {
        if (parallelMode == enabled) return false
        parallelMode = enabled
        parallelControlsVisible = false
        return true
    }

    fun setParallelFraction(axis: ParallelLayout.Axis, value: Float): Boolean {
        val fraction = when (axis) {
            ParallelLayout.Axis.SECOND_COLUMNS ->
                ParallelLayout.clampTriSecond(value, parallelFractions[ParallelLayout.Axis.COLUMNS.ordinal])
            ParallelLayout.Axis.SECOND_ROWS ->
                ParallelLayout.clampTriSecond(
                    value,
                    minOf(
                        parallelFractions[ParallelLayout.Axis.ROWS.ordinal],
                        parallelFractions[ParallelLayout.Axis.TRAILING_ROWS.ordinal],
                    ),
                )
            else ->
                if (value < 0.28f && value >= 0.18f) ParallelLayout.clampTriFirst(value)
                else ParallelLayout.clampFraction(value)
        }
        if (parallelFraction(axis) == fraction) return false
        parallelFractions[axis.ordinal] = fraction
        return true
    }

    fun deferPrimaryCanvas(wasPrimary: Boolean) {
        if (workspaceFullscreen && !wasPrimary) primaryCanvasRequested = true
    }

    fun takePrimaryCanvasRequest(): Boolean {
        val requested = primaryCanvasRequested
        clearPrimaryCanvasRequest()
        return requested
    }

    fun clearPrimaryCanvasRequest() {
        primaryCanvasRequested = false
    }

    fun setWorkspaceFullscreen(value: Boolean): Boolean {
        if (workspaceFullscreen == value) return false
        workspaceFullscreen = value
        clearPrimaryCanvasRequest()
        return true
    }

    companion object {
        @JvmStatic
        fun parkBackgroundSurfaces(manufacturer: String?, device: String?, sdk: Int): Boolean =
            // ZUXOS can freeze the host while its virtual displays still write to its buffers.
            LiveCanvasPolicy.lenovoY700Gen4OnApi36(manufacturer, device, sdk)

        @JvmStatic
        fun reclaimTasksAfterStop(ending: Boolean, started: Boolean, changingConfigurations: Boolean): Boolean =
            !ending && started && !changingConfigurations

        @JvmStatic
        fun previewAlpha(gestureAlpha: Float, visible: Boolean, iconCard: Boolean, activityPaused: Boolean): Float =
            if (visible && !iconCard) gestureAlpha else 0f

        @JvmStatic
        fun describesRailPause(visible: Boolean, side: Boolean, iconCard: Boolean, activityPaused: Boolean): Boolean =
            visible && side && !iconCard && activityPaused
    }
}
