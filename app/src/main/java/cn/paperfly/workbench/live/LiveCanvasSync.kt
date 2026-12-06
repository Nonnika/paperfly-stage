package cn.paperfly.workbench.live

import android.annotation.SuppressLint
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import android.view.SurfaceControl
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Service-only BLAST callback. Waits for resized apps to draw before publishing their geometry. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal class LiveCanvasSync private constructor() : Binder() {
    private val ready = CountDownLatch(1)
    private val transactionCode: Int
    @Volatile
    private var frameAfter = 0L
    @Volatile
    private var failure: RuntimeException? = null

    init {
        val code = Class.forName(DESCRIPTOR + "\$Stub").getDeclaredField("TRANSACTION_onTransactionReady")
        code.isAccessible = true
        transactionCode = code.getInt(null)
    }

    @Throws(RemoteException::class)
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == INTERFACE_TRANSACTION) {
            reply?.writeString(DESCRIPTOR)
            return true
        }
        if (code != transactionCode) return super.onTransact(code, data, reply, flags)
        data.enforceInterface(DESCRIPTOR)
        data.readInt() // Sync ID: each callback belongs to one request.
        val transaction = data.readTypedObject(SurfaceControl.Transaction.CREATOR)
        try {
            if (transaction == null) throw IllegalStateException("应用画布事务为空")
            frameAfter = System.nanoTime()
            transaction.apply()
        } catch (error: RuntimeException) {
            failure = error
        } finally {
            transaction?.close()
            ready.countDown()
        }
        return true
    }

    companion object {
        private const val DESCRIPTOR = "android.window.IWindowContainerTransactionCallback"

        @JvmStatic
        @Throws(Exception::class)
        fun apply(transaction: Any, transactionType: Class<*>): Long {
            val callback = LiveCanvasSync()
            val callbackType = Class.forName(DESCRIPTOR)
            val endpoint = Class.forName(DESCRIPTOR + "\$Stub")
                .getMethod("asInterface", IBinder::class.java)
                .invoke(null, callback as IBinder)
            val manager = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
                ?: throw IllegalStateException("窗口组织服务不可用")
            val controller = manager.javaClass.getMethod("getWindowOrganizerController").invoke(manager)
            controller.javaClass.getMethod("applySyncTransaction", transactionType, callbackType)
                .invoke(controller, transaction, endpoint)
            if (!callback.ready.await(6, TimeUnit.SECONDS)) throw IllegalStateException("等待应用画布超时")
            callback.failure?.let { throw it }
            return callback.frameAfter
        }
    }
}
