package cn.paperfly.workbench.stage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.flatSpringPress

/**
 * The rail navigation pill: back to home, switch between workbench and multi-task layout, and open
 * the workbench menu.
 *
 * It used to be a `FrameLayout` wrapping a `ComposeView`, with the "which buttons fit" decision
 * spread over mutable fields and a `fit(width)` call. The decision is now a pure function
 * ([StageControlsLayout.forWidth]) and the pill is a plain composable, so the layout rules can be
 * read (and unit tested) without a device.
 */
@Composable
internal fun StageControlsPill(
    layout: StageControlsLayout,
    appName: String?,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    onSwitchMode: (() -> Unit)? = null,
) {
    val colors = FlatTheme.colors
    val modeAvailable = onSwitchMode != null
    val menuDescription = appName
        ?.let { stringResource(R.string.stage_menu_current_app, it) }
        ?: stringResource(R.string.stage_menu_description)

    Row(
        modifier = Modifier
            .padding(horizontal = 3.dp, vertical = 8.dp)
            .height(34.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xF5F8FAFC))
            .border(1.dp, colors.borderStrong, RoundedCornerShape(14.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (layout.showBack) {
            PillAction(
                widthDp = layout.actionWidthDp,
                description = stringResource(R.string.stage_back_home),
                onClick = onBack,
            ) {
                FlatIcon(WorkbenchIcon.Kind.BACK, tint = colors.ink, modifier = Modifier.size(18.dp))
            }
            PillDivider(colors.border)
        }
        if (layout.showMode) {
            PillAction(
                widthDp = layout.actionWidthDp,
                description = stringResource(
                    if (modeAvailable) R.string.stage_switch_mode else R.string.stage_switch_mode_unavailable,
                ),
                enabled = modeAvailable,
                onClick = { onSwitchMode?.invoke() },
            ) {
                FlatIcon(
                    kind = WorkbenchIcon.Kind.MULTITASK,
                    tint = if (modeAvailable) colors.ink else colors.inkMuted.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp),
                )
            }
            PillDivider(colors.border)
        }
        Row(
            modifier = Modifier
                .width(layout.menuWidthDp.dp)
                .fillMaxHeight()
                .semantics { contentDescription = menuDescription }
                .flatSpringPress(pressedScale = 0.91f, role = Role.Button, onClick = onMenu)
                .padding(horizontal = if (layout.showLabel) 10.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            FlatIcon(WorkbenchIcon.Kind.MENU, tint = colors.accent, modifier = Modifier.size(19.dp))
            AnimatedVisibility(visible = layout.showLabel, enter = fadeIn(), exit = fadeOut()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.stage_menu),
                        color = colors.ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun PillAction(
    widthDp: Float,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .width(widthDp.dp.coerceAtLeast(32.dp))
            .fillMaxHeight()
            .semantics { contentDescription = description }
            .flatSpringPress(pressedScale = 0.90f, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

@Composable
private fun PillDivider(color: Color) {
    Box(modifier = Modifier.width(1.dp).height(14.dp).background(color))
}

/**
 * How the pill packs its buttons for a given width.
 *
 * Extracted from the old `fit(width)` so the three thresholds are visible in one place and can be
 * covered by a JVM test instead of device screenshots.
 */
internal data class StageControlsLayout(
    val showBack: Boolean,
    val showMode: Boolean,
    val showLabel: Boolean,
    val actionWidthDp: Float,
    val menuWidthDp: Float,
) {
    companion object {
        private const val BUTTON_DP = 48f
        private const val THREE_BUTTONS_MIN_DP = 112f
        private const val MENU_ICON_DP = 22f
        private const val MENU_LABEL_GAP_DP = 6f
        private const val MENU_SIDE_PADDING_DP = 12f
        private const val MIN_MENU_DP = 34f

        /**
         * Packs as many controls as [widthDp] allows, in priority order: menu always, then the mode
         * switch, then back. The menu gains its text label only when all three fit with room to spare.
         *
         * @param menuLabelWidthDp measured width of the "菜单" label, including padding.
         */
        @JvmStatic
        @JvmOverloads
        fun forWidth(widthDp: Float, menuLabelWidthDp: Float = 0f): StageControlsLayout {
            val separator = 1f
            val showMode = widthDp >= THREE_BUTTONS_MIN_DP
            val showBack = widthDp >= 2 * BUTTON_DP + separator
            val actionWidth = if (showMode) minOf(BUTTON_DP, (widthDp - 2 * separator) / 3f) else BUTTON_DP
            val menuSpace = widthDp -
                (if (showBack) actionWidth + separator else 0f) -
                (if (showMode) actionWidth + separator else 0f)
            val labeledWidth = MENU_ICON_DP + MENU_LABEL_GAP_DP + 2 * MENU_SIDE_PADDING_DP + menuLabelWidthDp
            val showLabel = showMode && menuSpace >= labeledWidth
            return StageControlsLayout(
                showBack = showBack,
                showMode = showMode,
                showLabel = showLabel,
                actionWidthDp = (actionWidth - 2f).coerceAtLeast(32f),
                menuWidthDp = if (showLabel) labeledWidth else minOf(actionWidth, menuSpace).coerceAtLeast(MIN_MENU_DP),
            )
        }
    }
}
