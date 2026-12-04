package cn.paperfly.workbench.model

/**
 * Device-independent presentation preferences. Pixel positions and scroll offsets are runtime state.
 */
class WorkspaceStyle {
    @JvmField val backgroundStart: Int
    @JvmField val backgroundMiddle: Int
    @JvmField val backgroundEnd: Int
    @JvmField val portraitRailDp: Int
    @JvmField val landscapeRailDp: Int
    @JvmField val maxRailFraction: Float
    @JvmField val primaryScale: Float
    @JvmField val aspectRatio: Float
    @JvmField val cardMode: Int
    @JvmField val railRight: Boolean
    @JvmField val compactCards: Boolean
    @JvmField val backgroundUri: String
    @JvmField val wallpaperBackground: Boolean

    @JvmOverloads
    constructor(
        start: Int,
        middle: Int,
        end: Int,
        portraitDp: Int,
        landscapeDp: Int,
        maxFraction: Float,
        right: Boolean = false,
        compact: Boolean = false,
        primaryScale: Float = 1f,
        backgroundUri: String = "",
        aspectRatio: Float = 1f,
        wallpaperBackground: Boolean = false,
    ) : this(
        start, middle, end, portraitDp, landscapeDp, maxFraction, right,
        if (compact) CARDS_COMPACT else CARDS_DEFAULT,
        primaryScale, backgroundUri, aspectRatio, wallpaperBackground,
    )

    constructor(
        start: Int,
        middle: Int,
        end: Int,
        portraitDp: Int,
        landscapeDp: Int,
        maxFraction: Float,
        right: Boolean,
        cardMode: Int,
        primaryScale: Float,
        backgroundUri: String,
        aspectRatio: Float,
        wallpaperBackground: Boolean,
    ) {
        this.wallpaperBackground = wallpaperBackground
        require(aspectRatio.isFinite() && aspectRatio in 0f..3f) { "Invalid aspect ratio" }
        this.aspectRatio = aspectRatio
        require(primaryScale.isFinite() && primaryScale in .6f..1f) { "Invalid primary scale" }
        require(cardMode in CARDS_DEFAULT..CARDS_ICONS) { "Invalid card mode" }
        this.primaryScale = primaryScale
        this.railRight = right
        this.cardMode = cardMode
        this.compactCards = cardMode == CARDS_COMPACT
        this.backgroundUri = backgroundUri
        require(!(wallpaperBackground && backgroundUri.isNotEmpty())) { "Wallpaper and image are exclusive" }
        require(
            portraitDp in 40..400 && landscapeDp in 40..400 &&
                maxFraction.isFinite() && maxFraction in .1f..0.4f
        ) { "Invalid rail dimensions" }
        this.backgroundStart = start
        this.backgroundMiddle = middle
        this.backgroundEnd = end
        this.portraitRailDp = portraitDp
        this.landscapeRailDp = landscapeDp
        this.maxRailFraction = maxFraction
    }

    fun backgroundColors(): IntArray = intArrayOf(backgroundStart, backgroundMiddle, backgroundEnd)

    fun withRailRight(value: Boolean): WorkspaceStyle = copy(railRight = value)

    fun withCardMode(value: Int): WorkspaceStyle = copy(cardMode = value)

    fun withPrimaryScale(value: Float): WorkspaceStyle = copy(primaryScale = value)

    fun withAspectRatio(value: Float): WorkspaceStyle = copy(aspectRatio = value)

    fun withBackground(start: Int, middle: Int, end: Int, uri: String = backgroundUri, wallpaper: Boolean = wallpaperBackground) =
        copy(backgroundStart = start, backgroundMiddle = middle, backgroundEnd = end,
            backgroundUri = uri, wallpaperBackground = wallpaper)

    fun withRailSizes(portraitDp: Int, landscapeDp: Int, maxFraction: Float) =
        copy(portraitRailDp = portraitDp, landscapeRailDp = landscapeDp, maxRailFraction = maxFraction)

    private fun copy(
        backgroundStart: Int = this.backgroundStart,
        backgroundMiddle: Int = this.backgroundMiddle,
        backgroundEnd: Int = this.backgroundEnd,
        portraitRailDp: Int = this.portraitRailDp,
        landscapeRailDp: Int = this.landscapeRailDp,
        maxRailFraction: Float = this.maxRailFraction,
        railRight: Boolean = this.railRight,
        cardMode: Int = this.cardMode,
        primaryScale: Float = this.primaryScale,
        backgroundUri: String = this.backgroundUri,
        aspectRatio: Float = this.aspectRatio,
        wallpaperBackground: Boolean = this.wallpaperBackground,
    ) = WorkspaceStyle(
        backgroundStart, backgroundMiddle, backgroundEnd, portraitRailDp, landscapeRailDp,
        maxRailFraction, railRight, cardMode, primaryScale, backgroundUri, aspectRatio, wallpaperBackground,
    )

    override fun equals(other: Any?): Boolean = other is WorkspaceStyle &&
        backgroundStart == other.backgroundStart && backgroundMiddle == other.backgroundMiddle &&
        backgroundEnd == other.backgroundEnd && portraitRailDp == other.portraitRailDp &&
        landscapeRailDp == other.landscapeRailDp && maxRailFraction == other.maxRailFraction &&
        primaryScale == other.primaryScale && aspectRatio == other.aspectRatio &&
        cardMode == other.cardMode && railRight == other.railRight &&
        backgroundUri == other.backgroundUri && wallpaperBackground == other.wallpaperBackground

    override fun hashCode(): Int = java.util.Objects.hash(
        backgroundStart, backgroundMiddle, backgroundEnd, portraitRailDp, landscapeRailDp,
        maxRailFraction, primaryScale, aspectRatio, cardMode, railRight, backgroundUri, wallpaperBackground,
    )

    companion object {
        const val CARDS_DEFAULT = 0
        const val CARDS_COMPACT = 1
        const val CARDS_ICONS = 2

        @JvmField
        val DEFAULT = WorkspaceStyle(
            0xff141d2b.toInt(), 0xff274049.toInt(), 0xff162131.toInt(), 112, 190, .19f,
            false, CARDS_DEFAULT, 1f, "", 0f, true,
        )
    }
}
