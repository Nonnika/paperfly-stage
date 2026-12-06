package cn.paperfly.workbench.live

import android.annotation.SuppressLint
import android.util.Log

/** Shell-only task visibility transactions for displays already validated by the engine. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal class LiveTaskVisibility : LiveWindowActivity.Backend {
    private val tasks: LiveTaskCompat = LiveTaskCompat.connect()
    private val transactions = LiveTaskTransaction()

    override fun snapshot(): List<LiveWindowActivity.Task> =
        tasks.roots(true).map {
            LiveWindowActivity.Task(it.id, it.displayId, it.userId, it.token, it.focused)
        }

    override fun apply(
        tasks: List<LiveWindowActivity.Task>,
        active: Boolean,
        inputTokens: Set<@JvmSuppressWildcards Any>,
    ) {
        val transaction = transactions.create()
        for (task in tasks) {
            transactions.setHidden(transaction, task.token, !active)
            if (inputTokens.contains(task.token)) {
                transactions.setFocusableIfSupported(transaction, task.token, active)
            }
        }
        transactions.apply(transaction)
        Log.i("WorkbenchLive", "VISIBILITY active=$active tasks=${tasks.size} inputTokens=${inputTokens.size}")
    }
}
