package cn.paperfly.workbench

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.stage.CardSession
import cn.paperfly.workbench.stage.PaneLayout
import cn.paperfly.workbench.stage.StageDock
import cn.paperfly.workbench.stage.StageLayout
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/** Private, finite split-layout regression using the current scene, restored through its draft. */
internal class SplitValidation private constructor(private val activity: ComponentActivity) {
    private val main = Handler(Looper.getMainLooper())
    private val checks = JSONArray()
    private val result = JSONObject()
    private var baseline: WorkspaceDefinition? = null
    private var deadline = SystemClock.uptimeMillis() + 300000
    private var resources: Map<Int, String>? = null
    private var canvases: Map<Int, String>? = null
    private var down = 0L
    private var endX = 0f
    private var endY = 0f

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
            } catch (error: Exception) {
                fail(error)
            }
        }, delay)
    }

    private fun ready(next: Step) {
        later(350) {
            if (SystemClock.uptimeMillis() > deadline) throw IOException("Timed out")
            if (field(activity, "started") != true || field(activity, "resizing") == true ||
                field(activity, "animating") == true || field(activity, "splitPreview") != null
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
    private fun require(value: Boolean, message: String) {
        if (!value) throw IOException(message)
        checks.put(message)
        save()
    }

    @Throws(Exception::class)
    private fun identities(canvas: Boolean): Map<Int, String> {
        val map = LinkedHashMap<Int, String>()
        for (w in windows()) {
            map[field(w, "id") as Int] = if (canvas) {
                field(w, "canvasWidth").toString() + "x" + field(w, "canvasHeight") + "@" + field(w, "canvasDensity")
            } else {
                field(w, "display").toString() + ":" + System.identityHashCode(field(w, "activeSurface"))
            }
        }
        return map
    }

    private fun current(): WorkspaceCard = slots().card(slots().primary())!!

    private fun dock(): StageDock = field(activity, "dock") as StageDock

    private fun divider(): cn.paperfly.workbench.stage.SplitDividerState =
        field(activity, "splitDivider") as cn.paperfly.workbench.stage.SplitDividerState

    @Suppress("UNCHECKED_CAST")
    private fun handleCount(): Int {
        val config = divider().configuration.value ?: return 0
        return (config.weights.size - 1).coerceAtLeast(0)
    }

    @Throws(Exception::class)
    private fun start() {
        baseline = draft().snapshot()
        result.put("phase", "running")
        if (baseline!!.cards[0].apps.size < 2) {
            // The user's current primary may be a single app; promote the real multi-member card
            // so the split exercise uses the live scene. The captured baseline is restored at the end.
            var split: WorkspaceCard? = null
            for (card in baseline!!.cards) {
                if (card.apps.size > 1) {
                    split = card
                    break
                }
            }
            require(split != null, "Existing split scene available")
            var dbId = -1
            for (w in windows()) {
                if (split!!.apps[0].id == field(w, "windowId")) {
                    dbId = field(w, "id") as Int
                    break
                }
            }
            require(dbId >= 0, "Split window live in scene")
            @Suppress("UNCHECKED_CAST")
            val tiles = field(dock(), "tiles") as Map<String, View>
            val tile = tiles["window:$dbId"]
            require(tile != null, "Split card tile visible in Dock")
            tile!!.performClick()
            ready { begin() }
            return
        }
        begin()
    }

    @Throws(Exception::class)
    private fun begin() {
        resources = identities(false)
        checkFill()
        require(handleCount() == current().apps.size - 1, "One handle for every adjacent pair")
        later(600) { boundary(0) }
    }

    @Throws(Exception::class)
    private fun rectangles(): Map<String, FloatArray> {
        val values = LinkedHashMap<String, FloatArray>()
        for (target in windows()) {
            val v = target as View
            values[field(target, "windowId") as String] = floatArrayOf(
                v.translationX, v.translationY,
                (field(target, "canvasWidth") as Int) * v.scaleX,
                (field(target, "canvasHeight") as Int) * v.scaleY,
            )
        }
        return values
    }

    private fun close(a: FloatArray, b: FloatArray): Boolean {
        for (i in a.indices) if (abs(a[i] - b[i]) > 3) return false
        return true
    }

    @Throws(Exception::class)
    private fun noCover() {
        for (w in windows()) {
            val cover = field(w, "cover") as View
            require(
                cover.visibility != View.VISIBLE || cover.alpha < .05f,
                "Live edit does not cover a ready window",
            )
        }
    }

    @Throws(Exception::class)
    private fun boundary(index: Int) {
        if (index >= current().apps.size - 1) {
            cancelCheck()
            return
        }
        val before = current()
        canvases = identities(true)
        val rects = rectangles()
        drag(index, .05f, false)
        require(divider().dragging(), "Divider $index owns pointer stream")
        require(current().weights == before.weights, "Live preview leaves persisted draft unchanged")
        require(resources == identities(false), "Live preview retains all displays and Surfaces")
        val moved = rectangles()
        for (i in before.apps.indices) {
            val id = before.apps[i].id
            val changed = !close(rects.getValue(id), moved.getValue(id))
            require(
                changed == (i == index || i == index + 1),
                "Divider $index changes only adjacent window $i before release",
            )
        }
        noCover()
        result.put("phase", "dragging-$index")
        save()
        later(1800) {
            val trace = ReleaseTrace(index)
            finishDrag(false)
            noCover()
            ready {
                trace.finish()
                val after = current()
                require(after.weights != before.weights, "Release commits pair weights")
                require(resources == identities(false), "Commit preserves live resources")
                val resized = identities(true)
                for (w in windows()) {
                    val windowId = field(w, "windowId") as String
                    if (windowId != before.apps[index].id && windowId != before.apps[index + 1].id) {
                        val id = field(w, "id") as Int
                        require(canvases!!.getValue(id) == resized.getValue(id), "Other window canvas unchanged after pair resize")
                    }
                }
                noCover()
                checkFill()
                boundary(index + 1)
            }
        }
    }

    @Throws(Exception::class)
    private fun cancelCheck() {
        val before = current()
        val rects = rectangles()
        drag(current().apps.size - 2, -.04f, true)
        require(before.weights == current().weights, "Cancellation preserves all ratios")
        ready {
            val after = rectangles()
            for (id in rects.keys) require(close(rects.getValue(id), after.getValue(id)), "Cancellation restores live window bounds")
            var side: Any? = null
            for (w in windows()) {
                if (!slots().primaryCard(field(w, "id") as Int)) {
                    side = w
                    break
                }
            }
            if (side != null) {
                slots().mergeIntoPrimary(field(side, "id") as Int, true)
                // Merging produces independent windows; this check covers the split divider, so
                // ask for the split layout explicitly instead of relying on the merge.
                slots().freeform(field(side, "id") as Int, false)
                call("groupChanged")
                ready {
                    require(handleCount() == current().apps.size - 1, "Newly merged member adds its adjacent handle")
                    val last = current().apps.size - 2
                    val joined = current()
                    drag(last, -.03f, false)
                    require(divider().dragging(), "New last divider accepts drag")
                    finishDrag(false)
                    ready {
                        require(joined.weights != current().weights, "New last divider commits independently")
                        presentationChecks()
                    }
                }
            } else {
                presentationChecks()
            }
        }
    }

    @Throws(Exception::class)
    private fun presentationChecks() {
        draft().replace(baseline!!)
        call("groupChanged")
        ready {
            canvases = identities(true)
            call("setFullscreen", true)
            ready {
                fullscreenAdaptation("Workspace fullscreen")
                call("setFullscreen", false)
                ready {
                    same("Workspace fullscreen exit")
                    swap()
                }
            }
        }
    }

    @Throws(Exception::class)
    private fun sameResources(label: String) {
        require(resources == identities(false), "$label preserves displays and Surfaces")
    }

    @Throws(Exception::class)
    private fun sameCanvases(label: String) {
        require(canvases == identities(true), "$label preserves canvases")
    }

    @Throws(Exception::class)
    private fun same(label: String) {
        sameResources(label)
        sameCanvases(label)
    }

    @Throws(Exception::class)
    private fun fullscreenAdaptation(label: String) {
        sameResources(label)
        val now = identities(true)
        for (w in windows()) {
            val id = field(w, "id") as Int
            val primary = slots().primaryCard(id)
            require(
                primary != (canvases!!.getValue(id) == now.getValue(id)),
                (if (primary) "$label adapts primary canvas" else "$label preserves side canvas") + " " +
                    field(w, "windowId"),
            )
        }
    }

    @Throws(Exception::class)
    private fun checkFill() {
        val layout = call("layout") as StageLayout
        for (w in windows()) {
            if (!slots().primaryCard(field(w, "id") as Int)) continue
            val pane = call("memberBounds", w, layout.target(0, 0f)) as StageLayout.Bounds
            val shown = call("windowTarget", w) as StageLayout.Bounds
            require(
                shown.width() * shown.height() / (pane.width() * pane.height()) > .985f,
                "Normal split pane fills at least 98.5% of allocation",
            )
        }
    }

    @Throws(Exception::class)
    private fun event(action: Int, x: Float, y: Float) {
        val scene = field(activity, "scene") as View
        val pos = IntArray(2)
        scene.getLocationOnScreen(pos)
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x + pos[0], y + pos[1], 0)
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        activity.dispatchTouchEvent(e)
        e.recycle()
    }

    @Throws(Exception::class)
    private fun drag(index: Int, delta: Float, cancel: Boolean) {
        val divider = divider()
        val b = field(divider, "bounds") as StageLayout.Bounds
        val horizontal = field(divider, "horizontal") as Boolean
        val gap = field(divider, "gap") as Float
        val available = (if (horizontal) b.width() else b.height()) - gap * (current().apps.size - 1)
        val start = PaneLayout.divider(b, current().weights, index, horizontal, gap)
        val end = start + available * delta
        val x = if (horizontal) start else (b.left + b.right) / 2
        val y = if (horizontal) (b.top + b.bottom) / 2 else start
        endX = if (horizontal) end else x
        endY = if (horizontal) y else end
        down = SystemClock.uptimeMillis()
        event(MotionEvent.ACTION_DOWN, x, y)
        event(MotionEvent.ACTION_MOVE, endX, endY)
        require(divider.dragging(), "Adjacent divider owns pointer stream")
        if (cancel) finishDrag(true)
    }

    @Throws(Exception::class)
    private fun finishDrag(cancel: Boolean) {
        event(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, endX, endY)
    }

    private inner class ReleaseTrace(private val boundary: Int) : ViewTreeObserver.OnPreDrawListener {
        private val samples = JSONArray()
        private var sawPending = false
        private var error: String? = null

        init {
            activity.window.decorView.viewTreeObserver.addOnPreDrawListener(this)
        }

        override fun onPreDraw(): Boolean {
            try {
                var pending = field(activity, "resizing") == true
                val preview = field(activity, "splitPreview") != null
                val frameWindows = JSONArray()
                for (w in windows()) {
                    pending = pending || field(w, "requestedCanvas") != null
                    val cover = field(w, "cover") as View
                    if (cover.visibility == View.VISIBLE && cover.alpha > .05f) {
                        error = "Loading cover flashed after divider release"
                    }
                    frameWindows.put(
                        JSONObject().put("id", field(w, "windowId") as String)
                            .put("scaleX", (w as View).scaleX)
                            .put("scaleY", w.scaleY)
                            .put("canvas", field(w, "canvasWidth").toString() + "x" + field(w, "canvasHeight"))
                            .put("requested", field(w, "requestedCanvas") != null),
                    )
                }
                sawPending = sawPending || pending
                if (pending && !preview) error = "Divider preview cleared before canvas frames were ready"
                samples.put(JSONObject().put("pending", pending).put("preview", preview).put("windows", frameWindows))
            } catch (e: Exception) {
                error = e.toString()
            }
            return true
        }

        @Throws(Exception::class)
        fun finish() {
            activity.window.decorView.viewTreeObserver.removeOnPreDrawListener(this)
            result.put("releaseFrames$boundary", samples)
            require(sawPending, "Release $boundary exercised an actual asynchronous canvas commit")
            require(error == null, "Release $boundary keeps preview until matching frames: $error")
        }
    }

    @Throws(Exception::class)
    private fun swap() {
        val original = call("primary")
        var side: Any? = null
        for (w in windows()) {
            if (!slots().primaryCard(field(w, "id") as Int)) {
                side = w
                break
            }
        }
        if (side == null) {
            finish()
            return
        }
        call("select", side)
        later(800) {
            same("Main/side swap")
            call("select", original)
            later(800) {
                same("Swap back")
                call("editGroup")
                later(350) {
                    (field(activity, "activeDialog") as android.app.Dialog).dismiss()
                    later(350) {
                        same("Split panel dismissal")
                        finish()
                    }
                }
            }
        }
    }

    @Throws(Exception::class)
    private fun finish() {
        restore()
        ready {
            require(
                draft().snapshot().cards[0].weights == baseline!!.cards[0].weights,
                "Original ratios restored",
            )
            result.put("phase", "complete")
            save()
        }
    }

    @Throws(Exception::class)
    private fun restore() {
        baseline?.let {
            draft().replace(it)
            call("groupChanged")
        }
    }

    private fun fail(error: Exception) {
        try {
            result.put("phase", "failed").put("error", error.toString())
            restore()
            save()
        } catch (ignored: Exception) {
        }
    }

    @Throws(Exception::class)
    private fun save() {
        result.put("checks", checks)
        FileOutputStream(File(activity.filesDir, "split-validation-result.json")).use {
            it.write(result.toString(2).toByteArray(StandardCharsets.UTF_8))
        }
    }

    companion object {
        @JvmStatic
        fun attach(activity: ComponentActivity) {
            val arm = File(activity.filesDir, "split-validation-pending")
            if (arm.isFile && arm.delete()) {
                val test = SplitValidation(activity)
                test.ready { test.start() }
            }
        }
    }
}
