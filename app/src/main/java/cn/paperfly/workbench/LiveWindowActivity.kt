package cn.paperfly.workbench

/** Session-only live window activity coordination. No Android, UI or persistence dependencies. */
internal object LiveWindowActivity {
    interface Window {
        fun displayId(): Int
        fun userId(): Int
        fun isActive(): Boolean
        fun setActive(active: Boolean)
        fun inputTokens(): MutableSet<Any>
    }

    class Task(
        @JvmField val id: Int,
        @JvmField val display: Int,
        @JvmField val user: Int,
        @JvmField val token: Any?,
        @JvmField val focused: Boolean,
    )

    interface Backend {
        @Throws(Exception::class)
        fun snapshot(): List<Task>

        @Throws(Exception::class)
        fun apply(tasks: List<Task>, active: Boolean, inputTokens: Set<@JvmSuppressWildcards Any>)
    }

    fun interface BackendFactory {
        @Throws(Exception::class)
        fun create(): Backend
    }

    fun interface CheckedOperation {
        @Throws(Exception::class)
        fun run()
    }

    @JvmStatic
    @Throws(Exception::class)
    fun runInputIfActive(windows: Map<Int, out Window>?, displayId: Int, input: CheckedOperation?): Boolean {
        if (windows == null || input == null) return false
        val window = windows[displayId]
        if (window == null || !window.isActive()) return false
        input.run()
        return true
    }

    class Result internal constructor(
        @JvmField val success: Boolean,
        @JvmField val detail: String,
        resumed: IntArray?,
    ) {
        private val resumed = resumed?.clone() ?: IntArray(0)

        internal constructor(success: Boolean, detail: String) : this(success, detail, IntArray(0))

        fun resumedDisplays(): IntArray = resumed.clone()
    }

    @JvmStatic
    fun runResumed(
        windows: List<out Window>?,
        displayIds: IntArray?,
        backendFactory: BackendFactory,
        operation: CheckedOperation?,
    ): Result {
        if (windows == null || displayIds == null) return Result(false, "窗口或显示器列表不可用")
        if (operation == null) return Result(false, "画布调整操作不可用")
        val owned = HashMap<Int, Window>()
        for (window in windows) {
            if (window == null || owned.put(window.displayId(), window) != null) {
                return Result(false, "自有显示器状态无效")
            }
        }
        val requested = LinkedHashSet<Int>()
        val paused = ArrayList<Int>()
        for (display in displayIds) {
            val window = owned[display]
            if (display <= 0 || window == null) return Result(false, "显示器不属于当前工作台：$display")
            if (!requested.add(display)) return Result(false, "显示器列表存在重复项：$display")
            if (!window.isActive()) paused.add(display)
        }
        val resumed = IntArray(paused.size) { paused[it] }
        if (resumed.isNotEmpty()) {
            val changed = try {
                setActive(windows, resumed, true, backendFactory.create())
            } catch (error: Exception) {
                return Result(false, "窗口状态事务不可用：" + describe(error))
            } catch (error: LinkageError) {
                return Result(false, "窗口状态事务不可用：" + describe(error))
            }
            if (!changed.success) return Result(false, changed.detail)
        }
        try {
            operation.run()
        } catch (error: Exception) {
            return Result(false, describe(error), resumed)
        }
        return Result(true, if (resumed.isEmpty()) "窗口无需恢复" else "已恢复 ${resumed.size} 个显示器", resumed)
    }

    @JvmStatic
    fun setActive(windows: List<out Window>?, displayIds: IntArray?, active: Boolean, backend: Backend?): Result {
        if (windows == null || backend == null) return Result(false, "窗口事务不可用")
        if (displayIds == null || displayIds.isEmpty()) return Result(false, "显示器列表不能为空")
        val owned = HashMap<Int, Window>()
        for (window in windows) {
            if (window == null || owned.put(window.displayId(), window) != null) {
                return Result(false, "自有显示器状态无效")
            }
        }
        val requested = LinkedHashSet<Int>()
        val selectedWindows = ArrayList<Window>()
        for (display in displayIds) {
            val window = owned[display]
            if (display <= 0 || window == null) return Result(false, "显示器不属于当前工作台：$display")
            if (!requested.add(display)) return Result(false, "显示器列表存在重复项：$display")
            selectedWindows.add(window)
        }
        val snapshot: List<Task>? = try {
            backend.snapshot()
        } catch (error: Exception) {
            return Result(false, "无法核实当前根任务：" + describe(error))
        } catch (error: LinkageError) {
            return Result(false, "无法核实当前根任务：" + describe(error))
        }
        val selectedTasks = ArrayList<Task>()
        val populated = LinkedHashSet<Int>()
        if (snapshot != null) {
            for (task in snapshot) {
                if (task == null || !requested.contains(task.display)) continue
                val owner = owned.getValue(task.display)
                if (task.id < 0 || task.token == null) return Result(false, "显示器根任务身份无效：" + task.display)
                if (task.user != owner.userId()) return Result(false, "显示器根任务用户不匹配：" + task.display)
                selectedTasks.add(task)
                populated.add(task.display)
            }
        }
        for (display in requested) {
            if (!populated.contains(display)) return Result(false, "显示器当前没有可操作的根任务：$display")
        }
        for (task in selectedTasks) {
            if (task.focused) owned.getValue(task.display).inputTokens().add(task.token!!)
        }
        var unchanged = true
        val inputTokens = LinkedHashSet<Any>()
        for (window in selectedWindows) {
            if (window.isActive() != active) unchanged = false
            inputTokens.addAll(window.inputTokens())
        }
        if (unchanged) return Result(true, if (active) "窗口已经处于恢复状态" else "窗口已经处于暂停状态")
        try {
            backend.apply(selectedTasks, active, inputTokens)
        } catch (error: Exception) {
            return cleanupFailure(backend, selectedTasks, selectedWindows, active, inputTokens, describe(error))
        } catch (error: LinkageError) {
            return cleanupFailure(backend, selectedTasks, selectedWindows, active, inputTokens, describe(error))
        }
        for (window in selectedWindows) window.setActive(active)
        return Result(
            true,
            (if (active) "已恢复 " else "已暂停 ") + selectedWindows.size + " 个显示器，共 " +
                selectedTasks.size + " 个根任务",
        )
    }

    private fun cleanupFailure(
        backend: Backend,
        tasks: List<Task>,
        windows: List<Window>,
        active: Boolean,
        inputTokens: Set<@JvmSuppressWildcards Any>,
        message: String,
    ): Result {
        val detail = (if (active) "恢复窗口失败：" else "暂停窗口失败：") + message
        return try {
            backend.apply(tasks, true, inputTokens)
            for (window in windows) window.setActive(true)
            Result(false, "$detail；已恢复可见和输入")
        } catch (cleanup: Exception) {
            for (window in windows) window.setActive(false)
            Result(false, "$detail；恢复可见和输入失败：" + describe(cleanup))
        } catch (cleanup: LinkageError) {
            for (window in windows) window.setActive(false)
            Result(false, "$detail；恢复可见和输入失败：" + describe(cleanup))
        }
    }

    private fun describe(error: Throwable): String {
        var cause: Throwable = error
        while (cause.cause != null) cause = cause.cause!!
        return cause.toString()
    }
}
