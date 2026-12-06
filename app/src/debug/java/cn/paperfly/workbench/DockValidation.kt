package cn.paperfly.workbench

import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Layout
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceStyle
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Collections
import kotlin.math.abs
import kotlin.math.max

/** Private finite Dock regression. No apps are installed, added or removed. */
internal class DockValidation private constructor(private val activity: StageActivity) {
    private val main = Handler(Looper.getMainLooper())
    private val checks = JSONArray()
    private val result = JSONObject()
    private val deadline = SystemClock.uptimeMillis() + 90000
    private var baseline: WorkspaceDefinition? = null
    private var resources: Map<Int, String>? = null
    private var canvases: Map<Int, String>? = null
    private var swapTrace: SwapTrace? = null

    private fun field(target: Any, name: String): Any? {
        val f = target.javaClass.getDeclaredField(name)
        f.isAccessible = true
        return f.get(target)
    }

    private fun call(name: String, vararg args: Any?): Any? {
        for (m in StageActivity::class.java.declaredMethods) {
            if (m.name == name && m.parameterCount == args.size) {
                m.isAccessible = true
                return m.invoke(activity, *args)
            }
        }
        throw NoSuchMethodException(name)
    }

    fun interface Step {
        @Throws(Exception::class)
        fun run()
    }

    private fun later(delay: Long, next: Step) {
        main.postDelayed({
            try {
                next.run()
            } catch (e: Exception) {
                fail(e)
            }
        }, delay)
    }

    private fun ready(next: Step) {
        later(300) {
            if (SystemClock.uptimeMillis() > deadline) throw IOException("Timed out")
            if (field(activity, "started") != true || field(activity, "resizing") == true ||
                field(activity, "animating") == true
            ) {
                ready(next)
                return@later
            }
            for (w in windows()) {
                if (field(w, "ready") != true || field(w, "requestedCanvas") != null) {
                    ready(next)
                    return@later
                }
            }
            next.run()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun windows(): List<Any> = ArrayList(field(activity, "windows") as List<Any>)

    private fun draft(): WorkspaceDraft = field(activity, "draft") as WorkspaceDraft

    private fun dock(): StageDock = field(activity, "dock") as StageDock

    private fun dp(n: Float): Int = WorkbenchUi.dp(activity, n)

    @Throws(Exception::class)
    private fun require(ok: Boolean, message: String) {
        if (!ok) throw IOException(message)
        checks.put(message)
        save()
    }

    private fun identities(): Map<Int, String> = identities(true)

    private fun identities(canvas: Boolean): Map<Int, String> {
        val map = LinkedHashMap<Int, String>()
        for (w in windows()) {
            map[field(w, "id") as Int] = field(w, "display").toString() + ":" +
                System.identityHashCode(field(w, "activeSurface")) +
                if (canvas) {
                    ":" + field(w, "canvasWidth") + "x" + field(w, "canvasHeight") + "@" + field(w, "canvasDensity")
                } else {
                    ""
                }
        }
        return map
    }

    @Throws(Exception::class)
    private fun sameResources(label: String) {
        require(resources == identities(false), "$label preserves displays and Surfaces")
    }

    @Throws(Exception::class)
    private fun sameCanvases(label: String) {
        require(canvases == identities(), "$label preserves canvases")
    }

    @Throws(Exception::class)
    private fun same(label: String) {
        sameResources(label)
        sameCanvases(label)
    }

    private fun layout(view: StageDock, width: Int) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(dp(width.toFloat()), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(view.heightPx(), View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }

    @Throws(Exception::class)
    private fun bounds(view: StageDock, label: String) {
        val add = field(view, "addButton") as View
        require(add.width == dp(48f) && add.height == dp(48f), "$label add target is 48dp")
        require(add.top == dp(4f) && view.height - add.bottom == dp(4f), "$label has equal 4dp top and bottom insets")
        if (view === dock()) {
            val params = view.layoutParams as FrameLayout.LayoutParams
            require(
                view.height + params.bottomMargin == dp(StageLayout.DOCK_INSET_DP),
                "$label fits the reserved bottom inset",
            )
        }
        require(
            add.right == view.width - view.paddingRight && add.bottom <= view.height - view.paddingBottom,
            "$label add action fits without trailing blank space",
        )
        val scroll = field(view, "scroll") as View
        require(scroll.visibility == View.GONE || scroll.right <= add.left, "$label app strip does not overlap add action")
        require(!contains(view, "窗口总览"), "$label has no overview entry")
    }

    private fun contains(view: View, label: String): Boolean {
        if (view.contentDescription?.toString()?.contains(label) == true ||
            (view is TextView && view.text.toString().contains(label))
        ) {
            return true
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) if (contains(view.getChildAt(i), label)) return true
        }
        return false
    }

    @Throws(Exception::class)
    private fun fixtures() {
        val test = StageDock(activity)
        val items = ArrayList<StageDock.Item>()
        for (count in intArrayOf(0, 1, 4, 24)) {
            items.clear()
            for (i in 0 until count) {
                items.add(
                    StageDock.Item(
                        i, "test$i/.Main", "Window $i", null, i == 0,
                        if (i < 2) DockModel.PINNED else if (i < 5) DockModel.RUNNING else DockModel.RECENT,
                    ),
                )
            }
            test.render(items, { _: StageDock.Item -> }, { _: StageDock.Item -> }, {})
            layout(test, 320)
            bounds(test, "Fixture $count")
            require(test.width <= dp(320f), "Fixture $count respects available width")
        }
        val scroll = field(test, "scroll") as HorizontalScrollView
        val row = field(test, "row") as LinearLayout
        val first = row.getChildAt(0)
        val selectedLabel = field(first, "label") as TextView
        require(
            first.width == dp(132f) && selectedLabel.visibility == View.VISIBLE &&
                "Window 0".contentEquals(selectedLabel.text),
            "Selected Dock item expands and displays its app name",
        )
        scroll.scrollTo(row.width, 0)
        val previous = scroll.scrollX
        require(previous > 0, "Overflow apps can scroll")
        test.render(ArrayList(items), { _: StageDock.Item -> }, { _: StageDock.Item -> }, {})
        layout(test, 320)
        require(
            first === row.getChildAt(0) && scroll.scrollX == previous,
            "Metadata refresh preserves tiles and scroll position",
        )
        bounds(test, "Scrolled fixture")
        val child = StageDock.Item(1, "fixture/.Main", "Fixture app", null, true, DockModel.PINNED)
        val folder = StageDock.Item("fixture", "Fixture folder", listOf(child))
        test.render(listOf(folder), { _: StageDock.Item -> }, { _: StageDock.Item -> }, {})
        layout(test, 320)
        val folderTile = test.tile(folder.key)!!
        require(
            folderTile.width == dp(48f) && folderTile.isSelected && contains(folderTile, "Fixture folder"),
            "Folder stays one tile wide and indicates its focused member",
        )
        bounds(test, "Folder fixture")
        folderLabelFixture()
    }

    @Throws(Exception::class)
    private fun folderLabelFixture() {
        val scene = field(activity, "scene") as FrameLayout
        val popover = field(activity, "dockPopover") as DockPopover
        val anchor = View(activity)
        val size = dp(48f)
        scene.addView(anchor, FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        val left = (scene.width - size) / 2
        val top = scene.height - size - dp(8f)
        anchor.layout(left, top, left + size, top + size)
        val longName = "崩坏：星穹铁道"
        val members = ArrayList<StageDock.Item>()
        for (i in 0 until 6) {
            members.add(
                StageDock.Item(-1, "fixture$i/.Main", if (i == 0) longName else "应用 $i", null, false, DockModel.PINNED),
            )
        }
        val folder = StageDock.Item("label-fixture", "名称验证", members)
        try {
            popover.showFolder(anchor, folder, { }, { _, _ -> })
            require(popover.isShowing(), "Folder label fixture opens on an attached stage anchor")
            val panel = field(popover, "panel") as View
            val params = panel.layoutParams as FrameLayout.LayoutParams
            panel.layout(
                params.leftMargin, params.topMargin,
                params.leftMargin + params.width, params.topMargin + params.height,
            )
            @Suppress("UNCHECKED_CAST")
            val tiles = field(field(popover, "folderGrid")!!, "tiles") as Map<Any?, Any?>
            val tile = tiles[members[0].key] as View
            val label = field(tile, "label") as TextView
            val text: Layout? = label.layout
            require(
                text != null && text.lineCount == 1 && label.ellipsize == TextUtils.TruncateAt.END &&
                    longName.contentEquals(label.text) && longName.contentEquals(tile.contentDescription),
                "Folder app label uses one line and exposes its full accessible name",
            )
            val labelSize = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 11f, label.resources.displayMetrics,
            )
            require(
                tile.measuredWidth <= dp(96f) && abs(label.textSize - labelSize) < .01f,
                "Folder app labels use 11sp and cells stay within 96dp",
            )
            if (scene.width >= dp(500f) && activity.resources.configuration.fontScale <= 1f) {
                require(
                    tile.measuredWidth == dp(96f) && panel.paddingLeft == dp(11f) &&
                        panel.paddingRight == dp(11f) && text!!.getEllipsisCount(0) == 0,
                    "Tablet folder shows 崩坏：星穹铁道 in a 96dp cell with 11dp panel insets",
                )
            }
        } finally {
            popover.dismiss()
            scene.removeView(anchor)
        }
    }

    @Throws(Exception::class)
    private fun start() {
        baseline = draft().snapshot()
        resources = identities(false)
        canvases = identities()
        result.put("phase", "running")
        fixtures()
        bounds(dock(), "Live normal Dock")
        menus(0)
    }

    @Throws(Exception::class)
    private fun menus(index: Int) {
        if (index == 3) {
            modes()
            return
        }
        if (index == 1) {
            longPressMenu()
            return
        }
        if (index == 0) call("windowMenu") else call("showShortcuts")
        later(200) {
            val dialog = field(activity, "activeDialog") as WorkbenchDialog
            require(
                !contains(dialog.body, "总览") && !contains(dialog.body, "此应用所有窗口"),
                "Menu $index has no overview entry or instructions",
            )
            if (index == 0) {
                require(
                    !contains(dialog.body, "应用全屏") && !contains(dialog.body, "最小化") &&
                        !contains(dialog.body, "侧栏显示") && !contains(dialog.body, "添加应用"),
                    "Main menu omits deleted commands and keeps add actions outside",
                )
            }
            if (index == 2) {
                require(
                    !contains(dialog.body, "Ctrl + Alt + F") && !contains(dialog.body, "Ctrl + Alt + M") &&
                        !contains(dialog.body, "Ctrl + Alt + R"),
                    "Shortcut help omits deleted commands",
                )
            }
            dialog.dismiss()
            later(200) { menus(index + 1) }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun tiles(): Map<String, View> = field(dock(), "tiles") as Map<String, View>

    @Throws(Exception::class)
    private fun tileForWindow(id: Int): View {
        for (tile in tiles().values) {
            val item = field(tile, "item") as StageDock.Item
            if (item.id == id || item.children.any { it.id == id }) return tile
        }
        throw IOException("Missing Dock tile for window $id")
    }

    private fun touch(down: Long, action: Int, x: Int, y: Int) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x.toFloat(), y.toFloat(), 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try {
            activity.dispatchTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    @Throws(Exception::class)
    private fun revealTile(tile: View) {
        val scroll = field(dock(), "scroll") as HorizontalScrollView
        if (tile.left < scroll.scrollX || tile.right > scroll.scrollX + scroll.width) scroll.scrollTo(tile.left, 0)
    }

    @Throws(Exception::class)
    private fun longPressMenu() {
        val slots = field(activity, "slots") as CardSession
        val tile = tileForWindow(slots.primary())
        revealTile(tile)
        val position = IntArray(2)
        tile.getLocationInWindow(position)
        val visible = Rect()
        require(tile.getLocalVisibleRect(visible), "Dock long-press target is visible")
        val x = position[0] + visible.centerX()
        val y = position[1] + visible.centerY()
        val popover = field(activity, "dockPopover") as DockPopover
        val down = SystemClock.uptimeMillis()
        touch(down, MotionEvent.ACTION_DOWN, x, y)
        later(ViewConfiguration.getLongPressTimeout() + 175L) {
            require(popover.isShowing(), "Long-press menu appears before touch release")
            val menu = field(popover, "panel") as View
            val menuRect = Rect()
            val tileRect = Rect()
            require(
                menu.getGlobalVisibleRect(menuRect) && tile.getGlobalVisibleRect(tileRect) &&
                    menuRect.bottom <= tileRect.top,
                "Dock menu is anchored above the tile",
            )
            require(
                field(activity, "activeDialog") == null && !contains(menu, "总览") &&
                    !contains(menu, "当前应用全屏") && !contains(menu, "最小化"),
                "Dock menu stays in Stage and omits removed commands",
            )
            touch(down, MotionEvent.ACTION_UP, x, y)
            require(popover.isShowing() && popover.anchor() === tile, "Releasing a held tile keeps its menu open")
            activity.onBackPressed()
            require(!popover.isShowing(), "Back dismisses the Dock menu")
            same("Dock menu")
            val cancelled = SystemClock.uptimeMillis()
            touch(cancelled, MotionEvent.ACTION_DOWN, x, y)
            touch(cancelled, MotionEvent.ACTION_CANCEL, x, y)
            later(ViewConfiguration.getLongPressTimeout() + 100L) {
                require(!popover.isShowing(), "Cancelled touch never opens a menu")
                staleWindowMenu(tile, popover)
                menus(2)
            }
        }
    }

    @Throws(Exception::class)
    private fun staleWindowMenu(tile: View, popover: DockPopover) {
        val window = call("primary")!!
        val id = field(window, "id") as Int
        var item = field(tile, "item") as StageDock.Item
        if (item.isFolder()) item = item.children.first { it.id == id }
        call("showDockActions", item, tile)
        require(popover.isShowing(), "A live Dock window opens its actions")
        val menu = field(popover, "panel") as View
        val close = ArrayList<View>()
        menu.findViewsWithText(close, "关闭此窗口", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
        require(close.size == 1, "A live Dock window offers exactly one close action")

        val current = draft()
        val before = current.snapshot()
        try {
            // Reproduce a recovery draft dropping a card while the old window and Dock tile still exist.
            current.removeWindow(field(window, "windowId") as String)
            val slots = field(activity, "slots") as CardSession
            require(slots.card(id) == null && call("byId", id) === window, "The stale Dock item still has a view but no card")
            require(
                close[0].performClick() && !popover.isShowing() && call("byId", id) === window,
                "A captured Dock close action ignores a window whose card has disappeared",
            )
            call("showDockActions", item, tile)
            require(!popover.isShowing(), "A stale running Dock item cannot reopen its menu")
        } finally {
            current.replace(before)
            popover.dismiss()
        }
        same("Stale Dock actions")
    }

    @Throws(Exception::class)
    private fun primaryFillsWorkspace() {
        val window = call("primary") as View
        val target = (call("layout") as StageLayout).target(0, 0f)
        val corners = floatArrayOf(
            0f, 0f, (field(window, "canvasWidth") as Int).toFloat(), (field(window, "canvasHeight") as Int).toFloat(),
        )
        window.matrix.mapPoints(corners)
        val left = corners[0] + window.left
        val top = corners[1] + window.top
        val right = corners[2] + window.left
        val bottom = corners[3] + window.top
        require(
            abs(left - target.left) < 2 && abs(top - target.top) < 2 &&
                abs(right - target.right) < 2 && abs(bottom - target.bottom) < 2,
            "Workspace fullscreen primary fills every edge",
        )
        val scene = field(activity, "scene") as View
        val outerGap = if (draft().snapshot().style.railRight) left else scene.width - right
        require(abs(outerGap) < 1, "Workspace fullscreen reaches the screen edge opposite the rail: gap=$outerGap")
    }

    @Throws(Exception::class)
    private fun workspaceFullscreenCanvas() {
        val slots = field(activity, "slots") as CardSession
        val now = identities()
        for (w in windows()) {
            val id = field(w, "id") as Int
            val primary = slots.primaryCard(id)
            require(
                primary != (canvases!!.getValue(id) == now.getValue(id)),
                (if (primary) "Workspace fullscreen resizes primary canvas" else "Workspace fullscreen preserves side canvas") +
                    " ${field(w, "windowId")}",
            )
            if (!primary) continue
            val viewWidth = (field(w, "width") as StageMotion).value.toFloat()
            val viewHeight = (field(w, "height") as StageMotion).value.toFloat()
            val shown = viewWidth / viewHeight
            val canvas = (field(w, "canvasWidth") as Int) / (field(w, "canvasHeight") as Int).toFloat()
            val target = (call("layout") as StageLayout).target(0, 0f)
            require(
                abs(shown - canvas) < .003f,
                "Workspace fullscreen primary is not stretched: ${field(w, "windowId")} shown=$shown " +
                    "(${viewWidth}x$viewHeight) canvas=$canvas " +
                    "(${field(w, "canvasWidth")}x${field(w, "canvasHeight")}@${field(w, "canvasDensity")}) " +
                    "target=${target.left},${target.top}-${target.right},${target.bottom}",
            )
        }
        sameResources("Workspace fullscreen")
    }

    @Throws(Exception::class)
    private fun modes() {
        call("setFullscreen", true)
        ready {
            require(dock().visibility == View.GONE, "Workspace fullscreen hides Dock")
            require((field(activity, "dockReveal") as View).visibility == View.GONE, "Workspace fullscreen hides Dock reveal")
            require((field(activity, "restoreButton") as View).visibility == View.VISIBLE, "Workspace fullscreen keeps menu")
            require((call("layout") as StageLayout).target(1, 0f).width() > 0, "Workspace fullscreen keeps sidebar geometry")
            require((call("layout") as StageLayout).dockInset == 0f, "Workspace fullscreen releases Dock inset")
            primaryFillsWorkspace()
            workspaceFullscreenCanvas()
            fullscreenSwap()
        }
    }

    @Throws(Exception::class)
    private fun fullscreenSwap() {
        val slots = field(activity, "slots") as CardSession
        val original = call("primary")!!
        val originalId = field(original, "id") as Int
        for (side in windows()) {
            val sideId = field(side, "id") as Int
            if (slots.primaryCard(sideId) || slots.card(sideId)!!.apps.size != 1 ||
                WindowCanvasPolicy.requiresNativeCanvas(android.os.Build.MANUFACTURER, field(side, "component") as String)
            ) {
                continue
            }
            val before = identities()
            call("select", side)
            require(
                field(activity, "resizing") != true && before == identities(),
                "Fullscreen swap starts moving on the existing canvases",
            )
            later(80) {
                require(
                    field(activity, "resizing") != true && before == identities(),
                    "Fullscreen swap keeps both canvases during motion",
                )
                call("select", original)
                ready {
                    require(before == identities(), "Reversing fullscreen swap skips the obsolete canvas resize")
                    call("select", side)
                    ready {
                        require(slots.primary() == sideId, "Fullscreen swap selects the side card")
                        primaryFillsWorkspace()
                        val adapted = identities()
                        require(
                            before.getValue(sideId) != adapted.getValue(sideId) &&
                                before.getValue(originalId) == adapted.getValue(originalId),
                            "Only the promoted fullscreen card adapts its canvas after motion",
                        )
                        call("select", original)
                        ready {
                            require(
                                slots.primary() == originalId && adapted == identities(),
                                "Returning to the fullscreen card reuses both canvases",
                            )
                            sameResources("Fullscreen swaps")
                            exitFullscreen()
                        }
                    }
                }
            }
            return
        }
        exitFullscreen()
    }

    @Throws(Exception::class)
    private fun exitFullscreen() {
        call("setFullscreen", false)
        ready {
            val expected = (field(activity, "dockVisibility") as DockAutoHide).visible()
            require(
                dock().visibility == (if (expected) View.VISIBLE else View.GONE),
                "Fullscreen exit restores Dock preference",
            )
            same("Fullscreen exit")
            switchWindow()
        }
    }

    @Throws(Exception::class)
    private fun switchWindow() {
        val slots = field(activity, "slots") as CardSession
        for (w in windows()) {
            if (slots.primaryCard(field(w, "id") as Int)) continue
            val id = field(w, "id") as Int
            val original = call("primary") as View
            val incoming = w as View
            val trace = canTraceSwap(slots, original, incoming)
            if (trace) swapTrace = SwapTrace(original, incoming)
            val tile = tileForWindow(id)
            val item = field(tile, "item") as StageDock.Item
            if (item.isFolder()) {
                revealTile(tile)
                tile.performClick()
                val popover = field(activity, "dockPopover") as DockPopover
                require(popover.isShowing(), "Folder tile opens an in-stage app grid")
                val child = item.children.first { it.id == id }
                @Suppress("UNCHECKED_CAST")
                val children = field(field(popover, "folderGrid")!!, "tiles") as Map<Any?, Any?>
                (children[child.key] as View).performClick()
                require(!popover.isShowing(), "Folder app selection closes its grid")
            } else {
                tile.performClick()
                val updated = field(tileForWindow(id), "item") as StageDock.Item
                require(updated.selected, "Dock highlights the new primary as soon as it is selected")
            }
            ready {
                require(slots.primary() == id, "Dock click selects side card")
                same("Dock switch")
                if (trace) {
                    checkForwardSwap()
                    reverseSwap(incoming, original, id)
                } else {
                    restoreAfterSwitch()
                }
            }
            return
        }
        picker()
    }

    @Throws(Exception::class)
    private fun canTraceSwap(slots: CardSession, original: View?, incoming: View): Boolean {
        if (original == null || baseline!!.style.cardMode == WorkspaceStyle.CARDS_ICONS) return false
        for (view in arrayOf(original, incoming)) {
            if (slots.card(field(view, "id") as Int)!!.apps.size != 1 ||
                WindowCanvasPolicy.requiresNativeCanvas(
                    android.os.Build.MANUFACTURER, field(view, "component") as String,
                )
            ) {
                return false
            }
        }
        return true
    }

    @Throws(Exception::class)
    private fun checkForwardSwap() {
        val trace = finishSwapTrace("ordinary-swap")
        val firstGrowing = trace.frames.firstOrNull {
            it.incoming.bounds.width() > trace.startIncoming.bounds.width() + dp(4f)
        }
        require(
            firstGrowing != null && firstGrowing.outgoing.bounds.width() <
                trace.startOutgoing.bounds.width() - dp(2f),
            "Outgoing and incoming cards start moving together",
        )
    }

    @Throws(Exception::class)
    private fun reverseSwap(current: View, previous: View, currentId: Int) {
        swapTrace = SwapTrace(current, previous)
        val startedAt = swapTrace!!.startedAt
        val untilReverse = 100 - (SystemClock.uptimeMillis() - startedAt)
        later(max(0L, untilReverse)) {
            val trace = swapTrace!!
            val beforeOutgoing = ProjectedCard(current)
            val beforeIncoming = ProjectedCard(previous)
            trace.reverseAt = SystemClock.uptimeMillis() - trace.startedAt
            val slots = field(activity, "slots") as CardSession
            require(
                slots.primary() == field(previous, "id") as Int &&
                    field(activity, "animating") == true &&
                    beforeIncoming.bounds.width() > trace.startIncoming.bounds.width() + dp(2f),
                "Ordinary swap reverses while the incoming card is in motion: ${trace.reverseAt} ms",
            )
            call("select", current)
            require(
                slots.primary() == currentId && beforeOutgoing.near(ProjectedCard(current), dp(1f).toFloat()) &&
                    beforeIncoming.near(ProjectedCard(previous), dp(1f).toFloat()),
                "Ordinary swap reversal retains both projected poses when retargeted",
            )
            ready {
                finishSwapTrace("ordinary-swap-reverse")
                require(
                    slots.primary() == currentId &&
                        trace.startOutgoing.near(ProjectedCard(current), dp(2f).toFloat()) &&
                        trace.startIncoming.near(ProjectedCard(previous), dp(2f).toFloat()),
                    "Ordinary swap reversal settles at the original projected poses",
                )
                same("Ordinary swap reversal")
                restoreAfterSwitch()
            }
        }
    }

    @Throws(Exception::class)
    private fun restoreAfterSwitch() {
        restore()
        later(700) { picker() }
    }

    @Throws(Exception::class)
    private fun finishSwapTrace(name: String): SwapTrace {
        val trace = swapTrace!!
        trace.close()
        swapTrace = null
        val frames = JSONArray()
        for (frame in trace.frames) frames.put(frame.toJson())
        result.put(name, JSONObject().put("reverseAtMillis", trace.reverseAt).put("frames", frames))
        require(
            trace.error == null && trace.frames.size >= 4,
            "Projected $name records multiple drawn frames: ${trace.error}",
        )
        require(
            trace.frames.none { it.resizing || it.covered },
            "Projected $name uses live frames without resize or loading cover",
        )
        return trace
    }

    private inner class SwapTrace(val outgoing: View, val incoming: View) : ViewTreeObserver.OnPreDrawListener {
        val startOutgoing = ProjectedCard(outgoing)
        val startIncoming = ProjectedCard(incoming)
        val frames = ArrayList<SwapFrame>()
        val startedAt = SystemClock.uptimeMillis()
        var reverseAt = -1L
        var error: Exception? = null

        init {
            activity.window.decorView.viewTreeObserver.addOnPreDrawListener(this)
        }

        override fun onPreDraw(): Boolean {
            try {
                val slots = field(activity, "slots") as CardSession
                frames.add(
                    SwapFrame(
                        SystemClock.uptimeMillis() - startedAt, slots.primary(),
                        ProjectedCard(outgoing), ProjectedCard(incoming),
                        field(activity, "resizing") == true,
                        covered(outgoing) || covered(incoming),
                    ),
                )
            } catch (failure: Exception) {
                if (error == null) error = failure
            }
            return true
        }

        fun close() {
            activity.window.decorView.viewTreeObserver.removeOnPreDrawListener(this)
        }
    }

    @Throws(Exception::class)
    private fun covered(window: View): Boolean {
        val cover = field(window, "cover") as View
        return cover.visibility == View.VISIBLE && cover.alpha > .05f
    }

    private class SwapFrame(
        @JvmField val elapsed: Long,
        @JvmField val focus: Int,
        @JvmField val outgoing: ProjectedCard,
        @JvmField val incoming: ProjectedCard,
        @JvmField val resizing: Boolean,
        @JvmField val covered: Boolean,
    ) {
        @Throws(JSONException::class)
        fun toJson(): JSONObject = JSONObject().put("elapsedMillis", elapsed).put("focus", focus)
            .put("outgoing", outgoing.toJson()).put("incoming", incoming.toJson())
            .put("resizing", resizing).put("covered", covered)
    }

    private class ProjectedCard(view: View) {
        @JvmField val corners: FloatArray
        @JvmField val bounds = RectF()
        @JvmField val alpha: Float
        @JvmField val z: Float

        init {
            var clip = view.clipBounds
            if (clip == null) clip = Rect(0, 0, view.width, view.height)
            corners = floatArrayOf(
                clip.left.toFloat(), clip.top.toFloat(), clip.right.toFloat(), clip.top.toFloat(),
                clip.right.toFloat(), clip.bottom.toFloat(), clip.left.toFloat(), clip.bottom.toFloat(),
            )
            view.matrix.mapPoints(corners)
            var i = 0
            while (i < corners.size) {
                corners[i] += view.left
                corners[i + 1] += view.top
                i += 2
            }
            bounds.set(corners[0], corners[1], corners[0], corners[1])
            i = 2
            while (i < corners.size) {
                bounds.union(corners[i], corners[i + 1])
                i += 2
            }
            alpha = if (clip.isEmpty || view.visibility != View.VISIBLE) 0f else view.alpha
            z = view.z
        }

        fun near(other: ProjectedCard, tolerance: Float): Boolean {
            for (i in corners.indices) if (abs(corners[i] - other.corners[i]) > tolerance) return false
            return abs(alpha - other.alpha) < .05f
        }

        @Throws(JSONException::class)
        fun toJson(): JSONObject {
            val points = JSONArray()
            for (point in corners) points.put(point)
            return JSONObject().put("corners", points).put("alpha", alpha).put("z", z)
        }
    }

    @Throws(Exception::class)
    private fun picker() {
        val clicked = SystemClock.uptimeMillis()
        (field(dock(), "addButton") as View).performClick()
        later(400) {
            val panel = field(activity, "appPanel") as AppPanel
            require(panel.isShowing, "Pinned add action opens app picker")
            val decor = panel.window!!.decorView
            val bounds = activity.windowManager.currentWindowMetrics.bounds
            require(
                decor.width > 0 && decor.width < bounds.width() &&
                    decor.height > 0 && decor.height < bounds.height(),
                "App picker leaves Stage visible around a bounded window",
            )
            require(
                activity.findViewById<View>(android.R.id.content).alpha == 1f,
                "App picker preserves the host scene instead of hiding it",
            )
            require(contains(decor, "最近使用"), "App picker defaults to recent usage")
            pickerDirectory(panel, clicked)
        }
    }

    @Throws(Exception::class)
    private fun pickerDirectory(panel: AppPanel, clicked: Long) {
        if (!panel.hasAppDirectory() && SystemClock.uptimeMillis() - clicked < 8000) {
            later(150) { pickerDirectory(panel, clicked) }
            return
        }
        require(panel.hasAppDirectory() && panel.visibleAppCount() > 0, "App picker exposes a selectable application directory")
        val grid = field(panel, "grid") as GridView
        val first = grid.getChildAt(0)
        require(
            first != null && first.isAttachedToWindow && first.isClickable &&
                (field(first, "name") as View).getGlobalVisibleRect(Rect()),
            "The first app tile is attached, labeled and tappable after GridView measurement",
        )
        panel.dismiss()
        later(400) {
            same("Picker dismissal")
            call("updateOptions", baseline!!.options.autoHide(true))
            later(2900) {
                require(dock().visibility == View.GONE, "Auto-hide still hides Dock")
                val visibility = field(activity, "dockVisibility") as DockAutoHide
                visibility.reveal()
                later(200) {
                    require(dock().visibility == View.VISIBLE, "Auto-hide reveal restores Dock")
                    same("Auto-hide and reveal")
                    restore()
                    ready {
                        bounds(dock(), "Restored Dock")
                        require(
                            draft().snapshot().cards[0].id == baseline!!.cards[0].id,
                            "Original primary card restored",
                        )
                        result.put("phase", "complete")
                        save()
                    }
                }
            }
        }
    }

    @Throws(Exception::class)
    private fun restore() {
        baseline?.let {
            draft().replace(it)
            call("groupChanged")
        }
    }

    private fun fail(e: Exception) {
        try {
            swapTrace?.close()
            swapTrace = null
            result.put("phase", "failed").put("error", e.toString())
            call("dismissDockInteraction")
            restore()
            save()
        } catch (ignored: Exception) {
        }
    }

    @Throws(Exception::class)
    private fun save() {
        result.put("checks", checks)
        FileOutputStream(File(activity.filesDir, "dock-validation-result.json")).use {
            it.write(result.toString(2).toByteArray(StandardCharsets.UTF_8))
        }
    }

    companion object {
        @JvmStatic
        fun attach(activity: StageActivity) {
            val arm = File(activity.filesDir, "dock-validation-pending")
            if (arm.isFile && arm.delete()) {
                val test = DockValidation(activity)
                test.ready { test.start() }
            }
        }
    }
}
