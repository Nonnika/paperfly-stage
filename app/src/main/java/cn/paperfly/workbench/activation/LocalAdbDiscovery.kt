package cn.paperfly.workbench.activation

import android.content.Context
import android.content.SharedPreferences
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import java.net.InetAddress
import java.net.NetworkInterface
import java.nio.charset.StandardCharsets
import java.util.ArrayDeque
import java.util.Collections
import java.util.TreeMap

/** Discover only this device's ADB endpoints; all actual sockets use loopback. */
internal class LocalAdbDiscovery(
    context: Context,
    private val listener: Listener,
    private val trace: ActivationDiagnostics,
) {
    fun interface Listener {
        fun changed(pairingPort: Int, connectPorts: Array<AdbEndpointCatalog.Endpoint>)
    }

    private class Tracked(
        @JvmField val info: NsdServiceInfo,
        @JvmField val key: String,
        @JvmField val token: Long,
    ) {
        @JvmField var unregister: Runnable? = null
    }

    private val manager: NsdManager? = context.getSystemService(NsdManager::class.java)
    private val diagnostics: SharedPreferences =
        context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE)
    private val observations = TreeMap<String, String>()
    private val main = Handler(Looper.getMainLooper())
    private val discoveries = ArrayList<NsdManager.DiscoveryListener>()
    private val tracked = HashMap<String, Tracked>()
    private val queue = ArrayDeque<Tracked>()
    private val catalog = AdbEndpointCatalog()
    private var active = false
    private var resolving = false
    private var generation = 0
    private val refresh = object : Runnable {
        override fun run() {
            if (!active) return
            for (item in tracked.values) if (item.unregister == null) enqueue(item)
            main.postDelayed(this, 2000)
        }
    }

    fun start() {
        if (active) return
        active = true
        generation++
        trace.record("discovery start $generation")
        observations.clear()
        discover("_adb-tls-pairing._tcp.")
        discover("_adb-tls-connect._tcp.")
        main.postDelayed(refresh, 2000)
    }

    fun stop() {
        if (!active) return
        active = false
        generation++
        trace.record("discovery stop $generation")
        main.removeCallbacks(refresh)
        for (discovery in discoveries) {
            try {
                manager?.stopServiceDiscovery(discovery)
            } catch (ignored: RuntimeException) {
            }
        }
        for (item in tracked.values) unregister(item)
        discoveries.clear()
        tracked.clear()
        queue.clear()
        catalog.clear()
        resolving = false
        publish()
    }

    private fun discover(type: String) {
        val token = generation
        val discovery = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                trace.record("discovery failed $serviceType code=$errorCode")
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                main.post { if (active && token == generation) found(info) }
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                main.post {
                    if (!active || token != generation) return@post
                    val key = AdbEndpointCatalog.key(info.serviceType, info.serviceName)
                    tracked.remove(key)?.let { item ->
                        unregister(item)
                        queue.remove(item)
                    }
                    catalog.lost(key)
                    publish()
                    trace.record("lost $type " + ActivationDiagnostics.fingerprint(info.serviceName))
                }
            }
        }
        discoveries.add(discovery)
        try {
            manager?.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, discovery)
        } catch (ignored: RuntimeException) {
        }
    }

    private fun found(info: NsdServiceInfo) {
        val key = AdbEndpointCatalog.key(info.serviceType, info.serviceName)
        if (tracked.containsKey(key)) return
        trace.record("found " + info.serviceType + " " + ActivationDiagnostics.fingerprint(info.serviceName))
        val item = Tracked(info, key, catalog.found(key))
        tracked[key] = item
        if (Build.VERSION.SDK_INT >= 34) monitor(item) else enqueue(item)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun monitor(item: Tracked) {
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                trace.record("monitor failed code=$errorCode")
                if (valid(item)) {
                    item.unregister = null
                    enqueue(item)
                }
            }

            override fun onServiceUpdated(info: NsdServiceInfo) {
                if (valid(item)) updated(item, info)
            }

            override fun onServiceLost() {
                if (valid(item)) {
                    trace.record("monitor lost " + ActivationDiagnostics.fingerprint(item.info.serviceName))
                    catalog.update(item.key, item.token, 0, false)
                    publish()
                }
            }

            override fun onServiceInfoCallbackUnregistered() {}
        }
        item.unregister = Runnable { manager?.unregisterServiceInfoCallback(callback) }
        try {
            manager?.registerServiceInfoCallback(item.info, { command -> main.post(command) }, callback)
        } catch (error: RuntimeException) {
            item.unregister = null
            enqueue(item)
        }
    }

    private fun unregister(item: Tracked) {
        item.unregister?.let {
            try {
                it.run()
            } catch (ignored: RuntimeException) {
            }
        }
    }

    private fun valid(item: Tracked): Boolean = active && tracked[item.key] === item

    private fun enqueue(item: Tracked) {
        if (!queue.contains(item)) queue.add(item)
        resolve()
    }

    private fun resolve() {
        if (!active || resolving || queue.isEmpty()) return
        val item = queue.remove()
        if (!valid(item)) {
            resolve()
            return
        }
        resolving = true
        val token = generation
        try {
            manager?.resolveService(
                item.info,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        main.post { complete(item, null, token) }
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        main.post { complete(item, serviceInfo, token) }
                    }
                },
            )
        } catch (error: RuntimeException) {
            complete(item, null, token)
        }
    }

    private fun complete(item: Tracked, info: NsdServiceInfo?, token: Int) {
        if (token != generation) return
        resolving = false
        if (valid(item) && info != null) updated(item, info)
        resolve()
    }

    private fun updated(item: Tracked, info: NsdServiceInfo) {
        val addresses: List<InetAddress> = if (Build.VERSION.SDK_INT >= 34) {
            info.hostAddresses
        } else {
            Collections.singletonList(info.host)
        }
        var localAddress = false
        for (address in addresses) {
            if (isLocal(address)) {
                localAddress = true
                break
            }
        }
        val model = attribute(info, "name")
        val api = attribute(info, "api")
        val accepted = AdbEndpointIdentity.local(localAddress, Build.MODEL, Build.VERSION.SDK_INT, model, api)
        catalog.update(item.key, item.token, info.port, accepted)
        // A few private, bounded diagnostic fields explain rejected candidates; never pairing codes or keys.
        val observation = "port=" + info.port + " model=" + model + " api=" + api +
            " local_address=" + localAddress + " accepted=" + accepted
        if (observation != observations[item.key]) {
            trace.record(
                "update " + info.serviceType + " " + ActivationDiagnostics.fingerprint(info.serviceName) +
                    " port=" + info.port + " accepted=" + accepted,
            )
            if (observations.size < 12 || observations.containsKey(item.key)) observations[item.key] = observation
            diagnostics.edit().putString("discovery_endpoints", observations.toString()).apply()
        }
        publish()
    }

    private fun isLocal(address: InetAddress?): Boolean {
        if (address == null) return false
        if (address.isLoopbackAddress) return true
        return try {
            NetworkInterface.getByInetAddress(address) != null
        } catch (ignored: Exception) {
            false
        }
    }

    private fun publish() {
        val pairing = catalog.ports(true)
        listener.changed(if (pairing.isEmpty()) 0 else pairing[0], catalog.connections())
    }

    private companion object {
        private fun attribute(info: NsdServiceInfo, key: String): String? {
            val value = info.attributes[key] ?: return null
            return String(
                value, 0, minOf(value.size, 256), StandardCharsets.UTF_8,
            ).replace('\n', ' ').replace('\r', ' ')
        }
    }
}
