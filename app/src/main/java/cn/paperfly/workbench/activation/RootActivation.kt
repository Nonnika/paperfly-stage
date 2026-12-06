package cn.paperfly.workbench.activation

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import android.os.SystemClock
import android.os.UserHandle
import cn.paperfly.workbench.bridge.ActivationHost
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Starts only the built-in helper, using an explicit or previously verified Root authorization. */
class RootActivation private constructor(context: Context) {
    fun interface Listener {
        fun changed(state: Snapshot)
    }

    class Snapshot internal constructor(result: RootActivationPolicy.Result?, @JvmField val automatic: Boolean) {
        @JvmField val busy: Boolean = result == RootActivationPolicy.Result.RUNNING
        @JvmField val successful: Boolean = result == RootActivationPolicy.Result.SUCCESS
        @JvmField val message: String = result?.message ?: ""
    }

    private class Attempt(@JvmField val automatic: Boolean) {
        @JvmField val request: UUID = UUID.randomUUID()
        @Volatile
        @JvmField var canceled = false
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val listeners = HashSet<Listener>()
    private val policy = RootActivationPolicy()
    private val preferences: SharedPreferences =
        context.getSharedPreferences("root_activation", Context.MODE_PRIVATE)
    private val diagnosticsPreferences: SharedPreferences =
        context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE)
    private val diagnostics = ActivationDiagnostics.get(context)
    private var attempt: Attempt? = null
    private var snapshot = Snapshot(null, false)

    fun snapshot(): Snapshot = snapshot

    fun observe(listener: Listener) {
        listeners.add(listener)
    }

    fun unobserve(listener: Listener) {
        listeners.remove(listener)
    }

    fun autoEnabled(): Boolean = preferences.getBoolean("auto", true)

    fun setAutoEnabled(enabled: Boolean) {
        preferences.edit().putBoolean("auto", enabled).apply()
    }

    fun activate(): Boolean = start(false)

    fun activateAutomatically(): Boolean =
        supported() && policy.canStartAutomatically(
            autoEnabled(), preferences.getBoolean("verified", false), ActivationHost.ready(),
        ) && start(true)

    private fun start(automatic: Boolean): Boolean {
        if (!supported() || attempt != null || !ActivationAttempt.acquire()) return false
        val next = Attempt(automatic)
        if (!ActivationHost.beginRoot(next.request)) {
            ActivationAttempt.release()
            return false
        }
        attempt = next
        if (automatic) policy.automaticStarted()
        diagnostics.record("root begin automatic=" + automatic)
        publish(RootActivationPolicy.Result.RUNNING, automatic)
        worker.execute { run(next) }
        return true
    }

    fun cancel() {
        val current = attempt ?: return
        current.canceled = true
        ActivationHost.cancelRoot(current.request)
    }

    private fun run(current: Attempt) {
        var result: RootActivationPolicy.Result?
        var candidate: IBinder? = null
        try {
            result = launch(current)
            if (result == null) {
                diagnostics.record("root waiting for binder")
                candidate = awaitCandidate(current)
                result = if (candidate == null) RootActivationPolicy.Result.NO_SERVICE else RootActivationPolicy.Result.SUCCESS
            }
        } catch (stopped: InterruptedException) {
            Thread.currentThread().interrupt()
            result = RootActivationPolicy.Result.CANCELED
        } catch (failed: RuntimeException) {
            result = RootActivationPolicy.Result.START_FAILED
        }
        val completed = result
        val verified = candidate
        main.post { finish(current, completed, verified) }
    }

    private fun launch(current: Attempt): RootActivationPolicy.Result? {
        if (current.canceled) return RootActivationPolicy.Result.CANCELED
        val process = try {
            startSu(ActivationHost.rootStartupCommand(current.request))
        } catch (unavailable: IOException) {
            return RootActivationPolicy.Result.SU_UNAVAILABLE
        }
        try {
            val deadline = SystemClock.elapsedRealtime() + LAUNCH_TIMEOUT_MS
            while (!current.canceled) {
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining <= 0) return RootActivationPolicy.Result.TIMED_OUT
                if (process.waitFor(minOf(remaining, POLL_MS), TimeUnit.MILLISECONDS)) {
                    return RootActivationPolicy.launchFailure(process.exitValue())
                }
            }
            return RootActivationPolicy.Result.CANCELED
        } finally {
            if (process.isAlive) process.destroyForcibly()
            try {
                process.outputStream.close()
            } catch (ignored: IOException) {
            }
        }
    }

    private fun awaitCandidate(current: Attempt): IBinder? {
        val deadline = SystemClock.elapsedRealtime() + ATTACH_TIMEOUT_MS
        var candidate: IBinder? = null
        var stableSince = 0L
        while (!current.canceled && !ActivationHost.ready()) {
            val now = SystemClock.elapsedRealtime()
            val incoming = ActivationHost.rootCandidate(current.request)
            if (incoming != null && incoming.pingBinder()) {
                if (incoming !== candidate) {
                    candidate = incoming
                    stableSince = now
                }
                if (now - stableSince >= STABILITY_MS) return candidate
            } else {
                candidate = null
            }
            if (now >= deadline) break
            try {
                Thread.sleep(minOf(POLL_MS, deadline - now))
            } catch (stopped: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
        }
        return null
    }

    private fun finish(current: Attempt, rawResult: RootActivationPolicy.Result?, verified: IBinder?) {
        var result = rawResult
        if (current.canceled) {
            result = RootActivationPolicy.Result.CANCELED
        } else if (ActivationHost.ready()) {
            result = RootActivationPolicy.Result.ALREADY_CONNECTED
        } else if (result == RootActivationPolicy.Result.SUCCESS) {
            try {
                if (!ActivationHost.confirmRoot(current.request, verified!!)) {
                    result = RootActivationPolicy.Result.NO_SERVICE
                }
            } catch (detached: RemoteException) {
                result = RootActivationPolicy.Result.NO_SERVICE
            }
        }
        ActivationHost.cancelRoot(current.request)
        attempt = null
        ActivationAttempt.release()
        diagnostics.record("root result=" + (result?.name ?: "null"))
        if (result == RootActivationPolicy.Result.SUCCESS) {
            preferences.edit().putBoolean("verified", true).apply()
            diagnosticsPreferences.edit().putString("method", "root").putInt("service_uid", 0)
                .putLong("activated_at", System.currentTimeMillis())
                .remove("adb_connection_closed").apply()
        }
        publish(result, current.automatic)
    }

    private fun publish(result: RootActivationPolicy.Result?, automatic: Boolean) {
        snapshot = Snapshot(result, automatic)
        for (listener in ArrayList(listeners)) listener.changed(snapshot)
    }

    companion object {
        private const val LAUNCH_TIMEOUT_MS = 15000L
        private const val ATTACH_TIMEOUT_MS = 12000L
        private const val STABILITY_MS = 600L
        private const val POLL_MS = 100L
        private val SU_COMMANDS = arrayOf("su", "/system/bin/su", "/system/xbin/su", "/sbin/su")

        @Volatile
        private var instance: RootActivation? = null

        @JvmStatic
        @Synchronized
        fun get(context: Context): RootActivation =
            instance ?: RootActivation(context.applicationContext).also { instance = it }

        @JvmStatic
        fun supported(): Boolean {
            val primaryUser = android.os.Process.myUserHandle() == UserHandle.getUserHandleForUid(0)
            return RootActivationPolicy.supported(Build.VERSION.SDK_INT, primaryUser)
        }

        @Throws(IOException::class)
        private fun startSu(command: String): java.lang.Process {
            var unavailable = IOException("No accessible su executable")
            for (executable in SU_COMMANDS) {
                try {
                    return ProcessBuilder(executable, "-c", command)
                        .redirectErrorStream(true).redirectOutput(File("/dev/null")).start()
                } catch (error: IOException) {
                    unavailable = error
                }
            }
            throw unavailable
        }
    }
}
