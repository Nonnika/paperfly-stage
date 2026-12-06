package cn.paperfly.workbench.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Insets
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import cn.paperfly.workbench.R
import cn.paperfly.workbench.stage.HostModalSurface
import cn.paperfly.workbench.stage.UiMotion
import cn.paperfly.workbench.ui.ComposeDialogHost
import cn.paperfly.workbench.ui.FlatWorkbenchTheme

/** Bounded menu/form surface, preserving the host's Dialog focus and back handling contract. */
internal class WorkbenchDialog(
    private val activity: Activity,
    title: String,
    subtitle: String?,
    widthDp: Int,
) : Dialog(activity, R.style.WorkbenchDialogTheme) {
    @JvmField
    val body: LinearLayout
    private val panel: Panel
    private val footer: LinearLayout
    private val preferredWidth = widthDp
    private var anchor: View? = null
    private var hostSurface: HostModalSurface? = null
    private var dismissed: DialogInterface.OnDismissListener? = null

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val c = context
        panel = Panel(c)
        panel.accessibilityPaneTitle = title
        panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
        panel.background = WorkbenchUi.glass(c, 26f)
        panel.clipToOutline = true
        WorkbenchUi.applySoftShadow(panel, 26f, 0x80, 0x40)

        val heading = LinearLayout(c)
        heading.gravity = Gravity.CENTER_VERTICAL
        heading.setPadding(dp(8f), 0, 0, dp(12f))
        val words = WorkbenchUi.column(c)
        val name = WorkbenchUi.text(c, title, 22, WorkbenchUi.INK)
        name.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        words.addView(name)
        if (!subtitle.isNullOrEmpty()) {
            val detail = WorkbenchUi.text(c, subtitle, 12, WorkbenchUi.MUTED)
            detail.setPadding(0, dp(6f), dp(4f), 0)
            detail.maxLines = 2
            detail.ellipsize = android.text.TextUtils.TruncateAt.END
            words.addView(detail)
        }
        heading.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        val close: ImageButton = WorkbenchUi.iconButton(c, WorkbenchIcon.Kind.CLOSE, "关闭$title")
        close.background = WorkbenchUi.touchDrawable(c, GlassDrawable.card(c, 22f, false), 22f)
        close.setOnClickListener { dismiss() }
        heading.addView(close, LinearLayout.LayoutParams(dp(40f), dp(40f)))
        panel.addView(heading)

        val scroll = ScrollView(c)
        scroll.isFillViewport = false
        scroll.isVerticalScrollBarEnabled = false
        body = WorkbenchUi.column(c)
        scroll.addView(body)
        panel.addView(scroll, LinearLayout.LayoutParams(-1, -2, 1f))

        footer = LinearLayout(c)
        footer.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        footer.setPadding(0, dp(14f), 0, 0)
        footer.visibility = View.GONE
        panel.addView(footer)

        setContentView(panel)
        setCanceledOnTouchOutside(true)
        val window = window!!
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(.20f)
        window.setElevation(dp(24f).toFloat())
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        // Contrast comes from the panel and dim layer, not another whole-window blur.
        panel.setOnApplyWindowInsetsListener { _, insets ->
            panel.post { fit() }
            insets
        }
    }

    fun anchoredTo(view: View): WorkbenchDialog {
        anchor = view
        return this
    }

    fun panelSurface(): WorkbenchDialog {
        panel.background = WorkbenchUi.panel(context, 22f)
        return this
    }

    fun setComposeContent(content: @Composable () -> Unit): ComposeView {
        ComposeDialogHost.attach(this, activity)
        body.removeAllViews()
        val view = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                FlatWorkbenchTheme(darkTheme = false) {
                    content()
                }
            }
        }
        body.addView(view, LinearLayout.LayoutParams(-1, -2))
        return view
    }

    fun action(label: String, primary: Boolean, action: Runnable): Button {
        val button = WorkbenchUi.button(context, label, primary)
        val lp = LinearLayout.LayoutParams(0, dp(48f), 1f)
        if (footer.childCount > 0) lp.leftMargin = dp(10f)
        footer.addView(button, lp)
        footer.visibility = View.VISIBLE
        button.setOnClickListener { action.run() }
        return button
    }

    fun runAfterDismiss(action: Runnable) {
        dismiss()
        activity.window.decorView.post(action)
    }

    fun row(icon: WorkbenchIcon.Kind, label: String, detail: String?, arrow: Boolean, danger: Boolean, action: Runnable) {
        val row = WorkbenchUi.row(context, icon, label, detail, arrow, danger)
        body.addView(row)
        row.setOnClickListener { runAfterDismiss(action) }
    }

    fun switchRow(
        icon: WorkbenchIcon.Kind,
        label: String,
        detail: String?,
        checked: Boolean,
        action: Runnable,
    ): Switch = switchRow(body, icon, label, detail, checked, action)

    fun switchRow(
        target: LinearLayout,
        icon: WorkbenchIcon.Kind,
        label: String,
        detail: String?,
        checked: Boolean,
        action: Runnable,
    ): Switch {
        val c = context
        val row = WorkbenchUi.row(c, icon, label, detail, false, false)
        val toggle = Switch(c)
        toggle.showText = false
        toggle.contentDescription = label
        toggle.isChecked = checked
        WorkbenchUi.styleSwitch(toggle)
        val lp = LinearLayout.LayoutParams(-2, -2)
        lp.leftMargin = dp(12f)
        row.addView(toggle, lp)
        target.addView(row)
        row.setOnClickListener { toggle.performClick() }
        toggle.setOnClickListener { runAfterDismiss(action) }
        return toggle
    }

    fun divider() {
        val line = View(context)
        line.setBackgroundColor(WorkbenchUi.LINE)
        val lp = LinearLayout.LayoutParams(-1, dp(1f))
        lp.setMargins(dp(12f), dp(8f), dp(12f), dp(8f))
        body.addView(line, lp)
    }

    /** Stage menus stay in the host window; text editors keep a separate IME-capable window. */
    fun preferHostSurface() {
        if (!hasEditor(panel)) {
            hostSurface = HostModalSurface(activity, panel, { dismiss() }, { fit() })
        }
    }

    fun inHost(): Boolean = hostSurface != null

    override fun isShowing(): Boolean = hostSurface?.isShowing() ?: super.isShowing()

    override fun setOnDismissListener(listener: DialogInterface.OnDismissListener?) {
        dismissed = listener
        super.setOnDismissListener(listener)
    }

    override fun show() {
        val host = hostSurface
        if (host != null) {
            host.show()
            fit()
        } else {
            fitWindow()
            super.show()
            UiMotion.springPopIn(panel, dp(10f).toFloat(), 0.94f, 240L)
        }
    }

    override fun dismiss() {
        val host = hostSurface
        if (host == null) {
            super.dismiss()
            return
        }
        if (!isShowing()) return
        host.dismiss()
        dismissed?.onDismiss(this)
    }

    override fun onBackPressed() {
        if (inHost()) dismiss() else super.onBackPressed()
    }

    fun fit() {
        if (isShowing()) fitWindow()
    }

    private fun fitWindow() {
        val metrics = activity.windowManager.currentWindowMetrics
        val bounds = metrics.bounds
        val safe = metrics.windowInsets.getInsets(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        val root = panel.rootWindowInsets
        val keyboard = if (root == null) 0 else root.getInsets(WindowInsets.Type.ime()).bottom
        val host = hostSurface
        if (host != null) {
            val usable = host.available(bounds, safe, keyboard)
            val width = maxOf(dp(240f), minOf(dp(preferredWidth.toFloat()), usable.width() - dp(32f)))
            panel.maxHeight = maxOf(dp(160f), usable.height() - dp(32f))
            panel.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(panel.maxHeight, View.MeasureSpec.AT_MOST),
            )
            host.place(width, panel.measuredHeight, usable, anchor)
            return
        }
        val available = maxOf(
            dp(160f),
            bounds.height() - safe.top - maxOf(safe.bottom, keyboard) - dp(32f),
        )
        val width = maxOf(
            dp(240f),
            minOf(dp(preferredWidth.toFloat()), bounds.width() - safe.left - safe.right - dp(32f)),
        )
        panel.maxHeight = available
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(available, View.MeasureSpec.AT_MOST),
        )
        val attrs = window!!.attributes
        var gravity = Gravity.CENTER
        var x = 0
        var y = 0
        val currentAnchor = anchor
        if (currentAnchor != null && currentAnchor.isAttachedToWindow) {
            val location = IntArray(2)
            currentAnchor.getLocationOnScreen(location)
            gravity = Gravity.TOP or Gravity.LEFT
            x = maxOf(
                dp(16f),
                minOf(location[0] - bounds.left - safe.left, bounds.width() - safe.left - safe.right - width - dp(16f)),
            )
            y = maxOf(
                dp(16f),
                minOf(
                    location[1] + currentAnchor.height + dp(8f) - bounds.top - safe.top,
                    bounds.height() - safe.top - safe.bottom - panel.measuredHeight - dp(16f),
                ),
            )
        }
        if (attrs.width != width || attrs.height != WindowManager.LayoutParams.WRAP_CONTENT ||
            attrs.gravity != gravity || attrs.x != x || attrs.y != y
        ) {
            attrs.width = width
            attrs.height = WindowManager.LayoutParams.WRAP_CONTENT
            attrs.gravity = gravity
            attrs.x = x
            attrs.y = y
            window!!.attributes = attrs
        }
        panel.requestLayout()
    }

    private fun dp(value: Float): Int = WorkbenchUi.dp(context, value)

    private class Panel(c: Context) : LinearLayout(c) {
        @JvmField
        var maxHeight: Int = Int.MAX_VALUE

        override fun onMeasure(width: Int, height: Int) {
            val limit = minOf(maxHeight, View.MeasureSpec.getSize(height))
            super.onMeasure(width, View.MeasureSpec.makeMeasureSpec(limit, View.MeasureSpec.AT_MOST))
        }
    }

    private fun hasEditor(view: View): Boolean {
        if (view is EditText) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) if (hasEditor(view.getChildAt(i))) return true
        }
        return false
    }
}
