package cn.paperfly.workbench.stage

import kotlin.math.max
import kotlin.math.min

/** Card members share one rectangle; resize occurs only on explicit layout/configuration changes. */
internal object PaneLayout {
    @JvmStatic
    fun divider(card: StageLayout.Bounds, weights: List<Float>, index: Int, horizontal: Boolean, gap: Float): Float {
        var sum = 0f
        for (i in 0..index) sum += weights[i]
        return (if (horizontal) card.left else card.top) +
            ((if (horizontal) card.width() else card.height()) - gap * (weights.size - 1)) * sum +
            gap * (index + .5f)
    }

    @JvmStatic
    fun moveDivider(
        card: StageLayout.Bounds,
        weights: List<Float>,
        index: Int,
        coordinate: Float,
        horizontal: Boolean,
        gap: Float,
        minimum: Float,
    ): List<Float> {
        require(index >= 0 && index < weights.size - 1) { "Invalid divider" }
        val available = (if (horizontal) card.width() else card.height()) - gap * (weights.size - 1)
        if (available <= 0) return weights
        var before = 0f
        for (i in 0 until index) before += weights[i]
        val pair = weights[index] + weights[index + 1]
        val min = min(max(.000001f, minimum / available), min(weights[index], weights[index + 1]))
        var first = (coordinate - (if (horizontal) card.left else card.top) - gap * (index + .5f)) / available - before
        first = max(min, min(pair - min, first))
        val result = ArrayList(weights)
        result[index] = first
        result[index + 1] = pair - first
        return result
    }

    @JvmStatic
    fun member(card: StageLayout.Bounds, index: Int, weights: List<Float>, axis: Int, gap: Float): StageLayout.Bounds {
        if (weights.size == 1) return card
        val horizontal = axis == 1 || (axis == 0 && card.width() >= card.height())
        val available = (if (horizontal) card.width() else card.height()) - gap * (weights.size - 1)
        var before = 0f
        for (i in 0 until index) before += weights[i]
        val start = available * before + gap * index
        val end = start + available * weights[index]
        return if (horizontal) {
            StageLayout.Bounds(card.left + start, card.top, card.left + end, card.bottom)
        } else {
            StageLayout.Bounds(card.left, card.top + start, card.right, card.top + end)
        }
    }

    @JvmStatic
    fun weightAt(card: StageLayout.Bounds, x: Float, y: Float, count: Int, horizontal: Boolean, gap: Float): Float {
        val available = (if (horizontal) card.width() else card.height()) - gap * (count - 1)
        if (available <= 0) return .5f
        val position = (if (horizontal) x - card.left else y - card.top) - gap / 2
        return max(.2f, min(.8f, position / available))
    }

    @JvmStatic
    fun member(
        card: StageLayout.Bounds,
        index: Int,
        count: Int,
        firstWeight: Float,
        axis: Int,
        gap: Float,
    ): StageLayout.Bounds {
        if (count <= 1) return card
        val horizontal = axis == 1 || (axis == 0 && card.width() >= card.height())
        val length = if (horizontal) card.width() else card.height()
        val available = length - gap * (count - 1)
        val weight = if (index == 0) firstWeight else (1 - firstWeight) / (count - 1)
        val before = if (index == 0) {
            0f
        } else {
            available * (firstWeight + (index - 1) * (1 - firstWeight) / (count - 1)) + gap * index
        }
        return if (horizontal) {
            StageLayout.Bounds(card.left + before, card.top, card.left + before + available * weight, card.bottom)
        } else {
            StageLayout.Bounds(card.left, card.top + before, card.right, card.top + before + available * weight)
        }
    }
}
