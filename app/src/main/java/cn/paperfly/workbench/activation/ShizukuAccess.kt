package cn.paperfly.workbench.activation

internal object ShizukuAccess {
    @JvmStatic
    fun supported(shizukuVersion: Int, uid: Int, androidSdk: Int, primaryUser: Boolean): Boolean =
        primaryUser && shizukuVersion >= 13 &&
            (uid == 2000 && androidSdk >= 30 || uid == 0 && androidSdk >= 34)
}
