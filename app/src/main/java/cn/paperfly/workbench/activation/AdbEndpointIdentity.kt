package cn.paperfly.workbench.activation

/** Discovery hints can exclude another device, but never replace loopback or ADB authentication. */
internal object AdbEndpointIdentity {
    private const val MAX_API_VERSION_LENGTH = 16
    private val API_VERSION = Regex("([0-9]+)(?:\\.[0-9]+)?")

    @JvmStatic
    fun local(
        localAddress: Boolean,
        deviceModel: String?,
        deviceApi: Int,
        advertisedModel: String?,
        advertisedApi: String?,
    ): Boolean {
        if (!localAddress) return false
        if (!advertisedModel.isNullOrBlank() && !advertisedModel.trim().equals(deviceModel ?: "", ignoreCase = true)) {
            return false
        }
        if (advertisedApi == null) return true
        val api = advertisedApi.trim()
        if (api.isEmpty()) return true
        if (advertisedApi.length > MAX_API_VERSION_LENGTH) return false

        val version = API_VERSION.matchEntire(api) ?: return false
        // The local SDK_INT contains only the major version.
        return version.groupValues[1].toIntOrNull() == deviceApi
    }
}
