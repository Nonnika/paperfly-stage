package cn.paperfly.workbench.stage

/** Manifest launch modes that permit a distinct task without stealing an existing singleton. */
internal object InstancePolicy {
    @JvmStatic
    fun supports(mode: Int): Boolean = mode == 0 || mode == 1 || mode == 4
}
