package cn.paperfly.workbench.stage

import kotlin.math.max
import kotlin.math.min

/** Text and badge geometry for readable Dock drop feedback. */
internal object ParallelDropFeedback {
    class Lines(@JvmField val title: String, @JvmField val detail: String)

    @JvmStatic
    fun lines(action: String?): Lines {
        if (action == null) return Lines("", "")
        if (action.startsWith("替换 ") || action == "交换位置" ||
            action == "添加新格" || action == "边缘分屏"
        ) {
            return Lines(action, "")
        }
        return Lines(action, "")
    }

    @JvmStatic
    fun badge(target: StageLayout.Bounds, density: Float, above: Boolean): StageLayout.Bounds {
        val width = min(200 * density, max(0f, target.width() - 32 * density))
        val height = 30 * density
        val left = target.left + (target.width() - width) / 2
        var top = if (above) target.top - 8 * density - height else target.top + 12 * density
        if (top < 0) top = target.top + 4 * density
        if (!above && top + height > target.bottom) top = max(0f, target.bottom - height - 12 * density)
        return StageLayout.Bounds(left, top, left + width, top + height)
    }
}
