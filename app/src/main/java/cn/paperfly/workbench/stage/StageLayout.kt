package cn.paperfly.workbench.stage

import cn.paperfly.workbench.model.WindowPlacement
import cn.paperfly.workbench.model.WorkspaceStyle
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Pure placement policy shared by previews, gestures and fullscreen canvas sizing. All outputs are physical pixels. */
internal class StageLayout(
    private val width: Int,
    private val height: Int,
    private val density: Float,
    private val fullscreen: Boolean,
    private val windowCount: Int,
    private val style: WorkspaceStyle,
) {
    /** Reused per View. All camera geometry is in scene pixels, independent of Android density. */
    internal class CardPose {
        @JvmField var pivotX = 0f
        @JvmField var pivotY = 0f
        @JvmField var translationX = 0f
        @JvmField var translationY = 0f
        @JvmField var scale = 0f
        @JvmField var scaleY = 0f
        @JvmField var yaw = 0f
        @JvmField var cameraDistance = 0f

        fun set(x: Float, y: Float, scale: Float, canvasWidth: Int, yaw: Float, horizon: Float) {
            set(x, y, scale, scale, canvasWidth, yaw, horizon)
        }

        fun set(x: Float, y: Float, scale: Float, scaleY: Float, canvasWidth: Int, yaw: Float, horizon: Float) {
            val width = canvasWidth * scale
            setShared(x, y, scale, scaleY, canvasWidth, yaw, horizon, width, if (yaw < 0) x + width else x)
        }

        fun setShared(
            x: Float,
            y: Float,
            scale: Float,
            scaleY: Float,
            canvasWidth: Int,
            yaw: Float,
            horizon: Float,
            groupWidth: Float,
            groupPivotX: Float,
        ) {
            this.scale = scale
            this.scaleY = scaleY
            this.yaw = max(-SIDE_YAW, min(SIDE_YAW, yaw))
            val progress = abs(this.yaw) / SIDE_YAW
            val ratio = 1 - (1 - SIDE_EDGE_RATIO) * progress
            val angle = Math.toRadians(abs(this.yaw).toDouble())
            val projectedWidth = groupWidth * cos(angle).toFloat() * ratio
            val inset = (groupWidth - projectedWidth) / 2
            pivotX = (groupPivotX - x) / scale
            // Every card rotates around the same scene horizon, not its own centre.
            pivotY = (horizon - y) / scaleY
            translationX = x - pivotX * (1 - scale) + if (this.yaw < 0) -inset else inset
            translationY = y - pivotY * (1 - scaleY)
            cameraDistance = if (progress > .0001f) {
                groupWidth * sin(angle).toFloat() * ratio / (1 - ratio)
            } else {
                groupWidth * 6
            }
        }
    }

    internal class Bounds(
        @JvmField val left: Float,
        @JvmField val top: Float,
        @JvmField val right: Float,
        @JvmField val bottom: Float,
    ) {
        fun width(): Float = right - left

        fun height(): Float = bottom - top

        override fun toString(): String = "Bounds($left, $top, $right, $bottom)"
    }

    @JvmField var dockInset: Float = 0f

    private val isPortrait: Boolean
    private val gapPx: Int
    private val railTopPx: Float
    private val railBottomPx: Float
    private val railHeightPx: Float
    private val baseRailWidthPx: Float
    private val railWidthPx: Float
    private val railGapPx: Float
    private val primaryMarginPx: Float
    private val railEntriesCount: Int
    private val fullPrimaryLeftPx: Float
    private val dp8Px: Int
    private val dp4Px: Float
    private val dp28Px: Float
    private val dp56Px: Float

    private var cachedDockInset = Float.NaN
    private var cachedPrimaryCanvas: Bounds? = null
    private var cachedPrimaryTarget: Bounds? = null
    private var cachedRailCardHeight = 0f

    init {
        require(!(width < 0 || height < 0 || density <= 0 || !density.isFinite() || windowCount < 0)) {
            "Invalid scene dimensions"
        }
        isPortrait = height > width
        dp8Px = dp(8f)
        dp4Px = dp(4f).toFloat()
        dp28Px = dp(28f).toFloat()
        dp56Px = dp(56f).toFloat()
        gapPx = dp(if (isPortrait) 8f else 12f)
        railTopPx = (if (fullscreen) dp8Px else dp(56f)).toFloat()
        railBottomPx = (height - dp(if (fullscreen) 56f else 8f)).toFloat()
        railHeightPx = max(dp(100f).toFloat(), railBottomPx - railTopPx)
        baseRailWidthPx = baseRailWidthFor(width, height, density, style)
        railWidthPx = railWidthFor(width, height, density, style)
        railGapPx = dp(12f).toFloat()
        primaryMarginPx = dp(PRIMARY_HORIZONTAL_MARGIN_DP).toFloat()
        railEntriesCount = max(0, windowCount - 1)
        fullPrimaryLeftPx = if (fullscreen) fullPrimaryLeft(width, height, density, style).toFloat() else 0f
    }

    fun matches(
        width: Int,
        height: Int,
        density: Float,
        fullscreen: Boolean,
        windowCount: Int,
        style: WorkspaceStyle,
    ): Boolean = this.width == width && this.height == height && this.density == density &&
        this.fullscreen == fullscreen && this.windowCount == windowCount && this.style === style

    private fun dp(value: Float): Int = (value * density).roundToInt()

    fun gap(): Int = gapPx

    fun railTop(): Float = railTopPx

    fun railBottom(): Float = railBottomPx

    fun perspectiveHorizon(): Float = (railTopPx + railBottomPx) / 2

    fun railHeight(): Float = railHeightPx

    fun railWidth(): Float = railWidthPx

    fun railEntries(): Int = railEntriesCount // N - 1 side cards in rail.

    fun railGap(): Float = railGapPx

    fun railBadgeSize(): Float = railCardHeight()

    fun railItem(): Float = railCardHeight() + railGapPx

    private fun railCardHeight(): Float {
        ensureDockCache()
        return cachedRailCardHeight
    }

    private fun ensureDockCache() {
        val currentInset = dockInset
        if (cachedDockInset == currentInset) return
        cachedDockInset = currentInset
        val canvas = computePrimaryCanvasTarget(currentInset)
        cachedPrimaryCanvas = canvas
        val primary = if (!fullscreen && style.primaryScale < 1f) {
            val w = canvas.width() * style.primaryScale
            val h = canvas.height() * style.primaryScale
            Bounds(
                canvas.left + (canvas.width() - w) / 2, canvas.top + (canvas.height() - h) / 2,
                canvas.left + (canvas.width() + w) / 2, canvas.top + (canvas.height() + h) / 2,
            )
        } else {
            canvas
        }
        cachedPrimaryTarget = primary
        cachedRailCardHeight = if (style.cardMode == WorkspaceStyle.CARDS_ICONS) {
            max(1f, min(dp56Px, railWidthPx - gapPx.toFloat()))
        } else {
            val ratio = primary.width() / primary.height()
            val available = baseRailWidthPx - gapPx
            val slot = railHeightPx / max(1, min(4, railEntriesCount)) - railGapPx
            val h = max(1f, min(available / ratio, slot))
            if (style.cardMode == WorkspaceStyle.CARDS_COMPACT) max(1f, h * .82f) else h
        }
    }

    private fun computePrimaryCanvasTarget(currentDockInset: Float): Bounds {
        var left = if (fullscreen) fullPrimaryLeftPx else railWidthPx + primaryMarginPx
        var top = if (fullscreen) 0f else dp8Px.toFloat()
        var right = if (fullscreen) width.toFloat() else max(railWidthPx + primaryMarginPx + 1, width - primaryMarginPx)
        var bottom = if (fullscreen) height.toFloat() else max(dp8Px + 1, height - dp8Px).toFloat()
        if (currentDockInset > 0) {
            bottom = max(top + 1, bottom - currentDockInset)
        }
        if (!fullscreen && style.aspectRatio > 0) {
            val cw = right - left
            val ch = bottom - top
            val w = min(cw, ch * style.aspectRatio)
            val h = w / style.aspectRatio
            val nl = left + (cw - w) / 2
            val nt = top + (ch - h) / 2
            val nr = left + (cw + w) / 2
            val nb = top + (ch + h) / 2
            left = nl
            top = nt
            right = nr
            bottom = nb
        }
        return if (style.railRight) {
            Bounds(width - right, top, width - left, bottom)
        } else {
            Bounds(left, top, right, bottom)
        }
    }

    fun clampOffset(offset: Float): Float = RailLayout.clamp(offset, railEntriesCount, railItem(), railHeightPx)

    fun member(card: Bounds, index: Int, count: Int, firstWeight: Float, axis: Int): Bounds =
        PaneLayout.member(card, index, count, firstWeight, if (axis == 0) (if (isPortrait) 2 else 1) else axis, dp4Px)

    fun member(card: Bounds, index: Int, weights: List<Float>, axis: Int): Bounds =
        PaneLayout.member(card, index, weights, if (axis == 0) (if (isPortrait) 2 else 1) else axis, dp4Px)

    fun freeMember(card: Bounds, p: WindowPlacement): Bounds {
        val left = card.left + p.x * card.width()
        val top = card.top + p.y * card.height()
        val caption = min(dp28Px, card.height() * .07f)
        return Bounds(
            left, top + caption,
            left + card.width() * p.width,
            max(top + caption + 1, top + card.height() * p.height),
        )
    }

    fun target(slot: Int, railOffset: Float): Bounds {
        require(slot >= 0) { "Unknown slot" }
        if (slot == 0) {
            ensureDockCache()
            return cachedPrimaryTarget!!
        }
        return canvasTarget(slot, railOffset)
    }

    /** App configuration ignores the display-only scale; aspect ratio still defines the logical canvas. */
    fun canvasTarget(slot: Int, railOffset: Float): Bounds {
        require(slot >= 0) { "Unknown slot" }
        ensureDockCache()
        if (slot == 0) return cachedPrimaryCanvas!!
        val main = cachedPrimaryTarget!!
        val ratio = main.width() / main.height()
        val h = cachedRailCardHeight
        val item = h + railGapPx
        val w = if (style.cardMode == WorkspaceStyle.CARDS_ICONS) h else h * ratio
        val left = (railWidthPx + gapPx - w) / 2
        val top = railTopPx + RailLayout.itemTop(slot - 1, railEntriesCount, item, railHeightPx, railOffset) + railGapPx / 2
        val right = left + w
        return if (style.railRight) {
            Bounds(width - right, top, width - left, top + h)
        } else {
            Bounds(left, top, right, top + h)
        }
    }

    companion object {
        const val SIDE_YAW = 28f
        const val DOCK_INSET_DP = 62f
        const val PRIMARY_HORIZONTAL_MARGIN_DP = 8f
        // iQOO reference: far/near vertical edges ≈ 0.917, with a shared vertical vanishing point.
        const val SIDE_EDGE_RATIO = 11f / 12f

        private fun baseRailWidthFor(width: Int, height: Int, density: Float, style: WorkspaceStyle): Float =
            min(
                ((if (height > width) style.portraitRailDp else style.landscapeRailDp) * density).roundToInt().toFloat(),
                width * style.maxRailFraction,
            )

        @JvmStatic
        fun railWidthFor(width: Int, height: Int, density: Float, style: WorkspaceStyle): Float {
            val base = baseRailWidthFor(width, height, density, style)
            if (style.cardMode == WorkspaceStyle.CARDS_ICONS) {
                return min(base, (56 + if (height > width) 8 else 12) * density)
            }
            return if (style.cardMode == WorkspaceStyle.CARDS_COMPACT) base * .82f else base
        }

        @JvmStatic
        fun fullPrimaryLeft(width: Int, height: Int, density: Float, style: WorkspaceStyle): Int =
            (railWidthFor(width, height, density, style) + PRIMARY_HORIZONTAL_MARGIN_DP * density).roundToInt()

        /** Map a whole split card together, so fullscreen/rail previews cannot add gaps per member. */
        @JvmStatic
        fun mapMember(target: Bounds, reference: Bounds, member: Bounds): Bounds {
            val scale = min(target.width() / reference.width(), target.height() / reference.height())
            val left = target.left + (target.width() - reference.width() * scale) / 2
            val top = target.top + (target.height() - reference.height() * scale) / 2
            return Bounds(
                left + (member.left - reference.left) * scale,
                top + (member.top - reference.top) * scale,
                left + (member.right - reference.left) * scale,
                top + (member.bottom - reference.top) * scale,
            )
        }

        @JvmStatic
        fun mapMemberFill(target: Bounds, reference: Bounds, member: Bounds): Bounds {
            val scaleX = target.width() / reference.width()
            val scaleY = target.height() / reference.height()
            return Bounds(
                target.left + (member.left - reference.left) * scaleX,
                target.top + (member.top - reference.top) * scaleY,
                target.left + (member.right - reference.left) * scaleX,
                target.top + (member.bottom - reference.top) * scaleY,
            )
        }

        @JvmStatic
        fun fitsAtNativeScale(pane: Bounds, canvasWidth: Int, canvasHeight: Int): Boolean {
            val extraX = pane.width() - canvasWidth
            val extraY = pane.height() - canvasHeight
            return extraX >= 0 && extraX < 2f && extraY >= 0 && extraY < 2f
        }

        @JvmStatic
        fun fitCanvasAtNativeScale(pane: Bounds, canvasWidth: Int, canvasHeight: Int): Bounds =
            if (fitsAtNativeScale(pane, canvasWidth, canvasHeight)) {
                centerNativeCanvas(pane, canvasWidth, canvasHeight)
            } else {
                fitCanvas(pane, canvasWidth, canvasHeight)
            }

        @JvmStatic
        fun fitPortraitCanvas(pane: Bounds, canvasWidth: Int, canvasHeight: Int, nativePixels: Boolean): Bounds =
            if (nativePixels && pane.width() >= canvasWidth && pane.height() >= canvasHeight) {
                centerNativeCanvas(pane, canvasWidth, canvasHeight)
            } else {
                fitCanvas(pane, canvasWidth, canvasHeight)
            }

        private fun centerNativeCanvas(pane: Bounds, canvasWidth: Int, canvasHeight: Int): Bounds {
            val left = (pane.left + (pane.width() - canvasWidth) / 2f).roundToInt().toFloat()
            val top = (pane.top + (pane.height() - canvasHeight) / 2f).roundToInt().toFloat()
            return Bounds(left, top, left + canvasWidth, top + canvasHeight)
        }

        /** Fit the existing canvas without stretching, cropping or changing application configuration. */
        @JvmStatic
        fun fitCanvas(pane: Bounds, canvasWidth: Int, canvasHeight: Int): Bounds {
            val scale = min(pane.width() / canvasWidth, pane.height() / canvasHeight)
            val width = canvasWidth * scale
            val height = canvasHeight * scale
            val x = pane.left + (pane.width() - width) / 2
            val y = pane.top + (pane.height() - height) / 2
            return Bounds(x, y, x + width, y + height)
        }
    }
}
