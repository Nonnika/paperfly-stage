package cn.paperfly.workbench.live

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import cn.paperfly.workbench.bridge.WorkbenchService
import cn.paperfly.workbench.home.AppLaunchEntries
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.stage.InputPolicy
import cn.paperfly.workbench.stage.InstancePolicy
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/** Helper-owned displays feed app-owned Surfaces directly. No screenshots or video encoding. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal class LiveWindowEngine(
    private val context: Context,
    private val recentTasks: RecentTaskAccess,
    private val ownerUser: Int,
) {
    private class Window(
        @JvmField val display: VirtualDisplay,
        @JvmField var surface: Surface,
        @JvmField val component: String,
        @JvmField var width: Int,
        @JvmField var height: Int,
        @JvmField var density: Int,
        @JvmField val user: Int,
    ) : LiveWindowActivity.Window {
        @JvmField var area: LiveCanvasArea? = null
        @JvmField val inputTokens: MutableSet<Any> = ConcurrentHashMap.newKeySet()
        @JvmField var windowId: String? = null
        @JvmField var taskId = -1
        @JvmField var taskToken: Any? = null
        @JvmField @Volatile var surfaceAttached = true
        @JvmField var restorePending = false
        @JvmField var reusedTask = false
        @JvmField var frameRecoveryRequested = false
        @JvmField @Volatile var active = true

        override fun displayId(): Int = display.display.displayId
        override fun userId(): Int = user
        override fun isActive(): Boolean = active
        override fun setActive(value: Boolean) {
            active = value
        }
        override fun inputTokens(): MutableSet<Any> = inputTokens
    }

    private enum class ReclaimOutcome { PRESENT, RECLAIMED, HOST_NOT_VISIBLE, MISSING }

    private val windows = ConcurrentHashMap<Int, Window>()
    private var inputManager: Any? = null
    private var inject: Method? = null
    private var setDisplay: Method? = null
    private var host = -1
    private var focusedDisplay = -1
    private var stagePresented = true
    private val power: LivePower? = LivePower.create(context)

    fun open(value: String, surface: Surface, width: Int, height: Int, density: Int, hostTask: Int): Bundle =
        openInstance(cn.paperfly.workbench.model.AppTarget(value).id, value, surface, width, height, density, hostTask)

    @JvmOverloads
    fun openInstance(
        windowId: String,
        value: String,
        surface: Surface,
        width: Int,
        height: Int,
        density: Int,
        hostTask: Int,
        bufferEdge: Int = LiveCanvasArea.BUFFER_EDGE,
    ): Bundle {
        val result = Bundle()
        var display: VirtualDisplay? = null
        var area: LiveCanvasArea? = null
        try {
            if (!stagePresented) throw IllegalStateException("工作台已暂离")
            if (!surface.isValid || width < 320 || height < 320 ||
                width > 3200 || height > 3200 || density < 100 || density > 640
            ) {
                throw IllegalArgumentException("窗口画面参数无效")
            }
            val target = cn.paperfly.workbench.model.AppTarget(windowId, value)
            val additional = target.additionalInstance()
            val component = ComponentName.unflattenFromString(value)
            if (component == null || component.packageName == "cn.paperfly.workbench") {
                throw IllegalArgumentException("应用无效")
            }
            val info: ActivityInfo = AppLaunchEntries.find(context.packageManager, component)
                ?: throw SecurityException("此应用入口不可用")
            if (additional && !InstancePolicy.supports(info.launchMode)) {
                throw IllegalArgumentException("此应用不支持独立多窗口")
            }
            for (window in windows.values) {
                if (windowId == window.windowId) throw IllegalArgumentException("窗口已在工作台中")
            }
            val tasks = LiveTaskCompat.connect()
            val beforeLaunch = tasks.roots()
            var hostFound = false
            for (task in beforeLaunch) if (isVisibleHost(task, hostTask)) hostFound = true
            if (!hostFound || (host >= 0 && host != hostTask)) throw SecurityException("工作台任务已变化")
            host = hostTask
            val priorTasks = HashMap<Int, LiveTaskCompat.Root>()
            if (additional) {
                for (task in beforeLaunch) {
                    val previous = windows[task.displayId]
                    if (previous != null && previous.user == task.userId && task.token != null) {
                        priorTasks[task.id] = task
                    }
                }
            }
            val baseFlags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
            var flags = LiveDisplay.virtualDisplayFlags(DisplayManager::class.java, baseFlags)
            // On this ZUXOS build a public display leaves system window decorations
            // associated with a released display after the launcher reuses the task.
            if (LiveCanvasPolicy.lenovoY700Gen4OnApi36(Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT)) {
                flags = flags and DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC.inv()
            }
            // No DESTROY_CONTENT_ON_REMOVAL: Android returns tasks to the physical display on release/death.
            val dm = context.getSystemService(DisplayManager::class.java)
            display = LiveDisplay.create(dm, component.packageName, width, height, density, surface, flags)
            val id = display.display.displayId
            val wm = windowManager()
            // WindowManager lazily creates DisplayContent; establish it before creating our area.
            val trusted = LiveDisplay.isTrusted(display)
            if (trusted) setDisplayImePolicy(wm, id, 0)
            if (bufferEdge != 0 && (bufferEdge < LiveCanvasArea.BUFFER_EDGE ||
                    bufferEdge > LiveCanvasArea.MAX_BUFFER_EDGE)
            ) {
                throw IllegalArgumentException("窗口缓冲参数无效")
            }
            val stable = trusted && LiveCanvasPolicy.stableCanvasAllowed(
                Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT, component.packageName,
            )
            if (stable) {
                area = LiveCanvasArea.create(id, width, height, density, bufferEdge)
                if (bufferEdge > LiveCanvasArea.BUFFER_EDGE && area == null) {
                    throw IllegalStateException("高分辨率稳定画布不可用")
                }
            }
            area?.let { display.resize(it.bufferEdge(), it.bufferEdge(), 160) }
            // Stable display buffers exceed the clipped app viewport. Let Android place IME
            // on the physical display so every key remains reachable, while input still targets
            // this app. Ordinary displays keep their local or system fallback policy.
            if (area != null) setDisplayImePolicy(wm, id, 1)
            val resumedTask = if (additional) -1 else recentTasks.resumeOnDisplay(component, id, area)
            if (resumedTask < 0) {
                val launch = launchOnDisplay(AppLaunchEntries.component(info), ownerUser, id, additional)
                if (!launch.ok()) throw IllegalStateException(launch.describe())
            }
            val afterLaunch = tasks.roots()
            if (additional) {
                // A launcher redirect must not steal a task from another owned window.
                var stolen = false
                for (task in afterLaunch) {
                    val previous = priorTasks[task.id] ?: continue
                    if (previous.displayId == task.displayId || previous.userId != task.userId ||
                        previous.token != task.token
                    ) {
                        continue
                    }
                    stolen = true
                    if (task.displayId == id) tasks.moveRootToDisplay(task, previous.displayId)
                }
                if (stolen) {
                    result.putString("userMessage", "此应用无法保持两个独立窗口")
                    throw IllegalStateException("Application redirected an existing owned task")
                }
            }
            var found: LiveTaskCompat.Root? = null
            for (task in afterLaunch) {
                if (task.displayId == id && task.userId == ownerUser && task.baseActivity != null &&
                    task.baseActivity!!.packageName == component.packageName
                ) {
                    found = task
                }
            }
            val task = found ?: throw IllegalStateException("此应用未进入工作台显示器，已撤销窗口")
            if (area != null && resumedTask < 0) area.attach(task.token)
            if (resumedTask >= 0 && task.id != resumedTask) {
                throw IllegalStateException("后台任务已变化，已撤销窗口")
            }
            // HyperOS can keep a resumed task temporarily non-focusable and block IME binding.
            if (resumedTask >= 0 && LiveFocusPolicy.restoreTaskFocusability(
                    Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT,
                )
            ) {
                recentTasks.restoreFocusability(task.token)
            }
            val window = Window(display, surface, value, width, height, density, ownerUser)
            window.windowId = windowId
            window.area = area
            rememberTask(window, task)
            windows[id] = window
            focusedDisplay = -1
            result.putBoolean("success", true)
            result.putInt("bufferEdge", area?.bufferEdge() ?: 0)
            window.reusedTask = resumedTask >= 0
            result.putBoolean("reusedTask", window.reusedTask)
            result.putInt("displayId", id)
            result.putInt("taskId", task.id)
            result.putString("detail", "实时窗口 $id · 任务 ${task.id}")
            println("OPEN display=$id task=${task.id} $value")
        } catch (error: Exception) {
            if (display != null) {
                // A failed launch may still have created a task. Hand it back behind the host
                // before releasing this newly-created display, using only its owned identity.
                try {
                    val id = display.display.displayId
                    LiveTaskHandoff.returnBehind(java.util.Collections.singletonMap(id, ownerUser))
                } catch (cleanup: Exception) {
                    Log.w("WorkbenchLive", "Unable to hand off failed launch", cleanup)
                } catch (cleanup: LinkageError) {
                    Log.w("WorkbenchLive", "Unable to hand off failed launch", cleanup)
                }
                display.release()
            }
            area?.close()
            surface.release()
            var cause: Throwable = error
            while (cause.cause != null) cause = cause.cause!!
            result.putString("detail", cause.toString())
            Log.e("WorkbenchLive", "Open failed", error)
            error.printStackTrace()
        } catch (error: LinkageError) {
            display?.release()
            area?.close()
            surface.release()
            var cause: Throwable = error
            while (cause.cause != null) cause = cause.cause!!
            result.putString("detail", cause.toString())
            Log.e("WorkbenchLive", "Open failed", error)
        }
        return result
    }

    private fun isVisibleHost(root: LiveTaskCompat.Root, taskId: Int): Boolean =
        root.id == taskId && root.displayId == 0 && root.userId == ownerUser && root.visible &&
            root.topActivity != null && STAGE_ACTIVITY_CLASS == root.topActivity!!.className

    fun activityLayout(id: Int): Bundle {
        val window = windows[id]
        if (window == null || !window.active || !window.surfaceAttached || window.restorePending ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S
        ) {
            return Bundle()
        }
        val expected = ComponentName.unflattenFromString(window.component) ?: return Bundle()
        return try {
            val tasks = LiveTaskCompat.connect()
            var visible: LiveTaskCompat.Root? = null
            for (task in tasks.rootsOnDisplay(id)) {
                if (task.displayId != id || !task.visible) continue
                // Another task can render in the margins, so only trust a single owned root.
                if (visible != null || task.userId != ownerUser) return Bundle()
                visible = task
            }
            val root = visible ?: return Bundle()
            if (root.baseActivity == null || root.topActivity == null) return Bundle()
            val packageName = expected.packageName
            if (packageName != root.baseActivity!!.packageName ||
                packageName != root.topActivity!!.packageName
            ) {
                return Bundle()
            }
            val result = LiveActivityLayout.read(
                root.taskInfo(), root.topActivity!!, window.width, window.height, window.density,
            )
            if (result.getBoolean("success") && (result.getBoolean("fixedPortrait") || window.width < window.height)) {
                LiveActivityLayout.reportImeVisibility(result, windowManager(), id)
            }
            result
        } catch (unavailable: Exception) {
            Bundle()
        } catch (unavailable: LinkageError) {
            Bundle()
        }
    }

    @Synchronized
    fun touch(id: Int, event: MotionEvent?) {
        if (event == null || !canPresentInput(id)) return
        try {
            LiveWindowActivity.runInputIfActive(windows, id) {
                if (event.pointerCount > 10) return@runInputIfActive
                var source = event.source
                if (source == 0) {
                    source = InputDevice.SOURCE_TOUCHSCREEN
                    event.source = source
                }
                if (!InputPolicy.allowedPointerSource(source)) return@runInputIfActive
                val action = event.actionMasked
                if (action == MotionEvent.ACTION_OUTSIDE) return@runInputIfActive
                if (action == MotionEvent.ACTION_DOWN) {
                    power?.input(id)
                    if (focusedDisplay != id) focus(id)
                }
                inject(id, event)
            }
        } catch (error: Exception) {
            Log.e("WorkbenchLive", "Touch failed", error)
            error.printStackTrace()
        }
    }

    @Synchronized
    fun keyEvent(id: Int, event: KeyEvent?) {
        if (event == null || !canPresentInput(id)) return
        try {
            LiveWindowActivity.runInputIfActive(windows, id) {
                if (!InputPolicy.allowedKey(event.keyCode) || event.repeatCount > 1000) return@runInputIfActive
                if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return@runInputIfActive
                if (event.action == KeyEvent.ACTION_DOWN) power?.input(id)
                inject(id, event)
            }
        } catch (error: Exception) {
            Log.w("WorkbenchLive", "Keyboard input failed", error)
        }
    }

    @Synchronized
    fun key(id: Int, code: Int): Boolean {
        val window = windows[id]
        if (!canPresentInput(id) || window == null || !window.active ||
            (code != KeyEvent.KEYCODE_BACK && code != KeyEvent.KEYCODE_ENTER &&
                code != KeyEvent.KEYCODE_DEL && code != KeyEvent.KEYCODE_TAB)
        ) {
            return false
        }
        focus(id)
        val down = SystemClock.uptimeMillis()
        return try {
            inject(
                id,
                KeyEvent(
                    down, down, KeyEvent.ACTION_DOWN, code, 0, 0,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD,
                ),
                2,
            )
            inject(
                id,
                KeyEvent(
                    down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0, 0,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD,
                ),
                2,
            )
            if (code == KeyEvent.KEYCODE_BACK) {
                // MAIN activities may finish at their root on a presentation display, which has no launcher.
                // Restore only this owned app into the same display when Back leaves it empty.
                SystemClock.sleep(180)
                var occupied = false
                val tasks = LiveTaskCompat.connect()
                for (task in tasks.roots()) {
                    if (task.displayId == id && task.visible && task.topActivity != null) occupied = true
                }
                val activeWindow = windows[id]
                if (!occupied && activeWindow != null) {
                    val component = ComponentName.unflattenFromString(activeWindow.component)
                    val info = AppLaunchEntries.find(context.packageManager, component)
                    if (info == null) return false
                    val additional = cn.paperfly.workbench.model.AppTarget(
                        activeWindow.windowId!!, activeWindow.component,
                    ).additionalInstance()
                    val restored = launchOnDisplay(
                        AppLaunchEntries.component(info), activeWindow.user, id, additional,
                    )
                    Log.i("WorkbenchLive", "BACK_ROOT_RESTORE display=$id ok=${restored.ok()}")
                    if (!restored.ok()) return false
                    for (task in tasks.rootsOnDisplay(id)) {
                        if (task.displayId == id && task.userId == activeWindow.user &&
                            task.baseActivity != null &&
                            component!!.packageName == task.baseActivity!!.packageName
                        ) {
                            activeWindow.area?.attach(task.token)
                            rememberTask(activeWindow, task)
                        }
                    }
                }
            }
            true
        } catch (error: Exception) {
            Log.e("WorkbenchLive", "Key failed", error)
            false
        }
    }

    @Synchronized
    fun focus(id: Int) {
        if (id != 0 && (!canPresentInput(id) || windows[id]?.active != true)) return
        if (id != 0) power?.focus(id)
        try {
            val tasks = LiveTaskCompat.connect()
            val window = windows[id]
            if (id == 0) {
                var hostVisible = false
                for (task in tasks.roots()) {
                    if (task.id == host && task.displayId == 0 && task.userId == ownerUser && task.visible) {
                        hostVisible = true
                    }
                }
                if (!hostVisible) return
            }
            focusedDisplay = -1
            tasks.focusDisplay(id, host, ownerUser)
            val focused = tasks.focusedRoot()
            if (focused == null || focused.displayId != id || focused.userId != ownerUser) return
            focusedDisplay = id
            // Retain confirmed input ownership after a host menu takes focus.
            if (window != null && focused.token != null) window.inputTokens.add(focused.token!!)
        } catch (error: Exception) {
            System.err.println("Unable to focus live display $id")
            error.printStackTrace()
        }
    }

    private fun canPresentInput(id: Int): Boolean {
        val window = windows[id] ?: return false
        return stagePresented && window.surfaceAttached && !window.restorePending
    }

    @Throws(Exception::class)
    private fun inject(id: Int, event: InputEvent, mode: Int = 0) {
        if (inputManager == null) {
            val type = try {
                Class.forName("android.hardware.input.InputManagerGlobal")
            } catch (ignored: ClassNotFoundException) {
                Class.forName("android.hardware.input.InputManager")
            }
            inputManager = type.getMethod("getInstance").invoke(null)
            inject = type.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType!!)
            setDisplay = InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType!!)
        }
        setDisplay!!.invoke(event, id)
        if (inject!!.invoke(inputManager, event, mode) != true) {
            Log.w("WorkbenchLive", "Input rejected display=$id")
        }
    }

    @Synchronized
    fun setLiveWindowsActive(displayIds: IntArray?, active: Boolean): Bundle {
        if (!stagePresented) {
            return Bundle().apply {
                putBoolean("success", false)
                putString("detail", "工作台已暂离")
            }
        }
        return changeActive(displayIds, active, true)
    }

    @Synchronized
    fun setStagePresented(presented: Boolean): Bundle {
        stagePresented = presented
        focusedDisplay = -1
        val roots = parkedTaskSnapshot(presented)
        val failed = ArrayList<Int>()
        var hostPending = false
        for (window in windows.values) {
            val id = window.displayId()
            try {
                if (presented) {
                    if (resumePresentation(window, true) == ReclaimOutcome.HOST_NOT_VISIBLE) hostPending = true
                } else if (window.surfaceAttached) {
                    val root = ownedRoot(window, roots)
                    if (root != null) rememberTask(window, root)
                    window.restorePending = true
                    // DisplayManager no longer asks SurfaceFlinger to dequeue from the
                    // app-owned queue, which may stop answering while the host is frozen.
                    window.display.surface = null
                    window.surfaceAttached = false
                }
            } catch (error: Exception) {
                failed.add(id)
                Log.w("WorkbenchLive", "Stage presentation failed display=$id presented=$presented", error)
            } catch (error: LinkageError) {
                failed.add(id)
                Log.w("WorkbenchLive", "Stage presentation failed display=$id presented=$presented", error)
            }
        }
        val result = Bundle()
        result.putBoolean("success", failed.isEmpty() && !hostPending)
        result.putBoolean("hostPending", hostPending)
        result.putIntArray("failedDisplays", toIntArray(failed))
        if (failed.isNotEmpty()) {
            result.putString("detail", if (presented) "部分应用窗口暂时无法接续" else "部分应用窗口暂离失败")
        }
        Log.i(
            "WorkbenchLive",
            "STAGE_PRESENTED presented=$presented windows=${windows.size} failures=$failed hostPending=$hostPending",
        )
        return result
    }

    @Synchronized
    fun reconcileStage(snapshotOnly: Boolean): Bundle {
        val result = Bundle()
        if (snapshotOnly) {
            val roots = parkedTaskSnapshot(false)
            for (window in windows.values) {
                val root = ownedRoot(window, roots)
                if (root != null) rememberTask(window, root)
            }
            result.putBoolean("success", true)
            result.putIntArray("reclaimedDisplays", IntArray(0))
            result.putIntArray("failedDisplays", IntArray(0))
            return result
        }
        val reclaimed = ArrayList<Int>()
        val failed = ArrayList<Int>()
        var hostPending = false
        if (stagePresented && windows.isNotEmpty()) {
            try {
                val tasks = LiveTaskCompat.connect()
                val hostVisible = isHostVisible(tasks)
                for (window in windows.values) {
                    val id = window.displayId()
                    try {
                        when (reclaimWindowTask(window, tasks, hostVisible)) {
                            ReclaimOutcome.PRESENT -> window.restorePending = false
                            ReclaimOutcome.RECLAIMED -> {
                                window.restorePending = false
                                reclaimed.add(id)
                            }
                            ReclaimOutcome.HOST_NOT_VISIBLE -> hostPending = true
                            ReclaimOutcome.MISSING -> {
                                window.restorePending = true
                                failed.add(id)
                            }
                        }
                    } catch (error: Exception) {
                        window.restorePending = true
                        failed.add(id)
                        Log.w("WorkbenchLive", "Stage task reconcile failed display=$id", error)
                    } catch (error: LinkageError) {
                        window.restorePending = true
                        failed.add(id)
                        Log.w("WorkbenchLive", "Stage task reconcile failed display=$id", error)
                    }
                }
            } catch (error: Exception) {
                for (window in windows.values) {
                    window.restorePending = true
                    failed.add(window.displayId())
                }
                Log.w("WorkbenchLive", "Stage task reconcile failed", error)
            } catch (error: LinkageError) {
                for (window in windows.values) {
                    window.restorePending = true
                    failed.add(window.displayId())
                }
                Log.w("WorkbenchLive", "Stage task reconcile failed", error)
            }
        }
        if (reclaimed.isNotEmpty() || failed.isNotEmpty()) focusedDisplay = -1
        result.putBoolean("success", failed.isEmpty() && !hostPending)
        result.putBoolean("hostPending", hostPending)
        result.putIntArray("reclaimedDisplays", toIntArray(reclaimed))
        result.putIntArray("failedDisplays", toIntArray(failed))
        if (failed.isNotEmpty()) result.putString("detail", "部分应用窗口暂时无法接续")
        if (reclaimed.isNotEmpty() || failed.isNotEmpty() || hostPending) {
            Log.i(
                "WorkbenchLive",
                "STAGE_RECONCILE windows=${windows.size} reclaimed=$reclaimed failures=$failed hostPending=$hostPending",
            )
        }
        return result
    }

    private fun isHostVisible(tasks: LiveTaskCompat): Boolean {
        for (candidate in tasks.rootsOnDisplay(0)) if (isVisibleHost(candidate, host)) return true
        return false
    }

    /** Repair an already attached task without replacing its display or Surface. */
    @Synchronized
    fun recoverFirstFrame(id: Int): Boolean {
        val window = windows[id] ?: return false
        if (!canPresentInput(id) || !window.active || !window.reusedTask || window.frameRecoveryRequested ||
            window.area != null || !window.surface.isValid ||
            !LiveCanvasPolicy.needsTaskRevealTransition(Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT)
        ) {
            return false
        }
        return try {
            val tasks = LiveTaskCompat.connect()
            var hostVisible = false
            for (root in tasks.rootsOnDisplay(0)) if (isVisibleHost(root, host)) hostVisible = true
            if (!hostVisible) return false
            val roots = tasks.rootsOnDisplay(id)
            if (roots.size != 1) return false
            val root = ownedRoot(window, roots) ?: return false
            if (!root.visible || root.id != window.taskId || root.token != window.taskToken) return false
            val transactions = LiveTaskTransaction()
            val hide = transactions.create()
            transactions.setHidden(hide, root.token, true)
            window.frameRecoveryRequested = true
            try {
                transactions.apply(hide)
            } finally {
                transactions.show(root.token, true)
            }
            Log.i("WorkbenchLive", "FRAME_RECOVERY display=$id task=${root.id}")
            true
        } catch (failure: Exception) {
            Log.w("WorkbenchLive", "Frame recovery failed display=$id", failure)
            false
        } catch (failure: LinkageError) {
            Log.w("WorkbenchLive", "Frame recovery failed display=$id", failure)
            false
        }
    }

    private fun parkedTaskSnapshot(presented: Boolean): List<LiveTaskCompat.Root> {
        if (!presented && windows.isNotEmpty()) {
            try {
                return LiveTaskCompat.connect().roots()
            } catch (error: ReflectiveOperationException) {
                Log.w("WorkbenchLive", "Unable to read tasks before parking display surfaces", error)
            } catch (error: RuntimeException) {
                Log.w("WorkbenchLive", "Unable to read tasks before parking display surfaces", error)
            } catch (error: LinkageError) {
                Log.w("WorkbenchLive", "Unable to read tasks before parking display surfaces", error)
            }
        }
        return emptyList()
    }

    @Throws(Exception::class)
    private fun resumePresentation(window: Window, deferWhenHostHidden: Boolean): ReclaimOutcome {
        if (!window.surfaceAttached) {
            // If the host recreated its TextureView, rebind() will supply the new queue
            // and finish any task recovery while keeping this display.
            if (!window.surface.isValid) return ReclaimOutcome.PRESENT
            window.display.surface = window.surface
            window.surfaceAttached = true
        }
        if (!window.restorePending) return ReclaimOutcome.PRESENT

        val tasks = LiveTaskCompat.connect()
        val outcome = reclaimWindowTask(window, tasks, isHostVisible(tasks))
        if (outcome == ReclaimOutcome.HOST_NOT_VISIBLE && deferWhenHostHidden) return outcome
        if (outcome != ReclaimOutcome.PRESENT && outcome != ReclaimOutcome.RECLAIMED) {
            throw IllegalStateException("无法核实当前应用任务")
        }
        window.restorePending = false
        return outcome
    }

    @Throws(Exception::class)
    private fun reclaimWindowTask(window: Window, tasks: LiveTaskCompat, hostVisible: Boolean): ReclaimOutcome {
        val id = window.displayId()
        val destination = tasks.rootsOnDisplay(id)
        var root = ownedRoot(window, destination)
        if (root != null) {
            rememberTask(window, root)
            return ReclaimOutcome.PRESENT
        }
        if (destination.isEmpty()) {
            if (!hostVisible) return ReclaimOutcome.HOST_NOT_VISIBLE
            val component = ComponentName.unflattenFromString(window.component)
            if (component != null && recentTasks.restoreMovedTask(
                    component, window.taskId, window.taskToken, id, window.area, !window.active,
                )
            ) {
                root = ownedRoot(window, tasks.rootsOnDisplay(id))
                if (root != null) {
                    rememberTask(window, root)
                    // The Stage requests focus after the restore reply. Waking the
                    // display here can black out the game during Surface reattachment.
                    if (window.active && LiveFocusPolicy.restoreTaskFocusability(
                            Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT,
                        )
                    ) {
                        recentTasks.restoreFocusability(root.token)
                    }
                    Log.i("WorkbenchLive", "STAGE_RECLAIM display=$id task=${root.id}")
                    return ReclaimOutcome.RECLAIMED
                }
            }
        }
        return ReclaimOutcome.MISSING
    }

    private fun changeActive(displayIds: IntArray?, active: Boolean, wake: Boolean): Bundle {
        val changed = try {
            LiveWindowActivity.setActive(
                ArrayList(windows.values), displayIds?.clone(), active, LiveTaskVisibility(),
            )
        } catch (error: Exception) {
            var cause: Throwable = error
            while (cause.cause != null) cause = cause.cause!!
            LiveWindowActivity.Result(false, "窗口状态事务不可用：$cause")
        } catch (error: LinkageError) {
            var cause: Throwable = error
            while (cause.cause != null) cause = cause.cause!!
            LiveWindowActivity.Result(false, "窗口状态事务不可用：$cause")
        }
        val result = Bundle()
        result.putBoolean("success", changed.success)
        result.putString("detail", changed.detail)
        if (changed.success && active && wake) {
            displayIds?.let { ids -> for (id in ids) power?.focus(id) }
        }
        Log.i("WorkbenchLive", "SET_ACTIVE active=$active success=${changed.success} ${changed.detail}")
        return result
    }

    private fun restoreBeforeHandoff(candidates: List<Window>) {
        val paused = ArrayList<Int>()
        for (window in candidates) if (!window.active) paused.add(window.displayId())
        if (paused.isEmpty()) return
        val displays = IntArray(paused.size) { paused[it] }
        val restored = changeActive(displays, true, false)
        if (!restored.getBoolean("success")) {
            Log.w("WorkbenchLive", "Unable to restore paused tasks before handoff: " + restored.getString("detail"))
        }
    }

    @Synchronized
    fun remove(id: Int): String = remove(id, true)

    private fun remove(id: Int, keepHost: Boolean): String {
        var window = windows[id] ?: return "窗口已移除"
        if (keepHost) restoreBeforeHandoff(listOf(window))
        window = windows.remove(id) ?: return "窗口已移除"
        // Single-card removal needs the same hidden handoff as a whole-session exit.
        // Never bring the removed application in front of the host, even for one frame.
        if (keepHost) {
            try {
                LiveTaskHandoff.returnBehind(java.util.Collections.singletonMap(id, window.user), window.inputTokens)
            } catch (error: Exception) {
                Log.w("WorkbenchLive", "Unable to return removed task behind host", error)
            } catch (error: LinkageError) {
                Log.w("WorkbenchLive", "Unable to return removed task behind host", error)
            }
        }
        try {
            window.display.release()
        } finally {
            window.area?.close()
            window.surface.release()
        }
        Log.i("WorkbenchLive", "CLOSE display=$id")
        return "应用已返回系统任务"
    }

    fun memory(): Bundle {
        val packages = LinkedHashSet<String>()
        for (window in windows.values) {
            ComponentName.unflattenFromString(window.component)?.let { packages.add(it.packageName) }
        }
        return MemorySampler.sample(context, packages)
    }

    @Synchronized
    fun rebind(component: String, surface: Surface): Bundle {
        val result = Bundle()
        var adopted = false
        try {
            if (!surface.isValid) throw IllegalArgumentException("画面 Surface 不可用")
            for (w in windows.values) {
                if (w.windowId != component) continue
                if (w.surfaceAttached) {
                    w.display.surface = null
                    w.surfaceAttached = false
                }
                if (stagePresented) {
                    w.display.surface = surface
                    w.surfaceAttached = true
                }
                val old = w.surface
                w.surface = surface
                adopted = true
                old.release()
                if (stagePresented) resumePresentation(w, false)
                result.putBoolean("success", true)
                result.putBoolean("reusedTask", true)
                result.putInt("displayId", w.display.display.displayId)
                result.putInt("bufferEdge", w.area?.bufferEdge() ?: 0)
                result.putString("detail", "已恢复应用画面")
                println("REBIND display=${w.display.display.displayId} $component")
                return result
            }
            throw IllegalStateException("应用窗口已移出")
        } catch (error: Exception) {
            result.putString("detail", error.toString())
            Log.e("WorkbenchLive", "Surface rebind failed", error)
            return result
        } catch (error: LinkageError) {
            result.putString("detail", error.toString())
            Log.e("WorkbenchLive", "Surface rebind failed", error)
            return result
        } finally {
            if (!adopted) surface.release()
        }
    }

    fun resizeOne(id: Int, width: Int, height: Int, density: Int, fullscreen: Boolean): Bundle {
        val result = Bundle()
        result.putBoolean("resumed", false)
        val w = windows[id]
        try {
            if (w == null || width < 320 || height < 320 || width > 3200 || height > 3200 ||
                density < 100 || density > 640
            ) {
                throw IllegalArgumentException("窗口参数无效")
            }
            if (!stagePresented) throw IllegalStateException("工作台已暂离")
            val changed = w.width != width || w.height != height || w.density != density
            val frameAfter = longArrayOf(0)
            val resized = LiveWindowActivity.runResumed(
                ArrayList(windows.values), intArrayOf(id), { LiveTaskVisibility() },
            ) {
                if (changed) {
                    frameAfter[0] = if (fullscreen && w.area == null && Build.VERSION.SDK_INT == Build.VERSION_CODES.R) {
                        reattachResizedSurface(w, width, height, density)
                    } else {
                        resizeWindow(w, width, height, density)
                    }
                }
                w.width = width
                w.height = height
                w.density = density
            }
            for (display in resized.resumedDisplays()) if (display == id) result.putBoolean("resumed", true)
            result.putBoolean("success", resized.success)
            if (resized.success && changed) result.putLong("frameAfterNanos", frameAfter[0])
            if (!resized.success) result.putString("detail", resized.detail)
        } catch (error: Exception) {
            result.putString("detail", error.toString())
        }
        return result
    }

    fun resize(width: Int, height: Int, density: Int): Bundle {
        val result = Bundle()
        result.putIntArray("resumedDisplays", IntArray(0))
        val changed = ArrayList<Window>()
        try {
            if (width < 320 || height < 320 || width > 3200 || height > 3200 ||
                density < 100 || density > 640
            ) {
                throw IllegalArgumentException("画布尺寸无效")
            }
            if (!stagePresented) throw IllegalStateException("工作台已暂离")
            val targets = ArrayList(windows.values)
            val displays = IntArray(targets.size) { targets[it].displayId() }
            val resized = LiveWindowActivity.runResumed(
                ArrayList(targets), displays, { LiveTaskVisibility() },
            ) {
                try {
                    for (w in targets) {
                        resizeWindow(w, width, height, density)
                        changed.add(w)
                    }
                    for (w in changed) {
                        w.width = width
                        w.height = height
                        w.density = density
                    }
                } catch (error: Exception) {
                    for (w in changed) {
                        try {
                            resizeWindow(w, w.width, w.height, w.density)
                        } catch (rollback: Exception) {
                            Log.e("WorkbenchLive", "Resize rollback failed", rollback)
                        }
                    }
                    throw error
                }
            }
            result.putBoolean("success", resized.success)
            result.putIntArray("resumedDisplays", resized.resumedDisplays())
            if (!resized.success) {
                result.putString("detail", resized.detail)
                Log.e("WorkbenchLive", "Resize failed: " + resized.detail)
            } else {
                println("RESIZE windows=${changed.size} ${width}x$height density=$density")
            }
        } catch (error: Exception) {
            result.putString("detail", error.toString())
            Log.e("WorkbenchLive", "Resize failed", error)
        }
        return result
    }

    @Throws(Exception::class)
    private fun resizeWindow(window: Window, width: Int, height: Int, density: Int): Long {
        window.area?.let { return it.resize(width, height, density) }
        // Ordinary displays have no synchronized WM transaction. Frames queued before the
        // resize call completes can still contain the previous display geometry.
        window.display.resize(width, height, density)
        return System.nanoTime()
    }

    @Throws(Exception::class)
    private fun reattachResizedSurface(window: Window, width: Int, height: Int, density: Int): Long {
        // Android 11 can keep the previous compositor projection after resizing in place.
        // Give its detached state a display traversal before reattaching the same producer.
        if (!window.surfaceAttached) return resizeWindow(window, width, height, density)
        window.display.surface = null
        try {
            SystemClock.sleep(50)
            window.display.resize(width, height, density)
            return System.nanoTime()
        } finally {
            window.display.surface = window.surface
        }
    }

    @Synchronized
    fun close(): String {
        val identity = android.os.Binder.clearCallingIdentity()
        try {
            restoreBeforeHandoff(ArrayList(windows.values))
            // Releasing a populated display brings its apps in front of Home. First hand our
            // tasks back while hidden, then reveal them behind the current physical foreground.
            val owned = HashMap<Int, Int>()
            val inputTokens = HashSet<Any>()
            for ((id, window) in windows) {
                owned[id] = window.user
                inputTokens.addAll(window.inputTokens)
            }
            if (owned.isNotEmpty()) {
                try {
                    LiveTaskHandoff.returnBehind(owned, inputTokens)
                } catch (error: Exception) {
                    Log.w("WorkbenchLive", "Background handoff unavailable; returning displays normally", error)
                } catch (error: LinkageError) {
                    Log.w("WorkbenchLive", "Background handoff unavailable; returning displays normally", error)
                }
            }
            for (id in ArrayList(windows.keys)) {
                try {
                    remove(id, false)
                } catch (error: Exception) {
                    Log.e("WorkbenchLive", "Release failed", error)
                }
            }
            host = -1
            focusedDisplay = -1
            stagePresented = true
            return "工作台已退出"
        } finally {
            android.os.Binder.restoreCallingIdentity(identity)
        }
    }

    companion object {
        /**
         * The helper only trusts calls that come from the app's own foreground task. That task now
         * hosts every screen, so the check is on the single Activity class.
         */
        private const val STAGE_ACTIVITY_CLASS = "cn.paperfly.workbench.MainActivity"

        private fun launchOnDisplay(
            launcher: ComponentName,
            user: Int,
            display: Int,
            additional: Boolean,
        ): WorkbenchService.CommandResult = WorkbenchService.run(
            "/system/bin/am", "start", "-W", "--user", user.toString(),
            "--display", display.toString(), "--windowingMode", "1", "-a", "android.intent.action.MAIN",
            "-c", "android.intent.category.LAUNCHER", "-n", launcher.flattenToString(),
            "-f", if (additional) "0x18000000" else "0x10000000",
        )

        private fun windowManager(): Any? = try {
            val windowBinder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java).invoke(null, "window") as IBinder?
            if (windowBinder == null) {
                null
            } else {
                Class.forName("android.view.IWindowManager\$Stub")
                    .getMethod("asInterface", IBinder::class.java).invoke(null, windowBinder) as Any
            }
        } catch (unavailable: ReflectiveOperationException) {
            Log.w("WorkbenchLive", "WindowManager service unavailable", unavailable)
            null
        } catch (unavailable: SecurityException) {
            Log.w("WorkbenchLive", "WindowManager service unavailable", unavailable)
            null
        } catch (unavailable: LinkageError) {
            Log.w("WorkbenchLive", "WindowManager service unavailable", unavailable)
            null
        }

        private fun setDisplayImePolicy(wm: Any?, displayId: Int, policy: Int) {
            if (wm == null) return
            try {
                if (Build.VERSION.SDK_INT == Build.VERSION_CODES.R) {
                    wm.javaClass.getMethod(
                        "setShouldShowIme", Int::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!,
                    ).invoke(wm, displayId, policy == 0)
                } else {
                    wm.javaClass.getMethod(
                        "setDisplayImePolicy", Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!,
                    ).invoke(wm, displayId, policy)
                }
            } catch (unavailable: ReflectiveOperationException) {
                Log.w("WorkbenchLive", "Display IME policy unavailable display=$displayId policy=$policy", unavailable)
            } catch (unavailable: SecurityException) {
                Log.w("WorkbenchLive", "Display IME policy unavailable display=$displayId policy=$policy", unavailable)
            } catch (unavailable: LinkageError) {
                Log.w("WorkbenchLive", "Display IME policy unavailable display=$displayId policy=$policy", unavailable)
            }
        }

        private fun toIntArray(values: List<Int>): IntArray = IntArray(values.size) { values[it] }

        private fun ownedRoot(window: Window, roots: List<LiveTaskCompat.Root>): LiveTaskCompat.Root? {
            val component = ComponentName.unflattenFromString(window.component) ?: return null
            var found: LiveTaskCompat.Root? = null
            var ambiguous = false
            for (root in roots) {
                if (root.displayId != window.displayId() || root.userId != window.user || root.token == null ||
                    root.baseActivity == null ||
                    component.packageName != root.baseActivity!!.packageName
                ) {
                    continue
                }
                if (root.id == window.taskId && root.token == window.taskToken) return root
                if (found != null) ambiguous = true
                found = root
            }
            return if (ambiguous) null else found
        }

        private fun rememberTask(window: Window, task: LiveTaskCompat.Root) {
            window.taskId = task.id
            window.taskToken = task.token
        }
    }
}
