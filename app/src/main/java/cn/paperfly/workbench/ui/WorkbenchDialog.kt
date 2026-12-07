package cn.paperfly.workbench.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.view.Window
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.EditText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.stage.HostModalSurface
import cn.paperfly.workbench.stage.UiMotion

/**
 * A bounded menu / form surface.
 *
 * The window plumbing stays here because it is genuinely platform work: the dialog may live in the
 * stage's own window (so it keeps the live scene's focus and back contract) or in a separate IME
 * window when it contains a text editor. Everything the dialog *draws* — heading, rows, switches,
 * dividers, footer buttons — is Compose, composed into [content].
 *
 * Callers either use the row helpers ([row], [switchRow], [divider], [action]) or supply their own
 * Compose body with [setComposeContent].
 */
internal class WorkbenchDialog(
    private val activity: Activity,
    private val dialogTitle: String,
    private val dialogSubtitle: String?,
    private val widthDp: Int,
) : Dialog(activity, R.style.WorkbenchDialogTheme) {
    private val panel: Panel
    private val preferredWidth = widthDp
    private var anchor: View? = null
    private var anchorRectOnScreen: Rect? = null
    private var hostSurface: HostModalSurface? = null
    private var dismissed: DialogInterface.OnDismissListener? = null

    /** Real Compose content, appended below whatever the row helpers add. */
    private var extraContent: @Composable ColumnScope.() -> Unit = {}

    /**
     * Action registered by Compose content that needs to intercept the primary button (for example
     * to validate a text field first). Receives a `commit` callback that performs the dialog action.
     */
    private var saveHandler: ((commit: () -> Unit) -> Unit)? = null

    /** Set from Compose content: the primary button goes through this handler. */
    fun setSaveHandler(handler: (commit: () -> Unit) -> Unit) {
        saveHandler = handler
    }

    /** Row model, kept as state so the helpers can append after the dialog is already showing. */
    private val rows = mutableStateOf<List<DialogEntry>>(emptyList())
    private val footers = mutableStateOf<List<DialogAction>>(emptyList())
    private var panelSurfaceStyle by mutableStateOf(false)

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        panel = Panel(activity)
        setContentView(panel)
        setCanceledOnTouchOutside(true)
        renderContent()
        val window = window!!
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(.20f)
        window.setElevation(dp(24f).toFloat())
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        panel.setOnApplyWindowInsetsListener { _, insets ->
            panel.post { fit() }
            insets
        }
    }

    // region Compose body

    private fun renderContent() {
        ComposeDialogHost.attach(this, activity)
        panel.setContent {
            FlatWorkbenchTheme(darkTheme = false) {
                DialogSurface(
                    title = dialogTitle,
                    subtitle = dialogSubtitle,
                    elevated = !panelSurfaceStyle,
                    onClose = { dismiss() },
                    footer = footers.value,
                    onFooter = { item ->
                        val handler = saveHandler
                        if (item.primary && handler != null) {
                            handler { dismiss(); item.action.run() }
                        } else {
                            dismiss()
                            item.action.run()
                        }
                    },
                ) {
                    rows.value.forEach { entry ->
                        when (entry) {
                            is DialogEntry.Row -> DialogRow(
                                icon = entry.icon,
                                label = entry.label,
                                detail = entry.detail,
                                danger = entry.danger,
                                onClick = { dismiss(); entry.action.run() },
                            )
                            is DialogEntry.Toggle -> DialogToggle(
                                icon = entry.icon,
                                label = entry.label,
                                detail = entry.detail,
                                checked = entry.checked,
                                onCheckedChange = { dismiss(); entry.action.run() },
                            )
                            DialogEntry.Divider -> Divider()
                        }
                    }
                    extraContent()
                }
            }
        }
    }

    /** Replaces the body with arbitrary Compose content (used by panels that build their own UI). */
    fun setComposeContent(content: @Composable ColumnScope.() -> Unit): ComposeView {
        extraContent = content
        rows.value = emptyList()
        renderContent()
        return panel.composeView
    }

    // endregion

    // region Row helpers

    fun row(icon: WorkbenchIcon.Kind, label: String, detail: String?, arrow: Boolean, danger: Boolean, action: Runnable) {
        rows.value = rows.value + DialogEntry.Row(icon, label, detail, danger, action)
    }

    fun switchRow(
        icon: WorkbenchIcon.Kind,
        label: String,
        detail: String?,
        checked: Boolean,
        action: Runnable,
    ) {
        rows.value = rows.value + DialogEntry.Toggle(icon, label, detail, checked, action)
    }

    fun divider() {
        rows.value = rows.value + DialogEntry.Divider
    }

    fun action(label: String, primary: Boolean, action: Runnable) {
        footers.value = footers.value + DialogAction(label, primary, action)
    }

    fun runAfterDismiss(action: Runnable) {
        dismiss()
        activity.window.decorView.post(action)
    }

    /**
     * All visible text and content descriptions in the Compose body, joined.
     *
     * Debug validation scripts used to walk the View tree; with a Compose body they query this
     * snapshot instead.
     */
    fun bodyText(): String {
        val root = findSemanticsRoot() ?: return ""
        val out = StringBuilder()
        fun visit(node: SemanticsNode) {
            node.config[SemanticsProperties.Text].forEach { out.append(it).append('\n') }
            node.config[SemanticsProperties.ContentDescription].forEach { out.append(it).append('\n') }
            node.children.forEach { visit(it) }
        }
        visit(root)
        return out.toString()
    }

    /** Performs OnClick on the first body node whose text or description equals [value]. */
    fun clickBodyLabel(value: String): Boolean {
        val root = findSemanticsRoot() ?: return false
        val queue = ArrayDeque<SemanticsNode>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val texts = node.config[SemanticsProperties.Text] + node.config[SemanticsProperties.ContentDescription]
            if (texts.any { it.toString() == value }) {
                val action = node.config[SemanticsActions.OnClick]?.action ?: return false
                return runCatching { action.invoke() }.isSuccess
            }
            queue.addAll(node.children)
        }
        return false
    }

    /** Root semantics node of the Compose body, or null before first composition. */
    private fun findSemanticsRoot(): SemanticsNode? {
        val stack = ArrayDeque<android.view.View>()
        stack.add(panel)
        while (stack.isNotEmpty()) {
            val view = stack.removeFirst()
            if (view is androidx.compose.ui.platform.ViewRootForTest) {
                return view.semanticsOwner.rootSemanticsNode
            }
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) stack.add(view.getChildAt(i))
            }
        }
        return null
    }

    fun panelSurface(): WorkbenchDialog {
        panelSurfaceStyle = true
        renderContent()
        return this
    }

    fun anchoredTo(view: View): WorkbenchDialog {
        anchor = view
        anchorRectOnScreen = null
        return this
    }

    /** Anchors to a fixed screen rectangle (for Compose-rendered chrome that has no View). */
    fun anchoredTo(rectOnScreen: Rect): WorkbenchDialog {
        anchor = null
        anchorRectOnScreen = rectOnScreen
        return this
    }

    // endregion

    // region Window plumbing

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
        val currentAnchorRect = anchorRectOnScreen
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
        } else if (currentAnchorRect != null) {
            gravity = Gravity.TOP or Gravity.LEFT
            x = maxOf(
                dp(16f),
                minOf(
                    currentAnchorRect.left - bounds.left - safe.left,
                    bounds.width() - safe.left - safe.right - width - dp(16f),
                ),
            )
            y = maxOf(
                dp(16f),
                minOf(
                    currentAnchorRect.bottom + dp(8f) - bounds.top - safe.top,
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

    private fun hasEditor(view: View): Boolean {
        if (view is EditText) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) if (hasEditor(view.getChildAt(i))) return true
        }
        return false
    }

    private fun dp(value: Float): Int = WorkbenchUi.dp(activity, value)

    /**
     * Hosts the Compose UI and enforces the maximum height the window can offer.
     *
     * `AbstractComposeView.onMeasure` is final, so the height clamp lives on the wrapping layout
     * instead of being overridden.
     */
    private class Panel(context: Context) : FrameLayout(context) {
        @JvmField
        var maxHeight: Int = Int.MAX_VALUE

        private val compose = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        val composeView: ComposeView get() = compose

        init {
            addView(compose)
        }

        fun setContent(content: @Composable () -> Unit) {
            compose.setContent(content)
        }

        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            val limit = minOf(maxHeight, MeasureSpec.getSize(heightSpec))
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST))
        }
    }

    // endregion
}

/** One entry in a dialog body. */
internal sealed interface DialogEntry {
    class Row(
        val icon: WorkbenchIcon.Kind,
        val label: String,
        val detail: String?,
        val danger: Boolean,
        val action: Runnable,
    ) : DialogEntry

    class Toggle(
        val icon: WorkbenchIcon.Kind,
        val label: String,
        val detail: String?,
        val checked: Boolean,
        val action: Runnable,
    ) : DialogEntry

    object Divider : DialogEntry
}

internal class DialogAction(val label: String, val primary: Boolean, val action: Runnable)
