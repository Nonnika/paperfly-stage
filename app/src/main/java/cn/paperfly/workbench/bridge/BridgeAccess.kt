package cn.paperfly.workbench.bridge

/** Privilege boundary for the sole exported endpoint. No normal app UID is accepted. */
internal object BridgeAccess {
    @JvmStatic
    fun accepts(senderUid: Int, serverVersion: Int, appVersion: Int): Boolean =
        (senderUid == 2000 || senderUid == 0) && appVersion > 0 && serverVersion == appVersion
}
