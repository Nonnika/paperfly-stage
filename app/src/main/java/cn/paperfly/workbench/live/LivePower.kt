package cn.paperfly.workbench.live

import android.annotation.SuppressLint
import android.content.Context
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import java.lang.reflect.Method
import java.util.function.IntPredicate

/** Refreshes only engine-owned display power groups when their live window receives input or focus. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal class LivePower(private val backend: Backend, private val off: IntPredicate) {
    interface Backend {
        @Throws(Exception::class)
        fun activity(display: Int)

        @Throws(Exception::class)
        fun wake(display: Int)
    }

    fun input(display: Int) {
        try {
            backend.activity(display)
        } catch (ignored: Exception) {
        } catch (ignored: LinkageError) {
        }
    }

    fun focus(display: Int) {
        try {
            if (off.test(display)) backend.wake(display)
            backend.activity(display)
        } catch (ignored: Exception) {
        } catch (ignored: LinkageError) {
        }
    }

    companion object {
        @JvmStatic
        fun create(context: Context): LivePower? {
            return try {
                val binder = Class.forName("android.os.ServiceManager")
                    .getMethod("getService", String::class.java).invoke(null, "power") as IBinder
                val remote = Class.forName("android.os.IPowerManager\$Stub")
                    .getMethod("asInterface", IBinder::class.java).invoke(null, binder)
                val activity: Method = remote.javaClass.getMethod(
                    "userActivity", Int::class.javaPrimitiveType, Long::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                )
                val wake: Method = remote.javaClass.getMethod(
                    "wakeUpWithDisplayId", Long::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                    String::class.java, String::class.java, Int::class.javaPrimitiveType,
                )
                val interactive: Method = remote.javaClass.getMethod("isDisplayInteractive", Int::class.javaPrimitiveType)
                val packageName = context.packageName
                val backend = object : Backend {
                    override fun activity(display: Int) {
                        activity.invoke(remote, display, SystemClock.uptimeMillis(), 1, 0)
                    }

                    override fun wake(display: Int) {
                        wake.invoke(remote, SystemClock.uptimeMillis(), 0, "OpenWorkbench resume", packageName, display)
                    }
                }
                LivePower(backend) { id ->
                    try {
                        !(interactive.invoke(remote, id) as Boolean)
                    } catch (error: Exception) {
                        throw RuntimeException(error)
                    }
                }
            } catch (error: Exception) {
                Log.w("WorkbenchLive", "Per-display power controls unavailable", error)
                null
            } catch (error: LinkageError) {
                Log.w("WorkbenchLive", "Per-display power controls unavailable", error)
                null
            }
        }
    }
}
