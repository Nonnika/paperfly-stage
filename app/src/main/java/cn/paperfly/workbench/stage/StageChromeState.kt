package cn.paperfly.workbench.stage

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf

/**
 * What the Compose chrome needs to know about the scene's current presentation.
 *
 * The stage decides all of this (which app is focused, whether the rail is on the right, whether the
 * navigation pill is visible); Compose only reads it. Keeping it as observable state instead of
 * poking at View properties is what lets the chrome move to Compose without touching the stage logic.
 */
internal class StageChromeState {
    private val toolbarVisibleState = mutableStateOf(true)
    private val toolbarNameState = mutableStateOf<String?>(null)
    private val toolbarWidthDpState = mutableStateOf(190f)
    private val toolbarShiftPxState = mutableStateOf(0f)
    private val toolbarAlphaState = mutableStateOf(1f)
    private val rightRailState = mutableStateOf(false)
    private val interactiveState = mutableStateOf(true)

    /** The navigation pill is hidden in immersive fullscreen and in the parallel grid. */
    val toolbarVisible: State<Boolean> = toolbarVisibleState

    /** Name of the focused app, shown in the pill's menu description. */
    val toolbarAppName: State<String?> = toolbarNameState

    /** Width budget for the pill, in dp, decided by the rail layout. */
    val toolbarWidthDp: State<Float> = toolbarWidthDpState

    /** Horizontal offset applied while the fullscreen transition animates. */
    val toolbarShiftPx: State<Float> = toolbarShiftPxState

    val toolbarAlpha: State<Float> = toolbarAlphaState

    /** True when the rail sits on the right edge. */
    val rightRail: State<Boolean> = rightRailState

    /** False while a dialog or an external picker owns input. */
    val interactive: State<Boolean> = interactiveState

    fun toolbar(visible: Boolean, widthDp: Float, shiftPx: Float, alpha: Float) {
        toolbarVisibleState.value = visible
        toolbarWidthDpState.value = widthDp
        toolbarShiftPxState.value = shiftPx
        toolbarAlphaState.value = alpha
    }

    fun toolbarName(name: String?) {
        if (toolbarNameState.value == name) return
        toolbarNameState.value = name
    }

    fun rightRail(right: Boolean) {
        if (rightRailState.value == right) return
        rightRailState.value = right
    }

    fun interactive(value: Boolean) {
        if (interactiveState.value == value) return
        interactiveState.value = value
    }
}
