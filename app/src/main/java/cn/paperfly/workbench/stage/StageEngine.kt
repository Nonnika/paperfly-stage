package cn.paperfly.workbench.stage

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.Rect
import android.hardware.HardwareBuffer
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import cn.paperfly.workbench.bridge.WorkbenchService
import cn.paperfly.workbench.live.LiveTaskCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.InvocationTargetException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/** Called only after WorkbenchService checks the app UID. All task APIs retain system checks. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal class StageEngine {
    private val transitionScale = TransitionScale()
    private var selection: Array<String>? = null
    private var active = -1
    private var host = -1
    private var user = -1
    private var visited: Array<Root?>? = null
    private var requestedBounds: IntArray? = null
    private val prepared = HashMap<Int, Rect>()

    fun switchTo(
        targets: Array<String>,
        index: Int,
        bounds: IntArray,
        hostTask: Int,
        stableSwitching: Boolean,
    ): Bundle {
        val result = Bundle()
        val identity = Binder.clearCallingIdentity()
        val started = SystemClock.elapsedRealtime()
        try {
            requireShell()
            validate(targets, index, bounds)
            val currentUser = currentUser()
            val tasks = LiveTaskCompat.connect()
            if (selection == null || host != hostTask || user != currentUser || !selection!!.contentEquals(targets)) {
                cleanup()
                if (JOURNAL.exists()) throw IllegalStateException("上次窗口未恢复，请重新激活后重试。")
                selection = targets.clone()
                active = -1
                host = hostTask
                user = currentUser
                visited = arrayOfNulls(targets.size)
            }
            var roots = roots(tasks, user)
            var backdrop = byId(roots, hostTask)
            if (backdrop == null || backdrop.component.packageName != "cn.paperfly.workbench") {
                throw IllegalStateException("工作台页面已不在当前显示器，请重新进入。")
            }
            if (stableSwitching) transitionScale.begin()
            val previous = if (active >= 0) revalidate(roots, visited!![active]) else null
            if (previous != null && active != index) {
                val thumb = snapshot(tasks.manager, previous)
                if (thumb != null) {
                    result.putInt("snapshotIndex", active)
                    result.putByteArray("snapshot", thumb)
                }
            }
            var target = match(roots, targets[index])
            val coldLaunch = target == null
            if (coldLaunch) {
                val launch = WorkbenchService.run(
                    "/system/bin/am", "start",
                    "-W", "--user", user.toString(), "--display", "0", "--windowingMode", "5",
                    "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER",
                    "-n", targets[index], "-f", "0x10000000",
                )
                if (!launch.ok()) throw IllegalStateException(launch.describe())
                for (attempt in 0 until 8) {
                    roots = roots(tasks, user)
                    target = match(roots, targets[index])
                    if (target != null) break
                    SystemClock.sleep(100)
                }
                if (target == null) throw IllegalStateException("应用任务尚未就绪，或属于共享任务组。")
            }
            roots = roots(tasks, user)
            target = revalidate(roots, target)
            backdrop = revalidate(roots, backdrop)
            if (target == null || backdrop == null) throw IllegalStateException("任务已变化，请重试。")
            if (!requestedBounds.contentEquals(bounds)) {
                prepared.clear()
                requestedBounds = bounds.clone()
            }
            val needsPlacement = target.mode != 5 || target.bounds != prepared[target.id]
            visited!![index] = target
            // Record exact task/user/component identities before changing managed windows.
            saveJournal()
            if (needsPlacement) {
                val prepare = Transaction()
                prepare.hidden(target, false)
                prepare.front(backdrop)
                prepare.place(target, bounds)
                prepare.front(target)
                prepare.apply()
                // Honor initializes its caption/scale only when the new window is visible.
                // This placement is only for first use or explicit bounds recovery; warm switches never resize.
                SystemClock.sleep(300)
                val resize = WorkbenchService.run(
                    "/system/bin/am", "task", "resize", target.id.toString(),
                    bounds[0].toString(), bounds[1].toString(), bounds[2].toString(), bounds[3].toString(),
                )
                if (!resize.ok()) throw IllegalStateException(resize.describe())
                SystemClock.sleep(200)
            }
            roots = roots(tasks, user)
            target = revalidate(roots, target)
            backdrop = revalidate(roots, backdrop)
            if (target == null || backdrop == null) throw IllegalStateException("应用任务已关闭，请重试。")
            val show = Transaction()
            // Keep prepared tasks at the same bounds underneath the primary. Force-hiding
            // each departing task makes Honor remove/recreate its caption and animate its
            // contents on every return. Normal task occlusion preserves that layout.
            show.hidden(target, false)
            show.front(target)
            show.apply()
            // Reordering alone does not restore Honor's minimized surface. Resume the
            // existing task through the normal recents API, keeping its size and contents.
            val threadClass = Class.forName("android.app.ActivityThread")
            val thread = threadClass.getMethod("currentActivityThread").invoke(null)
            val context = threadClass.getMethod("getSystemContext").invoke(thread) as Context
            @Suppress("DEPRECATION")
            val options = android.app.ActivityOptions::class.java.getMethod(
                "makeCustomTaskAnimation", Context::class.java, Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!, Handler::class.java,
                Class.forName("android.app.ActivityOptions\$OnAnimationStartedListener"),
                Class.forName("android.app.ActivityOptions\$OnAnimationFinishedListener"),
            ).invoke(null, context.createPackageContext("com.android.shell", 0), 0, 0, null, null, null) as android.app.ActivityOptions
            val manager = tasks.manager
            manager.javaClass.getMethod("startActivityFromRecents", Int::class.javaPrimitiveType!!, Bundle::class.java)
                .invoke(manager, target.id, options.toBundle())
            var actual: Root? = null
            for (attempt in 0 until 10) {
                actual = revalidate(roots(tasks, user), target)
                if (actual != null && actual.mode == 5 && actual.visible) break
                SystemClock.sleep(50)
            }
            if (actual == null || actual.mode != 5 || !actual.visible) {
                throw IllegalStateException("系统未确认主窗口可见，可点应用卡片重试。")
            }
            prepared[target.id] = Rect(actual.bounds)
            active = index
            result.putBoolean("success", true)
            result.putInt("active", active)
            result.putInt("taskId", target.id)
            result.putString(
                "detail",
                "主窗口：" + target.component.flattenToShortString() +
                    "\n任务 " + target.id + " · freeform · 可见\n" +
                    (if (needsPlacement) "首次整理窗口" else "保留尺寸切换") +
                    (if (coldLaunch) " · 新建任务" else " · 复用任务"),
            )
        } catch (error: Exception) {
            result.putString("detail", message(error))
            cleanup() // Never leave an invisible app stranded after a partial transaction.
        } catch (error: LinkageError) {
            result.putString("detail", message(error))
            cleanup()
        } finally {
            if (stableSwitching) {
                SystemClock.sleep(250)
                try {
                    transitionScale.restore()
                } catch (error: Exception) {
                    result.putBoolean("success", false)
                    result.putString("detail", "动画倍率恢复失败，请重新激活：" + message(error))
                }
            }
            Binder.restoreCallingIdentity(identity)
        }
        if (result.getBoolean("success")) {
            result.putString(
                "detail",
                result.getString("detail") + "\n切换耗时 " + (SystemClock.elapsedRealtime() - started) + " ms",
            )
        }
        return result
    }

    fun end(hostTask: Int, returnToHost: Boolean): String {
        if (hostTask != host) return "工作台已退出。"
        return restore(returnToHost)
    }

    fun cleanup() {
        restore(false)
    }

    fun recover() {
        val identity = Binder.clearCallingIdentity()
        try {
            requireShell()
            transitionScale.restore()
            if (JOURNAL.exists() && visited == null) {
                val data = JSONObject(String(Files.readAllBytes(JOURNAL.toPath()), StandardCharsets.UTF_8))
                if (bootId() != data.getString("boot")) {
                    Files.delete(JOURNAL.toPath())
                    return
                }
                user = data.getInt("user")
                val tasks = data.getJSONArray("tasks")
                if (tasks.length() > 5) throw IllegalStateException("Invalid stage recovery journal")
                visited = arrayOfNulls<Root>(tasks.length())
                for (i in 0 until tasks.length()) {
                    val task = tasks.getJSONObject(i)
                    val component = ComponentName.unflattenFromString(task.getString("component"))
                        ?: throw IllegalStateException("Invalid task identity")
                    visited!![i] = Root(task.getInt("id"), component, null, 5, false, Rect())
                }
            }
            val report = restore(false)
            if (JOURNAL.exists()) throw IllegalStateException(report)
        } catch (error: Exception) {
            throw IllegalStateException("窗口恢复失败：" + message(error), error)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    private fun restore(returnToHost: Boolean): String {
        val identity = Binder.clearCallingIdentity()
        return try {
            requireShell()
            transitionScale.restore()
            val known = visited ?: return "工作台已退出。"
            // roots() rechecks the recorded user, default display, isolated task and full component.
            val roots = roots(LiveTaskCompat.connect(), user)
            val transaction = Transaction()
            for (entry in known) {
                val actual = revalidate(roots, entry)
                if (actual != null) transaction.park(actual)
            }
            val backdrop = byId(roots, host)
            if (returnToHost && currentUser() == user && backdrop != null &&
                backdrop.component.packageName == "cn.paperfly.workbench"
            ) {
                transaction.front(backdrop)
            }
            transaction.apply()
            Files.deleteIfExists(JOURNAL.toPath())
            selection = null
            visited = null
            active = -1
            prepared.clear()
            requestedBounds = null
            "已退出，应用保留在系统后台。"
        } catch (error: Exception) {
            "窗口恢复未完成，请重新激活：" + message(error)
        } catch (error: LinkageError) {
            "窗口恢复未完成，请重新激活：" + message(error)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    @Throws(Exception::class)
    private fun saveJournal() {
        val tasks = JSONArray()
        val known = visited ?: return
        for (root in known) {
            if (root != null) {
                tasks.put(JSONObject().put("id", root.id).put("component", root.component.flattenToString()))
            }
        }
        val bytes = JSONObject().put("boot", bootId()).put("user", user)
            .put("tasks", tasks).toString().toByteArray(StandardCharsets.UTF_8)
        val temp = File(JOURNAL.path + ".tmp")
        FileOutputStream(temp).use { out ->
            android.system.Os.chmod(temp.path, 384)
            out.write(bytes)
            out.fd.sync()
        }
        android.system.Os.rename(temp.path, JOURNAL.path)
    }

    /** Only the departing, explicitly selected app. No screen-wide capture, disk writes or polling. */
    private fun snapshot(manager: Any, root: Root): ByteArray? {
        var snapshot: Any? = null
        var hardware: Bitmap? = null
        var software: Bitmap? = null
        var small: Bitmap? = null
        return try {
            if (!root.visible) return null
            try {
                val api = Class.forName("android.window.TaskSnapshotManager")
                val instance = api.getMethod("getInstance").invoke(null)
                snapshot = api.getMethod("takeTaskSnapshot", Int::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!)
                    .invoke(instance, root.id, true)
            } catch (olderPlatform: ClassNotFoundException) {
                snapshot = manager.javaClass
                    .getMethod("takeTaskSnapshot", Int::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!)
                    .invoke(manager, root.id, true)
            } catch (olderPlatform: NoSuchMethodException) {
                snapshot = manager.javaClass
                    .getMethod("takeTaskSnapshot", Int::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!)
                    .invoke(manager, root.id, true)
            }
            if (snapshot == null) return null
            val type = snapshot.javaClass
            if (type.getMethod("isRealSnapshot").invoke(snapshot) != true) return null
            try {
                if (type.getMethod("hasProtectedContent").invoke(snapshot) == true) return null
            } catch (ignored: NoSuchMethodException) {
            }
            val top = type.getMethod("getTopActivityComponent").invoke(snapshot) as ComponentName?
            if (top == null || top.packageName != root.component.packageName) return null
            try {
                hardware = type.getMethod("wrapToBitmap").invoke(snapshot) as Bitmap?
            } catch (olderPlatform: NoSuchMethodException) {
                val buffer = type.getMethod("getHardwareBuffer").invoke(snapshot) as HardwareBuffer?
                    ?: return null
                hardware = Bitmap.wrapHardwareBuffer(buffer, type.getMethod("getColorSpace").invoke(snapshot) as ColorSpace?)
            }
            if (hardware == null) return null
            software = hardware.copy(Bitmap.Config.ARGB_8888, false)
            val scale = min(1f, 420f / max(software.width, software.height))
            small = Bitmap.createScaledBitmap(
                software,
                max(1, (software.width * scale).roundToInt()),
                max(1, (software.height * scale).roundToInt()),
                true,
            )
            val encoded = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, 82, encoded)
            if (encoded.size() <= 200000) encoded.toByteArray() else null
        } catch (ignored: ReflectiveOperationException) {
            null // Icon card remains usable if a snapshot is protected or unavailable.
        } catch (ignored: RuntimeException) {
            null
        } catch (ignored: LinkageError) {
            null
        } finally {
            if (small != null && small !== software) small.recycle()
            software?.recycle()
            hardware?.recycle()
            if (snapshot != null) {
                try {
                    snapshot.javaClass.getMethod("closeBuffer").invoke(snapshot)
                } catch (ignored: ReflectiveOperationException) {
                } catch (ignored: RuntimeException) {
                }
            }
        }
    }

    private class Root(
        @JvmField val id: Int,
        @JvmField val component: ComponentName,
        @JvmField val token: Any?,
        @JvmField val mode: Int,
        @JvmField val visible: Boolean,
        @JvmField val bounds: Rect,
    )

    private class Transaction {
        private val type: Class<*> = Class.forName("android.window.WindowContainerTransaction")
        private val token: Class<*> = Class.forName("android.window.WindowContainerToken")
        private val value: Any = type.getConstructor().newInstance()

        fun park(root: Root) {
            hidden(root, false)
            type.getMethod("setWindowingMode", token, Int::class.javaPrimitiveType!!).invoke(value, root.token, 1)
            type.getMethod("setBounds", token, Rect::class.java).invoke(value, root.token, null)
            type.getMethod("reorder", token, Boolean::class.javaPrimitiveType!!).invoke(value, root.token, false)
        }

        fun front(root: Root) {
            type.getMethod("reorder", token, Boolean::class.javaPrimitiveType!!).invoke(value, root.token, true)
        }

        fun place(root: Root, bounds: IntArray) {
            type.getMethod("setWindowingMode", token, Int::class.javaPrimitiveType!!).invoke(value, root.token, 5)
            type.getMethod("setBounds", token, Rect::class.java)
                .invoke(value, root.token, Rect(bounds[0], bounds[1], bounds[2], bounds[3]))
        }

        fun hidden(root: Root, hidden: Boolean) {
            type.getMethod("setHidden", token, Boolean::class.javaPrimitiveType!!).invoke(value, root.token, hidden)
        }

        fun apply() {
            val organizer = Class.forName("android.window.WindowOrganizer")
            organizer.getMethod("applyTransaction", type)
                .invoke(organizer.getConstructor().newInstance(), value)
        }
    }

    companion object {
        private val JOURNAL = File("/data/local/tmp/paperfly-workbench-stage.json")

        private fun roots(tasks: LiveTaskCompat, user: Int): List<Root> {
            val result = ArrayList<Root>()
            for (info in tasks.roots()) {
                if (info.displayId != 0 || info.userId != user || info.baseActivity == null || info.token == null) {
                    continue
                }
                val mode = info.windowingMode()
                if (!StageGeometry.isolated(
                        info.id, info.id, info.displayId, info.userId, user,
                        info.activityType(), mode, info.children(),
                    )
                ) {
                    continue
                }
                result.add(Root(info.id, info.baseActivity!!, info.token, mode, info.visible, info.bounds()))
            }
            return result
        }

        private fun byId(roots: List<Root>, id: Int): Root? = roots.firstOrNull { it.id == id }

        private fun revalidate(roots: List<Root>, expected: Root?): Root? {
            if (expected == null) return null
            val actual = byId(roots, expected.id) ?: return null
            return if (actual.component == expected.component) actual else null
        }

        private fun match(roots: List<Root>, target: String): Root? {
            val component = ComponentName.unflattenFromString(target)
            var found: Root? = null
            for (root in roots) {
                if (component == null || root.component.packageName != component.packageName) continue
                if (found != null) throw IllegalStateException("同一应用有多个任务，请先在系统最近任务中整理。")
                found = root
            }
            return found
        }

        @Throws(Exception::class)
        private fun currentUser(): Int =
            WorkbenchService.run("/system/bin/am", "get-current-user").output.trim().toInt()

        @Throws(java.io.IOException::class)
        private fun bootId(): String =
            String(Files.readAllBytes(Paths.get("/proc/sys/kernel/random/boot_id")), StandardCharsets.UTF_8).trim()

        private fun validate(targets: Array<String>?, index: Int, bounds: IntArray) {
            if (targets == null || targets.isEmpty() || targets.size > 5 || index < 0 || index >= targets.size) {
                throw IllegalArgumentException("请选择 1–5 个应用。")
            }
            val packages = HashSet<String>()
            for (target in targets) {
                val invalid = WorkbenchService.validate(arrayOf(target), bounds)
                if (invalid != null) throw IllegalArgumentException(invalid)
                val name = ComponentName.unflattenFromString(target)
                if (name == null || name.packageName == "cn.paperfly.workbench" ||
                    !packages.add(name.packageName)
                ) {
                    throw IllegalArgumentException("每个应用只能选择一次。")
                }
            }
        }

        private fun requireShell() {
            if (android.os.Process.myUid() != 2000 && android.os.Process.myUid() != 0) {
                throw SecurityException("请先完成无线或 USB 激活。")
            }
        }

        private fun message(error: Throwable): String {
            val cause = if (error is InvocationTargetException && error.cause != null) error.cause!! else error
            return cause.message ?: cause.javaClass.simpleName
        }
    }
}
