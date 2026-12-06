package cn.paperfly.workbench.stage

import cn.paperfly.workbench.model.WorkspaceCard
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Placement and divider hit geometry for up to four directly operable tiles across multiple presets. */
internal class ParallelLayout(
    width: Int,
    height: Int,
    density: Float,
    tileCount: Int,
    fractions: FloatArray?,
    pairAxis: Int,
    explicitPreset: Preset?,
) {
    enum class Axis {
        COLUMNS, ROWS, TRAILING_ROWS, SECOND_COLUMNS, SECOND_ROWS;

        fun isColumn(): Boolean = this == COLUMNS || this == SECOND_COLUMNS
    }

    enum class Preset(@JvmField val label: String, @JvmField val tileCount: Int) {
        PAIR_LEFT_RIGHT("左右双分", 2),
        PAIR_TOP_BOTTOM("上下双分", 2),
        THREE_LEFT_MAIN("左一右二", 3),
        THREE_RIGHT_MAIN("左二右一", 3),
        THREE_TOP_MAIN("上一下二", 3),
        THREE_BOTTOM_MAIN("上二下一", 3),
        THREE_COLUMNS("三列并排", 3),
        FOUR_GRID("四宫格", 4),
        FOUR_TOP_THREE("上三下一", 4),
        FOUR_BOTTOM_THREE("上一下三", 4),
        FOUR_LEFT_MAIN("左一右三", 4),
        FOUR_RIGHT_MAIN("左三右一", 4);

        fun usesTriColumns(): Boolean =
            this == THREE_COLUMNS || this == FOUR_TOP_THREE || this == FOUR_BOTTOM_THREE

        fun usesTriRows(): Boolean = this == FOUR_LEFT_MAIN || this == FOUR_RIGHT_MAIN

        companion object {
            @JvmStatic
            fun forCount(count: Int): List<Preset> = entries.filter { it.tileCount == count }

            @JvmStatic
            fun byName(name: String?, expectedCount: Int): Preset? {
                if (name.isNullOrEmpty()) return null
                return entries.firstOrNull { it.name == name && it.tileCount == expectedCount }
            }
        }
    }

    private val width: Float
    private val height: Float
    private val touchPadding: Float
    private val preset: Preset?
    private val tiles: Array<StageLayout.Bounds>
    private val dividers = arrayOfNulls<StageLayout.Bounds>(Axis.entries.size)
    private val left: Float
    private val columnGutter: Float
    private val rowGutter: Float
    private val usableWidth: Float
    private val usableHeight: Float
    private val usable3W: Float
    private val usable3H: Float
    private val triCol1: Float
    private val triRow1: Float

    constructor(
        width: Int,
        height: Int,
        density: Float,
        tileCount: Int,
        columnFraction: Float,
        rowFraction: Float,
        trailingRowFraction: Float,
        pairAxis: Int,
    ) : this(
        width, height, density, tileCount,
        floatArrayOf(columnFraction, rowFraction, trailingRowFraction, 2f / 3f, 2f / 3f),
        pairAxis, null,
    )

    init {
        require(!(width < 0 || height < 0 || !density.isFinite() || density <= 0 ||
            tileCount < 0 || tileCount > 4 || pairAxis < PAIR_AUTO || pairAxis > PAIR_STACKED)) {
            "Invalid parallel scene dimensions"
        }
        this.width = width.toFloat()
        this.height = height.toFloat()
        touchPadding = (GUTTER_TOUCH_PADDING_DP * density).roundToInt().toFloat()
        val portrait = height > width
        val margin = (MARGIN_DP * density).roundToInt()
        val gutter = (GUTTER_DP * density).roundToInt()
        left = min(margin.toFloat(), max(0, width - 2) / 2f)
        val right = width - left
        val bottom = height.toFloat()

        columnGutter = min(gutter.toFloat(), max(0f, right - left - 2))
        rowGutter = min(gutter.toFloat(), max(0f, bottom - 2))
        usableWidth = right - left - columnGutter
        usableHeight = bottom - rowGutter
        usable3W = max(1f, right - left - columnGutter * 2f)
        usable3H = max(1f, bottom - rowGutter * 2f)

        val colF = if (fractions != null && fractions.isNotEmpty()) fractions[Axis.COLUMNS.ordinal] else .5f
        val rowF = if (fractions != null && fractions.size > 1) fractions[Axis.ROWS.ordinal] else .5f
        val trailF = if (fractions != null && fractions.size > 2) fractions[Axis.TRAILING_ROWS.ordinal] else .5f
        val secColF = if (fractions != null && fractions.size > 3) fractions[Axis.SECOND_COLUMNS.ordinal] else 2f / 3f
        val secRowF = if (fractions != null && fractions.size > 4) fractions[Axis.SECOND_ROWS.ordinal] else 2f / 3f

        val resolved = if (explicitPreset != null && explicitPreset.tileCount == tileCount) {
            explicitPreset
        } else {
            defaultPreset(tileCount, portrait, pairAxis)
        }
        this.preset = resolved

        val leftEnd = left + usableWidth * clampFraction(colF)
        val rightStart = leftEnd + columnGutter
        val topEnd = usableHeight * clampFraction(rowF)
        val bottomStart = topEnd + rowGutter
        val trailingTopEnd = usableHeight * clampFraction(trailF)
        val trailingBottomStart = trailingTopEnd + rowGutter

        triCol1 = clampTriFirst(colF)
        val triCol2 = clampTriSecond(secColF, triCol1)
        val c1End = left + usable3W * triCol1
        val c2Start = c1End + columnGutter
        val c2End = left + columnGutter + usable3W * triCol2
        val c3Start = c2End + columnGutter

        val triRowRaw = if (resolved == Preset.FOUR_LEFT_MAIN) trailF else rowF
        triRow1 = clampTriFirst(triRowRaw)
        val triRow2 = clampTriSecond(secRowF, triRow1)
        val r1End = usable3H * triRow1
        val r2Start = r1End + rowGutter
        val r2End = rowGutter + usable3H * triRow2
        val r3Start = r2End + rowGutter

        tiles = when {
            tileCount == 0 -> emptyArray()
            tileCount == 1 -> arrayOf(StageLayout.Bounds(left, 0f, right, bottom))
            else -> when (resolved) {
                Preset.PAIR_LEFT_RIGHT -> {
                    dividers[Axis.COLUMNS.ordinal] = StageLayout.Bounds(leftEnd, 0f, rightStart, bottom)
                    arrayOf(
                        StageLayout.Bounds(left, 0f, leftEnd, bottom),
                        StageLayout.Bounds(rightStart, 0f, right, bottom),
                    )
                }
                Preset.PAIR_TOP_BOTTOM -> {
                    dividers[Axis.ROWS.ordinal] = StageLayout.Bounds(left, topEnd, right, bottomStart)
                    arrayOf(
                        StageLayout.Bounds(left, 0f, right, topEnd),
                        StageLayout.Bounds(left, bottomStart, right, bottom),
                    )
                }
                Preset.THREE_LEFT_MAIN -> {
                    dividers[Axis.COLUMNS.ordinal] = StageLayout.Bounds(leftEnd, 0f, rightStart, bottom)
                    dividers[Axis.TRAILING_ROWS.ordinal] =
                        StageLayout.Bounds(rightStart, trailingTopEnd, right, trailingBottomStart)
                    arrayOf(
                        StageLayout.Bounds(left, 0f, leftEnd, bottom),
                        StageLayout.Bounds(rightStart, 0f, right, trailingTopEnd),
                        StageLayout.Bounds(rightStart, trailingBottomStart, right, bottom),
                    )
                }
                Preset.THREE_RIGHT_MAIN -> {
                    dividers[Axis.COLUMNS.ordinal] = StageLayout.Bounds(leftEnd, 0f, rightStart, bottom)
                    dividers[Axis.ROWS.ordinal] = StageLayout.Bounds(left, topEnd, leftEnd, bottomStart)
                    arrayOf(
                        StageLayout.Bounds(left, 0f, leftEnd, topEnd),
                        StageLayout.Bounds(left, bottomStart, leftEnd, bottom),
                        StageLayout.Bounds(rightStart, 0f, right, bottom),
                    )
                }
                Preset.THREE_TOP_MAIN -> {
                    dividers[Axis.ROWS.ordinal] = StageLayout.Bounds(left, topEnd, right, bottomStart)
                    dividers[Axis.COLUMNS.ordinal] = StageLayout.Bounds(leftEnd, bottomStart, rightStart, bottom)
                    arrayOf(
                        StageLayout.Bounds(left, 0f, right, topEnd),
                        StageLayout.Bounds(left, bottomStart, leftEnd, bottom),
                        StageLayout.Bounds(rightStart, bottomStart, right, bottom),
                    )
                }
                Preset.THREE_BOTTOM_MAIN -> {
                    dividers[Axis.ROWS.ordinal] = StageLayout.Bounds(left, topEnd, right, bottomStart)
                    dividers[Axis.COLUMNS.ordinal] = StageLayout.Bounds(leftEnd, 0f, rightStart, topEnd)
                    arrayOf(
                        StageLayout.Bounds(left, 0f, leftEnd, topEnd),
                        StageLayout.Bounds(rightStart, 0f, right, topEnd),
                        StageLayout.Bounds(left, bottomStart, right, bottom),
                    )
                }
                Preset.THREE_COLUMNS -> {
                    dividers[Axis.COLUMNS.ordinal] = StageLayout.Bounds(c1End, 0f, c2Start, bottom)
                    dividers[Axis.SECOND_COLUMNS.ordinal] = StageLayout.Bounds(c2End, 0f, c3Start, bottom)
                    arrayOf(
                        StageLayout.Bounds(left, 0f, c1End, bottom),
                        StageLayout.Bounds(c2Start, 0f, c2End, bottom),
                        StageLayout.Bounds(c3Start, 0f, right, bottom),
                    )
                }
                Preset.FOUR_TOP_THREE -> {
                    dividers[Axis.ROWS.ordinal] = StageLayout.Bounds(left, topEnd, right, bottomStart)
                    dividers[Axis.COLUMNS.ordinal] = StageLayout.Bounds(c1End, 0f, c2Start, topEnd)
                    dividers[Axis.SECOND_COLUMNS.ordinal] = StageLayout.Bounds(c2End, 0f, c3Start, topEnd)
                    arrayOf(
                        StageLayout.Bounds(left, 0f, c1End, topEnd),
                        StageLayout.Bounds(c2Start, 0f, c2End, topEnd),
                        StageLayout.Bounds(c3Start, 0f, right, topEnd),
                        StageLayout.Bounds(left, bottomStart, right, bottom),
                    )
                }
                Preset.FOUR_BOTTOM_THREE -> {
                    dividers[Axis.ROWS.ordinal] = StageLayout.Bounds(left, topEnd, right, bottomStart)
                    dividers[Axis.COLUMNS.ordinal] = StageLayout.Bounds(c1End, bottomStart, c2Start, bottom)
                    dividers[Axis.SECOND_COLUMNS.ordinal] = StageLayout.Bounds(c2End, bottomStart, c3Start, bottom)
                    arrayOf(
                        StageLayout.Bounds(left, 0f, right, topEnd),
                        StageLayout.Bounds(left, bottomStart, c1End, bottom),
                        StageLayout.Bounds(c2Start, bottomStart, c2End, bottom),
                        StageLayout.Bounds(c3Start, bottomStart, right, bottom),
                    )
                }
                Preset.FOUR_LEFT_MAIN -> {
                    dividers[Axis.COLUMNS.ordinal] = StageLayout.Bounds(leftEnd, 0f, rightStart, bottom)
                    dividers[Axis.TRAILING_ROWS.ordinal] = StageLayout.Bounds(rightStart, r1End, right, r2Start)
                    dividers[Axis.SECOND_ROWS.ordinal] = StageLayout.Bounds(rightStart, r2End, right, r3Start)
                    arrayOf(
                        StageLayout.Bounds(left, 0f, leftEnd, bottom),
                        StageLayout.Bounds(rightStart, 0f, right, r1End),
                        StageLayout.Bounds(rightStart, r2Start, right, r2End),
                        StageLayout.Bounds(rightStart, r3Start, right, bottom),
                    )
                }
                Preset.FOUR_RIGHT_MAIN -> {
                    dividers[Axis.COLUMNS.ordinal] = StageLayout.Bounds(leftEnd, 0f, rightStart, bottom)
                    dividers[Axis.ROWS.ordinal] = StageLayout.Bounds(left, r1End, leftEnd, r2Start)
                    dividers[Axis.SECOND_ROWS.ordinal] = StageLayout.Bounds(left, r2End, leftEnd, r3Start)
                    arrayOf(
                        StageLayout.Bounds(left, 0f, leftEnd, r1End),
                        StageLayout.Bounds(left, r2Start, leftEnd, r2End),
                        StageLayout.Bounds(left, r3Start, leftEnd, bottom),
                        StageLayout.Bounds(rightStart, 0f, right, bottom),
                    )
                }
                Preset.FOUR_GRID, null -> {
                    dividers[Axis.COLUMNS.ordinal] = StageLayout.Bounds(leftEnd, 0f, rightStart, bottom)
                    dividers[Axis.ROWS.ordinal] = StageLayout.Bounds(left, topEnd, leftEnd, bottomStart)
                    dividers[Axis.TRAILING_ROWS.ordinal] =
                        StageLayout.Bounds(rightStart, trailingTopEnd, right, trailingBottomStart)
                    arrayOf(
                        StageLayout.Bounds(left, 0f, leftEnd, topEnd),
                        StageLayout.Bounds(rightStart, 0f, right, trailingTopEnd),
                        StageLayout.Bounds(left, bottomStart, leftEnd, bottom),
                        StageLayout.Bounds(rightStart, trailingBottomStart, right, bottom),
                    )
                }
            }
        }
    }

    fun preset(): Preset? = preset

    fun tileCount(): Int = tiles.size

    fun tile(index: Int): StageLayout.Bounds = tiles[index]

    fun divider(axis: Axis): StageLayout.Bounds? = dividers[axis.ordinal]

    fun dividerHit(axis: Axis): StageLayout.Bounds? {
        val gutter = divider(axis) ?: return null
        if (gutter.width() < 1 || gutter.height() < 1) return null
        return if (axis.isColumn()) {
            StageLayout.Bounds(
                max(0f, gutter.left - touchPadding), gutter.top,
                min(width, gutter.right + touchPadding), gutter.bottom,
            )
        } else {
            StageLayout.Bounds(
                gutter.left, max(0f, gutter.top - touchPadding),
                gutter.right, min(height, gutter.bottom + touchPadding),
            )
        }
    }

    fun dividerAt(x: Float, y: Float): Axis? {
        var nearest: Axis? = null
        var nearestDistance = Float.POSITIVE_INFINITY
        for (axis in Axis.entries) {
            val hit = dividerHit(axis)
            if (!contains(hit, x, y)) continue
            val gutter = divider(axis)!!
            if (contains(gutter, x, y)) return axis
            val distance = if (axis.isColumn()) {
                abs(x - (gutter.left + gutter.right) / 2)
            } else {
                abs(y - (gutter.top + gutter.bottom) / 2)
            }
            if (distance < nearestDistance) {
                nearest = axis
                nearestDistance = distance
            }
        }
        return nearest
    }

    fun fractionFor(axis: Axis, coordinate: Float): Float {
        val current = preset
        if (current != null && current.usesTriColumns()) {
            if (axis == Axis.COLUMNS) return clampTriFirst((coordinate - left - columnGutter / 2f) / usable3W)
            if (axis == Axis.SECOND_COLUMNS) {
                return clampTriSecond((coordinate - left - columnGutter * 1.5f) / usable3W, triCol1)
            }
        }
        if (current != null && current.usesTriRows()) {
            if (axis == Axis.ROWS || axis == Axis.TRAILING_ROWS) {
                return clampTriFirst((coordinate - rowGutter / 2f) / usable3H)
            }
            if (axis == Axis.SECOND_ROWS) {
                return clampTriSecond((coordinate - rowGutter * 1.5f) / usable3H, triRow1)
            }
        }
        return if (axis.isColumn()) {
            clampFraction((coordinate - left - columnGutter / 2) / usableWidth)
        } else {
            clampFraction((coordinate - rowGutter / 2) / usableHeight)
        }
    }

    /** Reduces drag travel near extreme pane shapes without changing a committed ratio. */
    fun constrainedFraction(axis: Axis, requested: Float): Float {
        val current = preset
        if (current != null && (current.usesTriColumns() && axis.isColumn() ||
                current.usesTriRows() && !axis.isColumn())
        ) {
            if (axis == Axis.SECOND_COLUMNS) return clampTriSecond(requested, triCol1)
            if (axis == Axis.SECOND_ROWS) return clampTriSecond(requested, triRow1)
            return clampTriFirst(requested)
        }
        val fraction = clampFraction(requested)
        val gutter = divider(axis)
        val column = axis.isColumn()
        val extent = if (column) usableWidth else usableHeight
        if (gutter == null || extent <= 0) return fraction

        val crossExtent = if (column) tallestTileAlong(gutter) else gutter.width()
        val softLimit = max(MIN_FRACTION, min(MAX_SOFT_LIMIT, crossExtent / extent / SOFT_LIMIT_ASPECT))
        // The committed gutter remains a valid grab point, even if it is already beyond the limit.
        val anchor = if (column) (gutter.left - left) / extent else gutter.top / extent
        val lower = min(softLimit, anchor)
        val upper = max(1 - softLimit, anchor)
        if (fraction < lower) return lower + (fraction - lower) * EXTREME_DRAG_SCALE
        if (fraction > upper) return upper + (fraction - upper) * EXTREME_DRAG_SCALE
        return fraction
    }

    private fun tallestTileAlong(gutter: StageLayout.Bounds): Float {
        var maxHeight = 0f
        for (tile in tiles) {
            if (tile.right == gutter.left || tile.left == gutter.right) {
                maxHeight = max(maxHeight, tile.height())
            }
        }
        return maxHeight
    }

    companion object {
        const val PAIR_AUTO = 0
        const val PAIR_SIDE_BY_SIDE = 1
        const val PAIR_STACKED = 2

        const val MEMBER_GUTTER_DP = 3

        private const val MARGIN_DP = 6f
        private const val GUTTER_DP = 4f
        // A 36 dp hit target surrounds the 4 dp visible seam.
        private const val GUTTER_TOUCH_PADDING_DP = 16f
        private const val MIN_FRACTION = .28f
        private const val MAX_FRACTION = .72f
        private const val TRI_MIN = .18f
        private const val TRI_MAX = .82f
        private const val SOFT_LIMIT_ASPECT = 3f
        private const val MAX_SOFT_LIMIT = .38f
        private const val EXTREME_DRAG_SCALE = .4f

        @JvmStatic
        fun defaultPreset(tileCount: Int, portrait: Boolean, pairAxis: Int): Preset? {
            if (tileCount == 2) {
                val stackPair = pairAxis == PAIR_STACKED || (pairAxis == PAIR_AUTO && portrait)
                return if (stackPair) Preset.PAIR_TOP_BOTTOM else Preset.PAIR_LEFT_RIGHT
            }
            if (tileCount == 3) return if (portrait) Preset.THREE_TOP_MAIN else Preset.THREE_LEFT_MAIN
            if (tileCount == 4) return Preset.FOUR_GRID
            return null
        }

        @JvmStatic
        fun defaultFraction(preset: Preset?, axis: Axis): Float {
            if (preset != null) {
                if (preset.usesTriColumns()) {
                    if (axis == Axis.COLUMNS) return 1f / 3f
                    if (axis == Axis.SECOND_COLUMNS) return 2f / 3f
                }
                if (preset.usesTriRows()) {
                    if (axis == Axis.ROWS || axis == Axis.TRAILING_ROWS) return 1f / 3f
                    if (axis == Axis.SECOND_ROWS) return 2f / 3f
                }
            }
            return if (axis == Axis.SECOND_COLUMNS || axis == Axis.SECOND_ROWS) 2f / 3f else .5f
        }

        @JvmStatic
        fun member(tile: StageLayout.Bounds, index: Int, card: WorkspaceCard, gap: Float): StageLayout.Bounds =
            PaneLayout.member(tile, index, card.weights, card.axis, gap)

        private fun contains(bounds: StageLayout.Bounds?, x: Float, y: Float): Boolean =
            bounds != null && x >= bounds.left && x < bounds.right && y >= bounds.top && y < bounds.bottom

        @JvmStatic
        fun clampFraction(fraction: Float): Float =
            if (fraction.isFinite()) max(MIN_FRACTION, min(MAX_FRACTION, fraction)) else .5f

        @JvmStatic
        fun clampTriFirst(fraction: Float): Float =
            if (fraction.isFinite()) max(TRI_MIN, min(.56f, fraction)) else 1f / 3f

        @JvmStatic
        fun clampTriSecond(fraction: Float, first: Float): Float {
            val min = min(TRI_MAX, max(first + TRI_MIN, .36f))
            return if (fraction.isFinite()) max(min, min(TRI_MAX, fraction)) else 2f / 3f
        }
    }
}
