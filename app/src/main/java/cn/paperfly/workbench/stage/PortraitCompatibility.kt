package cn.paperfly.workbench.stage

/** Decisions for fixed-portrait activities inside a landscape pane. */
internal object PortraitCompatibility {
    private const val NARROW_CONTENT_DP = 320
    private const val MIN_CANVAS_EDGE = 320
    private const val MIN_READING_SCALE = .65f

    class ActivityLayout(
        @JvmField val component: String,
        @JvmField val fixedPortrait: Boolean,
        @JvmField val letterboxed: Boolean,
        @JvmField val left: Int,
        @JvmField val top: Int,
        @JvmField val right: Int,
        @JvmField val bottom: Int,
    ) {
        fun hasPortraitBounds(width: Int, height: Int): Boolean =
            fixedPortrait && hasReportedBounds(width, height) &&
                bottom - top > right - left && right - left < width

        fun hasLandscapeBounds(width: Int, height: Int): Boolean =
            hasReportedBounds(width, height) && right - left > bottom - top

        private fun hasReportedBounds(width: Int, height: Int): Boolean =
            letterboxed && left >= 0 && top >= 0 && right <= width && bottom <= height &&
                right > left && bottom > top

        fun project(pane: StageLayout.Bounds, width: Int, height: Int): StageLayout.Bounds =
            StageLayout.mapMemberFill(
                pane, StageLayout.Bounds(0f, 0f, width.toFloat(), height.toFloat()),
                StageLayout.Bounds(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat()),
            )
    }

    /** Remember the measured letterbox for the active component while its portrait canvas is applied. */
    class Window {
        private var layout: ActivityLayout? = null
        private var portraitAspect = 0f

        fun observe(next: ActivityLayout, width: Int, height: Int): Boolean {
            val previousAspect = portraitAspect
            val differentActivityOnLandscape = layout != null && width >= height &&
                layout!!.component != next.component
            if (differentActivityOnLandscape || !next.fixedPortrait || next.hasLandscapeBounds(width, height)) {
                portraitAspect = 0f
            }
            if (next.hasPortraitBounds(width, height)) {
                portraitAspect = (next.right - next.left) / (next.bottom - next.top).toFloat()
            }
            layout = next
            return previousAspect != portraitAspect
        }

        fun reset() {
            layout = null
            portraitAspect = 0f
        }

        fun isNarrowLetterbox(width: Int, height: Int, density: Int): Boolean {
            val current = layout ?: return false
            return width > height && current.hasPortraitBounds(width, height) &&
                (current.right - current.left) * 160 < NARROW_CONTENT_DP * density
        }

        fun content(pane: StageLayout.Bounds, width: Int, height: Int): StageLayout.Bounds? =
            layout?.project(pane, width, height)

        fun canvas(pane: StageLayout.Bounds, density: Int, nativePixels: Boolean): CanvasSize? {
            if (!canAdapt(pane.width(), pane.height(), density)) return null
            val height = pane.height().toInt()
            val width = (height * portraitAspect).toInt()
            val size = if (nativePixels) {
                CanvasSize.nativePaneWithin(width, height, density, width, height)
            } else {
                CanvasSize.paneWithin(width, height, density, width, height)
            }
            return size.asPortraitCompatibility()
        }

        fun canAdapt(width: Float, height: Float, density: Int): Boolean {
            val estimatedWidth = (height.toInt() * portraitAspect).toInt()
            return width > height && estimatedWidth >= MIN_CANVAS_EDGE &&
                estimatedWidth * 160 < NARROW_CONTENT_DP * density
        }
    }

    @JvmStatic
    fun needsMoreHeight(width: Int, density: Int): Boolean =
        width * 160f / 360 < density * MIN_READING_SCALE
}
