package cn.paperfly.workbench.activation

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.RemoteException
import android.os.UserHandle
import android.widget.Toast
import cn.paperfly.workbench.BuildConfig
import cn.paperfly.workbench.bridge.ActivationHost
import cn.paperfly.workbench.bridge.ShizukuWorkbenchService
import java.util.LinkedHashSet
import java.util.UUID
import java.util.concurrent.Executors
import rikka.shizuku.Shizuku

/** Process-scoped Shizuku activation. All connection transitions run on the main thread. */
class ShizukuActivation private constructor(private val context: Context) {
    enum class State {
        NOT_INSTALLED, NOT_RUNNING, UNSUPPORTED, NEEDS_PERMISSION, PERMISSION_DENIED,
        READY, CONNECTING, CONNECTED, FAILED, IN_USE,
    }

    private inner class Binding : ServiceConnection {
        @JvmField val request: UUID = UUID.randomUUID()
        @JvmField val manager: IBinder? = Shizuku.getBinder()
        @JvmField val permissionRequest: Int = ++nextPermissionRequest
        @JvmField var requestedBind = false
        @JvmField var helper: IBinder? = null

        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            main.post { if (binder != null) acceptHelper(this, binder) }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            main.post {
                if (this === binding) fail(State.FAILED, "service_disconnected")
                if (this === connected) bridgeChanged()
            }
        }
    }

    private val preferences: SharedPreferences =
        context.getSharedPreferences("shizuku_activation", Context.MODE_PRIVATE)
    private val diagnostics = ActivationDiagnostics.get(context)
    private val serviceArgs: Shizuku.UserServiceArgs =
        // A daemon service outlives the App process, so a background kill no longer drops the
        // authorization; the next process binds to the same Binder. Disconnect still destroys it.
        Shizuku.UserServiceArgs(ComponentName(context, ShizukuWorkbenchService::class.java))
            .daemon(true)
            .processNameSuffix("shizuku_workbench")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val listeners = LinkedHashSet<Runnable>()
    private val connectTimeout = Runnable { fail(State.FAILED, "timeout") }
    private var nextPermissionRequest = 0
    private var binding: Binding? = null
    private var connected: Binding? = null
    private var stopping: IBinder? = null
    private var ownsStopSlot = false
    private var failure: State? = null

    init {
        Shizuku.addBinderReceivedListenerSticky({ managerChanged() }, main)
        Shizuku.addBinderDeadListener({ managerChanged() }, main)
        Shizuku.addRequestPermissionResultListener({ request, result -> permissionResult(request, result) }, main)
        ActivationHost.observe { bridgeChanged() }
    }

    fun addListener(listener: Runnable) {
        listeners.add(listener)
    }

    fun removeListener(listener: Runnable) {
        listeners.remove(listener)
    }

    fun isActivating(): Boolean = binding != null

    fun state(): State {
        if (binding != null || stopping != null) return State.CONNECTING
        if (ActivationHost.shizukuReady()) return State.CONNECTED
        val available = availability()
        if (available == State.NOT_INSTALLED) return available
        if (ActivationHost.ready()) return State.IN_USE
        if (failure == State.FAILED && available == State.READY) return failure!!
        return available
    }

    fun installedManagerPackage(): String? {
        for (pkg in MANAGER_PACKAGES) {
            try {
                context.packageManager.getPackageInfo(pkg, 0)
                return pkg
            } catch (_: PackageManager.NameNotFoundException) {
            }
        }
        return null
    }

    fun canRequestPermission(): Boolean = try {
        Shizuku.pingBinder() && !Shizuku.isPreV11() && !Shizuku.shouldShowRequestPermissionRationale()
    } catch (_: RuntimeException) {
        false
    }

    fun autoEnabled(): Boolean = preferences.getBoolean("auto", true)

    fun setAutoEnabled(enabled: Boolean) {
        preferences.edit().putBoolean("auto", enabled).apply()
        publish()
    }

    fun refresh() {
        failure = null
        publish()
    }

    private fun availability(): State {
        if (!primaryUser()) return State.UNSUPPORTED
        return try {
            if (!Shizuku.pingBinder()) {
                return if (installedManagerPackage() != null) State.NOT_RUNNING else State.NOT_INSTALLED
            }
            if (Shizuku.isPreV11()) return State.UNSUPPORTED
            if (!ShizukuAccess.supported(Shizuku.getVersion(), Shizuku.getUid(), Build.VERSION.SDK_INT, true)) {
                return State.UNSUPPORTED
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return State.READY
            if (failure == State.PERMISSION_DENIED || Shizuku.shouldShowRequestPermissionRationale()) {
                return State.PERMISSION_DENIED
            }
            State.NEEDS_PERMISSION
        } catch (disconnected: RuntimeException) {
            if (installedManagerPackage() != null) State.NOT_RUNNING else State.NOT_INSTALLED
        }
    }

    fun activate() {
        val current = state()
        val needsRequest =
            current == State.NEEDS_PERMISSION || (current == State.PERMISSION_DENIED && canRequestPermission())
        if (current == State.READY || current == State.FAILED || needsRequest) {
            if (!start(needsRequest)) {
                Toast.makeText(context, "已有激活操作正在处理，请稍候", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun activateAutomatically(): Boolean =
        autoEnabled() && state() == State.READY && start(false)

    private fun start(requestPermission: Boolean): Boolean {
        if (!ActivationAttempt.acquire()) return false
        val next = Binding()
        if (ActivationHost.ready() || !Shizuku.pingBinder()) {
            ActivationAttempt.release()
            return false
        }
        val shouldRequest = requestPermission || try {
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED
        } catch (_: RuntimeException) {
            false
        }
        binding = next
        failure = null
        if (shouldRequest) {
            main.postDelayed(connectTimeout, 60000)
            try {
                Shizuku.requestPermission(next.permissionRequest)
            } catch (error: RuntimeException) {
                fail(State.FAILED, "permission_request_failed")
            }
        } else {
            bind(next)
        }
        publish()
        return true
    }

    private fun permissionResult(request: Int, result: Int) {
        val current = binding ?: return
        if (current.permissionRequest != request || current.requestedBind) return
        if (current.manager != Shizuku.getBinder()) {
            fail(State.FAILED, "manager_changed")
        } else if (result == PackageManager.PERMISSION_GRANTED) {
            bind(current)
        } else {
            fail(State.PERMISSION_DENIED, "permission_denied")
        }
    }

    private fun bind(current: Binding) {
        if (!ActivationHost.beginShizuku(current.request)) {
            fail(State.FAILED, "helper_already_active")
            return
        }
        main.removeCallbacks(connectTimeout)
        main.postDelayed(connectTimeout, 10000)
        current.requestedBind = true
        try {
            Shizuku.bindUserService(serviceArgs, current)
        } catch (error: RuntimeException) {
            fail(State.FAILED, "bind_failed")
        }
    }

    private fun acceptHelper(current: Binding, helper: IBinder) {
        if (binding !== current || current.manager != Shizuku.getBinder()) return
        val uid: Int = try {
            val value = Shizuku.getUid()
            if (!ActivationHost.attachShizuku(current.request, helper)) {
                fail(State.FAILED, "attach_rejected")
                return
            }
            value
        } catch (error: RemoteException) {
            fail(State.FAILED, "attach_failed")
            return
        } catch (error: RuntimeException) {
            fail(State.FAILED, "attach_failed")
            return
        }
        current.helper = helper
        connected = current
        finishBinding()
        preferences.edit().putBoolean("auto", true).apply()
        context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE).edit()
            .putString("method", "shizuku").putInt("service_uid", uid)
            .putLong("activated_at", System.currentTimeMillis()).remove("adb_connection_closed").apply()
        diagnostics.record("shizuku attached uid=$uid")
        publish()
    }

    private fun fail(result: State, reason: String) {
        val current = binding ?: return
        failure = result
        diagnostics.record("shizuku $reason")
        if (current.requestedBind) unbind(current, true)
        ActivationHost.cancelShizuku(current.request)
        finishBinding()
        publish()
    }

    private fun finishBinding() {
        binding = null
        main.removeCallbacks(connectTimeout)
        ActivationAttempt.release()
    }

    private fun unbind(current: Binding, remove: Boolean) {
        if (current.manager != Shizuku.getBinder()) return
        try {
            if (remove) Shizuku.unbindUserService(serviceArgs, current, true)
        } catch (disconnected: RuntimeException) {
            diagnostics.record("shizuku remote unbind failed")
        } finally {
            // 13.1.5 may reach the manager even for remove=false. After manager death
            // the SDK also clears the callback when the UserService Binder dies.
            try {
                if (current.manager == Shizuku.getBinder()) {
                    Shizuku.unbindUserService(serviceArgs, current, false)
                }
            } catch (disconnected: RuntimeException) {
                diagnostics.record("shizuku callback unbind failed")
            }
        }
    }

    fun disconnect() {
        val helper = ActivationHost.connectedHelper()
        if (helper == null || stopping != null || !ActivationAttempt.acquire()) return
        if (ActivationHost.shizukuReady()) preferences.edit().putBoolean("auto", false).apply()
        stop(helper, true)
    }

    private fun stop(helper: IBinder, explicit: Boolean) {
        if (stopping != null) return
        stopping = helper
        ownsStopSlot = explicit
        worker.execute {
            try {
                ActivationHost.stopHelper(helper)
            } catch (ended: RemoteException) {
                // destroy normally ends the remote process before the transaction replies.
            } catch (ended: RuntimeException) {
            }
            main.post { bridgeChanged() }
        }
        main.postDelayed({
            if (stopping !== helper) return@postDelayed
            bridgeChanged()
            if (stopping !== helper) return@postDelayed
            finishStop()
            diagnostics.record("shizuku channel disconnect timed out")
            if (explicit) Toast.makeText(context, "连接尚未断开，请稍候重试", Toast.LENGTH_LONG).show()
            publish()
        }, 10000)
        publish()
    }

    private fun finishStop() {
        stopping = null
        if (ownsStopSlot) ActivationAttempt.release()
        ownsStopSlot = false
    }

    private fun bridgeChanged() {
        val current = ActivationHost.connectedHelper()
        if (stopping != null && stopping != current) finishStop()
        val active = connected
        if (active != null && active.helper != current) {
            unbind(active, false)
            connected = null
        }
        publish()
    }

    private fun managerChanged() {
        val manager = Shizuku.getBinder()
        failure = null
        val current = binding
        if (current != null && current.manager != manager) fail(State.FAILED, "manager_changed")
        val active = connected
        if (active != null && active.manager != manager && active.helper == ActivationHost.connectedHelper()) {
            // Some manager versions leave the UserService running after an abrupt manager exit.
            active.helper?.let { stop(it, false) }
        }
        // Shizuku kills every UserService when its own service restarts. Daemon mode keeps the
        // process across app deaths, but only this manager callback brings the channel back after a
        // manager restart or update, so re-bind here instead of waiting for the user to reopen.
        if (manager != null && binding == null && connected == null && autoEnabled() &&
            shizukuPreferred() && !ActivationHost.ready() && availability() == State.READY
        ) {
            start(false)
        }
        publish()
    }

    /** Daemon mode must not override a channel the user picked explicitly. */
    private fun shizukuPreferred(): Boolean {
        val method = context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE)
            .getString("method", null)
        return method == null || method == "shizuku"
    }

    private fun publish() {
        for (listener in ArrayList(listeners)) listener.run()
    }

    companion object {
        const val MANAGER_PACKAGE = "moe.shizuku.privileged.api"
        val MANAGER_PACKAGES = listOf(MANAGER_PACKAGE, "roro.stellar.manager")

        @SuppressLint("StaticFieldLeak") // The singleton holds only the application Context.
        @Volatile
        private var instance: ShizukuActivation? = null

        @JvmStatic
        @Synchronized
        fun get(context: Context): ShizukuActivation =
            instance ?: ShizukuActivation(context.applicationContext).also { instance = it }

        private fun primaryUser(): Boolean =
            Process.myUserHandle() == UserHandle.getUserHandleForUid(0)
    }
}
