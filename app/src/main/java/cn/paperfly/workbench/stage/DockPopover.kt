package cn.paperfly.workbench.stage

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.LinkedHashMap
import java.util.function.BiConsumer
import java.util.function.Consumer
import kotlin.math.max
import kotlin.math.min

/** Dock controls in the Stage scene, with a transparent outside-touch target. */
internal class DockPopover(private val scene: StageScene, private val onDismiss: Runnable) {
    class Action(
        @JvmField val icon: WorkbenchIcon.Kind,
        @JvmField val label: String,
        @JvmField val danger: Boolean,
        @JvmField val dismiss: Boolean,
        @JvmField val run: Runnable,
    ) {
        constructor(icon: WorkbenchIcon.Kind, label: String, run: Runnable) : this(icon, label, false, true, run)

        constructor(icon: WorkbenchIcon.Kind, label: String, danger: Boolean, run: Runnable) :
            this(icon, label, danger, true, run)
    }

    private val overlay: FrameLayout = FrameLayout(scene.context)
    private val anchorBounds = Rect()
    private val sceneBounds = Rect()
    private val accessibility = LinkedHashMap<View, Int>()
    private val trackAnchor = ViewTreeObserver.OnPreDrawListener {
        if (isShowing() && !position()) dismiss()
        true
    }
    private var observed: ViewTreeObserver? = null
    private var previousFocus: View? = null
    private var anchor: View? = null
    private var panel: LinearLayout? = null
    private var exitingPanel: View? = null
    private var title: TextView? = null
    private var folderGrid: FolderGrid? = null
    private var measuredWidth = 0
    private var measuredLimit = 0
    private var contentHeight = 0

    init {
        overlay.clipChildren = false
        overlay.clipToPadding = false
        overlay.translationZ = dp(100f).toFloat()
        overlay.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        overlay.setOnClickListener { dismiss() }
    }

    fun isShowing(): Boolean = panel != null

    fun anchor(): View? = anchor

    fun showMenu(anchor: View?, headline: String, actions: List<Action>) {
        showMenu(anchor, headline, null, actions)
    }

    fun showMenu(anchor: View?, headline: String, icon: Drawable?, actions: List<Action>) {
        if (actions.isEmpty() || anchor == null) return
        val context = scene.context
        val scroll = ScrollView(context)
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        val list = WorkbenchUi.column(context)
        scroll.addView(list, FrameLayout.LayoutParams(-1, -2))
        var previousDanger = false
        for (action in actions) {
            if (action.danger && !previousDanger && list.childCount > 0) addSeparator(list)
            val row = WorkbenchUi.menuRow(context, action.icon, action.label, action.danger)
            row.setOnClickListener {
                if (action.dismiss) dismiss()
                action.run.run()
            }
            list.addView(row, LinearLayout.LayoutParams(-1, -2))
            previousDanger = action.danger
        }
        show(anchor, headline, icon, scroll, null)
    }

    fun showFolder(
        anchor: View?,
        folder: StageDock.Item,
        select: Consumer<StageDock.Item>,
        menu: BiConsumer<StageDock.Item, View>,
    ) {
        val grid = FolderGrid(folder, select, menu)
        show(anchor, folder.name, null, grid.scroll, grid)
    }

    fun refreshFolder(folder: StageDock.Item) {
        val grid = folderGrid ?: return
        if (grid.folderId != folder.folderId) return
        if (!folder.name.contentEquals(title?.text ?: "")) {
            title?.text = folder.name
            panel?.accessibilityPaneTitle = folder.name
            measuredWidth = 0
        }
        if (grid.bind(folder)) measuredWidth = 0
    }

    // Anchor bounds and the resulting left margin use physical coordinates.
    @SuppressLint("RtlHardcoded")
    private fun show(source: View?, label: String, icon: Drawable?, contents: View, grid: FolderGrid?) {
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
            for (i in 0 until scene.childCount) {
                val child = scene.getChildAt(i)
                accessibility[child] = child.importantForAccessibility
                child.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            scene.addView(overlay, FrameLayout.LayoutParams(-1, -1))
            observed = scene.viewTreeObserver
            observed?.addOnPreDrawListener(trackAnchor)
        } else {
            scene.clearFolderBackdrop()
            panel?.animate()?.cancel()
            panel?.let { overlay.removeView(it) }
        }
        anchor = source
        folderGrid = grid
        measuredWidth = 0
        val context = scene.context
        val panel = WorkbenchUi.column(context)
        this.panel = panel
        val padding = panelPadding()
        val verticalPadding = if (grid == null) padding else dp(FOLDER_VERTICAL_PADDING_DP.toFloat())
        panel.setPadding(padding, verticalPadding, padding, verticalPadding)
        panel.isClickable = true
        panel.isFocusableInTouchMode = true
        panel.accessibilityPaneTitle = label
        panel.background = if (grid == null) WorkbenchUi.panel(context, 18f) else folderBackground(context)
        WorkbenchUi.applySoftShadow(panel, if (grid == null) 14f else 12f, 0x74, 0x38)
        panel.clipToOutline = true
        val title = WorkbenchUi.text(context, label, if (grid == null) 15 else 14, WorkbenchUi.INK)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        title.isSingleLine = true
        title.ellipsize = TextUtils.TruncateAt.END
        title.isAccessibilityHeading = true
        this.title = title
        if (grid == null) {
            addMenuHeading(context, icon)
        } else {
            title.gravity = Gravity.CENTER
            title.minimumHeight = dp(20f)
            val headingSize = LinearLayout.LayoutParams(-1, -2)
            headingSize.bottomMargin = dp(4f)
            panel.addView(title, headingSize)
        }
        panel.addView(contents, LinearLayout.LayoutParams(-1, -2))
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
        grid?.staggerTiles()
    }

    private fun folderBackground(context: Context): Drawable {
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

    private fun addMenuHeading(context: Context, icon: Drawable?) {
        val heading = LinearLayout(context)
        heading.gravity = Gravity.CENTER_VERTICAL
        heading.setPaddingRelative(dp(10f), 0, dp(10f), 0)
        if (icon != null) {
            val badge = ImageView(context)
            badge.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            badge.scaleType = ImageView.ScaleType.FIT_CENTER
            StageDock.bindIcon(badge, icon)
            heading.addView(badge, LinearLayout.LayoutParams(dp(20f), dp(20f)))
        }
        val titleSize = LinearLayout.LayoutParams(0, -2, 1f)
        if (icon != null) titleSize.marginStart = dp(10f)
        heading.addView(title, titleSize)
        panel?.addView(heading, LinearLayout.LayoutParams(-1, dp(38f)))
        addSeparator(panel!!)
    }

    private fun addSeparator(target: LinearLayout) {
        val line = View(scene.context)
        line.setBackgroundColor(WorkbenchUi.FIELD)
        line.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val size = LinearLayout.LayoutParams(-1, dp(1f))
        size.setMargins(dp(10f), dp(3f), dp(10f), dp(3f))
        target.addView(line, size)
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
        for ((view, value) in accessibility) view.importantForAccessibility = value
        accessibility.clear()
        val focus = previousFocus
        panel = null
        anchor = null
        previousFocus = null
        folderGrid = null
        title = null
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
        if (!currentAnchor.isAttachedToWindow || !currentAnchor.isShown ||
            !currentAnchor.getGlobalVisibleRect(anchorBounds) || !scene.getGlobalVisibleRect(sceneBounds)
        ) {
            return false
        }
        val edge = dp(8f)
        val preferredWidth = if (folderGrid == null) dp(224f) else folderGrid!!.preferredWidth()
        val width = min(preferredWidth, sceneBounds.width() - 2 * edge)
        val gap = dp(if (folderGrid == null) 8f else 12f)
        val bottom = min(sceneBounds.height() - edge, anchorBounds.top - sceneBounds.top - gap)
        if (width <= 0 || bottom <= edge) return false
        val limit = bottom - edge
        if (measuredWidth != width || measuredLimit != limit) {
            folderGrid?.fitColumns(width - 2 * panelPadding())
            panel!!.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(limit, View.MeasureSpec.AT_MOST),
            )
            measuredWidth = width
            measuredLimit = limit
            contentHeight = panel!!.measuredHeight
        }
        val center = anchorBounds.centerX() - sceneBounds.left
        val left = max(edge, min(center - width / 2, sceneBounds.width() - edge - width))
        val height = contentHeight
        val top = bottom - height
        panel!!.pivotX = min(width, max(0, center - left)).toFloat()
        panel!!.pivotY = height.toFloat()
        val params = panel!!.layoutParams as FrameLayout.LayoutParams
        if (params.width != width || params.height != height ||
            params.leftMargin != left || params.topMargin != top
        ) {
            params.width = width
            params.height = height
            params.leftMargin = left
            params.topMargin = top
            panel!!.layoutParams = params
            folderGrid?.let { scene.setFolderBackdrop(overlay, left, top, width, height) }
        }
        return true
    }

    private fun dp(value: Float): Int = WorkbenchUi.dp(scene.context, value)

    private fun panelPadding(): Int = dp((if (folderGrid == null) PANEL_PADDING_DP else FOLDER_HORIZONTAL_PADDING_DP).toFloat())

    private class FolderScroll(rows: LinearLayout) : ScrollView(rows.context) {
        private val rows: LinearLayout = rows

        init {
            overScrollMode = OVER_SCROLL_NEVER
            scrollBarSize = WorkbenchUi.dp(context, 2f)
            verticalScrollbarThumbDrawable = WorkbenchUi.shape(context, WorkbenchUi.LINE, 1f)
            addView(rows, FrameLayout.LayoutParams(-1, -2))
        }

        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            super.onMeasure(widthSpec, heightSpec)
            if (MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY) return
            var leadingRowsHeight = 0
            for (i in 0 until min(rows.childCount, VISIBLE_FOLDER_ROWS)) {
                leadingRowsHeight += rows.getChildAt(i).measuredHeight
            }
            setMeasuredDimension(
                measuredWidthAndState,
                min(measuredHeight, leadingRowsHeight),
            )
        }
    }

    private inner class FolderGrid(
        folder: StageDock.Item,
        private val select: Consumer<StageDock.Item>,
        private val menu: BiConsumer<StageDock.Item, View>,
    ) {
        @JvmField val folderId: String = folder.folderId!!
        @JvmField val scroll: FolderScroll
        private val rows: LinearLayout = WorkbenchUi.column(scene.context)
        private var tiles = LinkedHashMap<String, FolderTile>()
        private var order: List<String> = ArrayList()
        private var columns = 0
        private var cellWidth = 0

        init {
            scroll = FolderScroll(rows)
            bind(folder)
        }

        fun bind(folder: StageDock.Item): Boolean {
            val next = ArrayList<String>()
            val retained = LinkedHashMap<String, FolderTile>()
            var labelsChanged = false
            for (app in folder.children) {
                val tile = tiles[app.key] ?: FolderTile()
                labelsChanged = labelsChanged or tile.bind(app)
                next.add(app.key)
                retained[app.key] = tile
            }
            tiles = retained
            if (next == order) return labelsChanged
            order = next
            cellWidth = 0
            return true
        }

        fun staggerTiles() {
            if (!UiMotion.animatorsEnabled()) return
            for (i in order.indices) {
                val tile = tiles[order[i]] ?: continue
                UiMotion.enterReveal(tile, min(180L, i * 24L), dp(6f).toFloat(), 0.90f, 220L)
            }
        }

        fun preferredWidth(): Int =
            max(dp(140f), preferredColumns() * dp(FOLDER_CELL_DP.toFloat()) + 2 * dp(FOLDER_HORIZONTAL_PADDING_DP.toFloat()))

        private fun preferredColumns(): Int =
            if (order.size == 4) 2 else max(1, min(MAX_FOLDER_COLUMNS, order.size))

        fun fitColumns(contentWidth: Int) {
            val count = max(1, min(preferredColumns(), contentWidth / dp(MIN_FOLDER_CELL_DP.toFloat())))
            val width = max(1, min(dp(FOLDER_CELL_DP.toFloat()), contentWidth / count))
            if (columns == count && cellWidth == width) return
            columns = count
            cellWidth = width
            layoutRows()
        }

        private fun layoutRows() {
            for (i in 0 until rows.childCount) (rows.getChildAt(i) as LinearLayout).removeAllViews()
            rows.removeAllViews()
            var start = 0
            while (start < order.size) {
                val row = LinearLayout(scene.context)
                row.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                var index = start
                while (index < min(start + columns, order.size)) {
                    row.addView(tiles[order[index]], LinearLayout.LayoutParams(cellWidth, -2))
                    index++
                }
                rows.addView(row, LinearLayout.LayoutParams(-1, -2))
                start += columns
            }
        }

        @SuppressLint("ViewConstructor")
        private inner class FolderTile : LinearLayout(scene.context) {
            private val icon = ImageView(context)
            private val label: TextView
            private val indicator = View(context)
            private var item: StageDock.Item? = null

            init {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isFocusable = true
                setPadding(dp(4f), dp(4f), dp(4f), dp(5f))
                background = WorkbenchUi.touch(context, 0, 16f)
                icon.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                icon.scaleType = ImageView.ScaleType.FIT_CENTER
                addView(icon, LinearLayout.LayoutParams(dp(FOLDER_ICON_DP.toFloat()), dp(FOLDER_ICON_DP.toFloat())))
                indicator.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                indicator.background = WorkbenchUi.shape(context, WorkbenchUi.ACCENT, 1f)
                val indicatorSize = LinearLayout.LayoutParams(dp(9f), dp(2f))
                indicatorSize.topMargin = dp(3f)
                addView(indicator, indicatorSize)
                label = WorkbenchUi.text(context, "", 11, WorkbenchUi.INK)
                label.isSingleLine = true
                label.ellipsize = TextUtils.TruncateAt.END
                label.gravity = Gravity.CENTER
                label.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                val params = LinearLayout.LayoutParams(-1, -2)
                params.topMargin = dp(3f)
                addView(label, params)
                UiMotion.attachSpringPress(this, 0.90f)
                setOnClickListener { _ -> item?.let { if (it.available) { dismiss(); select.accept(it) } } }
                setOnLongClickListener { _ ->
                    item?.let { menu.accept(it, this) }
                    true
                }
                setOnContextClickListener {
                    item?.let { menu.accept(it, this) }
                    true
                }
            }

            override fun onKeyDown(code: Int, event: KeyEvent): Boolean =
                StageDock.menuKey(code, event) || super.onKeyDown(code, event)

            override fun onKeyUp(code: Int, event: KeyEvent): Boolean {
                if (!StageDock.menuKey(code, event)) return super.onKeyUp(code, event)
                item?.let { menu.accept(it, this) }
                return true
            }

            fun bind(value: StageDock.Item): Boolean {
                val previous = item
                if (previous == null || previous.icon !== value.icon) StageDock.bindIcon(icon, value.icon)
                if (previous == null || previous.selected != value.selected) {
                    isSelected = value.selected
                    indicator.visibility = if (value.selected) VISIBLE else INVISIBLE
                }
                if (previous == null || previous.available != value.available) {
                    icon.alpha = if (value.available) 1f else .35f
                    label.setTextColor(if (value.available) WorkbenchUi.INK else WorkbenchUi.MUTED)
                }
                val labelChanged = previous == null || previous.name != value.name
                if (labelChanged) label.text = value.name
                if (labelChanged || previous!!.available != value.available) {
                    contentDescription = value.name + if (value.available) "" else " · 暂不可用"
                }
                item = value
                return labelChanged
            }
        }
    }

    private companion object {
        private const val PANEL_PADDING_DP = 6
        private const val FOLDER_HORIZONTAL_PADDING_DP = 11
        private const val FOLDER_VERTICAL_PADDING_DP = 10
        private const val FOLDER_RADIUS_DP = 22
        private const val FOLDER_CELL_DP = 96
        private const val MIN_FOLDER_CELL_DP = 90
        private const val FOLDER_ICON_DP = 44
        private const val MAX_FOLDER_COLUMNS = 3
        private const val VISIBLE_FOLDER_ROWS = 2
    }
}
