package cn.paperfly.workbench.live

import android.annotation.SuppressLint
import java.lang.reflect.Method

/** WindowOrganizer operations used to pause and hand off service-owned tasks. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal class LiveTaskTransaction {
    private val transactionType: Class<*>
    private val organizer: Any
    private val hidden: Method
    private val focusable: Method?
    private val reorder: Method?
    private val apply: Method

    init {
        val tokenType = Class.forName("android.window.WindowContainerToken")
        transactionType = Class.forName("android.window.WindowContainerTransaction")
        val organizerType = Class.forName("android.window.WindowOrganizer")
        organizer = organizerType.getConstructor().newInstance()
        hidden = transactionType.getMethod("setHidden", tokenType, Boolean::class.javaPrimitiveType)
        focusable = optionalMethod(transactionType, "setFocusable", tokenType)
        reorder = optionalMethod(transactionType, "reorder", tokenType)
        apply = organizerType.getMethod("applyTransaction", transactionType)
    }

    fun create(): Any = transactionType.getConstructor().newInstance()

    fun canReorder(): Boolean = reorder != null

    fun setHidden(transaction: Any, token: Any?, value: Boolean) {
        hidden.invoke(transaction, token, value)
    }

    fun setFocusableIfSupported(transaction: Any, token: Any?, value: Boolean) {
        focusable?.invoke(transaction, token, value)
    }

    fun putBehind(transaction: Any, token: Any?) {
        reorder?.invoke(transaction, token, false)
    }

    fun apply(transaction: Any) {
        apply.invoke(organizer, transaction)
    }

    fun show(token: Any?, withTransition: Boolean) {
        val transaction = create()
        setHidden(transaction, token, false)
        if (withTransition) {
            try {
                val windowManager = Class.forName("android.view.WindowManager")
                val toFront = windowManager.getField("TRANSIT_TO_FRONT").getInt(null)
                organizer.javaClass.getMethod("startNewTransition", Int::class.javaPrimitiveType, transactionType)
                    .invoke(organizer, toFront, transaction)
                return
            } catch (unavailable: ReflectiveOperationException) {
                // A vendor rejection must never leave the task forced hidden.
                android.util.Log.w("WorkbenchLive", "Task reveal transition unavailable", unavailable)
            } catch (unavailable: RuntimeException) {
                android.util.Log.w("WorkbenchLive", "Task reveal transition unavailable", unavailable)
            } catch (unavailable: LinkageError) {
                android.util.Log.w("WorkbenchLive", "Task reveal transition unavailable", unavailable)
            }
        }
        apply(transaction)
    }

    private companion object {
        private fun optionalMethod(owner: Class<*>, name: String, tokenType: Class<*>): Method? = try {
            owner.getMethod(name, tokenType, Boolean::class.javaPrimitiveType)
        } catch (unavailable: NoSuchMethodException) {
            null
        }
    }
}
