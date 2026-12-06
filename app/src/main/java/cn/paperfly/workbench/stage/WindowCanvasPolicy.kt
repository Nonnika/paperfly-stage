package cn.paperfly.workbench.stage

/** Per-app display compatibility, independent of card geometry, storage and shell privileges. */
internal object WindowCanvasPolicy {
    @JvmStatic
    fun resolve(manufacturer: String?, component: String?, pane: CanvasSize, width: Int, height: Int, density: Int): CanvasSize =
        if (requiresNativeCanvas(manufacturer, component) && width >= 320 && height >= 320 &&
            width <= 3200 && height <= 3200 && density >= 100 && density <= 640
        ) {
            CanvasSize.nativeDisplay(width, height, density)
        } else {
            pane
        }

    @JvmStatic
    fun requiresNativeCanvas(manufacturer: String?, component: String?): Boolean =
        // Honor's WeChat embedding must keep native coordinates across every presentation change.
        "HONOR".equals(manufacturer, ignoreCase = true) && component != null && component.startsWith("com.tencent.mm/")
}
