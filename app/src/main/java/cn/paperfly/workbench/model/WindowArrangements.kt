package cn.paperfly.workbench.model

import kotlin.math.ceil
import kotlin.math.sqrt

/** Explicit layout commands. These intentionally change canvas size, unlike fullscreen transforms. */
object WindowArrangements {
    @JvmStatic
    fun tile(index: Int, count: Int, horizontal: Boolean): WindowPlacement {
        require(count in 1..36 && index in 0 until count) { "Invalid grid" }
        var columns = ceil(sqrt(count.toDouble())).toInt()
        var rows = ceil(count.toDouble() / columns).toInt()
        if (!horizontal) {
            val swap = columns
            columns = rows
            rows = swap
        }
        return WindowPlacement(
            (index % columns) / columns.toFloat(),
            (index / columns) / rows.toFloat(),
            1f / columns,
            1f / rows,
            index,
        )
    }

    @JvmStatic
    fun half(trailing: Boolean, horizontal: Boolean): WindowPlacement = WindowPlacement(
        if (horizontal && trailing) .5f else 0f,
        if (!horizontal && trailing) .5f else 0f,
        if (horizontal) .5f else 1f,
        if (horizontal) 1f else .5f,
    )
}
