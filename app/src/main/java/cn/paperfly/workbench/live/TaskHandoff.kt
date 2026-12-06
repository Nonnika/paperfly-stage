package cn.paperfly.workbench.live

/** Session-only task handoff ordering. No configuration, Android or UI dependencies. */
internal object TaskHandoff {
    class Task(@JvmField val id: Int, @JvmField val display: Int, @JvmField val user: Int, @JvmField val token: Any?)

    interface Backend {
        @Throws(Exception::class)
        fun snapshot(): List<Task>

        @Throws(Exception::class)
        fun hide(tasks: List<Task>)

        @Throws(Exception::class)
        fun moveToMain(task: Task)

        @Throws(Exception::class)
        fun restoreBehind(tasks: List<Task>)
    }

    @JvmStatic
    @Throws(Exception::class)
    fun returnBehind(ownedDisplays: Map<Int, Int>, backend: Backend) {
        val selected = ArrayList<Task>()
        for (task in backend.snapshot()) {
            val owner = ownedDisplays[task.display]
            if (task.display > 0 && owner != null && owner == task.user && task.id >= 0 && task.token != null) {
                selected.add(task)
            }
        }
        if (selected.isEmpty()) return
        var failure: Exception? = null
        try {
            backend.hide(selected)
            for (task in selected) backend.moveToMain(task)
        } catch (e: Exception) {
            failure = e
            throw e
        } finally {
            // Also undo a partially applied hide or a failed transfer. Never strand hidden apps.
            try {
                backend.restoreBehind(selected)
            } catch (e: Exception) {
                if (failure != null) failure.addSuppressed(e) else throw e
            }
        }
    }
}
