package cn.paperfly.workbench.bridge

import android.content.Context
import android.os.IBinder
import android.os.RemoteException
import cn.paperfly.workbench.IWorkbenchService
import java.io.IOException
import java.util.UUID

/** Fixed launch and typed Binder boundary for local activation. */
object ActivationHost {
    @JvmStatic
    fun ready(): Boolean = BridgeState.service() != null

    @JvmStatic
    fun observe(observer: Runnable) {
        BridgeState.add(observer)
    }

    @JvmStatic
    fun unobserve(observer: Runnable) {
        BridgeState.remove(observer)
    }

    @JvmStatic
    @Throws(IOException::class)
    fun startupCommand(context: Context): String = Activation.scriptBody(context)

    @JvmStatic
    fun rootReady(): Boolean = BridgeState.readyFrom(BridgeSource.ROOT)

    @JvmStatic
    fun shellReady(): Boolean = BridgeState.readyFrom(BridgeSource.SHELL)

    @JvmStatic
    fun shizukuReady(): Boolean = BridgeState.readyFrom(BridgeSource.SHIZUKU)

    @JvmStatic
    fun beginShizuku(request: UUID): Boolean = BridgeState.beginShizuku(request)

    @JvmStatic
    @Throws(RemoteException::class)
    fun attachShizuku(request: UUID, binder: IBinder): Boolean = BridgeState.attachShizuku(request, binder)

    @JvmStatic
    fun cancelShizuku(request: UUID) {
        BridgeState.cancelShizuku(request)
    }

    @JvmStatic
    fun connectedHelper(): IBinder? = BridgeState.service()?.asBinder()

    @JvmStatic
    @Throws(RemoteException::class)
    fun stopHelper(binder: IBinder) {
        if (binder == connectedHelper()) IWorkbenchService.Stub.asInterface(binder).destroy()
    }

    @JvmStatic
    fun rootStartupCommand(request: UUID): String = Activation.rootScriptBody(request)

    @JvmStatic
    fun beginRoot(request: UUID): Boolean = BridgeState.beginRoot(request)

    @JvmStatic
    fun rootCandidate(request: UUID): IBinder? = BridgeState.rootCandidate(request)

    @JvmStatic
    @Throws(RemoteException::class)
    fun confirmRoot(request: UUID, candidate: IBinder): Boolean = BridgeState.confirmRoot(request, candidate)

    @JvmStatic
    fun cancelRoot(request: UUID) {
        BridgeState.cancelRoot(request)
    }
}
