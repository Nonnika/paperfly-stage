package cn.paperfly.workbench.stage

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.FlatWorkbenchTheme
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi
import cn.paperfly.workbench.ui.flatSpringPress
import kotlin.math.ceil
import kotlin.math.min

/** Navigation pill fitted to the rail above the app cards, powered by Jetpack Compose. */
@SuppressLint("ViewConstructor")
internal class StageControls(
    c: Context,
    back: Runnable,
    openMenu: Runnable,
    switchMode: Runnable? = null,
) : FrameLayout(c) {
    private val composePill: ComposeView
    private val chromeDescendantFocusability = descendantFocusability
    private var chromeInteractive = true
    private var showBack by mutableStateOf(true)
    private var showMode by mutableStateOf(true)
    private var showLabel by mutableStateOf(false)
    private var actionWidthDp by mutableStateOf(BUTTON_DP.toFloat())
    private var menuWidthDp by mutableStateOf(BUTTON_DP.toFloat())
    private var currentAppName by mutableStateOf<String?>(null)
    private val labelMeasurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13f * c.resources.displayMetrics.scaledDensity
    }

    init {
        val modeAvailable = switchMode != null
        val menuFallbackDesc = c.getString(R.string.stage_menu_description)
        composePill = ComposeView(c).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FlatWorkbenchTheme(darkTheme = false) {
                    val menuDesc = currentAppName?.let {
                        c.getString(R.string.stage_menu_current_app, it)
                    } ?: menuFallbackDesc
                    FlatStageControlsPill(
                        showBack = showBack,
                        showMode = showMode,
                        modeAvailable = modeAvailable,
                        showLabel = showLabel,
                        actionWidthDp = actionWidthDp,
                        menuWidthDp = menuWidthDp,
                        backDesc = c.getString(R.string.stage_back_home),
                        modeDesc = c.getString(
                            if (modeAvailable) R.string.stage_switch_mode else R.string.stage_switch_mode_unavailable,
                        ),
                        menuDesc = menuDesc,
                        menuLabelText = c.getString(R.string.stage_menu),
                        onBack = { back.run() },
                        onMode = { if (modeAvailable) switchMode?.run() },
                        onMenu = { openMenu.run() },
                    )
                }
            }
        }
        addView(composePill, LayoutParams(-2, dp(BUTTON_DP), Gravity.CENTER))
    }

    fun menuAnchor(): View = composePill

    fun setChromeInteractive(value: Boolean) {
        if (chromeInteractive == value) return
        chromeInteractive = value
        if (!value) clearFocus()
        descendantFocusability = if (value) chromeDescendantFocusability else FOCUS_BLOCK_DESCENDANTS
        importantForAccessibility =
            if (value) IMPORTANT_FOR_ACCESSIBILITY_AUTO else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean =
        chromeInteractive && super.dispatchTouchEvent(event)

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        chromeInteractive && super.dispatchGenericMotionEvent(event)

    fun appName(name: String) {
        if (currentAppName == name) return
        currentAppName = name
    }

    fun fit(width: Int) {
        val d = context.resources.displayMetrics.density
        val button = dp(BUTTON_DP)
        val separator = dp(1f)
        val nextShowMode = width >= dp(THREE_BUTTONS_MIN_DP)
        val nextShowBack = width >= 2 * button + separator
        val actionWidth = if (nextShowMode) min(button, (width - 2 * separator) / 3) else button
        val menuSpace = width - (if (nextShowBack) actionWidth + separator else 0) -
            (if (nextShowMode) actionWidth + separator else 0)
        val labeledWidth = dp(MENU_ICON_DP) + dp(MENU_LABEL_GAP_DP) + 2 * dp(MENU_SIDE_PADDING_DP) +
            ceil(labelMeasurePaint.measureText(context.getString(R.string.stage_menu)).toDouble()).toInt()
        val nextShowLabel = nextShowMode && menuSpace >= labeledWidth

        showBack = nextShowBack
        showMode = nextShowMode
        showLabel = nextShowLabel
        actionWidthDp = actionWidth / d
        menuWidthDp = (if (nextShowLabel) labeledWidth else min(actionWidth, menuSpace)).coerceAtLeast(dp(36)) / d
    }

    private fun dp(value: Int): Int = WorkbenchUi.dp(context, value.toFloat())

    private fun dp(value: Float): Int = WorkbenchUi.dp(context, value)

    private companion object {
        private const val BUTTON_DP = 48
        private const val THREE_BUTTONS_MIN_DP = 112
        private const val MENU_ICON_DP = 22
        private const val MENU_LABEL_GAP_DP = 6
        private const val MENU_SIDE_PADDING_DP = 12
    }
}

@Composable
private fun FlatStageControlsPill(
    showBack: Boolean,
    showMode: Boolean,
    modeAvailable: Boolean,
    showLabel: Boolean,
    actionWidthDp: Float,
    menuWidthDp: Float,
    backDesc: String,
    modeDesc: String,
    menuDesc: String,
    menuLabelText: String,
    onBack: () -> Unit,
    onMode: () -> Unit,
    onMenu: () -> Unit,
) {
    val c = FlatTheme.colors
    Row(
        modifier = Modifier
            .padding(horizontal = 3.dp, vertical = 8.dp)
            .height(34.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xF5F8FAFC))
            .border(1.dp, c.borderStrong, RoundedCornerShape(14.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            Box(
                modifier = Modifier
                    .width((actionWidthDp - 2f).coerceAtLeast(32f).dp)
                    .fillMaxHeight()
                    .semantics { contentDescription = backDesc }
                    .flatSpringPress(pressedScale = 0.90f, role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                FlatIcon(
                    kind = WorkbenchIcon.Kind.BACK,
                    tint = c.ink,
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(14.dp)
                    .background(c.border),
            )
        }
        if (showMode) {
            Box(
                modifier = Modifier
                    .width((actionWidthDp - 2f).coerceAtLeast(32f).dp)
                    .fillMaxHeight()
                    .semantics { contentDescription = modeDesc }
                    .flatSpringPress(
                        pressedScale = 0.90f,
                        enabled = modeAvailable,
                        role = Role.Button,
                        onClick = onMode,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                FlatIcon(
                    kind = WorkbenchIcon.Kind.MULTITASK,
                    tint = if (modeAvailable) c.ink else c.inkMuted.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(14.dp)
                    .background(c.border),
            )
        }
        Row(
            modifier = Modifier
                .width((menuWidthDp - 2f).coerceAtLeast(34f).dp)
                .fillMaxHeight()
                .semantics { contentDescription = menuDesc }
                .flatSpringPress(pressedScale = 0.91f, role = Role.Button, onClick = onMenu)
                .padding(horizontal = if (showLabel) 10.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            FlatIcon(
                kind = WorkbenchIcon.Kind.MENU,
                tint = c.accent,
                modifier = Modifier.size(19.dp),
            )
            AnimatedVisibility(
                visible = showLabel,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = menuLabelText,
                        color = c.ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
