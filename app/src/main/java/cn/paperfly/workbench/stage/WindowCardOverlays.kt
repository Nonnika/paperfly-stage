package cn.paperfly.workbench.stage

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf

/**
 * Presentation of one window's chrome (title bar + resize grip) and rail badge, published by the
 * stage's per-frame pose pass and rendered by [WindowOverlaysLayer].
 *
 * Both overlays used to be `View`s the stage positioned by touching `translationX/Y`,
 * `layoutParams` and `visibility` every frame. Now the stage only writes this snapshot and Compose
 * reads it; geometry decisions stay in the stage so they keep matching the rectangles the helper
 * process renders into.
 */
internal class WindowOverlayState {
    // Chrome (freeform title bar above the canvas)
    private val chromeVisibleState = mutableStateOf(false)
    private val chromeXState = mutableStateOf(0f)
    private val chromeYState = mutableStateOf(0f)
    private val chromeWidthState = mutableStateOf(0f)
    private val chromeHeightState = mutableStateOf(0f)
    private val chromeNameState = mutableStateOf("")
    private val chromeZState = mutableStateOf(0f)

    // Rail badge (upright icon with a split-member count)
    private val badgeVisibleState = mutableStateOf(false)
    private val badgeXState = mutableStateOf(0f)
    private val badgeYState = mutableStateOf(0f)
    private val badgeSizeState = mutableStateOf(0)
    private val badgeAlphaState = mutableStateOf(1f)
    private val badgeNameState = mutableStateOf("")
    private val badgeMembersState = mutableStateOf(1)
    private val badgePausedState = mutableStateOf(false)
    private val badgeIconVersionState = mutableStateOf(0)

    val chromeVisible: State<Boolean> = chromeVisibleState
    val chromeX: State<Float> = chromeXState
    val chromeY: State<Float> = chromeYState
    val chromeWidth: State<Float> = chromeWidthState
    val chromeHeight: State<Float> = chromeHeightState
    val chromeName: State<String> = chromeNameState
    val chromeZ: State<Float> = chromeZState

    val badgeVisible: State<Boolean> = badgeVisibleState
    val badgeX: State<Float> = badgeXState
    val badgeY: State<Float> = badgeYState
    val badgeSize: State<Int> = badgeSizeState
    val badgeAlpha: State<Float> = badgeAlphaState
    val badgeName: State<String> = badgeNameState
    val badgeMembers: State<Int> = badgeMembersState
    val badgePaused: State<Boolean> = badgePausedState

    /** Bumped whenever the window's icon drawable is replaced, so Compose re-reads it. */
    val badgeIconVersion: State<Int> = badgeIconVersionState

    fun chrome(visible: Boolean, x: Float, y: Float, width: Float, height: Float, z: Float, name: String) {
        chromeVisibleState.value = visible
        chromeXState.value = x
        chromeYState.value = y
        chromeWidthState.value = width
        chromeHeightState.value = height
        chromeZState.value = z
        if (chromeNameState.value != name) chromeNameState.value = name
    }

    fun badge(
        visible: Boolean,
        x: Float,
        y: Float,
        size: Int,
        alpha: Float,
        name: String,
        members: Int,
        paused: Boolean,
    ) {
        badgeVisibleState.value = visible
        badgeXState.value = x
        badgeYState.value = y
        badgeSizeState.value = size
        badgeAlphaState.value = alpha
        if (badgeNameState.value != name || badgeMembersState.value != members ||
            badgePausedState.value != paused
        ) {
            badgeNameState.value = name
            badgeMembersState.value = members
            badgePausedState.value = paused
        }
    }

    fun badgeIconChanged() {
        badgeIconVersionState.value++
    }
}
