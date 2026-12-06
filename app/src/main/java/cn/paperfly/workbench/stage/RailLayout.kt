package cn.paperfly.workbench.stage

/** Scroll math independent of Views; the rail never shrinks all cards to fit a growing list. */
internal object RailLayout {
    @JvmStatic
    fun maxOffset(count: Int, itemHeight: Float, viewportHeight: Float): Float =
        maxOf(0f, count * itemHeight - viewportHeight)

    @JvmStatic
    fun clamp(offset: Float, count: Int, itemHeight: Float, viewportHeight: Float): Float =
        maxOf(0f, minOf(offset, maxOffset(count, itemHeight, viewportHeight)))

    @JvmStatic
    fun itemTop(index: Int, count: Int, itemHeight: Float, viewportHeight: Float, offset: Float): Float =
        maxOf(0f, (viewportHeight - count * itemHeight) / 2) + index * itemHeight -
            clamp(offset, count, itemHeight, viewportHeight)
}
