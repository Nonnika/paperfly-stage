package cn.paperfly.workbench.model

import kotlin.math.abs

/** Normalized pane shares keyed by stable window identity, independent of devices and pixels. */
object SplitWeights {
    @JvmStatic
    fun equal(apps: List<AppTarget>): Map<String, Float> =
        LinkedHashMap<String, Float>(apps.size * 2).apply {
            for (app in apps) put(app.id, 1f / apps.size)
        }

    @JvmStatic
    fun legacy(apps: List<AppTarget>, first: Float): Map<String, Float> {
        require(first.isFinite() && first >= .2f && first <= .8f) { "Invalid legacy split" }
        return LinkedHashMap<String, Float>(apps.size * 2).apply {
            for ((index, app) in apps.withIndex()) {
                put(
                    app.id,
                    when {
                        apps.size == 1 -> 1f
                        index == 0 -> first
                        else -> (1 - first) / (apps.size - 1)
                    },
                )
            }
        }
    }

    @JvmStatic
    fun validate(apps: List<AppTarget>, weights: Map<String, Float>): Map<String, Float> {
        require(apps.isNotEmpty() && weights.size == apps.size) { "Missing pane weights" }
        val checked = LinkedHashMap<String, Float>(apps.size * 2)
        var sum = 0.0
        for (app in apps) {
            val value = weights[app.id]
            require(value != null && value.isFinite() && value > 0f && value <= 1f) { "Invalid pane weight" }
            checked[app.id] = value
            sum += value
        }
        require(abs(sum - 1) <= .0001) { "Pane weights must sum to one" }
        return java.util.Collections.unmodifiableMap(checked)
    }

    @JvmStatic
    fun ordered(apps: List<AppTarget>, weights: List<Float>): Map<String, Float> {
        require(apps.size == weights.size) { "Missing pane weights" }
        val result = LinkedHashMap<String, Float>(apps.size * 2)
        for ((index, app) in apps.withIndex()) result[app.id] = weights[index]
        return result
    }

    @JvmStatic
    fun reconcile(apps: List<AppTarget>, previous: Map<String, Float>): Map<String, Float> {
        var kept = 0
        var sum = 0f
        for (app in apps) {
            previous[app.id]?.let {
                kept++
                sum += it
            }
        }
        if (kept == 0) return equal(apps)
        val result = LinkedHashMap<String, Float>(apps.size * 2)
        val retained = kept / apps.size.toFloat()
        for (app in apps) {
            val old = previous[app.id]
            result[app.id] = if (old != null) old * retained / sum else 1f / apps.size
        }
        return result
    }

    @JvmStatic
    fun join(first: Map<String, Float>, second: Map<String, Float>): Map<String, Float> {
        val result = LinkedHashMap<String, Float>((first.size + second.size) * 2)
        val share = first.size / (first.size + second.size).toFloat()
        for ((key, value) in first) result[key] = value * share
        for ((key, value) in second) {
            require(result.put(key, value * (1 - share)) == null) { "Duplicate pane" }
        }
        return result
    }
}
