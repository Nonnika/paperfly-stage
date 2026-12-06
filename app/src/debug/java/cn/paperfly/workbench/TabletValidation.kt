package cn.paperfly.workbench

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import cn.paperfly.workbench.data.WorkspaceCodec
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.stage.CardSession
import cn.paperfly.workbench.stage.DockAutoHide
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

import androidx.activity.ComponentActivity

/** Finite QA armed only by a private debug file. External steps act on the disposable probe only. */
internal class TabletValidation private constructor(private val activity: ComponentActivity) {
    private val main = Handler(Looper.getMainLooper())
    private val dir = File(activity.filesDir, "tablet-validation").apply { mkdirs() }
    private var result = JSONObject()
    private var checks = JSONArray()
    private var baseline: WorkspaceDefinition? = null
    private var before: Map<Int, String>? = null
    private val deadline = SystemClock.uptimeMillis() + 600000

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

    private fun probes(): List<Any> = windows().filter { PROBE == field(it, "component") }

    private fun draft(): WorkspaceDraft = field(activity, "draft") as WorkspaceDraft

    private fun slots(): CardSession = field(activity, "slots") as CardSession

    private fun id(w: Any): Int = field(w, "id") as Int

    fun interface Step {
        @Throws(Exception::class)
        fun run()
    }

    fun interface Condition {
        @Throws(Exception::class)
        fun ready(): Boolean
    }

    private fun later(delay: Long, action: Step) {
        main.postDelayed({
            try {
                if (SystemClock.uptimeMillis() > deadline) throw IOException("QA timeout")
                action.run()
            } catch (error: Exception) {
                fail(error)
            }
        }, delay)
    }

    private fun until(condition: Condition, next: Step) {
        later(300) { if (condition.ready()) next.run() else until(condition, next) }
    }

    private fun waitReady(next: Step) {
        until({
            if (field(activity, "started") != true || field(activity, "resizing") == true) return@until false
            for (w in windows()) {
                if (field(w, "ready") != true || field(w, "frames") as Int == 0) return@until false
            }
            true
        }, next)
    }

    @Throws(Exception::class)
    private fun start() {
        baseline = draft().snapshot()
        write("baseline.json", WorkspaceCodec().encode(WorkspaceLibrary(baseline!!, emptyList())))
        phase("running")
        before = identities(false)
        val count = windows().size
        call("updateOptions", baseline!!.options.pin(PROBE, true).autoHide(true))
        require(windows().size == count, "Pinning does not launch an application")
        later(3300) {
            require(!(field(activity, "dockShown") as Boolean), "Dock auto-hides")
            same("Dock auto-hide preserves canvases and surfaces", false)
            (field(activity, "dockVisibility") as DockAutoHide).reveal()
            later(300) {
                require(field(activity, "dockShown") as Boolean, "Dock can be revealed")
                same("Dock reveal preserves canvases and surfaces", false)
                addProbe(0)
            }
        }
    }

    @Throws(Exception::class)
    private fun addProbe(count: Int) {
        if (count == 3) {
            require(probes().size == 3, "Three independent probe windows opened")
            before = identities(false)
            val probe = probes()[0]
            call("select", probe)
            gestures(probe)
            return
        }
        call("addTarget", if (count == 0) AppTarget(PROBE) else AppTarget(UUID.randomUUID().toString(), PROBE))
        waitReady { addProbe(count + 1) }
    }

    @Throws(Exception::class)
    private fun gestures(probe: Any) {
        later(600) {
            val initial = slots().primary()
            swipe(4, -230f, 0f)
            later(600) {
                require(slots().primary() != initial, "Four-finger swipe switches window through host input")
                swipe(5, 230f, 0f)
                later(600) {
                    require(slots().primary() == initial, "Five-finger reverse swipe returns to window")
                    swipe(4, 0f, -230f)
                    later(600) {
                        require(slots().primary() == initial, "Four-finger upward gesture leaves workspace unchanged")
                        same("Touch gestures preserve canvases and surfaces", false)
                        call("select", probe)
                        persist(probe)
                    }
                }
            }
        }
    }

    private fun swipe(n: Int, dx: Float, dy: Float) {
        val down = SystemClock.uptimeMillis()
        val density = activity.resources.displayMetrics.density
        val props = Array(n) {
            MotionEvent.PointerProperties().apply {
                id = it
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        }
        val coords = Array(n) {
            MotionEvent.PointerCoords().apply {
                x = 1100f + it * 65
                y = 900f + (it % 2) * 80
                pressure = 1f
                size = .1f
            }
        }
        send(down, MotionEvent.ACTION_DOWN, 1, props, coords)
        for (i in 1 until n) send(down, MotionEvent.ACTION_POINTER_DOWN or (i shl 8), i + 1, props, coords)
        for (step in 0 until 5) {
            for (c in coords) {
                c.x += dx * density / 5
                c.y += dy * density / 5
            }
            send(down, MotionEvent.ACTION_MOVE, n, props, coords)
        }
        for (i in n - 1 downTo 1) send(down, MotionEvent.ACTION_POINTER_UP or (i shl 8), i + 1, props, coords)
        send(down, MotionEvent.ACTION_UP, 1, props, coords)
    }

    private fun send(
        down: Long,
        action: Int,
        count: Int,
        props: Array<MotionEvent.PointerProperties>,
        coords: Array<MotionEvent.PointerCoords>,
    ) {
        val e = MotionEvent.obtain(
            down, SystemClock.uptimeMillis(), action, count, props, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        activity.dispatchTouchEvent(e)
        e.recycle()
    }

    @Throws(Exception::class)
    private fun persist(probe: Any) {
        val legacyId = field(probe, "windowId") as String
        call("updateOptions", draft().snapshot().options.minimized(legacyId, true))
        require(
            draft().snapshot().options.minimizedWindows.contains(legacyId),
            "Legacy minimized identity remains persistent compatibility data",
        )
        same("Legacy identity write preserves live resources", false)
        result.put("minimizedId", legacyId)
        result.put("probeIds", JSONArray(probeIds()))
        phase("restart-ready")
        call("returnHome")
    }

    @Throws(Exception::class)
    private fun resumed() {
        require(
            draft().snapshot().options.pinnedApps.contains(PROBE) &&
                draft().snapshot().options.dockAutoHide,
            "Dock preferences survive process restart",
        )
        val minimized = result.getString("minimizedId")
        var restored: Any? = null
        for (w in probes()) if (minimized == field(w, "windowId")) restored = w
        require(restored != null, "Legacy identity still resolves to its configured window")
        require((restored as View).alpha > 0, "Legacy minimized identity does not hide the runtime window")
        require(
            JSONArray(probeIds()).toString() == result.getJSONArray("probeIds").toString(),
            "All window identities survive process restart",
        )
        call("select", restored)
        before = identities(true)
        phase("package-disable-ready")
        waitUnavailable(false)
    }

    @Throws(Exception::class)
    private fun probeIds(): List<String> = probes().map { field(it, "windowId") as String }

    private fun waitUnavailable(uninstall: Boolean) {
        until({
            for (w in probes()) {
                if (field(w, "failed") != true || field(w, "ready") == true) return@until false
            }
            probes().size == 3
        }, {
            require(
                probes().size == 3,
                if (uninstall) "Uninstall retains all configured instances" else "Disabled package retains all configured instances",
            )
            same("Unavailable probe leaves other windows intact", true)
            phase(if (uninstall) "package-install-ready" else "package-enable-ready")
            waitReady {
                require(
                    JSONArray(probeIds()).toString() == result.getJSONArray("probeIds").toString(),
                    "Available package recovers original stable window identities",
                )
                same("Recovery leaves other canvases and surfaces intact", true)
                if (uninstall) {
                    restore()
                    later(1000) { phase("complete") }
                } else {
                    phase("package-uninstall-ready")
                    waitUnavailable(true)
                }
            }
        })
    }

    @Throws(Exception::class)
    private fun identities(originalsOnly: Boolean): Map<Int, String> {
        val ids = LinkedHashMap<Int, String>()
        for (w in windows()) {
            if (originalsOnly && PROBE == field(w, "component")) continue
            ids[id(w)] = field(w, "display").toString() + ":" +
                System.identityHashCode(field(w, "activeSurface")) + ":" +
                field(w, "canvasWidth") + "x" + field(w, "canvasHeight")
        }
        return ids
    }

    @Throws(Exception::class)
    private fun same(message: String, originalsOnly: Boolean) {
        require(before == identities(originalsOnly), message)
    }

    @Throws(Exception::class)
    private fun require(value: Boolean, message: String) {
        if (!value) throw IOException(message)
        checks.put(message)
        save()
    }

    @Throws(Exception::class)
    private fun restore() {
        val base = baseline ?: return
        for (w in probes()) call("remove", w)
        draft().replace(base)
        call("groupChanged")
    }

    private fun fail(error: Exception) {
        try {
            result.put("error", error.toString())
            restore()
            phase("failed")
        } catch (restoration: Exception) {
            android.util.Log.e("TabletValidation", "Restore failed", restoration)
        }
    }

    @Throws(Exception::class)
    private fun phase(value: String) {
        result.put("phase", value)
        save()
    }

    @Throws(Exception::class)
    private fun save() {
        result.put("checks", checks)
        write("result.json", result.toString(2))
    }

    @Throws(IOException::class)
    private fun write(name: String, value: String) {
        FileOutputStream(File(dir, name)).use { it.write(value.toByteArray(StandardCharsets.UTF_8)) }
    }

    companion object {
        private const val PROBE = "cn.paperfly.workbench.probe/cn.paperfly.workbench.probe.ProbeActivity"

        @Throws(IOException::class)
        private fun read(file: File): String =
            String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).trim()

        @JvmStatic
        fun attach(activity: ComponentActivity) {
            val arm = File(activity.filesDir, "tablet-validation-pending")
            if (!arm.isFile) return
            try {
                val mode = read(arm)
                if (!arm.delete()) return
                val qa = TabletValidation(activity)
                if (mode == "resume" || mode == "restore") {
                    qa.baseline = WorkspaceCodec().decode(read(File(qa.dir, "baseline.json"))).current
                    qa.result = JSONObject(read(File(qa.dir, "result.json")))
                    qa.checks = qa.result.getJSONArray("checks")
                }
                qa.waitReady {
                    if (mode == "restore") {
                        qa.restore()
                        qa.phase("restored")
                    } else if (mode == "resume") {
                        qa.resumed()
                    } else {
                        qa.start()
                    }
                }
            } catch (error: Exception) {
                android.util.Log.e("TabletValidation", "Cannot start", error)
            }
        }
    }
}
