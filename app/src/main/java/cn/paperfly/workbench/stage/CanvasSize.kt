package cn.paperfly.workbench.stage

import cn.paperfly.workbench.model.WorkspaceStyle
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** An even-sized application canvas that follows device orientation, not main/side swaps. */
internal class CanvasSize private constructor(
    @JvmField val width: Int,
    @JvmField val height: Int,
    @JvmField val density: Int,
    @JvmField val portraitCompatibility: Boolean,
) {
    constructor(width: Int, height: Int, density: Int) : this(width, height, density, false)

    fun asPortraitCompatibility(): CanvasSize = CanvasSize(width, height, density, true)

    fun matches(width: Int, height: Int, density: Int, portraitCompatibility: Boolean): Boolean =
        this.width == width && this.height == height && this.density == density &&
            this.portraitCompatibility == portraitCompatibility

    /** Increasing space doesn't require a density change (which relaunches many Android apps). */
    fun preservingDensityOnExpansion(oldWidth: Int, oldHeight: Int, oldDensity: Int): CanvasSize =
        if (width >= oldWidth && height >= oldHeight && density > oldDensity && oldDensity >= 100) {
            CanvasSize(width, height, oldDensity, portraitCompatibility)
        } else {
            this
        }

    override fun equals(other: Any?): Boolean = other is CanvasSize &&
        width == other.width && height == other.height && density == other.density &&
        portraitCompatibility == other.portraitCompatibility

    override fun hashCode(): Int = java.util.Objects.hash(width, height, density, portraitCompatibility)

    override fun toString(): String = "CanvasSize(${width}x$height@$density)"

    companion object {
        @JvmStatic
        fun nativeDisplay(width: Int, height: Int, density: Int): CanvasSize = CanvasSize(width, height, density)

        @JvmStatic
        fun from(width: Int, height: Int, density: Int): CanvasSize {
            require(width > 0 && height > 0 && density > 0) { "显示器尺寸无效" }
            val scale = min(1f, 1920f / max(width, height))
            return CanvasSize(
                max(320, (width * scale / 2).roundToInt() * 2),
                max(320, (height * scale / 2).roundToInt() * 2),
                max(100, min(640, (density * scale).roundToInt())),
            )
        }

        @JvmStatic
        fun pane(width: Int, height: Int, density: Int): CanvasSize {
            val size = from(width, height, density)
            val comfortable = max(100, min(size.density, size.width * 160 / 360))
            return CanvasSize(size.width, size.height, comfortable)
        }

        @JvmStatic
        fun nativePaneWithin(width: Int, height: Int, density: Int, cardWidth: Int, cardHeight: Int): CanvasSize {
            require(width > 0 && height > 0 && density > 0 && cardWidth > 0 && cardHeight > 0) { "显示器尺寸无效" }
            val scale = min(1f, 3200f / max(max(cardWidth, cardHeight), max(width, height)))
            val w = max(320, ((width * scale).toInt() / 2) * 2)
            val h = max(320, ((height * scale).toInt() / 2) * 2)
            val dpi = max(100, min(640, (density * scale).roundToInt()))
            return CanvasSize(w, h, max(100, min(dpi, w * 160 / 360)))
        }

        /** Members share their card's pixel scale so removing a neighbour only expands the viewport. */
        @JvmStatic
        fun paneWithin(width: Int, height: Int, density: Int, cardWidth: Int, cardHeight: Int): CanvasSize {
            require(width > 0 && height > 0 && density > 0 && cardWidth > 0 && cardHeight > 0) { "显示器尺寸无效" }
            val scale = min(1f, 1920f / max(max(cardWidth, cardHeight), max(width, height)))
            val w = max(320, (width * scale / 2).roundToInt() * 2)
            val h = max(320, (height * scale / 2).roundToInt() * 2)
            val dpi = max(100, min(640, (density * scale).roundToInt()))
            return CanvasSize(w, h, max(100, min(dpi, w * 160 / 360)))
        }

        @JvmStatic
        fun stableBufferEdge(width: Int, height: Int, density: Float, windowCount: Int, style: WorkspaceStyle): Int {
            var edge = 1920
            for (swap in booleanArrayOf(false, true)) for (fullscreen in booleanArrayOf(false, true)) {
                val w = if (swap) height else width
                val h = if (swap) width else height
                val layout = StageLayout(w, h, density, fullscreen, windowCount, style)
                layout.dockInset = if (fullscreen) 0f else (StageLayout.DOCK_INSET_DP * density).roundToInt().toFloat()
                val target = layout.canvasTarget(0, 0f)
                edge = max(edge, ceil(max(target.width(), target.height()).toDouble()).toInt())
            }
            return min(3200, (edge + 1) / 2 * 2)
        }

        @JvmStatic
        fun workspace(width: Int, height: Int, density: Int, primaryLeft: Int): CanvasSize {
            require(primaryLeft >= 0 && primaryLeft < width) { "主窗口区域无效" }
            val device = from(width, height, density)
            val appWidth = max(320, ((width - primaryLeft) * (device.width / width.toFloat()) / 2).roundToInt() * 2)
            return CanvasSize(appWidth, device.height, device.density)
        }
    }
}
