package cn.paperfly.workbench.stage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.FlatPrimaryButton
import cn.paperfly.workbench.ui.FlatSecondaryButton
import cn.paperfly.workbench.ui.FlatTheme
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * The "this app would read better in portrait / fullscreen" notice shown in the empty space beside a
 * live app.
 *
 * The notice used to be a `LinearLayout` that the stage positioned by hand. It is pure UI, so it is
 * Compose now: [PortraitLayoutHintState] holds what to show and where, and
 * [PortraitLayoutHintLayer] renders it. The placement rules live in [PortraitLayoutHintState.place]
 * as plain geometry so they stay readable and testable without a device.
 */
internal class PortraitLayoutHintState {
    private val visibleState = mutableStateOf(false)
    private val fullscreenCopyState = mutableStateOf(false)
    private val placementState = mutableStateOf<Placement?>(null)

    private var accept: (() -> Unit)? = null
    private var follow: (() -> Unit)? = null

    val visible: State<Boolean> = visibleState

    /** Whether the copy should talk about fullscreen (true) or portrait (false). */
    val fullscreenCopy: State<Boolean> = fullscreenCopyState

    /** Where the notice is drawn, in scene pixels. */
    val placement: State<Placement?> = placementState

    data class Placement(val left: Float, val top: Float, val width: Float, val height: Float)

    val isVisible: Boolean get() = visibleState.value

    fun onAccept() {
        val action = accept ?: return
        hide()
        action()
    }

    fun onFollow() {
        val action = follow ?: return
        hide()
        action()
    }

    fun hide() {
        accept = null
        follow = null
        if (!visibleState.value) return
        visibleState.value = false
        placementState.value = null
    }

    /**
     * Places the notice in the wider of the two gaps beside the app content.
     *
     * @return true when something is now shown; false when the gap is too small (caller hides).
     */
    fun place(
        outer: StageLayout.Bounds,
        content: StageLayout.Bounds?,
        suggestFullscreen: Boolean,
        density: Float,
        onAccept: () -> Unit,
        onFollow: () -> Unit,
    ): Boolean {
        if (content == null || content.width() <= 0 || content.height() <= 0 ||
            content.left >= outer.right || content.right <= outer.left
        ) {
            hide()
            return false
        }
        val leftSpace = content.left - outer.left
        val rightSpace = outer.right - content.right
        val placeLeft = leftSpace >= rightSpace
        val inset = EDGE_INSET_DP * density
        val gapStart = ceil((if (placeLeft) outer.left else content.right).toDouble()).toFloat() + inset
        val gapEnd = floor((if (placeLeft) content.left else outer.right).toDouble()).toFloat() - inset
        val width = min(MAX_WIDTH_DP * density, gapEnd - gapStart)
        if (width < MIN_WIDTH_DP * density) {
            hide()
            return false
        }
        val height = estimateHeightPx(width / density) * density
        val topEdge = ceil(outer.top.toDouble()).toFloat() + inset
        val bottomEdge = floor(outer.bottom.toDouble()).toFloat() - inset
        if (height > bottomEdge - topEdge) {
            hide()
            return false
        }
        val left = gapStart + (gapEnd - gapStart - width) / 2f
        val top = topEdge + (bottomEdge - topEdge - height) / 2f
        placementState.value = Placement(left, top, width, height)
        fullscreenCopyState.value = suggestFullscreen
        accept = onAccept
        follow = onFollow
        visibleState.value = true
        return true
    }

    /** Estimated card height, measured in dp, for the message plus its two buttons. */
    fun estimateHeightPx(widthDp: Float): Float =
        if (widthDp < 168f) HEIGHT_THREE_LINE_DP else HEIGHT_TWO_LINE_DP

    private companion object {
        const val MIN_WIDTH_DP = 150f
        const val MAX_WIDTH_DP = 190f
        const val EDGE_INSET_DP = 8f
        const val HEIGHT_TWO_LINE_DP = 118f
        const val HEIGHT_THREE_LINE_DP = 134f
    }
}

/**
 * Draws [PortraitLayoutHintState] above the live cards.
 *
 * Nothing here decides anything: message, placement and both actions come from the state object,
 * which is what makes this layer trivial to review.
 */
@Composable
internal fun PortraitLayoutHintLayer(state: PortraitLayoutHintState) {
    val placement = state.placement.value
    if (!state.isVisible || placement == null) return
    val fullscreen = state.fullscreenCopy.value
    val colors = FlatTheme.colors
    val density = LocalDensity.current.density

    Box(
        modifier = Modifier
            .offset(x = (placement.left / density).dp, y = (placement.top / density).dp)
            .width((placement.width / density).dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 14.dp,
                    shape = RoundedCornerShape(26.dp),
                    ambientColor = colors.scrim.copy(alpha = 0.25f),
                    spotColor = colors.scrim.copy(alpha = 0.16f),
                )
                .clip(RoundedCornerShape(26.dp))
                .background(colors.surfaceContainerHigh)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(
                    if (fullscreen) R.string.portrait_hint_small else R.string.portrait_hint_narrow,
                ),
                color = colors.ink,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            FlatPrimaryButton(
                text = stringResource(
                    if (fullscreen) R.string.portrait_hint_fullscreen else R.string.portrait_hint_use_portrait,
                ),
                onClick = state::onAccept,
                height = 44.dp,
                cornerRadius = 22.dp,
                modifier = Modifier.fillMaxWidth(),
            )
            FlatSecondaryButton(
                text = stringResource(
                    if (fullscreen) R.string.portrait_hint_dismiss else R.string.portrait_hint_keep_current,
                ),
                onClick = state::onFollow,
                height = 42.dp,
                cornerRadius = 21.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
