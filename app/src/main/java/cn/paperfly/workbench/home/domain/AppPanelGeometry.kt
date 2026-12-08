package cn.paperfly.workbench.home.domain

import kotlin.math.roundToInt

internal object AppPanelGeometry {
    @JvmStatic
    fun width(safeWidth: Int, safeHeight: Int, maxWidth: Int): Int {
        val fraction = if (safeWidth >= safeHeight) .74f else .90f
        return maxOf(1, minOf(maxWidth, (safeWidth * fraction).roundToInt()))
    }

    @JvmStatic
    fun height(safeHeight: Int, availableHeight: Int, verticalMargin: Int): Int =
        maxOf(1, minOf((safeHeight * .75f).roundToInt(), availableHeight - verticalMargin))
}
