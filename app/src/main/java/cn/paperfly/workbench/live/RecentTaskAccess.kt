package cn.paperfly.workbench.live

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import cn.paperfly.workbench.home.data.AppLaunchEntries

/** Shell-side adapter. No arbitrary intents, task IDs or commands are accepted from the client. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal class RecentTaskAccess(private val context: Context, ownerUid: Int) {
    private val ownerUser = ownerUid / 100000

    private fun checkUser() {
        val current = ActivityManager::class.java.getMethod("getCurrentUser").invoke(null) as Int
        if (current != ownerUser) throw SecurityException("当前用户已改变，请重新打开工作台")
    }

    private fun tasks(): List<ActivityManager.RecentTaskInfo> {
        checkUser()
        val manager = LiveTaskCompat.connect().manager
        val slice = manager.javaClass
            .getMethod("getRecentTasks", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            .invoke(manager, 48, 0, ownerUser)
        @Suppress("UNCHECKED_CAST")
        return slice.javaClass.getMethod("getList").invoke(slice) as List<ActivityManager.RecentTaskInfo>
    }

    private fun eligible(task: ActivityManager.RecentTaskInfo): Boolean {
        val base = task.baseActivity ?: return false
        val baseIntent = task.baseIntent ?: return false
        return number(task, "userId") == ownerUser && number(task, "displayId") == 0 &&
            task.numActivities > 0 && !baseIntent.hasCategory(Intent.CATEGORY_HOME) &&
            !base.packageName.equals("cn.paperfly.workbench") &&
            !base.packageName.equals("com.android.systemui")
    }

    fun applications(): Bundle {
        val result = Bundle()
        val components = ArrayList<String>()
        try {
            val packages = HashSet<String>()
            val packageManager = context.packageManager
            for (task in tasks()) {
                if (!eligible(task)) continue
                val pkg = task.baseActivity!!.packageName
                if (!packages.add(pkg)) continue
                val launch = packageManager.getLaunchIntentForPackage(pkg)
                if (launch == null || launch.component == null) continue
                val entry: ActivityInfo = AppLaunchEntries.find(packageManager, launch.component) ?: continue
                if (pkg == entry.packageName) components.add(AppLaunchEntries.component(entry).flattenToString())
            }
            result.putBoolean("success", true)
            result.putStringArrayList("components", components)
        } catch (error: Exception) {
            result.putString("detail", "无法读取最近应用，请重试或继续上次工作台")
        } catch (error: LinkageError) {
            result.putString("detail", "无法读取最近应用，请重试或继续上次工作台")
        }
        return result
    }

    /** Resolve again immediately before use: client-supplied/stale task IDs never cross the boundary. */
    @JvmOverloads
    @Throws(Exception::class)
    fun resumeOnDisplay(component: ComponentName, display: Int, area: LiveCanvasArea? = null): Int {
        var candidate: ActivityManager.RecentTaskInfo? = null
        for (task in tasks()) {
            if (eligible(task) && component.packageName == task.baseActivity!!.packageName) {
                candidate = task
                break
            }
        }
        if (candidate == null) return -1
        val tasks = LiveTaskCompat.connect()
        val id = candidate.taskId
        val standalone = standalone(tasks, component, id)
            ?: throw IllegalStateException("请先退出该应用的系统分屏或小窗，再加入工作台")
        return restoreOnDisplay(tasks, component, standalone, display, area, false, false)
    }

    /** Reclaim only the same isolated root that the engine last verified on this display. */
    @Throws(Exception::class)
    fun restoreMovedTask(
        component: ComponentName,
        taskId: Int,
        token: Any?,
        display: Int,
        area: LiveCanvasArea?,
        remainHidden: Boolean,
    ): Boolean {
        if (taskId < 0 || token == null) return false
        val tasks = LiveTaskCompat.connect()
        val source = standalone(tasks, component, taskId) ?: return false
        if (token != source.token || tasks.rootsOnDisplay(display).isNotEmpty()) return false
        restoreOnDisplay(tasks, component, source, display, area, true, remainHidden)
        return true
    }

    @Throws(Exception::class)
    private fun restoreOnDisplay(
        tasks: LiveTaskCompat,
        component: ComponentName,
        source: LiveTaskCompat.Root,
        display: Int,
        area: LiveCanvasArea?,
        requireEmpty: Boolean,
        remainHidden: Boolean,
    ): Int {
        // Keep the stopped task invisible through intermediate display configurations.
        // Only the final target configuration should be delivered when it becomes visible.
        checkUser()
        val id = source.id
        val token = source.token ?: throw IllegalStateException("后台任务令牌不可用")
        val transactions = LiveTaskTransaction()
        val moveThroughDisplay = area == null || requireEmpty ||
            LiveCanvasPolicy.lenovoY700Gen4OnApi36(Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT)
        val transitionReveal = area == null &&
            LiveCanvasPolicy.needsTaskRevealTransition(Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT)
        TaskRestore.run(object : TaskRestore.Backend {
            private var moved = false

            override fun hide() {
                visibility(true)
            }

            override fun move() {
                checkUser()
                val fresh = standalone(tasks, component, id)
                    ?: throw IllegalStateException("接续前后台任务已变化")
                if (token != fresh.token) throw IllegalStateException("接续前后台任务已变化")
                if (requireEmpty && tasks.rootsOnDisplay(display).isNotEmpty()) {
                    throw IllegalStateException("接续前目标显示器已包含任务")
                }
                if (moveThroughDisplay) {
                    // Let WindowManager perform the cross-display move before attaching the
                    // root to our area, so ZUXOS can update its per-display window decorations.
                    tasks.moveRootToDisplay(fresh, display)
                    if (area != null || transitionReveal) {
                        var arrived = false
                        for (root in tasks.rootsOnDisplay(display)) {
                            if (root.id == id && root.userId == ownerUser && token == root.token &&
                                root.baseActivity != null &&
                                component.packageName == root.baseActivity!!.packageName
                            ) {
                                arrived = true
                                break
                            }
                        }
                        if (!arrived) throw IllegalStateException("移动后无法核实后台任务")
                        area?.attach(token)
                    }
                } else {
                    area!!.attach(token)
                }
                moved = true
            }

            override fun show() {
                if (!moved || !remainHidden) {
                    // Only reveal through a transition after this task has reached our display.
                    transactions.show(token, moved && transitionReveal)
                }
            }

            private fun visibility(hidden: Boolean) {
                val transaction = transactions.create()
                transactions.setHidden(transaction, token, hidden)
                transactions.apply(transaction)
            }
        })
        android.util.Log.i(
            "WorkbenchLive", "RESTORE task=$id display=$display direct=${!moveThroughDisplay} hidden=true",
        )
        return id
    }

    /** The engine passes the resumed task's token after checking its destination and owner. */
    @Throws(Exception::class)
    fun restoreFocusability(token: Any?) {
        checkUser()
        if (token == null) throw IllegalStateException("接续任务令牌不可用")
        val transactions = LiveTaskTransaction()
        val transaction = transactions.create()
        transactions.setFocusableIfSupported(transaction, token, true)
        transactions.apply(transaction)
    }

    private fun standalone(tasks: LiveTaskCompat, component: ComponentName, id: Int): LiveTaskCompat.Root? {
        var standalone: LiveTaskCompat.Root? = null
        for (root in tasks.roots()) {
            if (root.id != id) continue
            if (standalone != null ||
                !TaskTransactionBridge.isIsolatedTarget(
                    root.id, id, root.displayId, root.userId, ownerUser,
                    root.activityType(), root.windowingMode(), root.children(),
                ) || root.baseActivity == null ||
                component.packageName != root.baseActivity!!.packageName
            ) {
                return null
            }
            standalone = root
        }
        return standalone
    }

    private fun number(target: Any, field: String): Int =
        target.javaClass.getField(field).getInt(target)
}
