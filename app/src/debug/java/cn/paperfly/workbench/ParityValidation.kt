package cn.paperfly.workbench

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.TextureView
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.stage.CardSession
import cn.paperfly.workbench.stage.DockModel
import cn.paperfly.workbench.stage.DockPopover
import cn.paperfly.workbench.stage.StageDock
import cn.paperfly.workbench.stage.StageLayout
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONObject

import androidx.activity.ComponentActivity

/** Finite, private-file-armed debug QA. No exported receiver, RPC or production implementation. */
internal class ParityValidation private constructor(private val activity: ComponentActivity) {
    private val main = Handler(Looper.getMainLooper())
    private val dir = File(activity.filesDir, "parity-validation").apply { mkdirs() }
    private val result = JSONObject()
    private val checks = JSONArray()
    private var baseline: WorkspaceDefinition? = null
    private var first: Any? = null
    private var second: Any? = null
    private var before: Map<Int, String>? = null
    private var deadline = 0L
    private var interactive = false

    private fun field(target: Any, name: String): Any? {
        val f = target.javaClass.getDeclaredField(name)
        f.isAccessible = true
        return f.get(target)
    }

    private fun call(name: String, vararg arguments: Any?): Any? {
        for (m in ComponentActivity::class.java.declaredMethods) {
            if (m.name == name && m.parameterCount == arguments.size) {
                m.isAccessible = true
                return m.invoke(activity, *arguments)
            }
        }
        throw NoSuchMethodException(name)
    }

    @Suppress("UNCHECKED_CAST")
    private fun windows(): List<Any> = ArrayList(field(activity, "windows") as List<Any>)

    private fun draft(): WorkspaceDraft = field(activity, "draft") as WorkspaceDraft

    private fun slots(): CardSession = field(activity, "slots") as CardSession

    private fun id(w: Any): Int = field(w, "id") as Int

    fun interface Step {
        @Throws(Exception::class)
        fun run()
    }

    private fun later(ms: Long, action: Step) {
        main.postDelayed({
            try {
                action.run()
            } catch (error: Exception) {
                fail(error)
            }
        }, ms)
    }

    private fun waitReady(next: Step) {
        later(250) {
            if (SystemClock.uptimeMillis() > deadline) throw IOException("Timed out waiting for live windows")
            if (field(activity, "started") != true || field(activity, "resizing") == true) {
                waitReady(next)
                return@later
            }
            for (w in windows()) {
                if (field(w, "ready") != true || field(w, "frames") as Int == 0) {
                    waitReady(next)
                    return@later
                }
            }
            next.run()
        }
    }

    @Throws(Exception::class)
    private fun start() {
        baseline = draft().snapshot()
        result.put("phase", "running").put("started", System.currentTimeMillis())
        save()
        call("addApp", PROBE)
        waitReady {
            for (w in windows()) if (PROBE == field(w, "component")) first = w
            require(first != null, "First probe opened")
            call("select", first)
            call("newInstance", first)
            waitReady {
                for (w in windows()) {
                    if (PROBE == field(w, "component") && w !== first) second = w
                }
                require(second != null, "Second probe opened")
                require(field(first!!, "display") != field(second!!, "display"), "Distinct displays for same application")
                picture(first!!, "instance-one")
                picture(second!!, "instance-two")
                result.put("firstDisplay", field(first!!, "display"))
                    .put("secondDisplay", field(second!!, "display"))
                call("select", first)
                slots().mergeIntoPrimary(id(second!!))
                call("groupChanged")
                waitReady { layoutChecks() }
            }
        }
    }

    @Throws(Exception::class)
    private fun layoutChecks() {
        require(slots().card(id(first!!))!!.apps.size == 2, "Grouped instances retain separate identities")
        call("toggleFreeform")
        waitReady {
            call("arrangeGroup", false)
            waitReady {
                before = identities()
                picture(first!!, "tiled-one")
                picture(second!!, "tiled-two")
                if (interactive) {
                    result.put("phase", "interactive")
                    save()
                    deadline = SystemClock.uptimeMillis() + 300000
                    pollFinish()
                    return@waitReady
                }
                call("setFullscreen", true)
                later(900) {
                    same("Workspace fullscreen preserves all displays, canvases and surfaces")
                    val layout = call("layout") as StageLayout
                    require(layout.target(1, 0f).width() > 0, "Workspace fullscreen keeps sidebar geometry")
                    call("setFullscreen", false)
                    later(900) {
                        same("Workspace fullscreen exit preserves surfaces")
                        call("select", first)
                        later(700) {
                            val dock = field(activity, "dock") as StageDock
                            val anchor = dock.tile("window:" + id(first!!)) ?: dock
                            val item = StageDock.Item(
                                id(first!!), PROBE, field(first!!, "name") as String,
                                null, true, DockModel.RUNNING,
                            )
                            call("showDockActions", item, anchor)
                            later(500) {
                                val popover = field(activity, "dockPopover") as DockPopover
                                require(popover.dismiss(), "Dock window actions open in the workbench scene")
                                later(500) {
                                    same("Dock menu dismissal preserves surfaces")
                                    detachCheck()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun pollFinish() {
        later(500) {
            val finish = File(activity.filesDir, "parity-validation-finish")
            if (finish.isFile || SystemClock.uptimeMillis() > deadline) {
                finish.delete()
                result.put("phase", "interactive-restored")
                restore()
                save()
            } else {
                pollFinish()
            }
        }
    }

    @Throws(Exception::class)
    private fun detachCheck() {
        val group = slots().card(id(first!!))!!.id
        require(slots().detach(id(second!!)), "Detach succeeds")
        call("groupChanged")
        waitReady {
            require(slots().card(id(first!!))!!.id == group, "Remaining group keeps stable ID")
            require(slots().card(id(second!!))!!.apps.size == 1, "Detached instance remains independent")
            result.put("phase", "complete").put("completed", System.currentTimeMillis())
            restore()
            save()
        }
    }

    @Throws(Exception::class)
    private fun identities(): Map<Int, String> {
        val map = LinkedHashMap<Int, String>()
        for (w in windows()) {
            map[id(w)] = field(w, "display").toString() + ":" +
                System.identityHashCode(field(w, "activeSurface")) + ":" +
                field(w, "canvasWidth") + "x" + field(w, "canvasHeight")
        }
        return map
    }

    @Throws(Exception::class)
    private fun same(message: String) {
        require(before == identities(), message)
    }

    @Throws(Exception::class)
    private fun require(condition: Boolean, message: String) {
        if (!condition) throw IOException(message)
        checks.put(message)
        save()
    }

    @Throws(Exception::class)
    private fun picture(w: Any, name: String) {
        val bitmap = (field(w, "texture") as TextureView).getBitmap() ?: throw IOException("Missing live bitmap")
        try {
            FileOutputStream(File(dir, "$name.png")).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            bitmap.recycle()
        }
    }

    @Throws(Exception::class)
    private fun restore() {
        val base = baseline ?: return
        for (w in windows()) if (PROBE == field(w, "component")) call("remove", w)
        draft().replace(base)
        call("groupChanged")
    }

    private fun fail(error: Exception) {
        try {
            result.put("phase", "failed").put("error", error.toString())
            restore()
            save()
        } catch (restoration: Exception) {
            try {
                result.put("restoreError", restoration.toString())
                save()
            } catch (ignored: Exception) {
            }
        }
    }

    @Throws(Exception::class)
    private fun save() {
        result.put("checks", checks)
        FileOutputStream(File(dir, "result.json")).use {
            it.write(result.toString(2).toByteArray(StandardCharsets.UTF_8))
        }
    }

    companion object {
        private const val PROBE = "cn.paperfly.workbench.probe/cn.paperfly.workbench.probe.ProbeActivity"

        @JvmStatic
        fun attach(activity: ComponentActivity) {
            val arm = File(activity.filesDir, "parity-validation-pending")
            if (!arm.isFile) return
            var mode = ""
            try {
                mode = String(java.nio.file.Files.readAllBytes(arm.toPath()), StandardCharsets.UTF_8).trim()
            } catch (ignored: IOException) {
            }
            if (!arm.delete()) return
            val validation = ParityValidation(activity)
            validation.interactive = "hold" == mode
            validation.deadline = SystemClock.uptimeMillis() + 90000
            validation.waitReady { validation.start() }
        }
    }
}
