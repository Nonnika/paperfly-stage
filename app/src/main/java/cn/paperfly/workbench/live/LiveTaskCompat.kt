package cn.paperfly.workbench.live

import android.annotation.SuppressLint
import android.content.ComponentName
import android.graphics.Rect
import android.os.Build
import java.lang.reflect.Method

/** Shell-side view of Android 11 stacks and Android 12+ root tasks. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal class LiveTaskCompat(@JvmField val manager: Any, sdk: Int) {
    private val legacy: Boolean = sdk == Build.VERSION_CODES.R

    fun roots(): List<Root> = roots(false)

    @Throws(ReflectiveOperationException::class)
    fun roots(includeFocus: Boolean): List<Root> {
        val infos = method(if (legacy) "getAllStackInfos" else "getAllRootTaskInfos").invoke(manager) as List<*>
        val focused = if (legacy && includeFocus) focusedRoot() else null
        val result = ArrayList<Root>(infos.size)
        for (info in infos) result.add(read(info!!, focused, false))
        return result
    }

    @Throws(ReflectiveOperationException::class)
    fun rootsOnDisplay(displayId: Int): List<Root> {
        if (legacy) return roots().filter { it.displayId == displayId }
        val infos = method("getAllRootTaskInfosOnDisplay", Int::class.javaPrimitiveType!!)
            .invoke(manager, displayId) as List<*>
        val result = ArrayList<Root>(infos.size)
        for (info in infos) result.add(read(info!!, null, false))
        return result
    }

    @Throws(ReflectiveOperationException::class)
    fun focusedRoot(): Root? {
        val info = method(if (legacy) "getFocusedStackInfo" else "getFocusedRootTaskInfo").invoke(manager)
        return if (info == null) null else read(info, null, true)
    }

    @Throws(ReflectiveOperationException::class)
    fun moveRootToDisplay(root: Root, displayId: Int) {
        method(
            if (legacy) "moveStackToDisplay" else "moveRootTaskToDisplay",
            Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!,
        ).invoke(manager, root.id, displayId)
    }

    @Throws(ReflectiveOperationException::class)
    fun focusDisplay(displayId: Int, hostTask: Int, ownerUser: Int) {
        val focusTop: Method
        try {
            focusTop = method("focusTopTask", Int::class.javaPrimitiveType!!)
        } catch (unavailable: NoSuchMethodException) {
            // Android 11–13 can focus a specific stack/root. Use only the verified host
            // on display 0, or a visible task belonging to the owner of our display.
            for (root in roots()) {
                if (root.displayId != displayId || root.userId != ownerUser || !root.visible ||
                    root.topActivity == null
                ) {
                    continue
                }
                if (displayId == 0 && root.id != hostTask) continue
                method(if (legacy) "setFocusedStack" else "setFocusedRootTask", Int::class.javaPrimitiveType!!)
                    .invoke(manager, root.id)
                return
            }
            return
        }
        focusTop.invoke(manager, displayId)
    }

    @Throws(NoSuchMethodException::class)
    private fun method(name: String, vararg parameters: Class<*>): Method =
        manager.javaClass.getMethod(name, *parameters)

    @Throws(ReflectiveOperationException::class)
    private fun read(info: Any, focused: Root?, readingFocused: Boolean): Root {
        val type = info.javaClass
        val id = type.getField(if (legacy) "stackId" else "taskId").getInt(info)
        val displayId = type.getField("displayId").getInt(info)
        var userId = type.getField("userId").getInt(info)
        val children = type.getField(if (legacy) "taskIds" else "childTaskIds").get(info) as IntArray?
        val base: ComponentName?
        if (legacy) {
            val names = type.getField("taskNames").get(info) as Array<String?>?
            base = if (children != null && children.size == 1 && names != null && names.size == 1 &&
                names[0] != null
            ) {
                ComponentName.unflattenFromString(names[0]!!)
            } else {
                null
            }
            val users = type.getField("taskUserIds").get(info) as IntArray?
            userId = legacyOwner(children, users)
        } else {
            base = type.getField("baseActivity").get(info) as ComponentName?
        }
        val token = type.getField(if (legacy) "stackToken" else "token").get(info)
        val isFocused = if (legacy) {
            readingFocused || focused != null && focused.id == id &&
                focused.displayId == displayId && token != null && token == focused.token
        } else {
            type.getField("isFocused").getBoolean(info)
        }
        return Root(
            id, displayId, userId, type.getField("visible").getBoolean(info), isFocused,
            type.getField("topActivity").get(info) as ComponentName?, base, token, children,
            type.getField("configuration").get(info), info,
        )
    }

    class Root(
        @JvmField val id: Int,
        @JvmField val displayId: Int,
        @JvmField val userId: Int,
        @JvmField val visible: Boolean,
        @JvmField val focused: Boolean,
        @JvmField val topActivity: ComponentName?,
        @JvmField val baseActivity: ComponentName?,
        @JvmField val token: Any?,
        children: IntArray?,
        private val configuration: Any,
        private val taskInfo: Any,
    ) {
        private val children: IntArray? = children?.clone()

        fun taskInfo(): Any = taskInfo

        fun children(): IntArray? = children?.clone()

        @Throws(ReflectiveOperationException::class)
        fun activityType(): Int {
            val window = windowConfiguration()
            return window.javaClass.getMethod("getActivityType").invoke(window) as Int
        }

        @Throws(ReflectiveOperationException::class)
        fun windowingMode(): Int {
            val window = windowConfiguration()
            return window.javaClass.getMethod("getWindowingMode").invoke(window) as Int
        }

        @Throws(ReflectiveOperationException::class)
        fun bounds(): Rect {
            val window = windowConfiguration()
            return Rect(window.javaClass.getMethod("getBounds").invoke(window) as Rect)
        }

        @Throws(ReflectiveOperationException::class)
        private fun windowConfiguration(): Any =
            configuration.javaClass.getField("windowConfiguration").get(configuration)
    }

    companion object {
        @JvmStatic
        @Throws(ReflectiveOperationException::class)
        fun connect(): LiveTaskCompat {
            val manager = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
                ?: throw IllegalStateException("任务服务不可用")
            return LiveTaskCompat(manager, Build.VERSION.SDK_INT)
        }

        private fun legacyOwner(children: IntArray?, users: IntArray?): Int {
            // StackInfo.userId is the foreground profile, not the owner of each leaf task.
            if (children == null || users == null || users.isEmpty() || children.size != users.size) return -1
            val owner = users[0]
            for (user in users) if (user != owner) return -1
            return owner
        }
    }
}
