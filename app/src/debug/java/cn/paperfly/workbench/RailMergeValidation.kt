package cn.paperfly.workbench

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import cn.paperfly.workbench.data.WorkspaceCodec
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.stage.CardSession
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.StageMotion
import cn.paperfly.workbench.ui.WorkbenchUi
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

import androidx.activity.ComponentActivity

/** Private finite rail-drag regression, restored through the in-app draft after every run. */
internal class RailMergeValidation(private val activity: ComponentActivity) {
    private val main = Handler(Looper.getMainLooper())
    private val checks = JSONArray()
    private val result = JSONObject()
    private val deadline = SystemClock.uptimeMillis() + 180000
    private var original: WorkspaceDefinition? = null
    private var resources: Map<String, String>? = null
    private var side: Any? = null
    private var trace: Trace? = null
    private var down = 0L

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
        later(250) {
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
    private fun require(value: Boolean, message: String) {
        if (!value) throw IOException(message)
        checks.put(message)
        save()
    }

    private fun window(id: String): Any? = windows().firstOrNull { id == field(it, "windowId") }

    private fun identities(): Map<String, String> {
        val values = LinkedHashMap<String, String>()
        for (w in windows()) {
            values[field(w, "windowId") as String] =
                field(w, "display").toString() + ":" + System.identityHashCode(field(w, "activeSurface"))
        }
        return values
    }

    private fun dp(value: Int): Int = WorkbenchUi.dp(activity, value.toFloat())

    @Throws(Exception::class)
    private fun start() {
        val recovery = recovery()
        val recovering = recovery.isFile
        val baseline = if (recovering) {
            WorkspaceCodec().decode(
                String(java.nio.file.Files.readAllBytes(recovery.toPath()), StandardCharsets.UTF_8),
            ).current
        } else {
            draft().snapshot()
        }
        checkRestoreTargets(baseline)
        original = baseline
        if (!recovering) {
            FileOutputStream(recovery).use {
                it.write(
                    WorkspaceCodec().encode(WorkspaceLibrary(original!!, emptyList()))
                        .toByteArray(StandardCharsets.UTF_8),
                )
            }
        }
        for (card in original!!.cards) for (app in card.apps) if (window(app.id) == null) call("addTarget", app)
        restoreAndReady { begin() }
    }

    @Throws(Exception::class)
    private fun checkRestoreTargets(baseline: WorkspaceDefinition) {
        val targetIds = HashSet<String>()
        for (card in baseline.cards) for (app in card.apps) targetIds.add(app.id)
        for (w in windows()) {
            val id = field(w, "windowId") as String
            if (!targetIds.contains(id)) throw IOException("Rail merge recovery baseline omits live window $id")
        }
        for (app in draft().targets()) {
            if (!targetIds.contains(app.id)) {
                throw IOException("Rail merge recovery baseline omits configured window ${app.id}")
            }
        }
    }

    private fun recovery(): File = File(activity.filesDir, "rail-merge-validation-baseline.json")

    @Throws(Exception::class)
    private fun begin() {
        val base = original!!
        require(base.cards.size > 1 && base.cards[1].apps.size == 1, "A single-app side card is available")
        side = window(base.cards[1].focusedWindowId)
        require(side != null, "Original side window is live")
        resources = identities()
        result.put("phase", "running")
        save()
        gesture("merge", false) {
            restoreAndReady {
                gesture("cancel", true) {
                    call("setFullscreen", true)
                    later(800) {
                        gesture("fullscreen-merge", false) {
                            call("setFullscreen", false)
                            later(800) { finish() }
                        }
                    }
                }
            }
        }
    }

    @Throws(Exception::class)
    private fun gesture(label: String, cancel: Boolean, next: Step) {
        val base = original!!
        side = window(base.cards[1].focusedWindowId)
        require(
            side != null && !slots().primaryCard(field(side!!, "id") as Int),
            "$label starts from the side card",
        )
        val before = draft().snapshot()
        val initial = sample(side as View)
        val sideId = field(side!!, "id") as Int
        val sideBounds = call("target", slots().slotOf(sideId)) as StageLayout.Bounds
        val mainBounds = (call("layout") as StageLayout).target(0, 0f)
        val startX = (sideBounds.left + sideBounds.right) / 2
        val startY = (sideBounds.top + sideBounds.bottom) / 2
        val endX = mainBounds.left + mainBounds.width() * .62f
        val endY = maxOf(
            mainBounds.top + dp(40),
            minOf(mainBounds.bottom - dp(40), startY + dp(48)),
        )
        trace = Trace(side as View)
        down = SystemClock.uptimeMillis()
        result.put("phase", label)
        save()
        event(MotionEvent.ACTION_DOWN, startX, startY)
        event(MotionEvent.ACTION_MOVE, startX + dp(24), startY)
        require(SystemClock.uptimeMillis() - down < 250, "$label inward movement arms merge without long-press")
        require(
            field(activity, "railDragArmed") == true && field(activity, "railDragDirect") == true,
            "$label direct drag owns the gesture",
        )
        require(
            field(side!!, "railDragging") == true && (side as View).alpha > .99f,
            "$label lifted card stays opaque",
        )
        later(60) {
            event(MotionEvent.ACTION_MOVE, startX + (endX - startX) * .45f, startY + (endY - startY) * .45f)
            later(60) {
                event(MotionEvent.ACTION_MOVE, startX + (endX - startX) * .75f, startY + (endY - startY) * .75f)
                later(60) {
                    event(MotionEvent.ACTION_MOVE, endX, endY)
                    require(
                        abs((field(side!!, "sweepY") as StageMotion).value - (endY - startY)) < .5f,
                        "$label follows vertical finger movement",
                    )
                    require(abs((side as View).rotationY) < 1, "$label flattens side perspective during approach")
                    later(60) {
                        trace!!.released = true
                        event(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, endX, endY)
                        ready {
                            trace!!.finish(label)
                            require(resources == identities(), "$label preserves displays and Surfaces")
                            require(field(side!!, "railDragging") != true, "$label finishes the lifted state")
                            if (cancel) {
                                require(draft().snapshot() == before, "$label leaves the draft unchanged")
                                val restored = sample(side as View)
                                for (i in 0..3) {
                                    require(abs(initial[i] - restored[i]) < 3, "$label restores display rectangle $i")
                                }
                            } else {
                                require(
                                    draft().snapshot().cards.size == original!!.cards.size - 1,
                                    "$label merges instead of dismissing",
                                )
                                require(
                                    draft().snapshot().cards[0].apps.size ==
                                        original!!.cards[0].apps.size + original!!.cards[1].apps.size,
                                    "$label appends the dragged app to the split",
                                )
                            }
                            next.run()
                        }
                    }
                }
            }
        }
    }

    @Throws(Exception::class)
    private fun event(action: Int, x: Float, y: Float) {
        val scene = field(activity, "scene") as View
        val origin = IntArray(2)
        scene.getLocationOnScreen(origin)
        val e = MotionEvent.obtain(
            down, SystemClock.uptimeMillis(), action, x + origin[0], y + origin[1], 0,
        )
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        activity.dispatchTouchEvent(e)
        e.recycle()
    }

    private fun sample(view: View): FloatArray = floatArrayOf(
        view.translationX, view.translationY,
        (field(view, "canvasWidth") as Int) * view.scaleX,
        (field(view, "canvasHeight") as Int) * view.scaleY,
        view.rotationY, view.alpha,
    )

    private inner class Trace(private val view: View) : ViewTreeObserver.OnPreDrawListener {
        private val samples = JSONArray()
        private var previous: FloatArray? = null
        @JvmField var released = false
        private var checkedRelease = false
        private var error: String? = null

        init {
            activity.window.decorView.viewTreeObserver.addOnPreDrawListener(this)
        }

        override fun onPreDraw(): Boolean {
            try {
                val current = sample(view)
                if (released && !checkedRelease) {
                    checkedRelease = true
                    val prev = previous
                    if (prev == null) {
                        error = "No pre-release frame"
                    } else {
                        val limit = dp(48).toFloat()
                        for (i in 0..3) {
                            if (abs(current[i] - prev[i]) > limit) {
                                error = "Release jumped display geometry $i: ${prev[i]} -> ${current[i]}"
                            }
                        }
                        if (abs(current[4] - prev[4]) > 12) error = "Release jumped perspective"
                        if (abs(current[5] - prev[5]) > .05f) error = "Release flashed card opacity"
                    }
                }
                if (field(view, "railDragging") == true && current[5] < .99f) {
                    error = "Merge drag reused dismissal fade"
                }
                for (w in windows()) {
                    val cover = field(w, "cover") as View
                    if (cover.visibility == View.VISIBLE && cover.alpha > .05f) {
                        error = "Loading cover interrupted live drag"
                    }
                }
                val frame = JSONObject().put("released", released)
                    .put("x", current[0]).put("y", current[1])
                    .put("width", current[2]).put("height", current[3])
                    .put("rotation", current[4]).put("alpha", current[5])
                frame.put("baseY", (field(view, "y") as StageMotion).value)
                    .put("sweepY", (field(view, "sweepY") as StageMotion).value)
                frame.put("resizing", field(activity, "resizing"))
                    .put("requested", field(view, "requestedCanvas") != null)
                samples.put(frame)
                previous = current
            } catch (exception: Exception) {
                if (error == null) error = exception.toString()
            }
            return true
        }

        fun close() {
            activity.window.decorView.viewTreeObserver.removeOnPreDrawListener(this)
            if (trace === this) trace = null
        }

        @Throws(Exception::class)
        fun finish(label: String) {
            close()
            result.put("frames-$label", samples)
            require(checkedRelease, "$label sampled the release frame")
            require(samples.length() > 3, "$label sampled continuous frames")
            require(error == null, "$label continuous handoff: $error")
        }
    }

    @Throws(Exception::class)
    private fun applyOriginal() {
        checkRestoreTargets(original!!)
        draft().replace(original!!)
        call("groupChanged")
    }

    @Throws(Exception::class)
    private fun restoreAndReady(next: Step) {
        applyOriginal()
        ready(next)
    }

    @Throws(Exception::class)
    private fun finish() {
        restoreAndReady {
            require(draft().snapshot() == original, "Original draft and stable card IDs restored")
            result.put("phase", "complete")
            save()
            recovery().delete()
        }
    }

    private fun fail(error: Exception) {
        var restoreError: Exception? = null
        try {
            trace?.close()
            if (original != null) applyOriginal()
        } catch (failure: Exception) {
            restoreError = failure
        }
        try {
            result.put("phase", "failed").put("error", error.toString())
            restoreError?.let { result.put("restoreError", it.toString()) }
            save()
        } catch (ignored: Exception) {
        }
    }

    @Throws(Exception::class)
    private fun save() {
        result.put("checks", checks)
        FileOutputStream(File(activity.filesDir, "rail-merge-validation-result.json")).use {
            it.write(result.toString(2).toByteArray(StandardCharsets.UTF_8))
        }
    }

    companion object {
        @JvmStatic
        fun attach(activity: ComponentActivity) {
            val arm = File(activity.filesDir, "rail-merge-validation-pending")
            if (arm.isFile && arm.delete()) {
                val test = RailMergeValidation(activity)
                test.ready { test.start() }
            }
        }
    }
}
