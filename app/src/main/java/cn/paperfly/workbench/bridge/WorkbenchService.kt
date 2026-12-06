package cn.paperfly.workbench.bridge

import android.content.ComponentName
import android.content.Context
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.RemoteException
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import cn.paperfly.workbench.IWorkbenchService
import cn.paperfly.workbench.live.LiveWindowEngine
import cn.paperfly.workbench.live.RecentTaskAccess
import cn.paperfly.workbench.live.TaskTransactionBridge
import cn.paperfly.workbench.stage.StageEngine
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.Arrays
import java.util.concurrent.TimeUnit

/** Hosts real windows in the privileged helper process. */
open class WorkbenchService(
    private val ownerUid: Int,
    serviceContext: Context,
    legacyWindows: Boolean,
) : IWorkbenchService.Stub() {
    private val stageEngine: StageEngine? = if (legacyWindows) StageEngine() else null
    private val recentTasks = RecentTaskAccess(serviceContext, ownerUid)
    private val liveEngine = LiveWindowEngine(serviceContext, recentTasks, ownerUid / 100000)

    @Volatile
    private var session: IBinder? = null
    private var sessionDeath: IBinder.DeathRecipient? = null

    @Synchronized
    fun recoverLocal() {
        stageEngine?.recover()
    }

    @Synchronized
    fun cleanupLocal() {
        liveEngine.close()
        stageEngine?.cleanup()
        detachSession()
    }

    private fun detachSession() {
        val active = session
        val death = sessionDeath
        if (active != null && death != null) {
            try {
                active.unlinkToDeath(death, 0)
            } catch (ignored: Exception) {
            }
        }
        session = null
        sessionDeath = null
    }

    @Throws(RemoteException::class)
    private fun attachSession(token: IBinder?) {
        if (token == null) throw SecurityException("Missing stage session")
        if (token == session) return
        if (session != null) cleanupLocal()
        val death = IBinder.DeathRecipient {
            synchronized(this@WorkbenchService) {
                if (session === token) cleanupLocal()
            }
        }
        token.linkToDeath(death, 0)
        sessionDeath = death
        session = token
    }

    private fun checkCaller() {
        if (Binder.getCallingUid() != ownerUid) {
            throw SecurityException("Only the Workbench application may call this service.")
        }
    }

    private fun matchesSession(token: IBinder?): Boolean = token != null && token == session

    override fun recentApplications(): Bundle {
        synchronized(this) {
            checkCaller()
            val identity = Binder.clearCallingIdentity()
            try {
                return recentTasks.applications()
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    @Throws(RemoteException::class)
    override fun openLiveWindow(
        component: String,
        surface: Surface,
        width: Int,
        height: Int,
        density: Int,
        hostTask: Int,
        token: IBinder?,
    ): Bundle = synchronized(this) {
        checkCaller()
        attachSession(token)
        val identity = Binder.clearCallingIdentity()
        try {
            liveEngine.open(component, surface, width, height, density, hostTask)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    @Throws(RemoteException::class)
    override fun openLiveInstance(
        windowId: String,
        component: String,
        surface: Surface,
        width: Int,
        height: Int,
        density: Int,
        hostTask: Int,
        token: IBinder?,
    ): Bundle = synchronized(this) {
        checkCaller()
        attachSession(token)
        val identity = Binder.clearCallingIdentity()
        try {
            liveEngine.openInstance(windowId, component, surface, width, height, density, hostTask)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    @Throws(RemoteException::class)
    override fun openLiveInstanceWithBuffer(
        windowId: String,
        component: String,
        surface: Surface,
        width: Int,
        height: Int,
        density: Int,
        hostTask: Int,
        bufferEdge: Int,
        token: IBinder?,
    ): Bundle = synchronized(this) {
        checkCaller()
        attachSession(token)
        val identity = Binder.clearCallingIdentity()
        try {
            liveEngine.openInstance(windowId, component, surface, width, height, density, hostTask, bufferEdge)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    override fun rebindInstanceSurface(windowId: String, surface: Surface, token: IBinder?): Bundle {
        synchronized(this) {
            checkCaller()
            if (!matchesSession(token)) throw SecurityException("工作台会话已结束")
            val identity = Binder.clearCallingIdentity()
            return try {
                liveEngine.rebind(windowId, surface)
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    override fun liveTouch(displayId: Int, event: MotionEvent?, token: IBinder?) {
        checkCaller()
        if (!matchesSession(token)) {
            event?.recycle()
            return
        }
        val identity = Binder.clearCallingIdentity()
        try {
            if (event != null) liveEngine.touch(displayId, event)
        } finally {
            event?.recycle()
            Binder.restoreCallingIdentity(identity)
        }
    }

    override fun liveKeyEvent(displayId: Int, event: KeyEvent?, token: IBinder?) {
        checkCaller()
        if (!matchesSession(token) || event == null) return
        val identity = Binder.clearCallingIdentity()
        try {
            liveEngine.keyEvent(displayId, event)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    override fun liveKey(displayId: Int, keyCode: Int, token: IBinder?) {
        checkCaller()
        if (!matchesSession(token)) return
        val identity = Binder.clearCallingIdentity()
        try {
            liveEngine.key(displayId, keyCode)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    override fun backLiveWindow(displayId: Int, token: IBinder?): Bundle {
        synchronized(this) {
            checkCaller()
            if (!matchesSession(token)) throw SecurityException("工作台会话已结束")
            val identity = Binder.clearCallingIdentity()
            return try {
                Bundle().apply { putBoolean("success", liveEngine.key(displayId, KeyEvent.KEYCODE_BACK)) }
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    override fun focusLiveWindow(displayId: Int, token: IBinder?) {
        checkCaller()
        if (!matchesSession(token)) return
        val identity = Binder.clearCallingIdentity()
        try {
            liveEngine.focus(displayId)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    override fun recoverLiveWindowFrame(displayId: Int, token: IBinder?): Boolean {
        synchronized(this) {
            checkCaller()
            if (!matchesSession(token)) return false
            val identity = Binder.clearCallingIdentity()
            return try {
                liveEngine.recoverFirstFrame(displayId)
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    override fun closeLiveStage(token: IBinder?): String {
        synchronized(this) {
            checkCaller()
            if (!matchesSession(token)) return "会话已结束"
            val identity = Binder.clearCallingIdentity()
            return try {
                val result = liveEngine.close()
                detachSession()
                result
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    override fun liveMemory(token: IBinder?): Bundle {
        checkCaller()
        if (token == null || (session != null && token != session)) return Bundle()
        val identity = Binder.clearCallingIdentity()
        return try {
            liveEngine.memory()
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    override fun resizeLiveStage(width: Int, height: Int, density: Int, token: IBinder?): Bundle {
        synchronized(this) {
            checkCaller()
            if (!matchesSession(token)) throw SecurityException("工作台会话已结束")
            val identity = Binder.clearCallingIdentity()
            return try {
                liveEngine.resize(width, height, density)
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    override fun rebindLiveSurface(component: String, surface: Surface, token: IBinder?): Bundle {
        synchronized(this) {
            checkCaller()
            if (!matchesSession(token)) throw SecurityException("工作台会话已结束")
            val identity = Binder.clearCallingIdentity()
            return try {
                liveEngine.rebind(component, surface)
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    override fun resizeLiveWindow(
        displayId: Int,
        width: Int,
        height: Int,
        density: Int,
        token: IBinder?,
    ): Bundle = resizeLiveWindow(displayId, width, height, density, token, false)

    override fun resizeLiveWindowForFullscreen(
        displayId: Int,
        width: Int,
        height: Int,
        density: Int,
        token: IBinder?,
    ): Bundle = resizeLiveWindow(displayId, width, height, density, token, true)

    private fun resizeLiveWindow(
        displayId: Int,
        width: Int,
        height: Int,
        density: Int,
        token: IBinder?,
        fullscreen: Boolean,
    ): Bundle = synchronized(this) {
        checkCaller()
        if (!matchesSession(token)) throw SecurityException("工作台会话已结束")
        val identity = Binder.clearCallingIdentity()
        try {
            liveEngine.resizeOne(displayId, width, height, density, fullscreen)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    override fun liveActivityLayout(displayId: Int, token: IBinder?): Bundle {
        synchronized(this) {
            checkCaller()
            if (!matchesSession(token)) return Bundle()
            val identity = Binder.clearCallingIdentity()
            return try {
                liveEngine.activityLayout(displayId)
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    override fun closeLiveWindow(displayId: Int, token: IBinder?): String {
        synchronized(this) {
            checkCaller()
            if (!matchesSession(token)) return "会话已结束"
            val identity = Binder.clearCallingIdentity()
            return try {
                liveEngine.remove(displayId)
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    override fun setLiveWindowsActive(displayIds: IntArray?, active: Boolean, token: IBinder?): Bundle {
        synchronized(this) {
            checkCaller()
            if (!matchesSession(token)) throw SecurityException("工作台会话已结束")
            val identity = Binder.clearCallingIdentity()
            return try {
                liveEngine.setLiveWindowsActive(displayIds?.clone(), active)
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    override fun setLiveStagePresented(presented: Boolean, token: IBinder?): Bundle {
        synchronized(this) {
            checkCaller()
            if (token == null || (session != null && token != session)) {
                throw SecurityException("工作台会话已结束")
            }
            if (session == null) {
                return Bundle().apply {
                    putBoolean("success", true)
                    putIntArray("failedDisplays", IntArray(0))
                }
            }
            val identity = Binder.clearCallingIdentity()
            return try {
                liveEngine.setStagePresented(presented)
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    override fun reconcileLiveStage(snapshotOnly: Boolean, token: IBinder?): Bundle {
        synchronized(this) {
            checkCaller()
            if (token == null || (session != null && token != session)) {
                throw SecurityException("工作台会话已结束")
            }
            if (session == null) {
                return Bundle().apply {
                    putBoolean("success", true)
                    putIntArray("reclaimedDisplays", IntArray(0))
                    putIntArray("failedDisplays", IntArray(0))
                }
            }
            val identity = Binder.clearCallingIdentity()
            return try {
                liveEngine.reconcileStage(snapshotOnly)
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    @Throws(RemoteException::class)
    override fun switchStage(
        components: Array<String>,
        index: Int,
        bounds: IntArray,
        hostTask: Int,
        token: IBinder?,
        stableSwitching: Boolean,
    ): Bundle = synchronized(this) {
        checkCaller()
        val engine = stageEngine
        if (engine == null) {
            return Bundle().apply {
                putBoolean("success", false)
                putString("detail", LIVE_ONLY)
            }
        }
        attachSession(token)
        engine.switchTo(components, index, bounds, hostTask, stableSwitching)
    }

    override fun endStage(hostTask: Int, returnToHost: Boolean): String {
        synchronized(this) {
            checkCaller()
            val engine = stageEngine ?: return LIVE_ONLY
            val result = engine.end(hostTask, returnToHost)
            detachSession()
            return result
        }
    }

    override fun diagnostics(): String {
        synchronized(this) {
            checkCaller()
            val out = StringBuilder()
            out.append("设备：").append(android.os.Build.MANUFACTURER).append(" / ").append(android.os.Build.MODEL)
                .append("\nAndroid ").append(android.os.Build.VERSION.RELEASE)
                .append(" · API ").append(android.os.Build.VERSION.SDK_INT)
                .append("\n服务 UID：").append(android.os.Process.myUid())
                .append("\n\n本次仅查询，没有修改系统设置。\n")
            out.append("当前窗口后端：独立��拟显示器 → 本地 Surface。\n")
                .append("主次切换只移动画面，不改变应用分辨率，不修改系统动画倍率。\n")
            append(out, "系统声明的副屏 Activity 能力", run("/system/bin/pm", "has-feature", "android.software.activities_on_secondary_displays"))
            append(out, "屏幕尺寸", run("/system/bin/wm", "size"))
            append(out, "屏幕密度", run("/system/bin/wm", "density"))
            out.append("\n兼容性以应用实际进入窗口、触控和输入法正常为准。")
                .append("不需要开启自由窗口或强制调整大小；不支持的应用会提示移除。\n")
            return out.toString()
        }
    }

    override fun launch(components: Array<String>?, bounds: IntArray?): String {
        synchronized(this) {
            checkCaller()
            if (stageEngine == null) return LIVE_ONLY
            val invalid = validate(components, bounds)
            if (invalid != null) return "未执行：$invalid"
            components!!
            bounds!!
            // Copy caller-owned data even for in-process tests.
            val targets = components.clone()
            val rectangles = bounds.clone()
            val out = StringBuilder("已请求系统以自由窗口打开应用。以下为系统回报，画面仍需实机确认。\n")
            val currentUser = run("/system/bin/am", "get-current-user")
            val user = parseNonnegativeInt(currentUser.output.trim())
            if (!currentUser.ok() || user < 0) {
                return "未执行：无法确定当前 Android 用户，避免操作到其他用户的任务。\n" + currentUser.describe()
            }
            val placements = ArrayList<Placement>()
            val deadline = SystemClock.elapsedRealtime() + 65000
            for (i in targets.indices) {
                if (SystemClock.elapsedRealtime() > deadline) {
                    out.append("\n已停止：本次操作超过时间预算，剩余应用未启动。\n")
                    break
                }
                val target = targets[i]
                val requested = rectangles.copyOfRange(i * 4, i * 4 + 4)
                out.append("\n").append(i + 1).append(". ").append(target).append("\n")
                val started = run(
                    "/system/bin/am", "start", "-W", "--user", user.toString(), "--display", "0",
                    "--windowingMode", "5", "-a", "android.intent.action.MAIN",
                    "-c", "android.intent.category.LAUNCHER", "-n", target, "-f", "0x10000000",
                )
                out.append("启动：").append(started.describe()).append("\n")
                if (!started.ok()) continue

                var task = awaitSettledTask(target, user)
                if (task == null) {
                    out.append("启动后未能稳定、唯一地识别当前用户的目标任务；没有调整其他任务。窗口模式未验证。\n")
                    continue
                }
                if (normalize(target) != task.component) {
                    out.append("启动页已跳转，匹配到当前用户唯一的同包任务：").append(task.component).append("\n")
                }
                if (!task.freeform && isHonor()) {
                    out.append("荣耀窗口适配：").append(TaskTransactionBridge.requestFreeform(task, user)).append("\n")
                    val converted = awaitSettledTask(target, user)
                    if (converted == null || converted.id != task.id) {
                        out.append("转换后任务已变化或无法核验；跳过布局。\n")
                        continue
                    }
                    task = converted
                }
                if (!task.freeform) {
                    out.append("系统未报告该任务处于 freeform；跳过调整。可能被厂商策略改为全屏或其他模式。\n")
                    continue
                }
                val resized = run(
                    "/system/bin/am", "task", "resize", task.id.toString(),
                    requested[0].toString(), requested[1].toString(),
                    requested[2].toString(), requested[3].toString(),
                )
                out.append("布局请求：").append(resized.describe()).append("\n")
                placements.add(Placement(target, task.component, task.id, requested))
            }
            // Verify after launching every app: a later launch may have hidden an earlier window.
            if (placements.isNotEmpty()) {
                SystemClock.sleep(450) // Let OEM window transitions finish before reporting bounds.
                out.append("\n最终系统状态：\n")
                val finalList = run("/system/bin/am", "stack", "list")
                for (placement in placements) {
                    val actual = if (finalList.ok()) {
                        findTask(finalList.output, placement.resolvedComponent, user)
                    } else {
                        null
                    }
                    out.append(placement.component).append("：")
                    when {
                        actual == null || actual.id != placement.taskId -> out.append("任务状态无法验证。\n")
                        !actual.freeform -> out.append("已不在 freeform 模式。\n")
                        else -> {
                            out.append("系统报告 freeform，")
                                .append(if (actual.visible) "所在任务组可见" else "所在任务组不可见或可见性未知")
                                .append("；")
                            val boundsValue = actual.bounds
                            if (boundsValue != null && boundsValue.contentEquals(placement.bounds)) {
                                out.append("坐标与请求一致")
                            } else if (boundsValue != null) {
                                out.append("系统采用坐标 ").append(Arrays.toString(boundsValue)).append("，与请求不同")
                            } else {
                                out.append("坐标无法验证")
                            }
                            out.append("。\n")
                        }
                    }
                }
            }
            out.append("\n该结果不保证窗口未被遮挡，也不代表 vivo 级工作台已实现。")
                .append("如仍全屏，请保留诊断结果；本应用不会自动更改开发者设置。\n")
            return out.toString()
        }
    }

    override fun destroy() {
        checkCaller()
        stopLocal()
    }

    fun stopLocal() {
        val identity = Binder.clearCallingIdentity()
        try {
            cleanupLocal()
        } finally {
            Binder.restoreCallingIdentity(identity)
            System.exit(0)
        }
    }

    class TaskRecord(
        @JvmField val id: Int,
        @JvmField val component: String,
        @JvmField val freeform: Boolean,
        @JvmField val visible: Boolean,
        @JvmField val bounds: IntArray?,
    )

    class CommandResult(
        @JvmField val exit: Int,
        @JvmField val output: String,
        @JvmField val error: String?,
    ) {
        fun ok(): Boolean = exit == 0 && error == null && !output.contains("Error:") &&
            !output.contains("Exception") && !output.contains("Permission Denial")

        fun describe(): String {
            var message = output.trim()
            if (message.length > 3000) message = message.substring(0, 3000) + "\n[已截断]"
            return (error ?: ("退出码 " + exit)) + if (message.isEmpty()) "（无文本输出）" else "\n$message"
        }
    }

    private class Placement(
        @JvmField val component: String,
        @JvmField val resolvedComponent: String,
        @JvmField val taskId: Int,
        @JvmField val bounds: IntArray,
    )

    private class OutputCollector(private val stream: InputStream) : Runnable {
        private val bytes = ByteArrayOutputStream()
        private var truncated = false

        override fun run() {
            val buffer = ByteArray(4096)
            try {
                while (true) {
                    val read = stream.read(buffer)
                    if (read == -1) break
                    synchronized(this) {
                        val keep = minOf(read, OUTPUT_LIMIT - bytes.size())
                        if (keep > 0) bytes.write(buffer, 0, keep)
                        if (keep < read) truncated = true
                    }
                }
            } catch (ignored: IOException) {
            }
        }

        @Synchronized
        fun text(): String =
            String(bytes.toByteArray(), StandardCharsets.UTF_8) + if (truncated) "\n[输出超过 64 KiB，已截断]" else ""
    }

    companion object {
        private const val OUTPUT_LIMIT = 65536
        private const val COMMAND_TIMEOUT_SECONDS = 8L
        private const val LIVE_ONLY = "当前连接仅支持实时窗口工作台。"
        private val COMPONENT = Regex(
            "[A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)*/" +
                "\\.?[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)*",
        )
        private val ROOT = Regex("^\\s*(?:RootTask|Stack) id=(\\d+).*?displayId=(\\d+).*$")
        private val TASK = Regex("^\\s*taskId=(\\d+):\\s+(\\S+)(.*)$")
        private val USER = Regex("\\buserId=(\\d+)\\b")
        private val RECT = Regex("\\bbounds=\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]")
        private val FREEFORM = Regex("\\bmWindowingMode=freeform\\b")
        private val VISIBLE = Regex("\\bvisible=true\\b")

        @JvmStatic
        fun validate(components: Array<String>?, bounds: IntArray?): String? {
            if (components == null || components.isEmpty() || components.size > 3) {
                return "一次只能启动 1–3 个应用。"
            }
            if (bounds == null || bounds.size != components.size * 4) return "窗口坐标数量不正确。"
            val seen = HashSet<String>()
            for (i in components.indices) {
                val component = components[i]
                if (component.length > 512 || !COMPONENT.matches(component)) return "应用组件名称无效。"
                val normalized = normalize(component) ?: return "应用组件无效或重复。"
                if (!seen.add(normalized)) return "应用组件无效或重复。"
                val l = bounds[i * 4]
                val t = bounds[i * 4 + 1]
                val r = bounds[i * 4 + 2]
                val b = bounds[i * 4 + 3]
                if (l < 0 || t < 0 || r > 20000 || b > 20000 || r <= l || b <= t ||
                    r - l < 80 || b - t < 80
                ) {
                    return "窗口坐标超出允许范围，或窗口太小。"
                }
            }
            return null
        }

        private fun normalize(text: String): String? =
            ComponentName.unflattenFromString(text)?.flattenToString()

        private fun isHonor(): Boolean = "HONOR".equals(android.os.Build.MANUFACTURER, ignoreCase = true)

        private fun parseNonnegativeInt(value: String): Int {
            val parsed = value.toIntOrNull() ?: return -1
            return if (parsed >= 0) parsed else -1
        }

        /** am start -W can return before a launcher trampoline has opened its real task. */
        private fun awaitSettledTask(component: String, user: Int): TaskRecord? {
            var previous: TaskRecord? = null
            for (delay in intArrayOf(250, 400, 400)) {
                try {
                    Thread.sleep(delay.toLong())
                } catch (exception: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return null
                }
                val listed = run("/system/bin/am", "stack", "list")
                val current = if (listed.ok()) findTaskWithPackageFallback(listed.output, component, user) else null
                if (current != null && previous != null && current.id == previous!!.id &&
                    current.component == previous!!.component && current.freeform == previous!!.freeform
                ) {
                    return current
                }
                previous = current
            }
            return null // Do not resize a still-changing or ambiguous launch result.
        }

        /** Conservative parser of AOSP `am stack list`; unknown OEM formats fail closed. */
        @JvmStatic
        fun findTask(dump: String, component: String, user: Int): TaskRecord? {
            val expected = normalize(component)
            var found: TaskRecord? = null
            for (task in parseTasks(dump, user)) {
                if (task.component != expected) continue
                if (found != null) return null
                found = task
            }
            return found
        }

        @JvmStatic
        fun findTaskWithPackageFallback(dump: String, component: String, user: Int): TaskRecord? {
            val expected = normalize(component) ?: return null
            val packagePrefix = expected.substring(0, expected.indexOf('/') + 1)
            var exact: TaskRecord? = null
            var samePackage: TaskRecord? = null
            var exactCount = 0
            var packageCount = 0
            for (task in parseTasks(dump, user)) {
                if (task.component == expected) {
                    exact = task
                    exactCount++
                }
                if (task.component.startsWith(packagePrefix)) {
                    samePackage = task
                    packageCount++
                }
            }
            if (exactCount == 1) return exact
            if (exactCount > 1) return null
            // Launcher redirects may change the component. Only a unique same-package task is safe.
            return if (packageCount == 1) samePackage else null
        }

        private fun parseTasks(dump: String, user: Int): List<TaskRecord> {
            val records = ArrayList<TaskRecord>()
            if (dump.contains("[输出超过")) return records
            var display = -1
            var freeform = false
            for (line in dump.split(Regex("\\r?\\n"))) {
                val root = ROOT.matchEntire(line)
                if (root != null) {
                    display = parseNonnegativeInt(root.groupValues[2])
                    freeform = false
                    continue
                }
                if (line.trim().startsWith("configuration=")) {
                    freeform = FREEFORM.containsMatchIn(line)
                    continue
                }
                val task = TASK.matchEntire(line)
                if (task == null || display != 0) continue
                val taskComponent = normalize(task.groupValues[2]) ?: continue
                val rest = task.groupValues[3]
                val taskUser = USER.find(rest) ?: continue
                if (parseNonnegativeInt(taskUser.groupValues[1]) != user) continue
                val id = parseNonnegativeInt(task.groupValues[1])
                if (id < 0) continue
                var rect: IntArray? = null
                val coordinates = RECT.find(rest)
                if (coordinates != null) {
                    rect = intArrayOf(
                        coordinates.groupValues[1].toInt(),
                        coordinates.groupValues[2].toInt(),
                        coordinates.groupValues[3].toInt(),
                        coordinates.groupValues[4].toInt(),
                    )
                }
                records.add(TaskRecord(id, taskComponent, freeform, VISIBLE.containsMatchIn(rest), rect))
            }
            return records
        }

        private fun append(out: StringBuilder, label: String, result: CommandResult) {
            out.append("\n").append(label).append("：\n").append(result.describe()).append("\n")
        }

        /** Commands are defined internally; this method is not exposed through Binder. */
        @JvmStatic
        fun run(vararg args: String): CommandResult {
            var process: Process? = null
            var collector: OutputCollector? = null
            var reader: Thread? = null
            return try {
                process = ProcessBuilder(*args).redirectErrorStream(true).start()
                collector = OutputCollector(process.inputStream)
                reader = Thread(collector, "workbench-command-output")
                reader.isDaemon = true
                reader.start()
                val completed = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                if (!completed) process.destroyForcibly()
                reader.join(750)
                val output = collector.text()
                if (!completed) {
                    CommandResult(-1, output, "命令超时，未确认执行结果")
                } else {
                    CommandResult(process.exitValue(), output, null)
                }
            } catch (exception: IOException) {
                CommandResult(-1, "", "命令无法执行：" + exception.message)
            } catch (exception: InterruptedException) {
                Thread.currentThread().interrupt()
                CommandResult(-1, "", "操作已中断，未确认执行结果")
            } finally {
                process?.let {
                    it.destroy()
                    try {
                        it.inputStream.close()
                    } catch (ignored: IOException) {
                    }
                    try {
                        it.outputStream.close()
                    } catch (ignored: IOException) {
                    }
                    try {
                        it.errorStream.close()
                    } catch (ignored: IOException) {
                    }
                }
            }
        }
    }
}
