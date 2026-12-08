package cn.paperfly.workbench.activation

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import cn.paperfly.workbench.bridge.ActivationHost
import io.github.muntashirakon.adb.AdbConnection
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.PairingConnectionCtx
import java.io.Closeable
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** User-initiated local ADB bootstrap. Window operations continue exclusively through the Binder. */
class WirelessActivation private constructor(private val context: Context) {
    fun interface Listener {
        fun changed(state: Snapshot)
    }

    class Snapshot internal constructor(
        @JvmField val message: String,
        @JvmField val busy: Boolean,
        @JvmField val pairingPort: Int,
        @JvmField val connectPort: Int,
    ) {
        @JvmField val ready: Boolean = ActivationHost.ready()
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val listeners = HashSet<Listener>()
    private val discoveryOwners: MutableSet<Any> =
        Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
    private val ports = Object()
    private val discovery: LocalAdbDiscovery
    private val diagnostics = ActivationDiagnostics.get(context)
    @Volatile
    private var pairingPort = 0
    @Volatile
    private var connectPort = 0
    @Volatile
    private var generation = 0
    @Volatile
    private var connectCandidates: Array<AdbEndpointCatalog.Endpoint> = emptyArray()
    @Volatile
    private var current: Closeable? = null
    private var busy = false
    @Volatile
    private var phase = "idle"
    private var message = "开启系统无线调试后，可在本机配对并激活"

    init {
        discovery = LocalAdbDiscovery(context, LocalAdbDiscovery.Listener { pairing, connect ->
            pairingPort = pairing
            connectCandidates = connect
            connectPort = if (connect.isEmpty()) 0 else connect[0].port
            synchronized(ports) { ports.notifyAll() }
            publish()
        }, diagnostics)
        ActivationHost.observe {
            if (!busy) {
                message = when {
                    ActivationHost.shizukuReady() -> "已激活 · 工作台通过 Shizuku 运行"
                    ActivationHost.rootReady() -> "已激活 · 工作台通过 Root 服务运行"
                    ActivationHost.ready() -> "已激活 · 工作台通过本机服务运行"
                    else -> "尚未激活或服务已停止，请选择激活方式"
                }
            }
            publish()
        }
    }

    fun observe(listener: Listener) {
        listeners.add(listener)
        listener.changed(snapshot())
    }

    fun unobserve(listener: Listener) {
        listeners.remove(listener)
    }

    fun discover(owner: Any, enabled: Boolean) {
        if (enabled) discoveryOwners.add(owner) else discoveryOwners.remove(owner)
        diagnostics.record(
            "owner " + owner.javaClass.simpleName + " enabled=" + enabled + " count=" + discoveryOwners.size,
        )
        if (discoveryOwners.isEmpty()) discovery.stop() else discovery.start()
    }

    fun snapshot(): Snapshot = Snapshot(message, busy, pairingPort, connectPort)

    fun prepare() {
        if (busy) return
        message = "等待配对码：打开系统无线调试，点“使用配对码配对”，然后在通知中输入"
        publish()
    }

    fun pair(input: String?, explicitPort: Int) {
        val parsed = try {
            PairingInput.parse(input, explicitPort)
        } catch (error: IllegalArgumentException) {
            message = error.message ?: "配对输入无效"
            publish()
            return
        }
        if (!begin("正在与本机安全配对…")) return
        val token = generation
        worker.execute {
            try {
                phase = "pairing"
                val port = if (parsed.port != 0) parsed.port else awaitPort(true, token)
                val identity = AdbIdentity.load(context)
                check(token)
                val password = parsed.code.toByteArray(StandardCharsets.US_ASCII)
                val peer: String
                try {
                    PairingConnectionCtx(
                        "127.0.0.1", port, password, identity.key, identity.certificate, "OpenWorkbench",
                    ).use { pairing ->
                        current = pairing
                        check(token)
                        pairing.start()
                        peer = pairing.pairedDeviceGuid
                        check(token)
                    }
                } finally {
                    java.util.Arrays.fill(password, 0.toByte())
                    current = null
                }
                context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE)
                    .edit().putBoolean("paired", true).apply()
                diagnostics.record("paired peer=" + ActivationDiagnostics.fingerprint(peer) + " port=" + port)
                update(token, "配对成功，正在启动本机工作台服务…")
                start(identity, 0, token, peer)
            } catch (error: Exception) {
                fail(token, error, true)
            } finally {
                ActivationAttempt.release()
            }
        }
    }

    fun activate(explicitPort: Int) {
        if (explicitPort < 0 || explicitPort > 65535) {
            message = "连接端口无效"
            publish()
            return
        }
        if (ActivationHost.ready()) {
            message = "已经激活，可以直接进入工作台"
            publish()
            return
        }
        if (!begin("正在连接本机无线调试…")) return
        val token = generation
        // Discovery normally belongs to the activation screen. An automatic reconnect from Home has
        // no owner, so hold one for the duration of this attempt or no port would ever be found.
        discover(this, true)
        worker.execute {
            try {
                start(AdbIdentity.load(context), explicitPort, token, null)
            } catch (error: Exception) {
                fail(token, error, false)
            } finally {
                main.post { discover(this, false) }
                ActivationAttempt.release()
            }
        }
    }

    @Throws(Exception::class)
    private fun start(identity: AdbIdentity, explicitPort: Int, token: Int, expectedPeer: String?) {
        phase = "connect"
        connect(identity, explicitPort, token, expectedPeer).use { connection ->
            phase = "launch"
            connection.open("shell,v2,raw:" + ActivationHost.startupCommand(context)).use { stream ->
                val output = ShellV2Result.read(stream.openInputStream())
                check(token)
                context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE)
                    .edit().putString("startup_output", output).apply()
            }
            phase = "binder"
            val deadline = SystemClock.elapsedRealtime() + 12000
            while (!ActivationHost.shellReady() && SystemClock.elapsedRealtime() < deadline) {
                check(token)
                Thread.sleep(150)
            }
            if (!ActivationHost.shellReady()) throw IOException("本机服务未连接")
        }
        current = null
        // Success requires the authenticated Binder to survive closing the ADB transport.
        Thread.sleep(600)
        check(token)
        if (!ActivationHost.shellReady()) throw IOException("本机服务随调试连接断开，请重新激活")
        context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE).edit()
            .putString("method", "wireless")
            .putLong("activated_at", System.currentTimeMillis())
            .putInt("service_uid", 2000).putBoolean("adb_connection_closed", true)
            .remove("last_error_type").remove("last_error_phase").remove("last_error_detail").apply()
        main.post {
            if (token == generation) {
                busy = false
                message = "无线激活成功 · 调试连接已断开，可以进入工作台"
                publish()
            }
        }
    }

    @Throws(Exception::class)
    private fun connect(identity: AdbIdentity, explicitPort: Int, token: Int, expectedPeer: String?): AdbConnection {
        val attempted = LinkedHashSet<Int>()
        var failure: Exception? = null
        diagnostics.record("connect begin expected=" + ActivationDiagnostics.fingerprint(expectedPeer))
        context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE).edit()
            .putString("connection_mode", if (explicitPort == 0) "automatic" else "manual")
            .putBoolean("paired_peer_filter", expectedPeer != null)
            .putInt("connection_attempts", 0).putString("attempted_ports", "").remove("connected_port")
            .remove("startup_output").putBoolean("adb_connection_closed", false).apply()
        val deadline = SystemClock.elapsedRealtime() + 20000
        var observed: String? = null
        var environment: String? = null
        var nextEnvironmentCheck = 0L
        while (attempted.size < 4) {
            check(token)
            var port = explicitPort
            if (port == 0) {
                synchronized(ports) {
                    while (port == 0) {
                        val now = SystemClock.elapsedRealtime()
                        if (now >= nextEnvironmentCheck) {
                            val state = AdbDebugState.read(context).diagnostic()
                            if (state != environment) {
                                environment = state
                                diagnostics.record("debug state $state")
                            }
                            nextEnvironmentCheck = now + 1000
                        }
                        val candidates = ActivationDiagnostics.candidates(connectCandidates)
                        if (candidates != observed) {
                            observed = candidates
                            diagnostics.record("connect candidates=$candidates")
                        }
                        check(token)
                        port = AdbEndpointCatalog.nextPort(connectCandidates, expectedPeer, attempted)
                        val remaining = deadline - SystemClock.elapsedRealtime()
                        if (port != 0 || remaining <= 0) break
                        ports.wait(minOf(remaining, 250L))
                    }
                }
            }
            if (port == 0 && explicitPort == 0) {
                // mDNS may not have published a port yet (or discovery is not running at all);
                // the port that worked on this boot is the next best candidate.
                val saved = context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE)
                    .getInt("connected_port", 0)
                if (saved > 0 && !attempted.contains(saved)) {
                    port = saved
                    diagnostics.record("connect saved port=$saved")
                }
            }
            if (port == 0 || SystemClock.elapsedRealtime() >= deadline) break
            attempted.add(port)
            var connection: AdbConnection? = null
            var connected = false
            diagnostics.record("connect attempt port=$port")
            context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE).edit()
                .putString("attempted_ports", attempted.toString())
                .putInt("connection_attempts", attempted.size).apply()
            try {
                connection = AdbConnection.Builder("127.0.0.1", port).setApi(Build.VERSION.SDK_INT)
                    .setPrivateKey(identity.key).setCertificate(identity.certificate)
                    .setDeviceName("OpenWorkbench").build()
                current = connection
                check(token)
                val timeout = minOf(12000L, maxOf(1L, deadline - SystemClock.elapsedRealtime()))
                if (!connection.connect(timeout, TimeUnit.MILLISECONDS, true)) throw IOException("连接超时")
                check(token)
                connected = true
                context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE).edit()
                    .putInt("connected_port", port).putInt("connection_attempts", attempted.size).apply()
                return connection
            } catch (error: InterruptedException) {
                throw error
            } catch (error: Exception) {
                failure = error
                if (explicitPort != 0) throw error
                update(token, "正在更新本机调试端口并重试…")
            } finally {
                if (!connected) {
                    try {
                        connection?.close()
                    } catch (ignored: Exception) {
                    }
                    current = null
                }
            }
        }
        failure?.let { throw it }
        diagnostics.record("connect exhausted candidates=" + ActivationDiagnostics.candidates(connectCandidates))
        throw IOException("未发现连接端口")
    }

    @Throws(Exception::class)
    private fun awaitPort(pairing: Boolean, token: Int): Int {
        val deadline = SystemClock.elapsedRealtime() + 10000
        synchronized(ports) {
            while (true) {
                check(token)
                val port = if (pairing) pairingPort else connectPort
                if (port != 0) return port
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining <= 0) {
                    throw IOException(if (pairing) "未发现配对端口" else "未发现连接端口")
                }
                ports.wait(minOf(remaining, 250L))
            }
        }
    }

    private fun begin(status: String): Boolean {
        if (busy) return false
        if (!ActivationAttempt.acquire()) {
            message = "已有激活操作正在处理，请稍候。"
            publish()
            return false
        }
        busy = true
        generation++
        diagnostics.record("begin operation=$generation")
        diagnostics.record("debug state " + AdbDebugState.read(context).diagnostic())
        context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE).edit()
            .putLong("operation_started_at", System.currentTimeMillis())
            .remove("last_error_type").remove("last_error_phase")
            .remove("last_error_detail").remove("last_error_at").apply()
        message = status
        publish()
        return true
    }

    fun cancel() {
        generation++
        val active = current
        if (active != null) {
            Thread({
                try {
                    active.close()
                } catch (ignored: Exception) {
                }
            }, "wireless-cancel").start()
        }
        busy = false
        message = "已取消无线激活"
        synchronized(ports) { ports.notifyAll() }
        publish()
    }

    @Throws(InterruptedException::class)
    private fun check(token: Int) {
        if (token != generation) throw InterruptedException("Cancelled")
    }

    private fun update(token: Int, value: String) {
        main.post {
            if (token == generation) {
                message = value
                publish()
            }
        }
    }

    private fun fail(token: Int, error: Exception, pairing: Boolean) {
        main.post {
            if (token != generation) return@post
            busy = false
            diagnostics.record("failed phase=$phase type=" + error.javaClass.simpleName)
            diagnostics.freezeFailure()
            message = if (pairing) {
                "配对或启动未完成。请保持系统配对弹窗打开，检查配对码；已显示配对成功时可直接点“激活工作台”。"
            } else {
                "激活未完成。请开启无线调试；首次使用先配对，也可手动填写连接端口。"
            }
            if (pairing && "pairing" != phase) {
                message = "配对已完成，但连接或启动服务未完成。无需重复输入配对码，可点“已配对，直接激活”重试。"
            }
            if (error is AdbPairingRequiredException) {
                message = "本机调试连接未接受当前配对。请核对系统显示的连接端口；端口正确时，再点“开始配对”重新授权。"
            }
            val text = error.message
            if (error is IOException && text != null && text.startsWith("未发现")) {
                message = text + "。可在本页填写系统显示的端口重试。"
            }
            if ("connect" == phase && error is IOException && "未发现连接端口" == text) {
                message = AdbDebugState.read(context).connectionHint()
            }
            val chain = StringBuilder()
            var cause: Throwable? = error
            while (cause != null && chain.length < 1500) {
                chain.append(cause.javaClass.simpleName).append(": ").append(cause.message).append('\n')
                cause = cause.cause
            }
            context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE).edit()
                .putString("last_error_type", error.javaClass.simpleName)
                .putString("last_error_phase", phase)
                .putString("last_error_detail", chain.toString())
                .putLong("last_error_at", System.currentTimeMillis()).apply()
            publish()
        }
    }

    private fun publish() {
        val snapshot = snapshot()
        for (listener in ArrayList(listeners)) listener.changed(snapshot)
    }

    companion object {
        @Volatile
        private var instance: WirelessActivation? = null

        @JvmStatic
        @Synchronized
        fun get(context: Context): WirelessActivation =
            instance ?: WirelessActivation(context.applicationContext).also { instance = it }
    }
}
