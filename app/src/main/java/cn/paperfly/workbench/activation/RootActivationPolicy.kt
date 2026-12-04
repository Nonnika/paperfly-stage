package cn.paperfly.workbench.activation

internal class RootActivationPolicy {
    enum class Result(@JvmField val message: String) {
        RUNNING("正在使用 Root 激活… 如有授权提示，请在 Root 管理器中确认。"),
        SUCCESS("Root 激活成功，可以进入工作台。"),
        CANCELED("已取消 Root 激活。"),
        SU_UNAVAILABLE("无法启动 su。请在 Root 管理器中授权开放工作台，或使用无线调试。"),
        AUTHORIZATION_FAILED("Root 未授权或启动失败。请检查 Root 管理器中开放工作台的授权。"),
        NOT_ROOT("当前授权未提供 UID 0。请核对 Root 管理器中开放工作台的授权配置。"),
        START_FAILED("无法启动 APK 内的工作台服务，可改用无线或 USB 激活。"),
        TIMED_OUT("Root 授权或启动超时，可在连接页重试。"),
        NO_SERVICE("Root 服务未连接或已退出，可在连接页重试或改用无线、USB 激活。"),
        ALREADY_CONNECTED("已有工作台服务连接，可以直接进入工作台。"),
    }

    private var autoAttempted = false

    fun canStartAutomatically(enabled: Boolean, verifiedBefore: Boolean, connected: Boolean): Boolean =
        enabled && verifiedBefore && !connected && !autoAttempted

    fun automaticStarted() {
        autoAttempted = true
    }

    companion object {
        @JvmStatic
        fun supported(sdk: Int, primaryUser: Boolean): Boolean = sdk >= 34 && primaryUser

        @JvmStatic
        fun launchFailure(exitCode: Int): Result? = when (exitCode) {
            0 -> null
            41 -> Result.NOT_ROOT
            42 -> Result.START_FAILED
            else -> Result.AUTHORIZATION_FAILED
        }
    }
}
