package cn.paperfly.workbench.live

import android.annotation.SuppressLint
import android.os.Binder
import cn.paperfly.workbench.bridge.WorkbenchService
import java.lang.reflect.InvocationTargetException

/** Uses system-checked task transactions from the USB-activated shell process. */
internal object TaskTransactionBridge {
    // This code runs in app_process with shell UID; system Binder permission checks still apply.
    @JvmStatic
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun requestFreeform(target: WorkbenchService.TaskRecord, user: Int): String {
        val uid = android.os.Process.myUid()
        if (uid != 2000 && uid != 0) return "未转换：请先完成无线或 USB 激活。"
        val identity = Binder.clearCallingIdentity()
        return try {
            var matched: LiveTaskCompat.Root? = null
            for (root in LiveTaskCompat.connect().roots()) {
                if (root.id != target.id) continue
                if (!isIsolatedTarget(
                        root.id, target.id, root.displayId, root.userId, user,
                        root.activityType(), root.windowingMode(), root.children(),
                    ) || root.baseActivity == null ||
                    root.baseActivity!!.flattenToString() != target.component
                ) {
                    return "未转换：任务身份、用户或任务组已变化。"
                }
                if (matched != null) return "未转换：任务身份不唯一。"
                matched = root
            }
            if (matched == null) return "未转换：没有找到可独立调整的目标任务。"
            val token = matched!!.token ?: return "未转换：系统没有提供任务令牌。"
            val tokenClass = Class.forName("android.window.WindowContainerToken")
            val transactionClass = Class.forName("android.window.WindowContainerTransaction")
            val transaction = transactionClass.getConstructor().newInstance()
            transactionClass.getMethod("setWindowingMode", tokenClass, Int::class.javaPrimitiveType)
                .invoke(transaction, token, 5)
            transactionClass.getMethod("reorder", tokenClass, Boolean::class.javaPrimitiveType)
                .invoke(transaction, token, true)
            val organizerClass = Class.forName("android.window.WindowOrganizer")
            organizerClass.getMethod("applyTransaction", transactionClass)
                .invoke(organizerClass.getConstructor().newInstance(), transaction)
            "已提交系统任务切换请求，等待回读确认；没有修改系统设置。"
        } catch (exception: ReflectiveOperationException) {
            unavailable(exception)
        } catch (exception: RuntimeException) {
            unavailable(exception)
        } catch (error: LinkageError) {
            unavailable(error)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    /** Never convert a shared root, another display/user, Home, PiP, or a task container. */
    @JvmStatic
    fun isIsolatedTarget(
        actualId: Int,
        expectedId: Int,
        display: Int,
        owner: Int,
        expectedUser: Int,
        activityType: Int,
        windowMode: Int,
        children: IntArray?,
    ): Boolean = expectedId >= 0 && actualId == expectedId && display == 0 &&
        owner == expectedUser && expectedUser >= 0 && activityType == 1 && windowMode == 1 &&
        children != null && children.size == 1 && children[0] == expectedId

    private fun unavailable(exception: Throwable): String {
        val cause = if (exception is InvocationTargetException && exception.cause != null) {
            exception.cause!!
        } else {
            exception
        }
        return "系统任务切换不可用：" + cause.javaClass.simpleName +
            if (cause.message == null) "" else " · " + cause.message
    }
}
