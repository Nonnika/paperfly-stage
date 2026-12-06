package cn.paperfly.workbench.live

/** Compatibility policies for app canvases on workbench displays. */
internal object LiveCanvasPolicy {
    @JvmStatic
    @JvmOverloads
    fun stableCanvasAllowed(
        manufacturer: String?,
        device: String? = null,
        sdk: Int,
        packageName: String? = null,
    ): Boolean {
        if (sdk < 31) return false
        // Stable canvas requires a custom TaskDisplayArea plus physical-display fallback IME,
        // which breaks soft keyboard visibility across HyperOS 4, MagicOS, and other OEM builds.
        // Default to ordinary VirtualDisplay (1:1 native pixels + local IME), and only enable
        // stable canvas on combinations verified to keep fallback IME reliable.
        if ("lenovo".equals(manufacturer, ignoreCase = true) && sdk == 36) {
            if ("TB323FU".equals(device, ignoreCase = true)) return true
            // On this ZUXOS build the ordinary Bilibili player positions chapters using
            // the display geometry. Keep that geometry equal to its rendered canvas.
            if ("TB322FC".equals(device, ignoreCase = true)) return "tv.danmaku.bili" != packageName
        }
        return false
    }

    @JvmStatic
    fun needsTaskRevealTransition(manufacturer: String?, device: String?, sdk: Int): Boolean =
        sdk == 37 && "xiaomi".equals(manufacturer, ignoreCase = true) &&
            "piano".equals(device, ignoreCase = true)

    @JvmStatic
    fun lenovoY700Gen4OnApi36(manufacturer: String?, device: String?, sdk: Int): Boolean =
        sdk == 36 && "lenovo".equals(manufacturer, ignoreCase = true) &&
            "TB322FC".equals(device, ignoreCase = true)

    @JvmStatic
    fun ignoreActivitySizeRestrictions(
        manufacturer: String?,
        device: String?,
        sdk: Int,
        packageName: String?,
    ): Boolean {
        if (sdk < 36) return false
        if ("tv.danmaku.bilibilihd" == packageName || "tv.danmaku.bili" == packageName) return true

        // These apps fill the physical landscape display on the 7S Pro, but letterbox on its virtual displays.
        return sdk == 37 && "xiaomi".equals(manufacturer, ignoreCase = true) &&
            "violin".equals(device, ignoreCase = true) &&
            ("com.quark.browser" == packageName || "com.tencent.qqmusic" == packageName)
    }
}
