package cn.paperfly.workbench.stage

/** Edge-only insertion hit testing and slot selection for the parallel layout. */
internal object ParallelEdgeDrop {
    private const val EDGE_DP = 28f
    enum class Edge { LEFT, TOP, RIGHT, BOTTOM }

    @JvmStatic
    fun at(x: Float, y: Float, width: Int, height: Int, density: Float): Edge? {
        if (width <= 0 || height <= 0 || x < 0 || y < 0 || x > width || y > height) return null
        val limit = EDGE_DP * density
        var nearest = limit
        var result: Edge? = null
        if (x <= nearest) {
            result = Edge.LEFT
            nearest = x
        }
        if (y < nearest) {
            result = Edge.TOP
            nearest = y
        }
        if (width - x < nearest) {
            result = Edge.RIGHT
            nearest = width - x
        }
        if (height - y < nearest) result = Edge.BOTTOM
        return result
    }

    @JvmStatic
    fun slot(edge: Edge?, x: Float, y: Float, width: Int, height: Int, nextCount: Int, pairAxis: Int): Int {
        if (nextCount <= 1) return 0
        val portrait = height > width
        val leftHalf = x < width / 2f
        val topHalf = y < height / 2f
        if (nextCount >= 4) return (if (topHalf) 0 else 2) + (if (leftHalf) 0 else 1)
        if (nextCount == 3) {
            if (portrait) {
                if (edge == Edge.TOP) return 0
                if (edge == Edge.BOTTOM) return if (leftHalf) 1 else 2
                if (edge == Edge.LEFT) return if (topHalf) 0 else 1
                return if (topHalf) 0 else 2
            }
            if (edge == Edge.LEFT) return 0
            if (edge == Edge.RIGHT) return if (topHalf) 1 else 2
            if (edge == Edge.TOP) return if (leftHalf) 0 else 1
            return if (leftHalf) 0 else 2
        }
        val stacked = pairAxis == ParallelLayout.PAIR_STACKED ||
            pairAxis == ParallelLayout.PAIR_AUTO && portrait
        if (stacked) {
            if (edge == Edge.TOP) return 0
            if (edge == Edge.BOTTOM) return 1
            return if (topHalf) 0 else 1
        }
        if (edge == Edge.LEFT) return 0
        if (edge == Edge.RIGHT) return 1
        return if (leftHalf) 0 else 1
    }
}
