package cn.paperfly.workbench.bridge

internal enum class BridgeSource {
    NONE, SHELL, ROOT, SHIZUKU;

    fun allowsStandaloneAttach(incoming: BridgeSource, shizukuPending: Boolean): Boolean =
        this == NONE && !shizukuPending && (incoming == SHELL || incoming == ROOT)

    fun allowsShizukuAttach(requestMatches: Boolean): Boolean = this == NONE && requestMatches

    companion object {
        @JvmStatic
        fun standalone(uid: Int): BridgeSource = when (uid) {
            2000 -> SHELL
            0 -> ROOT
            else -> NONE
        }
    }
}
