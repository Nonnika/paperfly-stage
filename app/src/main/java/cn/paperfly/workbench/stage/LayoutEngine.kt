package cn.paperfly.workbench.stage

/** Pure geometry; these are requested system task bounds, not embedded app surfaces. */
object LayoutEngine {
    /** mode: 0 columns, 1 a large primary window and side windows, 2 rows. */
    @JvmStatic
    fun calculate(
        width: Int,
        height: Int,
        insetLeft: Int,
        insetTop: Int,
        insetRight: Int,
        insetBottom: Int,
        count: Int,
        mode: Int,
    ): Array<IntArray> {
        require(count in 1..3 && mode in 0..2) { "需要 1–3 个应用和有效布局" }
        require(width > 0 && height > 0 && insetLeft >= 0 && insetTop >= 0 &&
            insetRight >= 0 && insetBottom >= 0) { "屏幕尺寸无效" }
        val usableWidth = width.toLong() - insetLeft - insetRight
        val usableHeight = height.toLong() - insetTop - insetBottom
        require(usableWidth >= 120 && usableHeight >= 120) { "可用屏幕区域过小" }
        val gap = maxOf(4, minOf(24, minOf(usableWidth, usableHeight).toInt() / 60))
        val left = insetLeft + gap
        val top = insetTop + gap
        val right = width - insetRight - gap
        val bottom = height - insetBottom - gap
        val out = Array(count) { IntArray(4) }
        if (count == 1) {
            out[0] = intArrayOf(left, top, right, bottom)
        } else if (mode == 1) {
            // In portrait, stack the primary above the auxiliaries to preserve readable widths.
            if (right - left >= bottom - top) {
                val split = left + (right - left - gap).toLong().times(3).div(5).toInt()
                out[0] = intArrayOf(left, top, split, bottom)
                divide(out, 1, count - 1, split + gap, top, right, bottom, gap, true)
            } else {
                val split = top + (bottom - top - gap).toLong().times(3).div(5).toInt()
                out[0] = intArrayOf(left, top, right, split)
                divide(out, 1, count - 1, left, split + gap, right, bottom, gap, false)
            }
        } else {
            divide(out, 0, count, left, top, right, bottom, gap, mode == 2)
        }
        return out
    }

    private fun divide(
        out: Array<IntArray>,
        offset: Int,
        count: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        gap: Int,
        rows: Boolean,
    ) {
        val span = (if (rows) bottom - top else right - left) - gap * (count - 1)
        for (i in 0 until count) {
            val start = span.toLong() * i / count.toInt() + gap * i
            val end = span.toLong() * (i + 1) / count.toInt() + gap * i
            out[offset + i] = if (rows) {
                intArrayOf(left, top + start.toInt(), right, top + end.toInt())
            } else {
                intArrayOf(left + start.toInt(), top, left + end.toInt(), bottom)
            }
        }
    }
}
