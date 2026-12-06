package cn.paperfly.workbench.bridge

import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import cn.paperfly.workbench.IWorkbenchService
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet

internal object BridgeState {
    enum class AttachResult { ATTACHED, PENDING, IN_USE, REJECTED }

    private class Connection(@JvmField val binder: IBinder, @JvmField val source: BridgeSource)

    @Volatile
    private var connection: Connection? = null
    // Guarded by the class monitor. A detached helper from a canceled launch cannot publish itself.
    private var rootRequest: UUID? = null
    private var candidate: IBinder? = null
    private var shizukuRequest: UUID? = null
    private val MAIN = Handler(Looper.getMainLooper())
    private val LISTENERS = CopyOnWriteArraySet<Runnable>()

    @JvmStatic
    @Synchronized
    @Throws(RemoteException::class)
    fun attach(incoming: IBinder, uid: Int, request: String?): AttachResult {
        val source = BridgeSource.standalone(uid)
        if (source == BridgeSource.NONE) return AttachResult.REJECTED
        val current = liveConnection()
        if (current != null && current.binder === incoming && current.source == source) return AttachResult.ATTACHED
        if (!sourceOf(current).allowsStandaloneAttach(source, shizukuRequest != null)) {
            // A standalone helper can retry if the pending UserService does not connect.
            return if (current == null) AttachResult.PENDING else AttachResult.IN_USE
        }
        if (source == BridgeSource.ROOT && request != null) {
            if (rootRequest == null || rootRequest.toString() != request) return AttachResult.REJECTED
            if (candidate != null && candidate !== incoming) return AttachResult.IN_USE
            candidate = incoming
            return AttachResult.PENDING
        }
        publish(incoming, source)
        return AttachResult.ATTACHED
    }

    @JvmStatic
    @Synchronized
    fun beginRoot(request: UUID): Boolean {
        if (rootRequest != null || shizukuRequest != null || liveConnection() != null) return false
        rootRequest = request
        return true
    }

    @JvmStatic
    @Synchronized
    fun rootCandidate(request: UUID): IBinder? = if (request == rootRequest) candidate else null

    @JvmStatic
    @Synchronized
    @Throws(RemoteException::class)
    fun confirmRoot(request: UUID, verified: IBinder?): Boolean {
        if (verified == null || verified !== rootCandidate(request) || liveConnection() != null) return false
        publish(verified, BridgeSource.ROOT)
        cancelRoot(request)
        return true
    }

    @JvmStatic
    @Synchronized
    fun cancelRoot(request: UUID) {
        if (request != rootRequest) return
        rootRequest = null
        candidate = null
    }

    @JvmStatic
    @Synchronized
    fun beginShizuku(request: UUID): Boolean {
        if (shizukuRequest != null || rootRequest != null || liveConnection() != null) return false
        shizukuRequest = request
        return true
    }

    @JvmStatic
    @Synchronized
    @Throws(RemoteException::class)
    fun attachShizuku(request: UUID, incoming: IBinder?): Boolean {
        if (!sourceOf(liveConnection()).allowsShizukuAttach(request == shizukuRequest)) return false
        if (incoming == null || IWorkbenchService.DESCRIPTOR != incoming.interfaceDescriptor) return false
        publish(incoming, BridgeSource.SHIZUKU)
        cancelShizuku(request)
        return true
    }

    @JvmStatic
    @Synchronized
    fun cancelShizuku(request: UUID) {
        if (request == shizukuRequest) shizukuRequest = null
    }

    @JvmStatic
    @Throws(RemoteException::class)
    private fun publish(incoming: IBinder, source: BridgeSource) {
        if (!incoming.pingBinder()) throw RemoteException("辅助进程未响应")
        val next = Connection(incoming, source)
        incoming.linkToDeath({
            synchronized(BridgeState::class.java) {
                if (connection === next) {
                    connection = null
                    announce()
                }
            }
        }, 0)
        connection = next
        announce()
    }

    private fun liveConnection(): Connection? {
        val current = connection
        return if (current != null && current.binder.pingBinder()) current else null
    }

    private fun sourceOf(current: Connection?): BridgeSource = current?.source ?: BridgeSource.NONE

    @JvmStatic
    fun readyFrom(source: BridgeSource): Boolean = sourceOf(liveConnection()) == source

    @JvmStatic
    fun service(): IWorkbenchService? = liveConnection()?.let { IWorkbenchService.Stub.asInterface(it.binder) }

    @JvmStatic
    fun add(listener: Runnable) {
        LISTENERS.add(listener)
        MAIN.post(listener)
    }

    @JvmStatic
    fun remove(listener: Runnable) {
        LISTENERS.remove(listener)
    }

    private fun announce() {
        for (listener in LISTENERS) MAIN.post(listener)
    }
}
