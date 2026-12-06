package cn.paperfly.workbench.live

import android.annotation.SuppressLint
import android.util.Log

/** Shell adapter for returning only tasks currently on this session's owned displays. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal class LiveTaskHandoff private constructor() : TaskHandoff.Backend {
    private val tasks: LiveTaskCompat = LiveTaskCompat.connect()
    private val transactions = LiveTaskTransaction()
    private val focusedTokens = HashSet<Any>()
    private val pausedInput = HashSet<Any>()

    override fun snapshot(): List<TaskHandoff.Task> {
        val result = ArrayList<TaskHandoff.Task>()
        for (root in tasks.roots(true)) {
            // A focused task is known to be focusable; don't overwrite an unknown task setting.
            if (root.focused && root.token != null) focusedTokens.add(root.token!!)
            result.add(TaskHandoff.Task(root.id, root.displayId, root.userId, root.token))
        }
        return result
    }

    override fun hide(tasks: List<TaskHandoff.Task>) {
        apply(tasks, true, false)
    }

    override fun moveToMain(task: TaskHandoff.Task) {
        // Resolve immediately before moving; a stale task ID alone is not authority.
        val initial: LiveTaskCompat.Root = find(task) ?: return
        if (initial.displayId != task.display || initial.userId != task.user) {
            throw IllegalStateException("交还前任务归属已变化")
        }
        tasks.moveRootToDisplay(initial, 0)
        val current = find(task)
        if (current != null && current.displayId != 0) throw IllegalStateException("系统未交还应用任务")
    }

    override fun restoreBehind(tasks: List<TaskHandoff.Task>) {
        try {
            apply(tasks, false, true)
        } catch (batchFailure: Exception) {
            // A disappearing task/vendor transaction failure must not leave its peers hidden.
            for (task in tasks) {
                try {
                    apply(listOf(task), false, true)
                } catch (retryFailure: Exception) {
                    try {
                        apply(listOf(task), false, false)
                    } catch (visibilityFailure: Exception) {
                        batchFailure.addSuppressed(visibilityFailure)
                    }
                    batchFailure.addSuppressed(retryFailure)
                }
            }
            throw batchFailure
        }
    }

    private fun apply(tasks: List<TaskHandoff.Task>, hidden: Boolean, behind: Boolean) {
        val transaction = transactions.create()
        for (task in tasks) {
            if (behind) transactions.putBehind(transaction, task.token)
            transactions.setHidden(transaction, task.token, hidden)
            // Keep the departing task unable to reclaim input during reparenting. An area-only
            // restriction is lost as soon as the task moves out, which can resurrect fallback IME.
            // Restore focusability together with background order and visibility, even on failure.
            if (hidden && focusedTokens.contains(task.token)) pausedInput.add(task.token!!)
            if (pausedInput.contains(task.token)) {
                transactions.setFocusableIfSupported(transaction, task.token, !hidden)
            }
        }
        transactions.apply(transaction)
        Log.i(
            "WorkbenchLive",
            "HANDOFF " + (if (hidden) "hide" else if (behind) "behind-and-show" else "show") + " tasks=" + tasks.size,
        )
    }

    private fun find(expected: TaskHandoff.Task): LiveTaskCompat.Root? =
        tasks.roots().firstOrNull { it.id == expected.id && it.token == expected.token }

    companion object {
        @JvmStatic
        fun returnBehind(ownedDisplays: Map<Int, Int>) {
            returnBehind(ownedDisplays, emptySet())
        }

        @JvmStatic
        fun returnBehind(ownedDisplays: Map<Int, Int>, inputTokens: Set<Any>) {
            val backend = LiveTaskHandoff()
            backend.focusedTokens.addAll(inputTokens)
            // Let the engine release the display normally if background ordering is unavailable.
            if (!backend.transactions.canReorder()) {
                throw NoSuchMethodException("WindowContainerTransaction.reorder")
            }
            TaskHandoff.returnBehind(ownedDisplays, backend)
        }
    }
}
