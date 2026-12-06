package cn.paperfly.workbench.stage

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.GlassDrawable
import cn.paperfly.workbench.ui.LuminousAccentDrawable
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.Collections
import java.util.function.BiConsumer
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Content-sized Dock: only app shortcuts scroll; the add action always stays reachable. */
@SuppressLint("ViewConstructor")
internal class StageDock @JvmOverloads constructor(
    context: Context,
    exitParallel: Runnable? = null,
    openParallelMenu: Runnable? = null,
    openParallelLayout: Runnable? = null,
) : LinearLayout(context) {
    interface DragListener {
        fun onStart(item: Item, anchor: View, rawX: Float, rawY: Float): Boolean
        fun onMove(rawX: Float, rawY: Float)
        fun onEnd(rawX: Float, rawY: Float, commit: Boolean)
    }

    class Drag(item: Item) {
        @JvmField val id: Int = item.id
        @JvmField val component: String? = item.component
        @JvmField var moved = false
    }

    class Item {
        @JvmField val key: String
        @JvmField val id: Int
        @JvmField val component: String?
        @JvmField val name: String
        @JvmField val icon: Drawable?
        @JvmField val selected: Boolean
        @JvmField val section: Int
        @JvmField val available: Boolean
        @JvmField val slot: Int
        @JvmField val slotMembers: Int
        @JvmField val running: Boolean
        @JvmField val folderId: String?
        @JvmField val children: List<Item>

        @JvmOverloads
        constructor(
            id: Int,
            component: String?,
            name: String,
            icon: Drawable?,
            selected: Boolean,
            section: Int,
            available: Boolean = true,
            slot: Int = 0,
            slotMembers: Int = 0,
        ) : this(
            if (id >= 0) "window:$id" else "app:$component", id, component, name, icon,
            selected, section, available, slot, slotMembers,
        )

        @JvmOverloads
        constructor(
            key: String,
            id: Int,
            component: String?,
            name: String,
            icon: Drawable?,
            selected: Boolean,
            section: Int,
            available: Boolean,
            slot: Int = 0,
            slotMembers: Int = 0,
        ) {
            this.key = key
            this.id = id
            this.component = component
            this.name = name
            this.icon = icon
            this.selected = selected
            this.section = section
            this.available = available
            this.slot = slot
            this.slotMembers = slotMembers
            running = id >= 0
            folderId = null
            children = emptyList()
        }

        constructor(folderId: String, name: String, children: List<Item>) {
            this.folderId = folderId
            this.name = name
            this.children = Collections.unmodifiableList(ArrayList(children))
            key = "folder:$folderId"
            id = -1
            component = null
            icon = null
            section = DockModel.PINNED
            available = true
            slot = 0
            slotMembers = 0
            selected = this.children.any { it.selected }
            running = this.children.any { it.running }
        }

        fun isFolder(): Boolean = folderId != null

        fun expanded(): Boolean = false
    }

    private val scroll = HorizontalScrollView(context)
    private val row = LinearLayout(context)
    private val separator: FrameLayout
    private val parallelLayout: ImageButton
    private val parallelExit: ImageButton
    private val parallelMenu: ImageButton
    private val tiles = LinkedHashMap<String, Tile>()
    private var structure: List<String> = emptyList()
    private var select: BiConsumer<Item, View>? = null
    private var menu: BiConsumer<Item, View>? = null
    private var beforeDrag: Runnable = Runnable {}
    private var pressChanged: Runnable = Runnable {}
    private var dragListener: DragListener? = null
    private var pressedTile: Tile? = null
    private var selectedKey: String? = null
    private val chromeDescendantFocusability = descendantFocusability
    private var chromeInteractive = true
    private var revealed = true
    private var dragHidden = false

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(7f), dp(4f), dp(7f), dp(4f))
        background = GlassDrawable.bar(context, 24f)
        clipToOutline = true
        WorkbenchUi.applySoftShadow(this, 12f, 0x72, 0x38)
        val itemSize = dp(ITEM_SIZE_DP)
        scroll.isHorizontalScrollBarEnabled = false
        scroll.overScrollMode = OVER_SCROLL_NEVER
        scroll.isFillViewport = false
        scroll.isHorizontalFadingEdgeEnabled = true
        scroll.setFadingEdgeLength(dp(18f))
        row.orientation = HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        scroll.addView(row, FrameLayout.LayoutParams(-2, itemSize))
        addView(scroll, LinearLayout.LayoutParams(0, itemSize, 1f))
        separator = divider()
        addView(separator, LinearLayout.LayoutParams(dp(10f), itemSize))
        parallelLayout = dockIconButton(context, WorkbenchIcon.Kind.LAYOUT_GRID, "切换多窗布局", false, openParallelLayout)
        addView(parallelLayout, LinearLayout.LayoutParams(itemSize, itemSize).apply { marginStart = dp(2f) })
        parallelExit = dockIconButton(context, WorkbenchIcon.Kind.MULTITASK, "返回工作台模式，保留全部窗口", true, exitParallel)
        addView(parallelExit, LinearLayout.LayoutParams(itemSize, itemSize).apply { marginStart = dp(2f) })
        parallelMenu = dockIconButton(context, WorkbenchIcon.Kind.MENU, "多任务菜单", false, openParallelMenu)
        addView(parallelMenu, LinearLayout.LayoutParams(itemSize, itemSize).apply { marginStart = dp(2f) })
        showParallelExit(false, false)
    }

    fun attachBackdrop(scene: StageScene) {
        scene.setDockBackdrop(this)
        val frosted = GlassDrawable.dockFrosted(context, 24f)
        val fallback = GlassDrawable.bar(context, 24f)
        background = object : LayerDrawable(arrayOf(frosted, fallback)) {
            override fun draw(canvas: Canvas) {
                if (scene.hasDockBackdrop(canvas)) {
                    scene.drawDockBackdrop(canvas)
                    frosted.draw(canvas)
                } else {
                    fallback.draw(canvas)
                }
            }

            override fun getOutline(outline: Outline) {
                fallback.getOutline(outline)
            }
        }
    }

    fun heightPx(): Int = paddingTop + dp(ITEM_SIZE_DP) + paddingBottom

    fun setRevealed(visible: Boolean) {
        if (revealed == visible) {
            if (visible && visibility != VISIBLE) {
                visibility = VISIBLE
                alpha = 1f
                translationY = 0f
                scaleX = 1f
                scaleY = 1f
            }
            return
        }
        revealed = visible
        animate().cancel()
        if (visible) {
            visibility = VISIBLE
            if (width > 0 && UiMotion.animatorsEnabled()) {
                alpha = 0f
                translationY = dp(22f).toFloat()
                scaleX = 0.94f
                scaleY = 0.94f
                animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                    .setDuration(220L)
                    .setInterpolator(UiMotion.EMPHASIZED_DECEL).start()
            } else {
                alpha = 1f
                translationY = 0f
                scaleX = 1f
                scaleY = 1f
            }
        } else {
            if (visibility == VISIBLE && width > 0 && UiMotion.animatorsEnabled()) {
                animate().alpha(0f).translationY(dp(18f).toFloat()).scaleX(0.95f).scaleY(0.95f)
                    .setDuration(140L)
                    .setInterpolator(UiMotion.EMPHASIZED_ACCEL)
                    .withEndAction {
                        if (!revealed) {
                            visibility = GONE
                            alpha = 1f
                            translationY = 0f
                            scaleX = 1f
                            scaleY = 1f
                        }
                    }.start()
            } else {
                visibility = GONE
                alpha = 1f
                translationY = 0f
                scaleX = 1f
                scaleY = 1f
            }
        }
    }

    fun showParallelExit(visible: Boolean) {
        showParallelExit(visible, false)
    }

    fun showParallelExit(visible: Boolean, showLayout: Boolean) {
        val show = visible && parallelMenu.hasOnClickListeners() && parallelExit.hasOnClickListeners()
        parallelMenu.visibility = if (show) VISIBLE else GONE
        parallelExit.visibility = if (show) VISIBLE else GONE
        parallelLayout.visibility =
            if (show && showLayout && parallelLayout.hasOnClickListeners()) VISIBLE else GONE
        separator.visibility = if (scroll.visibility == VISIBLE && hasParallelControls()) VISIBLE else GONE
    }

    private fun hasParallelControls(): Boolean =
        parallelMenu.visibility == VISIBLE || parallelExit.visibility == VISIBLE || parallelLayout.visibility == VISIBLE

    fun parallelMenuAnchor(): View = parallelMenu

    fun parallelLayoutAnchor(): View = parallelLayout

    fun render(items: List<Item>, select: Consumer<Item>, menu: Consumer<Item>, add: Runnable) {
        render(items, { item, _ -> select.accept(item) }, { item, _ -> menu.accept(item) }, add)
    }

    fun render(items: List<Item>, select: BiConsumer<Item, View>, menu: BiConsumer<Item, View>, add: Runnable) {
        this.select = select
        this.menu = menu
        val next = ArrayList<String>()
        val retained = LinkedHashMap<String, Tile>()
        var active: String? = null
        var previous = -1
        for (item in items) {
            if (previous >= 0 && previous != item.section) next.add("section:" + item.section)
            previous = item.section
            val key = item.key
            next.add(key)
            val tile = tiles[key] ?: Tile()
            tile.bind(item)
            retained[key] = tile
            if (item.selected) active = key
        }
        if (next != structure) {
            row.removeAllViews()
            for (i in next.indices) {
                val key = next[i]
                val tile = retained[key]
                val lp = LinearLayout.LayoutParams(tile?.widthPx() ?: dp(12f), dp(ITEM_SIZE_DP))
                if (tile != null && i + 1 < next.size && retained.containsKey(next[i + 1])) {
                    lp.rightMargin = dp(4f)
                }
                row.addView(tile ?: divider(), lp)
            }
            structure = next
        }
        for (key in next) {
            val tile = retained[key] ?: continue
            val lp = tile.layoutParams as LinearLayout.LayoutParams
            val width = tile.widthPx()
            if (lp.width != width) {
                lp.width = width
                tile.layoutParams = lp
            }
        }
        tiles.clear()
        tiles.putAll(retained)
        scroll.visibility = if (items.isEmpty()) GONE else VISIBLE
        separator.visibility = if (items.isEmpty() || !hasParallelControls()) GONE else VISIBLE

        if (selectedKey != active) {
            selectedKey = active
            val focus = active
            post {
                if (selectedKey != focus) return@post
                val tile = tiles[focus] ?: return@post
                val x = scroll.scrollX
                if (tile.left < x) {
                    scroll.smoothScrollTo(tile.left, 0)
                } else if (tile.right > x + scroll.width) {
                    scroll.smoothScrollTo(tile.right - scroll.width, 0)
                }
            }
        }
    }

    fun setBeforeDrag(beforeDrag: Runnable) {
        this.beforeDrag = beforeDrag
    }

    fun setDragListener(dragListener: DragListener?) {
        this.dragListener = dragListener
    }

    fun setDragHidden(hidden: Boolean) {
        if (dragHidden == hidden) return
        dragHidden = hidden
        if (visibility != VISIBLE) return
        animate().cancel()
        if (!UiMotion.animatorsEnabled()) {
            alpha = if (hidden) 0f else 1f
            translationY = if (hidden) dp(44f).toFloat() else 0f
            scaleX = if (hidden) 0.94f else 1f
            scaleY = if (hidden) 0.94f else 1f
            return
        }
        animate().alpha(if (hidden) 0f else 1f)
            .translationY(if (hidden) dp(44f).toFloat() else 0f)
            .scaleX(if (hidden) 0.94f else 1f)
            .scaleY(if (hidden) 0.94f else 1f)
            .setDuration(if (hidden) 140L else 210L)
            .setInterpolator(if (hidden) UiMotion.EMPHASIZED_ACCEL else UiMotion.EMPHASIZED_DECEL)
            .start()
    }

    fun isDragHidden(): Boolean = dragHidden

    fun setPressChanged(changed: Runnable) {
        pressChanged = changed
    }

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

    fun pressing(): Boolean = pressedTile != null

    fun cancelPress() {
        pressedTile?.abortPress()
    }

    fun tile(key: String): View? = tiles[key]

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val unboundedWidth = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val itemHeight = MeasureSpec.makeMeasureSpec(dp(ITEM_SIZE_DP), MeasureSpec.EXACTLY)
        row.measure(unboundedWidth, itemHeight)
        val apps = if (scroll.visibility == GONE) 0 else row.measuredWidth + if (separator.visibility == VISIBLE) dp(10f) else 0
        var actions = 0
        if (parallelLayout.visibility == VISIBLE) actions += dp(ITEM_SIZE_DP) + dp(2f)
        if (parallelMenu.visibility == VISIBLE) actions += dp(ITEM_SIZE_DP) * 2 + dp(4f)
        val width = resolveSize(paddingLeft + paddingRight + apps + actions, widthSpec)
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightSpec)
    }

    private fun dockIconButton(
        context: Context,
        kind: WorkbenchIcon.Kind,
        description: String,
        active: Boolean,
        action: Runnable?,
    ): ImageButton {
        val button = WorkbenchUi.iconButton(context, kind, description)
        button.setImageDrawable(WorkbenchIcon(kind, if (active) WorkbenchUi.ON_ACCENT else WorkbenchUi.ACCENT))
        val d = context.resources.displayMetrics.density
        val surface = if (active) LuminousAccentDrawable(16f * d, d) else GlassDrawable.card(context, 16f, false)
        button.background = InsetDrawable(WorkbenchUi.touchDrawable(context, surface, 16f), dp(3f))
        button.setPadding(dp(13f), dp(13f), dp(13f), dp(13f))
        if (action != null) button.setOnClickListener { action.run() }
        return button
    }

    private fun divider(): FrameLayout {
        val holder = FrameLayout(context)
        val line = View(context)
        line.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x000f172a, 0x220f172a, 0x000f172a),
        )
        holder.addView(line, FrameLayout.LayoutParams(dp(1f), dp(22f), Gravity.CENTER))
        holder.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        return holder
    }

    private fun tileBackground(selected: Boolean, onScreen: Boolean): Drawable =
        InsetDrawable(WorkbenchUi.touch(context, 0, 16f), 0, dp(2f), 0, dp(2f))

    private fun dp(n: Float): Int = WorkbenchUi.dp(context, n)

    private fun dp(n: Int): Int = WorkbenchUi.dp(context, n.toFloat())

    @SuppressLint("ViewConstructor")
    private inner class Tile : FrameLayout(context) {
        private val icon = ImageView(context)
        private val preview = FrameLayout(context)
        private val thumbnails = arrayOfNulls<ImageView>(4)
        private val label: TextView
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var item: Item? = null
        private var heldItem: Item? = null
        private var pointer = NO_POINTER
        private var pressX = 0f
        private var pressY = 0f
        private var lastRawX = 0f
        private var lastRawY = 0f
        private var swallowRelease = false
        private var dragging = false

        init {
            isFocusable = true
            icon.scaleType = ImageView.ScaleType.FIT_CENTER
            icon.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(icon)
            preview.background = GlassDrawable.card(context, 11f, false)
            preview.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(preview)
            for (i in thumbnails.indices) {
                val image = ImageView(context)
                image.scaleType = ImageView.ScaleType.FIT_CENTER
                preview.addView(image, FrameLayout.LayoutParams(0, 0, Gravity.TOP or Gravity.START))
                thumbnails[i] = image
            }
            label = WorkbenchUi.text(context, "", 12, WorkbenchUi.INK)
            label.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            label.maxLines = 1
            label.ellipsize = android.text.TextUtils.TruncateAt.END
            label.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(label)
            setOnClickListener { item?.let { select?.accept(it, this) } }
            setOnLongClickListener {
                if (pressedTile === this) {
                    heldItem = item
                    pressX = lastRawX
                    pressY = lastRawY
                    item?.let {
                        if (!it.isFolder() && it.available) {
                            pressVisual(1.12f, -dp(4f).toFloat(), 160L, UiMotion.SPRING_POP)
                        }
                    }
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                item?.let { menu?.accept(it, this) }
                true
            }
            setOnContextClickListener {
                item?.let { menu?.accept(it, this) }
                true
            }
        }

        override fun onHoverEvent(event: MotionEvent): Boolean {
            if (!dragging && pressedTile !== this) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_HOVER_ENTER ->
                        pressVisual(1.09f, -dp(2.5f).toFloat(), 140L, UiMotion.SILK_OUT)
                    MotionEvent.ACTION_HOVER_EXIT ->
                        pressVisual(1.0f, 0f, 200L, UiMotion.SPRING_POP)
                }
            }
            return super.onHoverEvent(event)
        }

        @SuppressLint("ClickableViewAccessibility") // View owns ordinary click and long-click dispatch.
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_DOWN) {
                if (event.buttonState == 0 || (event.buttonState and MotionEvent.BUTTON_PRIMARY) != 0) {
                    cancelPress()
                    pressedTile = this
                    pointer = event.getPointerId(0)
                    pressX = event.rawX
                    pressY = event.rawY
                    lastRawX = pressX
                    lastRawY = pressY
                    pressVisual(.88f, 0f, 75L, UiMotion.SILK_OUT)
                    pressChanged.run()
                }
                swallowRelease = false
                return super.onTouchEvent(event)
            }
            if (action == MotionEvent.ACTION_MOVE && pressedTile === this) {
                val index = event.findPointerIndex(pointer)
                if (index < 0) {
                    abortPress()
                    return true
                }
                val rawX = event.getRawX(index)
                val rawY = event.getRawY(index)
                lastRawX = rawX
                lastRawY = rawY
                if (dragging) {
                    dragListener?.onMove(rawX, rawY)
                    return true
                }
                val x = rawX - pressX
                val y = rawY - pressY
                val candidate = heldItem ?: item
                val startFromHold = heldItem != null && hypot(x, y) >= max(touchSlop.toFloat(), dp(10f).toFloat())
                val startDirectUp = heldItem == null && -y >= max(touchSlop.toFloat(), dp(14f).toFloat()) &&
                    -y > abs(x) * 1.15f
                if (candidate != null && !candidate.isFolder() && candidate.available &&
                    (startFromHold || startDirectUp)
                ) {
                    swallowRelease = true
                    cancelLongPress()
                    isPressed = false
                    parent?.requestDisallowInterceptTouchEvent(true)
                    beforeDrag.run()
                    val listener = dragListener
                    if (listener != null && listener.onStart(candidate, this, rawX, rawY)) {
                        dragging = true
                        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        alpha = .25f
                        return true
                    }
                    startDragAndDrop(
                        ClipData.newPlainText("工作台窗口", candidate.name),
                        View.DragShadowBuilder(this), Drag(candidate), 0,
                    )
                    endPress()
                    return true
                }
                if (heldItem == null && (abs(x) > touchSlop || y > touchSlop)) {
                    // HorizontalScrollView sees MOVE first and takes over horizontal scrolling.
                    abortPress()
                    return true
                }
            }
            if (action == MotionEvent.ACTION_POINTER_DOWN && pressedTile === this) {
                if (!dragging) abortPress()
                return true
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (dragging) {
                    val index = event.findPointerIndex(pointer)
                    val rx = if (index >= 0) event.getRawX(index) else pressX
                    val ry = if (index >= 0) event.getRawY(index) else pressY
                    dragging = false
                    alpha = 1f
                    dragListener?.onEnd(rx, ry, action == MotionEvent.ACTION_UP)
                    swallowRelease = false
                    endPress()
                    return true
                }
                val handled = swallowRelease || super.onTouchEvent(event)
                swallowRelease = false
                endPress()
                return handled
            }
            return swallowRelease || super.onTouchEvent(event)
        }

        override fun onKeyDown(code: Int, event: KeyEvent): Boolean =
            menuKey(code, event) || super.onKeyDown(code, event)

        override fun onKeyUp(code: Int, event: KeyEvent): Boolean {
            if (menuKey(code, event)) {
                item?.let { menu?.accept(it, this) }
                return true
            }
            return super.onKeyUp(code, event)
        }

        override fun onDetachedFromWindow() {
            if (pressedTile === this) abortPress()
            super.onDetachedFromWindow()
        }

        fun abortPress() {
            if (dragging) {
                dragging = false
                alpha = 1f
                dragListener?.onEnd(pressX, pressY, false)
            }
            swallowRelease = true
            cancelLongPress()
            isPressed = false
            endPress()
        }

        private fun endPress() {
            if (pressedTile !== this) return
            pressedTile = null
            pointer = NO_POINTER
            heldItem = null
            pressVisual(1f, 0f, 260L, UiMotion.SPRING_POP)
            parent?.requestDisallowInterceptTouchEvent(false)
            // A catalog update may detach a tile while StageDock is rendering its replacement.
            post(pressChanged)
        }

        private fun pressVisual(
            scale: Float,
            translateY: Float,
            duration: Long,
            interpolator: android.animation.TimeInterpolator,
        ) {
            val visual = if (item?.isFolder() == true) preview else icon
            visual.animate().cancel()
            if (!UiMotion.animatorsEnabled()) {
                visual.scaleX = scale
                visual.scaleY = scale
                visual.translationY = translateY
                return
            }
            visual.animate()
                .scaleX(scale)
                .scaleY(scale)
                .translationY(translateY)
                .setDuration(duration)
                .setInterpolator(interpolator)
                .start()
        }

        fun widthPx(): Int = dp(if (item?.expanded() == true) 132f else ITEM_SIZE_DP.toFloat())

        fun bind(value: Item) {
            val previous = item
            if (!value.isFolder() && (previous == null || previous.icon !== value.icon)) bindIcon(icon, value.icon)
            if (value.isFolder()) bindPreview(value, previous)
            icon.alpha = if (value.available) 1f else .36f
            if (previous == null || previous.selected != value.selected ||
                (previous.slot > 0) != (value.slot > 0)
            ) {
                isSelected = value.selected
                background = tileBackground(value.selected, value.slot > 0)
                setPadding(0, 0, 0, 0)
            }
            item = value
            if (previous == null || previous.expanded() != value.expanded() ||
                previous.isFolder() != value.isFolder()
            ) {
                layoutContents(value)
            }
            if (previous == null || previous.name != value.name) label.text = value.name
            val section = when (item!!.section) {
                DockModel.PINNED -> "固定应用 · "
                DockModel.RECENT -> "最近使用 · "
                else -> ""
            }
            val description = if (value.isFolder()) {
                value.name + " · 文件夹 · " + value.children.size + " 个应用"
            } else {
                section + (if (value.id < 0) "打开 " else "切换 ") + value.name +
                    if (value.available) "" else " · 暂不可用"
            }
            if (!description.contentEquals(contentDescription ?: "")) contentDescription = description
            if (previous == null || previous.name != value.name || previous.section != value.section) {
                tooltipText = if (value.isFolder()) value.name else section + value.name
            }
        }

        private fun layoutContents(value: Item) {
            val expanded = value.expanded()
            val iconSize = dp(ICON_SIZE_DP.toFloat())
            val iconParams = FrameLayout.LayoutParams(
                iconSize,
                iconSize,
                if (expanded) Gravity.CENTER_VERTICAL or Gravity.START else Gravity.CENTER,
            )
            iconParams.marginStart = if (expanded) dp(ACTIVE_ICON_START_DP.toFloat()) else 0
            icon.visibility = if (value.isFolder()) GONE else VISIBLE
            icon.layoutParams = iconParams
            val previewParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
            preview.layoutParams = previewParams
            preview.visibility = if (value.isFolder()) VISIBLE else GONE
            label.visibility = if (expanded) VISIBLE else GONE
            val labelParams = FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER_VERTICAL,
            )
            labelParams.marginStart = dp((ACTIVE_ICON_START_DP + ICON_SIZE_DP + 6).toFloat())
            labelParams.marginEnd = dp(8f)
            label.layoutParams = labelParams
        }

        private fun bindPreview(value: Item, previous: Item?) {
            val count = min(thumbnails.size, value.children.size)
            if (previous == null || count != min(thumbnails.size, previous.children.size)) layoutPreview(count)
            for (index in thumbnails.indices) {
                val image = thumbnails[index]!!
                val present = index < count
                image.visibility = if (present) VISIBLE else INVISIBLE
                if (!present) continue
                val child = value.children[index]
                if (previous == null || index >= previous.children.size ||
                    previous.children[index].icon !== child.icon
                ) {
                    bindIcon(image, child.icon)
                }
                image.alpha = if (child.available) 1f else .36f
            }
        }

        private fun layoutPreview(count: Int) {
            val columns = if (count < 2) 1 else 2
            val rows = if (count <= 2) 1 else 2
            val size = dp(if (count == 1) 18f else 12f)
            val gap = dp(2f)
            val plate = dp(ICON_SIZE_DP.toFloat())
            val start = (plate - columns * size - (columns - 1) * gap) / 2
            val top = (plate - rows * size - (rows - 1) * gap) / 2
            for (index in 0 until count) {
                val params = FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.START)
                params.marginStart = start + (index % columns) * (size + gap)
                params.topMargin = top + (index / columns) * (size + gap)
                thumbnails[index]!!.layoutParams = params
            }
        }
    }

    companion object {
        private const val ITEM_SIZE_DP = 48
        private const val ICON_SIZE_DP = 34
        private const val ACTIVE_ICON_START_DP = 8
        private const val NO_POINTER = -1

        @JvmStatic
        fun bindIcon(view: ImageView, source: Drawable?) {
            if (source == null) {
                view.setImageResource(android.R.drawable.sym_def_app_icon)
                return
            }
            val state = source.constantState
            view.setImageDrawable(if (state == null) source else state.newDrawable(view.resources).mutate())
        }

        @JvmStatic
        fun menuKey(code: Int, event: KeyEvent): Boolean =
            code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_F10 && event.isShiftPressed
    }
}
