package cn.paperfly.workbench

import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import cn.paperfly.workbench.data.WorkspaceCodec
import cn.paperfly.workbench.home.AppPanel
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.CardSession
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.StageMotion
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchUi
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Collections
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.json.JSONArray
import org.json.JSONObject

import androidx.activity.ComponentActivity

/** Private finite regression: closes only existing split members, then restores this run's draft. */
internal class WindowCloseValidation private constructor(private val activity: ComponentActivity) {
    private val main = Handler(Looper.getMainLooper())
    private val checks = JSONArray()
    private val result = JSONObject()
    private val deadline = SystemClock.uptimeMillis() + 600000
    private var baseline: WorkspaceDefinition? = null
    private var original: WorkspaceDefinition? = null
    private var resources: Map<String, String>? = null
    private var canvases: Map<String, String>? = null
    private var normalCanvases: Map<String, String>? = null

    private fun field(target: Any, name: String): Any? {
        val f = target.javaClass.getDeclaredField(name)
        f.isAccessible = true
        return f.get(target)
    }

    private fun call(name: String, vararg args: Any?): Any? {
        for (m in ComponentActivity::class.java.declaredMethods) {
            if (m.name == name && m.parameterCount == args.size) {
                m.isAccessible = true
                return m.invoke(activity, *args)
            }
        }
        throw NoSuchMethodException(name)
    }

    @Suppress("UNCHECKED_CAST")
    private fun windows(): List<Any> = ArrayList(field(activity, "windows") as List<Any>)

    private fun draft(): WorkspaceDraft = field(activity, "draft") as WorkspaceDraft

    private fun slots(): CardSession = field(activity, "slots") as CardSession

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
        later(350) {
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

    @Throws(Exception::class)
    private fun require(ok: Boolean, message: String) {
        if (!ok) throw IOException(message)
        checks.put(message)
        save()
    }

    private fun window(id: String): Any? = windows().firstOrNull { id == field(it, "windowId") }

    private fun identities(canvas: Boolean): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (w in windows()) {
            map[field(w, "windowId") as String] = if (canvas) {
                field(w, "canvasWidth").toString() + "x" + field(w, "canvasHeight") + "@" + field(w, "canvasDensity")
            } else {
                field(w, "display").toString() + ":" + System.identityHashCode(field(w, "activeSurface"))
            }
        }
        return map
    }

    @Throws(Exception::class)
    private fun sameResources(label: String) {
        require(resources == identities(false), "$label preserves displays and Surfaces")
    }

    @Throws(Exception::class)
    private fun same(label: String) {
        sameResources(label)
        require(canvases == identities(true), "$label preserves canvases")
    }

    @Throws(Exception::class)
    private fun fullscreenAdaptation(label: String) {
        sameResources(label)
        val now = identities(true)
        for (w in windows()) {
            val primary = slots().primaryCard(field(w, "id") as Int)
            val key = field(w, "windowId") as String
            require(
                primary != (canvases!!.getValue(key) == now.getValue(key)),
                (if (primary) "$label adapts primary canvas" else "$label preserves side canvas") + " " + key,
            )
        }
    }

    @Throws(Exception::class)
    private fun controls(label: String) {
        val scene = field(activity, "scene") as ViewGroup
        for (w in windows()) {
            val id = field(w, "id") as Int
            val card = slots().card(id) ?: continue
            if (slots().primaryCard(id) && !card.freeform) {
                val pane = call("windowTarget", w) as StageLayout.Bounds
                val x = pane.right - WorkbenchUi.dp(activity, 20f)
                val y = pane.top + WorkbenchUi.dp(activity, 20f)
                var covered = false
                for (i in 0 until scene.childCount) {
                    val v = scene.getChildAt(i)
                    if (v === w || !v.isShown || v.alpha == 0f || !v.isClickable ||
                        v.z <= (w as View).z
                    ) {
                        continue
                    }
                    covered = covered || (x >= v.x && x < v.x + v.width && y >= v.y && y < v.y + v.height)
                }
                require(!covered, "$label content corner has no overlaid clickable control: $id")
            }
        }
    }

    private fun find(root: View, value: String): View? {
        if (value.contentEquals(root.contentDescription ?: "") ||
            (root is TextView && value.contentEquals(root.text))
        ) {
            return root
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = find(root.getChildAt(i), value)
                if (found != null) return found
            }
        }
        return null
    }

    @Suppress("UNCHECKED_CAST")
    /** Split handles are Compose now; inject a synthetic tap/drag at the handle's screen position. */
    private fun handleCenter(boundary: Int): android.graphics.Rect? {
        val divider = field(activity, "splitDivider") as cn.paperfly.workbench.stage.SplitDividerState
        val config = divider.configuration.value ?: return null
        val scene = field(activity, "scene") as View
        val location = IntArray(2)
        scene.getLocationOnScreen(location)
        val index = boundary
        val coordinate = cn.paperfly.workbench.stage.PaneLayout.divider(
            config.area, config.weights, index, config.horizontal, config.gap,
        )
        val middle = if (config.horizontal) (config.area.top + config.area.bottom) / 2f
        else (config.area.left + config.area.right) / 2f
        val density = activity.resources.displayMetrics.density
        val w = (if (config.horizontal) 32f else 64f) * density
        val h = (if (config.horizontal) 64f else 32f) * density
        val x = (if (config.horizontal) coordinate else middle) - w / 2f
        val y = (if (config.horizontal) middle else coordinate) - h / 2f
        return android.graphics.Rect(
            (location[0] + x).toInt(), (location[1] + y).toInt(),
            (location[0] + x + w).toInt(), (location[1] + y + h).toInt(),
        )
    }

    private fun clickHandle(boundary: Int) {
        val bounds = handleCenter(boundary) ?: return
        val down = SystemClock.uptimeMillis()
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action,
                bounds.centerX().toFloat(), bounds.centerY().toFloat(), 0,
            )
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            activity.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Throws(Exception::class)
    private fun menus(boundary: Int, next: Step) {
        val card = draft().snapshot().cards[0]
        if (boundary >= card.apps.size - 1) {
            next.run()
            return
        }
        val before = draft().snapshot()
        val focus = slots().primary()
        clickHandle(boundary)
        later(350) {
            val dialog = field(activity, "activeDialog") as WorkbenchDialog
            require(dialog.isShowing, "Divider $boundary tap opens actions")
            val body = dialog.bodyText()
            for (i in card.apps.indices) {
                val label = "关闭 " + field(window(card.apps[i].id)!!, "name") + " 窗口"
                require(
                    body.contains(label) == (i == boundary || i == boundary + 1),
                    "Divider $boundary targets only its adjacent member $i",
                )
            }
            same("Divider menu")
            require(slots().primary() == focus && draft().snapshot() == before, "Opening actions preserves focus and draft")
            result.put("phase", "menu-open-$boundary")
            save()
            later(1200) {
                dialog.onBackPressed()
                later(250) {
                    require(
                        slots().primary() == focus && draft().snapshot() == before,
                        "Dismissing actions preserves focus and draft",
                    )
                    same("Divider menu dismissed")
                    menus(boundary + 1, next)
                }
            }
        }
    }

    @Throws(Exception::class)
    private fun start() {
        val recovery = File(activity.filesDir, "window-close-validation-baseline.json")
        if (recovery.isFile) {
            original = WorkspaceCodec().decode(
                String(java.nio.file.Files.readAllBytes(recovery.toPath()), StandardCharsets.UTF_8),
            ).current
            restore()
            ready { prepare() }
            return
        }
        original = draft().snapshot()
        FileOutputStream(recovery).use {
            it.write(
                WorkspaceCodec().encode(WorkspaceLibrary(original!!, emptyList()))
                    .toByteArray(StandardCharsets.UTF_8),
            )
        }
        prepare()
    }

    @Throws(Exception::class)
    private fun prepare() {
        baseline = original
        val base = original!!
        if (base.cards[0].apps.size != 3 || base.cards.size < 2) {
            val apps = ArrayList<AppTarget>()
            for (card in base.cards) apps.addAll(card.apps)
            // Only already configured/recent apps; never accept third-party first-use dialogs.
            for (component in base.options.recentApps) {
                if (apps.size >= 4) break
                val app = AppTarget(component)
                if (apps.none { it.id == app.id }) apps.add(app)
            }
            if (apps.size < 4) throw IOException("Need four configured/recent apps for the finite close regression")
            val cards = ArrayList<WorkspaceCard>()
            cards.add(WorkspaceCard(base.cards[0].id, apps.subList(0, 3), apps[0].id))
            for (i in 3 until apps.size) {
                cards.add(WorkspaceCard("close-validation-$i", listOf(apps[i]), apps[i].id))
            }
            baseline = base.withCards(cards)
            for (app in apps) if (window(app.id) == null) call("addTarget", app)
            draft().replace(baseline!!)
            call("groupChanged")
        }
        ready { later(500) { begin() } }
    }

    @Throws(Exception::class)
    private fun begin() {
        val base = baseline!!
        resources = identities(false)
        canvases = identities(true)
        normalCanvases = canvases
        require(base.cards[0].apps.size == 3 && base.cards.size > 1, "Three-member split and side card available")
        result.put("phase", "running")
        scaleChecks {
            controls("Normal")
            dragChecks()
            menus(0) {
                call("setFullscreen", true)
                ready {
                    controls("Workspace fullscreen")
                    fullscreenAdaptation("Workspace fullscreen")
                    canvases = identities(true)
                    menus(0) {
                        call("setFullscreen", false)
                        ready {
                            require(identities(true) == normalCanvases, "Workspace fullscreen exit restores canvases")
                            canvases = normalCanvases
                            swap()
                        }
                    }
                }
            }
        }
    }

    private fun scaled(value: WorkspaceStyle, scale: Float): WorkspaceStyle = WorkspaceStyle(
        value.backgroundStart, value.backgroundMiddle, value.backgroundEnd,
        value.portraitRailDp, value.landscapeRailDp, value.maxRailFraction, value.railRight,
        value.cardMode, scale, value.backgroundUri, value.aspectRatio, value.wallpaperBackground,
    )

    @Throws(Exception::class)
    private fun scaleChecks(next: Step) {
        val originalStyle = draft().snapshot().style
        val originalPrimary = call("primary")
        val side = window(baseline!!.cards[1].focusedWindowId)
        val trace = ScaleTrace()
        call("applyStyle", scaled(originalStyle, .6f))
        require(field(activity, "resizing") != true, "Display scale does not start an app resize")
        same("Scale 60 percent")
        later(80) {
            call("applyStyle", scaled(originalStyle, .8f))
            require(field(activity, "resizing") != true, "Retargeted scale does not start an app resize")
            same("Scale 80 percent")
            later(80) {
                call("applyStyle", scaled(originalStyle, 1f))
                require(field(activity, "resizing") != true, "Scale 100 percent does not start an app resize")
                ready {
                    trace.finish()
                    same("Scale animation")
                    val lifecycle = Step {
                        call("select", side)
                        later(60) {
                            lifecycleCall("onPause")
                            lifecycleCall("onStop")
                            require(field(activity, "animating") != true, "Backgrounding stops frame callbacks")
                            for (w in windows()) {
                                for (name in arrayOf("x", "y", "width", "height", "sweep", "tilt")) {
                                    val motion = field(w, name) as StageMotion
                                    require(
                                        motion.value == motion.target,
                                        "Backgrounding settles $name for ${field(w, "windowId")}",
                                    )
                                }
                            }
                            lifecycleCall("onResume")
                            same("Background and resume")
                            call("select", originalPrimary)
                            ready(next)
                        }
                    }
                    if (originalStyle.primaryScale == 1f) {
                        lifecycle.run()
                    } else {
                        call("applyStyle", originalStyle)
                        ready(lifecycle)
                    }
                }
            }
        }
    }

    private inner class ScaleTrace : ViewTreeObserver.OnPreDrawListener {
        private val primary = slots().primary()
        private val start = SystemClock.uptimeMillis()
        private val samples = JSONArray()
        private val positions = ArrayList<FloatArray>()
        private val before: FloatArray
        private var error: String? = null

        init {
            before = rect(windowByRuntimeId(primary) as View)
            activity.window.decorView.viewTreeObserver.addOnPreDrawListener(this)
        }

        private fun windowByRuntimeId(id: Int): Any {
            for (w in windows()) if (field(w, "id") as Int == id) return w
            throw IOException("Missing scaled window")
        }

        fun rect(w: View): FloatArray {
            val p = floatArrayOf(0f, 0f, w.width.toFloat(), w.height.toFloat())
            w.matrix.mapPoints(p)
            return p
        }

        override fun onPreDraw(): Boolean {
            try {
                val w = windowByRuntimeId(primary)
                val p = rect(w as View)
                positions.add(p)
                val cover = field(w, "cover") as View
                val covered = cover.visibility == View.VISIBLE && cover.alpha > .001f
                if (covered) error = "Loading cover flashed during display scale"
                val expectedResource = field(w, "display").toString() + ":" +
                    System.identityHashCode(field(w, "activeSurface"))
                if (resources!![field(w, "windowId") as String] != expectedResource) {
                    error = "Scale replaced live resource"
                }
                val x = (field(w, "x") as StageMotion).value.toFloat()
                val y = (field(w, "y") as StageMotion).value.toFloat()
                val expected = floatArrayOf(
                    x, y,
                    x + (field(w, "width") as StageMotion).value.toFloat(),
                    y + (field(w, "height") as StageMotion).value.toFloat(),
                )
                for (i in 0..3) if (abs(p[i] - expected[i]) > 1) error = "Scaled pane escaped animated bounds"
                samples.put(
                    JSONObject().put("ms", SystemClock.uptimeMillis() - start)
                        .put("bounds", JSONArray(p)).put("covered", covered),
                )
            } catch (e: Exception) {
                error = e.toString()
            }
            return true
        }

        @Throws(Exception::class)
        fun finish() {
            activity.window.decorView.viewTreeObserver.removeOnPreDrawListener(this)
            result.put("scaleFrames", samples)
            require(error == null, "Scale retains live frames and aligned bounds: $error")
            var minWidth = Float.MAX_VALUE
            var maxWidth = 0f
            var previous = before[2] - before[0]
            var maxStep = 0f
            var intermediate = 0
            for (p in positions) {
                val width = p[2] - p[0]
                minWidth = min(minWidth, width)
                maxWidth = max(maxWidth, width)
                maxStep = max(maxStep, abs(width - previous))
                previous = width
            }
            val distance = maxWidth - minWidth
            require(distance > 10, "Scale changed the actual displayed width")
            for (p in positions) {
                val width = p[2] - p[0]
                if (width > minWidth + 1 && width < maxWidth - 1) intermediate++
            }
            require(
                intermediate >= 3 && maxStep / distance < .55f,
                "Rapid scale retargeting remains continuous: intermediate=$intermediate maxFraction=${maxStep / distance}",
            )
        }
    }

    @Throws(Exception::class)
    private fun dragChecks() {
        val divider = field(activity, "splitDivider") as cn.paperfly.workbench.stage.SplitDividerState
        val config = divider.configuration.value!!
        val horizontal = config.horizontal
        val before = draft().snapshot()
        val card = before.cards[0]
        for (boundary in 0 until card.apps.size - 1) {
            val member = window(card.apps[boundary].id) as View
            val bounds = handleCenter(boundary)!!
            var x = bounds.centerX().toFloat()
            var y = bounds.centerY().toFloat()
            val scale = if (horizontal) member.scaleX else member.scaleY
            val down = SystemClock.uptimeMillis()
            for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE)) {
                if (action == MotionEvent.ACTION_MOVE) {
                    if (horizontal) x += WorkbenchUi.dp(activity, 24f) else y += WorkbenchUi.dp(activity, 24f)
                }
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                activity.dispatchTouchEvent(event)
                event.recycle()
            }
            require(
                divider.dragging() && abs((if (horizontal) member.scaleX else member.scaleY) - scale) > .001f,
                "Divider $boundary drag changes live pane before release",
            )
            require(field(activity, "activeDialog") == null, "Dragging does not open actions")
            same("Drag preview")
            val cancel = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, x, y, 0)
            cancel.source = InputDevice.SOURCE_TOUCHSCREEN
            activity.dispatchTouchEvent(cancel)
            cancel.recycle()
            require(!divider.dragging() && draft().snapshot() == before, "Canceled drag restores proportions without a menu")
        }
    }

    @Throws(Exception::class)
    private fun swap() {
        val originalPrimary = call("primary")
        val side = window(baseline!!.cards[1].focusedWindowId)
        call("select", side)
        later(800) {
            controls("Side promoted")
            same("Main/side swap")
            call("select", originalPrimary)
            later(800) {
                controls("Split restored")
                same("Swap back")
                call("pickApp")
                later(400) {
                    val panel = field(activity, "appPanel") as AppPanel
                    require(panel.isShowing, "pickApp opens picker")
                    panel.dismiss()
                    later(400) {
                        same("Picker dismissal")
                        closeMiddle()
                    }
                }
            }
        }
    }

    private fun lifecycleCall(name: String) {
        val method = android.app.Activity::class.java.getDeclaredMethod(name)
        method.isAccessible = true
        method.invoke(activity)
    }

    private fun click(view: View) {
        val p = IntArray(2)
        view.getLocationOnScreen(p)
        val down = SystemClock.uptimeMillis()
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action,
                p[0] + view.width / 2f, p[1] + view.height / 2f, 0,
            )
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            activity.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Throws(Exception::class)
    private fun closeMiddle() {
        val card = baseline!!.cards[0]
        val id = card.apps[1].id
        // Explicitly keep a different member focused: close must bind to the clicked window.
        val focus = window(card.apps[2].id)
        call("select", focus)
        later(600) {
            closeAndCheck(id, "middle") {
                val remaining = draft().snapshot().cards[0]
                require(
                    remaining.id == card.id &&
                        remaining.apps == listOf(card.apps[0], card.apps[2]),
                    "Middle close preserves group ID and remaining order",
                )
                require(remaining.focusedWindowId == card.apps[2].id, "Closing unfocused member keeps current focus")
                require(
                    abs(remaining.weights[0] / remaining.weights[1] - card.weights[0] / card.weights[2]) < .0001f,
                    "Remaining relative proportions preserved",
                )
                result.put("phase", "two-remaining")
                save()
                later(1800) {
                    closeAndCheck(card.apps[2].id, "focused") {
                        require(
                            draft().snapshot().cards[0].focusedWindowId == card.apps[0].id,
                            "Focused close selects surviving member",
                        )
                        require(
                            draft().snapshot().cards[0].weights == listOf(1f),
                            "Last member fills its card",
                        )
                        result.put("phase", "one-remaining")
                        save()
                        later(1500) {
                            closeAndCheck(card.apps[0].id, "last") {
                                require(
                                    draft().snapshot().cards[0].id == baseline!!.cards[1].id,
                                    "Last member close promotes next side card",
                                )
                                stress()
                            }
                        }
                    }
                }
            }
        }
    }

    @Throws(Exception::class)
    private fun closeAndCheck(id: String, label: String, next: Step) {
        val removed = window(id)!!
        val display = field(removed, "display") as Int
        val count = windows().size
        val manager = activity.getSystemService(DisplayManager::class.java)
        require(manager.getDisplay(display) != null, "$label owns a live display before close")
        val card = slots().card(field(removed, "id") as Int)!!
        val split = card.apps.size > 1
        if (split) {
            var index = 0
            while (card.apps[index].id != id) index++
            clickHandle(min(index, card.apps.size - 2))
        } else {
            @Suppress("UNCHECKED_CAST")
            val tiles = field(field(activity, "dock")!!, "tiles") as Map<String, View>
            tiles["window:" + field(removed, "id")]!!.performContextClick()
        }
        later(350) {
            val dialog = field(activity, "activeDialog") as WorkbenchDialog
            require(dialog.isShowing, "$label opens window-specific menu")
            val closeLabel = if (split) "关闭 " + field(removed, "name") + " 窗口" else "关闭此窗口"
            require(dialog.bodyText().contains(closeLabel), "$label menu offers its close action")
            val trace = CloseTrace(id, label)
            require(dialog.clickBodyLabel(closeLabel), "$label close action is clickable")
            later(300) {
                require(window(id) == null && windows().size == count - 1, "$label touch closes only its bound member")
                require(!dialog.isShowing, "$label dismisses actions before closing")
                ready {
                    later(500) {
                        trace.finish()
                        require(manager.getDisplay(display) == null, "$label releases only the closed display")
                        val now = identities(false)
                        val sizes = identities(true)
                        for (kept in now.keys) {
                            require(now.getValue(kept) == resources!!.getValue(kept), "$label survivor keeps display and Surface: $kept")
                        }
                        for (w in windows()) {
                            if ((field(w, "bufferEdge") as Int) <= 0) continue
                            val pixels = android.graphics.Point()
                            manager.getDisplay(field(w, "display") as Int).getRealSize(pixels)
                            val texture = field(w, "texture") as View
                            val edge = field(w, "bufferEdge") as Int
                            require(
                                pixels.x == edge && pixels.y == edge &&
                                    texture.width == edge && texture.height == edge,
                                "$label stable display and consumer buffer: ${field(w, "windowId")}",
                            )
                            require(
                                field(w, "requestedCanvas") == null,
                                "$label resized content frame committed: ${field(w, "windowId")}",
                            )
                        }
                        for (sideCard in baseline!!.cards.subList(1, baseline!!.cards.size)) {
                            for (app in sideCard.apps) {
                                require(
                                    sizes.getValue(app.id) == canvases!!.getValue(app.id),
                                    "$label side canvas unchanged: ${app.id}",
                                )
                            }
                        }
                        controls(label)
                        next.run()
                    }
                }
            }
        }
    }

    @Throws(Exception::class)
    private fun restore() {
        val base = original ?: return
        val keep = HashSet<String>()
        for (card in base.cards) for (app in card.apps) keep.add(app.id)
        for (w in windows()) if (!keep.contains(field(w, "windowId"))) call("remove", w)
        for (card in base.cards) for (app in card.apps) if (window(app.id) == null) call("addTarget", app)
        draft().replace(base)
        call("groupChanged")
    }

    @Throws(Exception::class)
    private fun stress() {
        for (card in baseline!!.cards) for (app in card.apps) if (window(app.id) == null) call("addTarget", app)
        draft().replace(baseline!!)
        call("groupChanged")
        ready {
            later(500) {
                resources = identities(false)
                canvases = identities(true)
                call("setFullscreen", true)
                later(800) {
                    val first = baseline!!.cards[0].apps[1].id
                    val second = baseline!!.cards[0].apps[2].id
                    val trace = CloseTrace(first, "rapidFullscreen")
                    trace.exclude(second)
                    call("remove", window(first))
                    later(80) {
                        require(field(activity, "animating") == true, "Second close arrives while first reflow is moving")
                        call("remove", window(second))
                        ready {
                            later(500) {
                                trace.finish()
                                require(
                                    draft().snapshot().cards[0].apps.size == 1,
                                    "Rapid fullscreen close retains only intended survivor",
                                )
                                call("setFullscreen", false)
                                restore()
                                ready {
                                    controls("Restored")
                                    require(
                                        draft().snapshot() == original,
                                        "Original draft restored with IDs, order, focus and ratios",
                                    )
                                    result.put("phase", "complete")
                                    save()
                                    File(activity.filesDir, "window-close-validation-baseline.json").delete()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Observe the frames actually submitted for drawing, including the resize callback. */
    private inner class CloseTrace(closed: String, private val label: String) : ViewTreeObserver.OnPreDrawListener {
        private val excluded = HashSet<String>()
        private val start = SystemClock.uptimeMillis()
        private val samples = JSONArray()
        private val before = LinkedHashMap<String, FloatArray>()
        private val positions = LinkedHashMap<String, MutableList<FloatArray>>()
        private var error: String? = null

        init {
            excluded.add(closed)
            for (w in windows()) {
                if (closed == field(w, "windowId")) continue
                val id = field(w, "windowId") as String
                before[id] = rect(w as View)
                positions[id] = ArrayList()
            }
            activity.window.decorView.viewTreeObserver.addOnPreDrawListener(this)
        }

        fun exclude(id: String) {
            excluded.add(id)
            positions.remove(id)
            before.remove(id)
        }

        fun rect(w: View): FloatArray {
            val p = floatArrayOf(0f, 0f, w.width.toFloat(), w.height.toFloat())
            w.matrix.mapPoints(p)
            return p
        }

        override fun onPreDraw(): Boolean {
            try {
                val frame = JSONObject().put("ms", SystemClock.uptimeMillis() - start)
                for (w in windows()) {
                    val id = field(w, "windowId") as String
                    if (excluded.contains(id)) continue
                    val cover = field(w, "cover") as View
                    val p = rect(w as View)
                    positions.getValue(id).add(p)
                    if (abs((field(w, "tilt") as StageMotion).value) < .001) {
                        val x = ((field(w, "x") as StageMotion).value + (field(w, "sweep") as StageMotion).value).toFloat()
                        val y = (field(w, "y") as StageMotion).value.toFloat()
                        val expected = floatArrayOf(
                            x, y,
                            x + (field(w, "width") as StageMotion).value.toFloat(),
                            y + (field(w, "height") as StageMotion).value.toFloat(),
                        )
                        for (i in 0..3) if (abs(p[i] - expected[i]) > 1) error = "Transformed pane escaped its animated bounds: $id"
                    }
                    val covered = cover.visibility == View.VISIBLE && cover.alpha > .001f
                    if (covered) error = "Loading cover flashed on $id"
                    val expectedResource = field(w, "display").toString() + ":" +
                        System.identityHashCode(field(w, "activeSurface"))
                    if (resources!![id] != expectedResource) error = "Live resource replaced: $id"
                    frame.put(id, JSONObject().put("bounds", JSONArray(p)).put("covered", covered))
                }
                samples.put(frame)
            } catch (e: Exception) {
                error = e.toString()
            }
            return true
        }

        @Throws(Exception::class)
        fun finish() {
            activity.window.decorView.viewTreeObserver.removeOnPreDrawListener(this)
            result.put("${label}Frames", samples)
            require(error == null, "$label retains live frames without loading cover: $error")
            var moved = false
            for (id in positions.keys) {
                val frames = positions.getValue(id)
                if (frames.isEmpty()) continue
                val first = before.getValue(id)
                val last = frames[frames.size - 1]
                var axis = 0
                for (i in 1..3) if (abs(last[i] - first[i]) > abs(last[axis] - first[axis])) axis = i
                val distance = abs(last[axis] - first[axis])
                if (distance < 10) continue
                moved = true
                var previous = first[axis]
                var maxStep = 0f
                var intermediate = 0
                for (p in frames) {
                    maxStep = max(maxStep, abs(p[axis] - previous))
                    previous = p[axis]
                    if (abs(p[axis] - first[axis]) > 1 && abs(p[axis] - last[axis]) > 1) intermediate++
                }
                require(
                    intermediate >= 3 && maxStep / distance < .55f,
                    "$label moves continuously: $id intermediate=$intermediate maxFraction=${maxStep / distance}",
                )
            }
            require(moved, "$label observed a survivor filling the vacated area")
        }
    }

    private fun fail(e: Exception) {
        try {
            result.put("phase", "failed").put("error", e.toString())
            restore()
            save()
        } catch (ignored: Exception) {
        }
    }

    @Throws(Exception::class)
    private fun save() {
        result.put("checks", checks)
        FileOutputStream(File(activity.filesDir, "window-close-validation-result.json")).use {
            it.write(result.toString(2).toByteArray(StandardCharsets.UTF_8))
        }
    }

    companion object {
        @JvmStatic
        fun attach(activity: ComponentActivity) {
            val arm = File(activity.filesDir, "window-close-validation-pending")
            if (arm.isFile && arm.delete()) {
                val test = WindowCloseValidation(activity)
                test.ready { test.start() }
            }
        }
    }
}
