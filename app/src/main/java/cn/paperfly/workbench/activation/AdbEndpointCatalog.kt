package cn.paperfly.workbench.activation

import java.util.ArrayDeque
import java.util.LinkedHashMap
import java.util.LinkedHashSet
import java.util.Locale

/** Session-only NSD candidates. Callers verify local addresses and device hints before publishing. */
internal class AdbEndpointCatalog {
    class Endpoint(@JvmField val service: String, @JvmField val port: Int) {
        fun matches(pairedGuid: String?): Boolean {
            if (pairedGuid == null || service.equals(pairedGuid, ignoreCase = true)) return true
            // Android NSD renames a conflicting service, but pairing keeps the original GUID.
            if (service.length <= pairedGuid.length ||
                !service.regionMatches(0, pairedGuid, 0, pairedGuid.length, ignoreCase = true)
            ) {
                return false
            }
            return service.substring(pairedGuid.length).matches(SUFFIX)
        }

        private companion object {
            val SUFFIX = Regex(" \\([1-9][0-9]{0,8}\\)")
        }
    }

    private class Entry(@JvmField val token: Long) {
        @JvmField val ports: ArrayDeque<Int> = ArrayDeque()
    }

    private val services = LinkedHashMap<String, Entry>()
    private var nextToken = 0L

    fun found(key: String): Long {
        val entry = services[key] ?: Entry(++nextToken).also { services[key] = it }
        return entry.token
    }

    fun update(key: String, token: Long, port: Int, local: Boolean) {
        val entry = services[key] ?: return
        if (entry.token != token) return
        if (!local || port < 1 || port > 65535) {
            entry.ports.clear()
            return
        }
        entry.ports.remove(port)
        entry.ports.addFirst(port)
        // Conflicting announcements can briefly alternate ports for the same local service.
        // Keep a bounded set for authenticated connection retries, never a port scan.
        while (entry.ports.size > 3) entry.ports.removeLast()
    }

    fun lost(key: String) {
        services.remove(key)
    }

    fun clear() {
        services.clear()
    }

    fun connections(): Array<Endpoint> {
        val prefix = "_adb-tls-connect._tcp/"
        val result = ArrayList<Endpoint>()
        for ((key, entry) in services) {
            if (!key.startsWith(prefix)) continue
            for (port in entry.ports) result.add(Endpoint(key.substring(prefix.length), port))
        }
        return result.toTypedArray()
    }

    fun ports(pairing: Boolean): IntArray {
        val prefix = if (pairing) "_adb-tls-pairing._tcp/" else "_adb-tls-connect._tcp/"
        val ports = LinkedHashSet<Int>()
        for ((key, entry) in services) {
            if (!key.startsWith(prefix)) continue
            if (pairing) {
                if (entry.ports.isNotEmpty()) ports.add(entry.ports.peekFirst())
            } else {
                ports.addAll(entry.ports)
            }
        }
        return ports.toIntArray()
    }

    companion object {
        @JvmStatic
        fun nextPort(endpoints: Array<Endpoint>, pairedGuid: String?, attempted: Set<Int>): Int =
            endpoints.firstOrNull { it.matches(pairedGuid) && !attempted.contains(it.port) }?.port ?: 0

        @JvmStatic
        fun key(type: String, name: String): String {
            var normalized = type.lowercase(Locale.ROOT).replace(Regex("\\.+$"), "")
            if (normalized.endsWith(".local")) normalized = normalized.substring(0, normalized.length - 6)
            return normalized + "/" + name.lowercase(Locale.ROOT)
        }
    }
}
