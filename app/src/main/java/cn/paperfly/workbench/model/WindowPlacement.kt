package cn.paperfly.workbench.model

/** Normalized position within a card. No display identity or device pixels are persisted. */
class WindowPlacement(
    @JvmField val x: Float,
    @JvmField val y: Float,
    @JvmField val width: Float,
    @JvmField val height: Float,
    @JvmField val order: Int = 0,
) {
    constructor(x: Float, y: Float, width: Float, height: Float) : this(x, y, width, height, 0)

    init {
        require(order in 0..10000) { "Invalid stacking order" }
        require(
            x.isFinite() && y.isFinite() && width.isFinite() && height.isFinite() &&
                x >= 0f && y >= 0f && width >= .15f && height >= .15f &&
                width <= 1f && height <= 1f && x + width <= 1.0001f && y + height <= 1.0001f
        ) { "Invalid window placement" }
    }

    fun withOrder(order: Int): WindowPlacement = WindowPlacement(x, y, width, height, order)

    override fun equals(other: Any?): Boolean =
        other is WindowPlacement && x == other.x && y == other.y &&
            width == other.width && height == other.height && order == other.order

    override fun hashCode(): Int = java.util.Objects.hash(x, y, width, height, order)

    override fun toString(): String = "WindowPlacement($x, $y, $width, $height, $order)"

    companion object {
        @JvmStatic
        fun bounded(x: Float, y: Float, width: Float, height: Float): WindowPlacement {
            val w = width.coerceIn(.15f, 1f)
            val h = height.coerceIn(.15f, 1f)
            return WindowPlacement(
                x.coerceIn(0f, 1f - w),
                y.coerceIn(0f, 1f - h),
                w,
                h,
            )
        }

        @JvmStatic
        fun initial(index: Int, count: Int): WindowPlacement =
            if (count == 1) {
                WindowPlacement(.08f, .06f, .84f, .88f)
            } else {
                val offset = (index % 5) * .055f
                WindowPlacement(.025f + offset, .025f + offset, .70f, .70f, index)
            }
    }
}
