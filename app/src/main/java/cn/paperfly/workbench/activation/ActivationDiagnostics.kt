package cn.paperfly.workbench.activation

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.Locale

/** Bounded private lifecycle evidence. Never pass codes, keys, credentials or command input here. */
internal class ActivationDiagnostics private constructor(context: Context) {
    private val preferences: SharedPreferences =
        context.getSharedPreferences("wireless_activation", Context.MODE_PRIVATE)
    private val events = ArrayDeque<String>()

    @Synchronized
    fun record(event: String) {
        events.addLast(SystemClock.elapsedRealtime().toString() + " " + event)
        while (events.size > 80) events.removeFirst()
        preferences.edit().putString("activation_trace", events.joinToString("\n")).apply()
    }

    @Synchronized
    fun freezeFailure() {
        preferences.edit().putString("failure_trace", events.joinToString("\n")).apply()
    }

    companion object {
        @Volatile
        private var instance: ActivationDiagnostics? = null

        @JvmStatic
        @Synchronized
        fun get(context: Context): ActivationDiagnostics =
            instance ?: ActivationDiagnostics(context.applicationContext).also { instance = it }

        @JvmStatic
        fun fingerprint(service: String?): String {
            if (service == null) return "none"
            val hash = MessageDigest.getInstance("SHA-256")
                .digest(service.lowercase(Locale.ROOT).toByteArray(StandardCharsets.UTF_8))
            return buildString { for (i in 0 until 6) append(String.format(Locale.ROOT, "%02x", hash[i])) }
        }

        @JvmStatic
        fun candidates(endpoints: Array<AdbEndpointCatalog.Endpoint>): String {
            val out = StringBuilder()
            for (endpoint in endpoints) {
                if (out.length > 400) break
                out.append(fingerprint(endpoint.service)).append(':').append(endpoint.port).append(' ')
            }
            return out.toString()
        }
    }
}
