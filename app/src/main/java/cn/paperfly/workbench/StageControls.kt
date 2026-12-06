package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.ceil
import kotlin.math.min

/** Navigation fitted to the rail above the app cards. */
@SuppressLint("ViewConstructor")
internal class StageControls(
    c: Context,
    back: Runnable,
    openMenu: Runnable,
    switchMode: Runnable? = null,
) : FrameLayout(c) {
    private val strip: LinearLayout
    private val menuButton: LinearLayout
    private val backButton: ImageButton
    private val modeButton: ImageButton
    private val menuLabel: TextView
    private val chromeDescendantFocusability = descendantFocusability
    private var chromeInteractive = true
    private var currentAppName: String? = null

    init {
        strip = LinearLayout(c)
        strip.gravity = Gravity.CENTER_VERTICAL
        strip.background = insetChrome(WorkbenchUi.glass(c, CORNER_DP.toFloat()))
        // Insets shape the drawing without changing measurement or the button hit areas.
        strip.setPadding(0, 0, 0, 0)
        strip.elevation = dp(2f).toFloat()
        val separator = WorkbenchUi.shape(c, WorkbenchUi.LINE, 0f)
        separator.setSize(dp(1f), dp(10f))
        strip.dividerDrawable = separator
        strip.showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        strip.dividerPadding = dp(19f)

        backButton = WorkbenchUi.iconButton(c, WorkbenchIcon.Kind.BACK, c.getString(R.string.stage_back_home))
        backButton.background = insetChrome(WorkbenchUi.touch(c, 0, CORNER_DP.toFloat()))
        backButton.setPadding(dp(6f), dp(13f), dp(6f), dp(13f))
        backButton.setOnClickListener { back.run() }
        strip.addView(backButton, actionSize())

        val modeAvailable = switchMode != null
        val modeLabel = c.getString(
            if (modeAvailable) R.string.stage_switch_mode else R.string.stage_switch_mode_unavailable,
        )
        modeButton = WorkbenchUi.iconButton(c, WorkbenchIcon.Kind.MULTITASK, modeLabel)
        modeButton.background = insetChrome(WorkbenchUi.touch(c, 0, CORNER_DP.toFloat()))
        modeButton.setPadding(dp(6f), dp(13f), dp(6f), dp(13f))
        if (modeAvailable) {
            modeButton.setOnClickListener { switchMode?.run() }
        } else {
            modeButton.isEnabled = false
            modeButton.isFocusable = false
            modeButton.alpha = .4f
        }
        strip.addView(modeButton, actionSize())

        menuButton = LinearLayout(c)
        menuButton.gravity = Gravity.CENTER
        menuButton.background = insetChrome(WorkbenchUi.touch(c, 0, CORNER_DP.toFloat()))
        menuButton.setPadding(0, 0, 0, 0)
        menuButton.isFocusable = true
        menuButton.setOnClickListener { openMenu.run() }
        menuButton.contentDescription = c.getString(R.string.stage_menu_description)
        menuButton.tooltipText = c.getString(R.string.stage_menu_description)
        val icon: ImageView = WorkbenchUi.icon(c, WorkbenchIcon.Kind.MENU, WorkbenchUi.ACCENT)
        menuButton.addView(icon, LinearLayout.LayoutParams(dp(MENU_ICON_DP), dp(MENU_ICON_DP)))
        menuLabel = WorkbenchUi.text(c, c.getString(R.string.stage_menu), 13, WorkbenchUi.INK)
        menuLabel.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        menuLabel.isSingleLine = true
        menuLabel.visibility = GONE
        menuLabel.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val labelSize = LinearLayout.LayoutParams(-2, -2)
        labelSize.marginStart = dp(MENU_LABEL_GAP_DP)
        menuButton.addView(menuLabel, labelSize)
        strip.addView(menuButton, actionSize())
        addView(strip, LayoutParams(-2, dp(BUTTON_DP), Gravity.CENTER))
    }

    fun menuAnchor(): View = strip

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
        menuButton.contentDescription = context.getString(R.string.stage_menu_current_app, name)
        menuButton.tooltipText = context.getString(R.string.stage_menu_tooltip, name)
    }

    fun fit(width: Int) {
        val button = dp(BUTTON_DP)
        val separator = dp(1f)
        val showMode = width >= dp(THREE_BUTTONS_MIN_DP)
        val showBack = width >= 2 * button + separator
        val actionWidth = if (showMode) min(button, (width - 2 * separator) / 3) else button
        val menuSpace = width - (if (showBack) actionWidth + separator else 0) -
            (if (showMode) actionWidth + separator else 0)
        val labeledWidth = dp(MENU_ICON_DP) + dp(MENU_LABEL_GAP_DP) + 2 * dp(MENU_SIDE_PADDING_DP) +
            ceil(menuLabel.paint.measureText(menuLabel.text.toString()).toDouble()).toInt()
        val showLabel = showMode && menuSpace >= labeledWidth

        backButton.visibility = if (showBack) VISIBLE else GONE
        modeButton.visibility = if (showMode) VISIBLE else GONE
        menuLabel.visibility = if (showLabel) VISIBLE else GONE
        setActionWidth(backButton, actionWidth)
        setActionWidth(modeButton, actionWidth)
        setActionWidth(menuButton, if (showLabel) labeledWidth else min(actionWidth, menuSpace))
    }

    private fun actionSize(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(dp(BUTTON_DP), dp(BUTTON_DP))

    private fun insetChrome(drawable: Drawable): Drawable =
        InsetDrawable(drawable, dp(INSET_X_DP), dp(INSET_Y_DP), dp(INSET_X_DP), dp(INSET_Y_DP))

    private fun setActionWidth(view: View, width: Int) {
        val size = view.layoutParams as LinearLayout.LayoutParams
        if (size.width == width) return
        size.width = width
        view.layoutParams = size
    }

    private fun dp(value: Int): Int = WorkbenchUi.dp(context, value.toFloat())

    private fun dp(value: Float): Int = WorkbenchUi.dp(context, value)

    private companion object {
        private const val BUTTON_DP = 48
        private const val CORNER_DP = 12
        private const val INSET_X_DP = 3
        private const val INSET_Y_DP = 8
        private const val THREE_BUTTONS_MIN_DP = 112
        private const val MENU_ICON_DP = 22
        private const val MENU_LABEL_GAP_DP = 6
        private const val MENU_SIDE_PADDING_DP = 12
    }
}
