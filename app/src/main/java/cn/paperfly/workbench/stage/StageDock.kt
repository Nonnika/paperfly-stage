package cn.paperfly.workbench.stage

import android.content.Context
import android.view.View
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import cn.paperfly.workbench.ui.FlatWorkbenchTheme

/**
 * The Dock's `ComposeView` carrier.
 *
 * The pill itself is Compose ([DockLayer]); this class exists so the stage still has a real `View`
 * to hit-test against, to attach the frosted backdrop to, and to anchor popovers under. Its methods
 * are a thin, API-compatible facade over [StageDockState] so the dock's call sites did not need to
 * change shape during the migration.
 */
internal class StageDock(context: Context, private val screen: StageScreen) {
    @JvmField val state = StageDockState()

    @JvmField val view: ComposeView = ComposeView(context).apply {
        clipChildren = false
        clipToPadding = false
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            FlatWorkbenchTheme {
                DockLayer(screen)
            }
        }
    }

    fun heightPx(): Int = dp(56f)

    fun attachBackdrop(scene: StageScene) {
        scene.setDockBackdrop(view)
    }

    fun setRevealed(visible: Boolean) = state.setRevealed(visible)

    fun setDragHidden(hidden: Boolean) = state.setDragHidden(hidden)

    fun isDragHidden(): Boolean = state.dragHidden.value

    fun setChromeInteractive(value: Boolean) = state.setInteractive(value)

    fun pressing(): Boolean = state.pressing()

    fun cancelPress() = state.cancelPress()

    fun showParallelExit(visible: Boolean, showLayout: Boolean = false) {
        state.parallelControls(exit = visible, menu = visible, layout = showLayout)
    }

    /** Anchors live in the Compose pill; the stage anchors popovers to this View's bounds. */
    fun parallelMenuAnchor(): View = view

    fun parallelLayoutAnchor(): View = view

    fun setBeforeDrag(action: Runnable) {
        state.beforeDrag = { action.run() }
    }

    fun setPressChanged(action: Runnable) {
        state.pressChanged = { action.run() }
    }

    fun setDragListener(listener: DragListener?) {
        state.dragStart = listener?.let { l -> { item, x, y -> l.onStart(item, view, x, y) } }
        state.dragMove = listener?.let { l -> { x, y -> l.onMove(x, y) } }
        state.dragEnd = listener?.let { l -> { x, y, commit -> l.onEnd(x, y, commit) } }
    }

    fun render(
        items: List<StageDock.Item>,
        select: (StageDock.Item, View) -> Unit,
        menu: (StageDock.Item, View) -> Unit,
        add: Runnable,
    ) {
        state.select = { item, bounds -> select(item, view) }
        state.menu = { item, bounds -> menu(item, view) }
        state.add = { add.run() }
        state.render(items)
    }

    interface DragListener {
        fun onStart(item: StageDock.Item, anchor: View, rawX: Float, rawY: Float): Boolean
        fun onMove(rawX: Float, rawY: Float)
        fun onEnd(rawX: Float, rawY: Float, commit: Boolean)
    }

    class Drag(item: StageDock.Item) {
        @JvmField val id: Int = item.id
        @JvmField val component: String? = item.component
        @JvmField var moved = false
    }

    class Item {
        @JvmField val key: String
        @JvmField val id: Int
        @JvmField val component: String?
        @JvmField val name: String
        @JvmField val icon: android.graphics.drawable.Drawable?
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
            icon: android.graphics.drawable.Drawable?,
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
            icon: android.graphics.drawable.Drawable?,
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
            this.children = java.util.Collections.unmodifiableList(ArrayList(children))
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

    companion object {
        /** Loads a drawable into an ImageView, mutating the shared constant state. */
        @JvmStatic
        fun bindIcon(view: android.widget.ImageView, source: android.graphics.drawable.Drawable?) {
            if (source == null) {
                view.setImageResource(android.R.drawable.sym_def_app_icon)
                return
            }
            val state = source.constantState
            view.setImageDrawable(if (state == null) source else state.newDrawable(view.resources).mutate())
        }

        @JvmStatic
        fun menuKey(code: Int, event: android.view.KeyEvent): Boolean =
            code == android.view.KeyEvent.KEYCODE_MENU ||
                code == android.view.KeyEvent.KEYCODE_F10 && event.isShiftPressed
    }

    private fun dp(value: Float): Int =
        (value * view.resources.displayMetrics.density).toInt()
}
