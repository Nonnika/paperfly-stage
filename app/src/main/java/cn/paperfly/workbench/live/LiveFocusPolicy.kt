package cn.paperfly.workbench.live

/** Keeps input ownership with the selected card instead of an older virtual display. */
internal object LiveFocusPolicy {
    @JvmStatic
    fun withSharedFocus(flags: Int, independentFocusFlag: Int): Int = flags and independentFocusFlag.inv()

    @JvmStatic
    fun restoreTaskFocusability(manufacturer: String?, device: String?, sdk: Int): Boolean =
        sdk == 37 && "xiaomi".equals(manufacturer, ignoreCase = true) && "dali".equals(device, ignoreCase = true)
}
