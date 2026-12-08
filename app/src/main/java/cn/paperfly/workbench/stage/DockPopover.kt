package cn.paperfly.workbench.stage

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import cn.paperfly.workbench.ui.FlatWorkbenchTheme
import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.function.BiConsumer
import java.util.function.Consumer
import kotlin.math.max
import kotlin.math.min

/**
 * Dock popover in the Stage scene: an action menu or an open folder's app grid, with a transparent
 * outside-touch target and a frosted backdrop drawn from the scene's display lists.
 *
 * The window/positioning/backdrop work stays here because it needs real screen coordinates and the
 * scene's recorded display list; everything it *draws* is Compose ([DockPopoverLayer]).
 */
internal class DockPopover(private val scene: StageScene, private val onDismiss: Runnable) {
    class Action(
        @JvmField val icon: cn.paperfly.workbench.ui.WorkbenchIcon.Kind,
        @JvmField val label: String,
        @JvmField val danger: Boolean,
        @JvmField val dismiss: Boolean,
        @JvmField val run: Runnable,
    ) {
        constructor(
            icon: cn.paperfly.workbench.ui.WorkbenchIcon.Kind,
            label: String,
            run: Runnable,
        ) : this(icon, label, false, true, run)

        constructor(
            icon: cn.paperfly.workbench.ui.WorkbenchIcon.Kind,
            label: String,
            danger: Boolean,
            run: Runnable,
        ) : this(icon, label, danger, true, run)
    }

    @JvmField val state = DockPopoverState()

    private val overlay: FrameLayout = FrameLayout(scene.context)
    private val anchorBounds = Rect()
    private val sceneBounds = Rect()
    private val trackAnchor = ViewTreeObserver.OnPreDrawListener {
        if (isShowing() && !position()) dismiss()
        true
    }
    private var observed: ViewTreeObserver? = null
    private var previousFocus: View? = null
    private var anchor: View? = null
    private var panel: ComposeView? = null
    private var exitingPanel: View? = null
    private var measuredWidth = 0
    private var measuredLimit = 0
    private var contentHeight = 0

    /** Folder actions kept so a tap can be routed back by tile key. */
    private var folderSelect: Consumer<StageDock.Item>? = null
    private var folderMenu: BiConsumer<StageDock.Item, View>? = null
    private var folderItem: StageDock.Item? = null
    private var actionRunners: List<Pair<String, Runnable>> = emptyList()

    init {
        overlay.clipChildren = false
        overlay.clipToPadding = false
        overlay.translationZ = dp(100f).toFloat()
        overlay.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        overlay.setOnClickListener { dismiss() }
        state.onAction = { label ->
            val match = actionRunners.firstOrNull { it.first == label }
            if (match != null) {
                dismiss()
                match.second.run()
            }
        }
        state.onSelect = { key ->
            val item = folderItem?.children?.firstOrNull { it.key == key }
            if (item != null) {
                dismiss()
                folderSelect?.accept(item)
            }
        }
        state.onTileMenu = { key ->
            val item = folderItem?.children?.firstOrNull { it.key == key }
            val current = anchor
            if (item != null && current != null) folderMenu?.accept(item, current)
        }
    }

    fun isShowing(): Boolean = panel != null

    fun anchor(): View? = anchor

    fun showMenu(anchor: View?, headline: String, actions: List<Action>) {
        showMenu(anchor, headline, null, actions)
    }

    fun showMenu(anchor: View?, headline: String, icon: Drawable?, actions: List<Action>) {
        if (actions.isEmpty() || anchor == null) return
        folderItem = null
        folderSelect = null
        folderMenu = null
        actionRunners = actions.map { it.label to it.run }
        state.onAction = { label ->
            val match = actionRunners.firstOrNull { it.first == label }
            if (match != null) {
                dismiss()
                match.second.run()
            }
        }
        state.showMenu(headline, actions.map { DockPopoverState.Action(it.icon, it.label, it.danger) })
        present(anchor)
    }

    fun showFolder(
        anchor: View?,
        folder: StageDock.Item,
        select: Consumer<StageDock.Item>,
        menu: BiConsumer<StageDock.Item, View>,
    ) {
        folderItem = folder
        folderSelect = select
        folderMenu = menu
        actionRunners = emptyList()
        state.showFolder(folderState(folder))
        present(anchor)
    }

    fun refreshFolder(folder: StageDock.Item) {
        if (folderItem?.folderId != folder.folderId) return
        folderItem = folder
        if (state.updateFolder(folderState(folder))) measuredWidth = 0
        panel?.requestLayout()
    }

    private fun folderState(folder: StageDock.Item): DockPopoverState.Folder {
        state.icons = folder.children.associate { it.key to it.icon }
        return DockPopoverState.Folder(
            folderId = folder.folderId!!,
            name = folder.name,
            tiles = folder.children.map {
                DockPopoverState.Tile(
                    key = it.key,
                    name = it.name,
                    available = it.available,
                    selected = it.selected,
                    iconVersion = state.iconVersion.value,
                )
            },
        )
    }

    // Anchor bounds and the resulting left margin use physical coordinates.
    @SuppressLint("RtlHardcoded")
    private fun present(source: View?) {
        if (source == null || !source.isAttachedToWindow || !source.isShown) return
        val first = !isShowing()
        exitingPanel?.let {
            it.animate().cancel()
            overlay.removeView(it)
            exitingPanel = null
            if (overlay.parent === scene) scene.removeView(overlay)
        }
        if (first) {
            previousFocus = scene.findFocus()
            scene.addView(overlay, FrameLayout.LayoutParams(-1, -1))
            observed = scene.viewTreeObserver
            observed?.addOnPreDrawListener(trackAnchor)
        } else {
            scene.clearFolderBackdrop()
            panel?.let { overlay.removeView(it) }
        }
        anchor = source
        measuredWidth = 0

        val panel = ComposeView(scene.context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            isClickable = true
            isFocusableInTouchMode = true
            background = if (state.folder.value == null) {
                WorkbenchUi.panel(context, 24f)
            } else {
                folderBackground(context)
            }
            setContent {
                FlatWorkbenchTheme {
                    DockPopoverLayer(this@DockPopover)
                }
            }
        }
        this.panel = panel
        overlay.addView(panel, FrameLayout.LayoutParams(1, 1, Gravity.TOP or Gravity.LEFT))
        if (!position()) {
            dismiss()
            return
        }
        panel.requestFocus()
        if (!UiMotion.animatorsEnabled()) return
        if (first) {
            UiMotion.springPopIn(panel, dp(10f).toFloat(), 0.86f, 250L)
        } else {
            panel.alpha = 0.65f
            panel.scaleX = 0.94f
            panel.scaleY = 0.94f
            panel.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(160L)
                .setInterpolator(UiMotion.EMPHASIZED_DECEL).start()
        }
    }

    private fun folderBackground(context: android.content.Context): Drawable {
        val tint = WorkbenchUi.glassPanel(context, FOLDER_RADIUS_DP.toFloat(), true)
        val fallback = WorkbenchUi.glassPanel(context, FOLDER_RADIUS_DP.toFloat(), false)
        return object : LayerDrawable(arrayOf(tint, fallback)) {
            override fun draw(canvas: Canvas) {
                if (scene.hasFolderBackdrop(canvas)) {
                    scene.drawFolderBackdrop(canvas)
                    tint.draw(canvas)
                } else {
                    fallback.draw(canvas)
                }
            }
        }
    }

    fun dismiss(): Boolean {
        if (!isShowing()) return false
        val observer = observed
        if (observer != null && observer.isAlive) observer.removeOnPreDrawListener(trackAnchor)
        observed = null
        scene.clearFolderBackdrop()
        val closing = panel!!
        closing.animate().cancel()
        closing.isClickable = false
        val focus = previousFocus
        panel = null
        anchor = null
        previousFocus = null
        folderItem = null
        state.clear()
        if (focus != null && focus.isAttachedToWindow && focus.isShown) focus.requestFocus()
        if (closing.isAttachedToWindow && UiMotion.animatorsEnabled()) {
            exitingPanel = closing
            UiMotion.springPopOut(closing, dp(8f).toFloat(), 0.90f, 130L) {
                if (exitingPanel === closing) {
                    exitingPanel = null
                    overlay.removeView(closing)
                    if (panel == null && overlay.parent === scene) scene.removeView(overlay)
                }
            }
        } else {
            scene.removeView(overlay)
            overlay.removeView(closing)
        }
        onDismiss.run()
        return true
    }

    private fun position(): Boolean {
        val currentAnchor = anchor ?: return false
        val currentPanel = panel ?: return false
        if (!currentAnchor.isAttachedToWindow || !currentAnchor.isShown ||
            !currentAnchor.getGlobalVisibleRect(anchorBounds) || !scene.getGlobalVisibleRect(sceneBounds)
        ) {
            return false
        }
        val edge = dp(8f)
        val isFolder = state.folder.value != null
        val preferredWidth = if (!isFolder) dp(224f) else dp(320f)
        val width = min(preferredWidth, sceneBounds.width() - 2 * edge)
        val gap = dp(if (isFolder) 12f else 8f)
        val bottom = min(sceneBounds.height() - edge, anchorBounds.top - sceneBounds.top - gap)
        if (width <= 0 || bottom <= edge) return false
        val limit = bottom - edge
        if (measuredWidth != width || measuredLimit != limit) {
            currentPanel.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(limit, View.MeasureSpec.AT_MOST),
            )
            measuredWidth = width
            measuredLimit = limit
            contentHeight = currentPanel.measuredHeight
        }
        val center = anchorBounds.centerX() - sceneBounds.left
        val left = max(edge, min(center - width / 2, sceneBounds.width() - edge - width))
        val height = contentHeight
        val top = bottom - height
        currentPanel.pivotX = min(width, max(0, center - left)).toFloat()
        currentPanel.pivotY = height.toFloat()
        val params = currentPanel.layoutParams as FrameLayout.LayoutParams
        if (params.width != width || params.height != height ||
            params.leftMargin != left || params.topMargin != top
        ) {
            params.width = width
            params.height = height
            params.leftMargin = left
            params.topMargin = top
            currentPanel.layoutParams = params
            scene.setFolderBackdrop(overlay, left, top, width, height)
        }
        return true
    }

    private fun dp(value: Float): Int = WorkbenchUi.dp(scene.context, value)

    private companion object {
        private const val FOLDER_RADIUS_DP = 26
        private const val PANEL_PADDING_DP = 6
    }
}
