package cn.paperfly.workbench.stage

import kotlin.math.roundToInt

/** Physical placement of the rail and the primary task, with an optional OEM scale correction. */
internal object StageGeometry {
    @JvmStatic
    fun primary(width: Int, height: Int, top: Int, bottom: Int, rail: Int, scale: Float): IntArray {
        require(!(width < 240 || height < 240 || top < 0 || bottom < 0 || rail < 80 ||
            scale < 0.5f || scale > 1f || !scale.isFinite())) { "屏幕布局不可用" }
        val gap = maxOf(12, minOf(width, height) / 60)
        val left = rail + gap
        val y = top + gap
        val visibleWidth = width - left - gap
        val visibleHeight = height - y - bottom - gap
        require(visibleWidth >= 120 && visibleHeight >= 120) { "主窗口空间不足" }
        return intArrayOf(
            left, y,
            left + (visibleWidth / scale).roundToInt(),
            y + (visibleHeight / scale).roundToInt(),
        )
    }

    @JvmStatic
    fun isolated(
        taskId: Int,
        expected: Int,
        display: Int,
        user: Int,
        expectedUser: Int,
        type: Int,
        mode: Int,
        children: IntArray?,
    ): Boolean = taskId >= 0 && taskId == expected && display == 0 && user == expectedUser &&
        user >= 0 && type == 1 && (mode == 1 || mode == 5) &&
        children != null && children.size == 1 && children[0] == taskId
}
