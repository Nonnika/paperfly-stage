package cn.paperfly.workbench

import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WindowPlacement
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.stage.ParallelLayout
import cn.paperfly.workbench.stage.ParallelLayout.Axis
import cn.paperfly.workbench.stage.ParallelLayout.Companion.PAIR_AUTO
import cn.paperfly.workbench.stage.ParallelLayout.Companion.PAIR_SIDE_BY_SIDE
import cn.paperfly.workbench.stage.ParallelLayout.Companion.PAIR_STACKED
import cn.paperfly.workbench.stage.StageLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParallelLayoutTest {
    @Test
    fun singleTileFillsWorkAreaToTheTopAndBottomEdges() {
        val layout = ParallelLayout(1200, 800, 2f, 1, 0.5f, 0.5f, 0.5f, PAIR_AUTO)

        assertBounds(layout.tile(0), 12f, 0f, 1188f, 800f)
        for (axis in Axis.values()) assertNull(layout.divider(axis))
    }

    @Test
    fun twoTilesFollowTheLongAxis() {
        val landscape = ParallelLayout(1200, 800, 2f, 2, 0.5f, 0.5f, 0.5f, PAIR_AUTO)
        assertBounds(landscape.tile(0), 12f, 0f, 596f, 800f)
        assertBounds(landscape.tile(1), 604f, 0f, 1188f, 800f)
        assertBounds(landscape.divider(Axis.COLUMNS)!!, 596f, 0f, 604f, 800f)
        assertNull(landscape.divider(Axis.ROWS))

        val portrait = ParallelLayout(800, 1200, 2f, 2, 0.5f, 0.5f, 0.5f, PAIR_AUTO)
        assertBounds(portrait.tile(0), 12f, 0f, 788f, 596f)
        assertBounds(portrait.tile(1), 12f, 604f, 788f, 1200f)
        assertBounds(portrait.divider(Axis.ROWS)!!, 12f, 596f, 788f, 604f)
        assertNull(portrait.divider(Axis.COLUMNS))
    }

    @Test
    fun twoTilesHonorAnExplicitAxisAgainstTheDisplayOrientation() {
        val portrait = ParallelLayout(800, 1200, 2f, 2, 0.5f, 0.5f, 0.5f, PAIR_SIDE_BY_SIDE)
        assertBounds(portrait.tile(0), 12f, 0f, 396f, 1200f)
        assertBounds(portrait.tile(1), 404f, 0f, 788f, 1200f)
        assertBounds(portrait.divider(Axis.COLUMNS)!!, 396f, 0f, 404f, 1200f)
        assertNull(portrait.divider(Axis.ROWS))
        assertNull(portrait.divider(Axis.TRAILING_ROWS))

        val landscape = ParallelLayout(1200, 800, 2f, 2, 0.5f, 0.5f, 0.5f, PAIR_STACKED)
        assertBounds(landscape.tile(0), 12f, 0f, 1188f, 396f)
        assertBounds(landscape.tile(1), 12f, 404f, 1188f, 800f)
        assertBounds(landscape.divider(Axis.ROWS)!!, 12f, 396f, 1188f, 404f)
        assertNull(landscape.divider(Axis.COLUMNS))
        assertNull(landscape.divider(Axis.TRAILING_ROWS))
    }

    @Test
    fun threeTilesHaveNoDividerThroughTheSpanningTile() {
        val landscape = ParallelLayout(1200, 800, 2f, 3, 0.5f, 0.5f, 0.5f, PAIR_STACKED)
        assertBounds(landscape.tile(0), 12f, 0f, 596f, 800f)
        assertBounds(landscape.tile(1), 604f, 0f, 1188f, 396f)
        assertBounds(landscape.tile(2), 604f, 404f, 1188f, 800f)
        assertBounds(landscape.divider(Axis.TRAILING_ROWS)!!, 604f, 396f, 1188f, 404f)
        assertNull(landscape.divider(Axis.ROWS))

        val portrait = ParallelLayout(800, 1200, 2f, 3, 0.5f, 0.5f, 0.5f, PAIR_SIDE_BY_SIDE)
        assertBounds(portrait.tile(0), 12f, 0f, 788f, 596f)
        assertBounds(portrait.tile(1), 12f, 604f, 396f, 1200f)
        assertBounds(portrait.tile(2), 404f, 604f, 788f, 1200f)
        assertBounds(portrait.divider(Axis.COLUMNS)!!, 396f, 604f, 404f, 1200f)
        assertNull(portrait.divider(Axis.TRAILING_ROWS))
    }

    @Test
    fun fourTilesUseIndependentRowsAndSharedColumns() {
        val layout = ParallelLayout(1200, 800, 2f, 4, 0.37f, 0.63f, 0.42f, PAIR_AUTO)
        assertEquals(4, layout.tileCount())
        val column = layout.divider(Axis.COLUMNS)!!
        val row = layout.divider(Axis.ROWS)!!
        val trailingRow = layout.divider(Axis.TRAILING_ROWS)!!
        val columnFraction = layout.fractionFor(Axis.COLUMNS, (column.left + column.right) / 2)
        val rowFraction = layout.fractionFor(Axis.ROWS, (row.top + row.bottom) / 2)
        val trailingFraction = layout.fractionFor(Axis.TRAILING_ROWS, (trailingRow.top + trailingRow.bottom) / 2)
        assertEquals(0.37f, columnFraction, EPSILON)
        assertEquals(0.63f, rowFraction, EPSILON)
        assertEquals(0.42f, trailingFraction, EPSILON)
        assertEquals(0.28f, layout.fractionFor(Axis.COLUMNS, 0f), EPSILON)
        assertEquals(0.72f, layout.fractionFor(Axis.COLUMNS, 1200f), EPSILON)
        assertEquals(0.28f, layout.fractionFor(Axis.ROWS, 0f), EPSILON)
        assertEquals(0.72f, layout.fractionFor(Axis.TRAILING_ROWS, 800f), EPSILON)
        assertEquals(8f, column.width(), EPSILON)
        assertEquals(8f, row.height(), EPSILON)
        assertEquals(column.left, row.right, EPSILON)
        assertEquals(column.right, trailingRow.left, EPSILON)
        assertTrue(trailingRow.bottom < row.top)

        val rebuilt = ParallelLayout(1200, 800, 2f, 4, columnFraction, rowFraction, trailingFraction, PAIR_STACKED)
        assertBounds(rebuilt.tile(0), 12f, 0f, column.left, row.top)
        assertBounds(rebuilt.tile(1), column.right, 0f, 1188f, trailingRow.top)
        assertBounds(rebuilt.tile(2), 12f, row.bottom, column.left, 800f)
        assertBounds(rebuilt.tile(3), column.right, trailingRow.bottom, 1188f, 800f)
    }

    @Test
    fun dividerTracksReachIntoBothAdjacentTilesWithoutWideningGutters() {
        val layout = ParallelLayout(1200, 800, 2f, 4, 0.5f, 0.5f, 0.5f, PAIR_AUTO)

        assertBounds(layout.divider(Axis.COLUMNS)!!, 596f, 0f, 604f, 800f)
        assertBounds(layout.dividerHit(Axis.COLUMNS)!!, 564f, 0f, 636f, 800f)
        assertBounds(layout.dividerHit(Axis.ROWS)!!, 12f, 364f, 596f, 436f)
        assertBounds(layout.dividerHit(Axis.TRAILING_ROWS)!!, 604f, 364f, 1188f, 436f)
        assertEquals(Axis.COLUMNS, layout.dividerAt(565f, 140f))
        assertEquals(Axis.COLUMNS, layout.dividerAt(635f, 140f))
        assertEquals(Axis.ROWS, layout.dividerAt(180f, 365f))
        assertEquals(Axis.ROWS, layout.dividerAt(180f, 435f))
        assertEquals(Axis.TRAILING_ROWS, layout.dividerAt(920f, 365f))
        assertEquals(Axis.TRAILING_ROWS, layout.dividerAt(920f, 435f))
        assertNull(layout.dividerAt(563f, 140f))
        assertNull(layout.dividerAt(637f, 140f))
        assertNull(layout.dividerAt(180f, 437f))
        assertNull(layout.dividerAt(920f, 363f))
    }

    @Test
    fun dividerJunctionUsesTheVisibleGutterThenTheClosestAxis() {
        val layout = ParallelLayout(1200, 800, 2f, 4, 0.5f, 0.5f, 0.5f, PAIR_AUTO)

        assertEquals(Axis.COLUMNS, layout.dividerAt(600f, 400f))
        assertEquals(Axis.ROWS, layout.dividerAt(588f, 398f))
        assertEquals(Axis.TRAILING_ROWS, layout.dividerAt(612f, 402f))
        assertEquals(Axis.COLUMNS, layout.dividerAt(590f, 416f))
        assertEquals(Axis.ROWS, layout.dividerAt(579f, 411f))
        assertEquals(Axis.TRAILING_ROWS, layout.dividerAt(621f, 411f))
        assertEquals(Axis.COLUMNS, layout.dividerAt(573f, 435f))
        assertEquals(Axis.ROWS, layout.dividerAt(568f, 429f))
        assertEquals(Axis.TRAILING_ROWS, layout.dividerAt(632f, 371f))
    }

    @Test
    fun touchPaddingDoesNotExtendDividersAcrossSpanningTiles() {
        val landscape = ParallelLayout(1200, 800, 2f, 3, 0.5f, 0.5f, 0.5f, PAIR_AUTO)
        assertNull(landscape.dividerAt(300f, 400f))
        assertEquals(Axis.TRAILING_ROWS, landscape.dividerAt(900f, 414f))

        val portrait = ParallelLayout(800, 1200, 2f, 3, 0.5f, 0.5f, 0.5f, PAIR_AUTO)
        assertNull(portrait.dividerAt(400f, 300f))
        assertEquals(Axis.COLUMNS, portrait.dividerAt(414f, 900f))
        assertEquals(Axis.ROWS, portrait.dividerAt(400f, 600f))

        val single = ParallelLayout(800, 1200, 2f, 1, 0.5f, 0.5f, 0.5f, PAIR_AUTO)
        assertNull(single.dividerAt(400f, 600f))
    }

    @Test
    fun resizeClampsAndTransientEmptyWorkAreaStaysInBounds() {
        assertEquals(0.28f, ParallelLayout.clampFraction(-1f), EPSILON)
        assertEquals(0.72f, ParallelLayout.clampFraction(2f), EPSILON)
        assertEquals(0.5f, ParallelLayout.clampFraction(Float.NaN), EPSILON)
        assertEquals(0.5f, ParallelLayout.clampFraction(Float.POSITIVE_INFINITY), EPSILON)

        val layout = ParallelLayout(11, 2, 3f, 4, 0.28f, 0.72f, 0.5f, PAIR_AUTO)
        for (i in 0 until 4) {
            val tile = layout.tile(i)
            assertTrue(tile.width() > 0 && tile.height() > 0)
            assertTrue(tile.left >= 0 && tile.right <= 11 && tile.top >= 0 && tile.bottom <= 2)
        }
        val empty = ParallelLayout(0, 0, 3f, 0, 0.5f, 0.5f, 0.5f, PAIR_AUTO)
        for (axis in Axis.values()) assertNull(empty.divider(axis))
    }

    @Test
    fun ordinaryPanedDragsTrackTheRequestedFraction() {
        val layout = ParallelLayout(1200, 800, 2f, 4, 0.5f, 0.5f, 0.5f, PAIR_AUTO)
        for (axis in Axis.values()) {
            assertEquals(0.28f, layout.constrainedFraction(axis, -1f), EPSILON)
            assertEquals(0.42f, layout.constrainedFraction(axis, 0.42f), EPSILON)
            assertEquals(0.72f, layout.constrainedFraction(axis, 2f), EPSILON)
        }
    }

    @Test
    fun extremeWideAndTallPanesResistOnlyTheEndOfADrag() {
        val wide = ParallelLayout(1800, 600, 2f, 2, 0.5f, 0.5f, 0.5f, PAIR_STACKED)
        val tall = ParallelLayout(600, 1800, 2f, 2, 0.5f, 0.5f, 0.5f, PAIR_SIDE_BY_SIDE)
        assertSoftLimit(wide, Axis.ROWS)
        assertSoftLimit(tall, Axis.COLUMNS)
    }

    @Test
    fun resistanceStartsAtAnAlreadyExtremeCommittedGutter() {
        val squeezedTop = ParallelLayout(1800, 600, 2f, 2, 0.5f, 0.3f, 0.5f, PAIR_STACKED)
        val squeezedBottom = ParallelLayout(1800, 600, 2f, 2, 0.5f, 0.7f, 0.5f, PAIR_STACKED)

        val gutter = squeezedTop.divider(Axis.ROWS)!!
        val anchor = squeezedTop.fractionFor(Axis.ROWS, (gutter.top + gutter.bottom) / 2)
        assertEquals(0.3f, squeezedTop.constrainedFraction(Axis.ROWS, anchor), EPSILON)
        assertEquals(0.292f, squeezedTop.constrainedFraction(Axis.ROWS, 0.28f), EPSILON)
        assertEquals(0.32f, squeezedTop.constrainedFraction(Axis.ROWS, 0.32f), EPSILON)
        assertEquals(0.7f, squeezedBottom.constrainedFraction(Axis.ROWS, 0.7f), EPSILON)
        assertEquals(0.708f, squeezedBottom.constrainedFraction(Axis.ROWS, 0.72f), EPSILON)
        assertEquals(0.68f, squeezedBottom.constrainedFraction(Axis.ROWS, 0.68f), EPSILON)
    }

    @Test
    fun resistanceUsesOnlyTilesTouchingTheDivider() {
        val threePortrait = ParallelLayout(800, 1200, 2f, 3, 0.5f, 0.5f, 0.5f, PAIR_AUTO)
        assertEquals(0.28f, threePortrait.constrainedFraction(Axis.COLUMNS, 0.28f), EPSILON)

        val tallLowerPair = ParallelLayout(800, 1200, 2f, 3, 0.5f, 0.3f, 0.5f, PAIR_AUTO)
        assertTrue(tallLowerPair.constrainedFraction(Axis.COLUMNS, 0.28f) > 0.28f)

        val unequalColumns = ParallelLayout(1200, 600, 2f, 4, 0.72f, 0.5f, 0.5f, PAIR_AUTO)
        assertEquals(0.34f, unequalColumns.constrainedFraction(Axis.ROWS, 0.28f), EPSILON)
        assertEquals(0.28f, unequalColumns.constrainedFraction(Axis.TRAILING_ROWS, 0.28f), EPSILON)
    }

    @Test
    fun freeformMembersFillTheirParallelTileWithoutChangingSavedPositions() {
        val placement = WindowPlacement(0.08f, 0.06f, 0.84f, 0.88f)
        val video = AppTarget("example.video/.Video")
        val calculator = AppTarget("example.calc/.Calc")
        val card = WorkspaceCard(
            "pair",
            listOf(video, calculator),
            video.id,
            0.5f,
            0,
            true,
            mapOf(video.id to placement),
        )
        val gap = 2 * ParallelLayout.MEMBER_GUTTER_DP
        val wide = StageLayout.Bounds(20f, 16f, 620f, 416f)
        assertBounds(ParallelLayout.member(wide, 0, card, gap.toFloat()), 20f, 16f, 317f, 416f)
        assertBounds(ParallelLayout.member(wide, 1, card, gap.toFloat()), 323f, 16f, 620f, 416f)
        val tall = StageLayout.Bounds(20f, 16f, 420f, 616f)
        assertBounds(ParallelLayout.member(tall, 0, card, gap.toFloat()), 20f, 16f, 420f, 313f)
        assertBounds(ParallelLayout.member(tall, 1, card, gap.toFloat()), 20f, 319f, 420f, 616f)
        assertTrue(card.effectiveFreeform())
        assertEquals(placement, card.placements[video.id])
    }

    @Test
    fun fourTopThreePlacesThreeTilesOnTopAndOneWideTileOnBottom() {
        val fractions = floatArrayOf(1f / 3f, 0.5f, 0.5f, 2f / 3f, 2f / 3f)
        val layout = ParallelLayout(1200, 800, 2f, 4, fractions, PAIR_AUTO, ParallelLayout.Preset.FOUR_TOP_THREE)
        assertEquals(4, layout.tileCount())
        assertEquals(ParallelLayout.Preset.FOUR_TOP_THREE, layout.preset())
        // Top 3 tiles share the top half; bottom tile spans full width.
        assertEquals(layout.tile(0).bottom, layout.tile(1).bottom, EPSILON)
        assertEquals(layout.tile(1).bottom, layout.tile(2).bottom, EPSILON)
        assertEquals(12f, layout.tile(3).left, EPSILON)
        assertEquals(1188f, layout.tile(3).right, EPSILON)
        assertTrue(layout.tile(3).width() > layout.tile(0).width() * 2.5f)
        assertNotNull(layout.divider(Axis.ROWS))
        assertNotNull(layout.divider(Axis.COLUMNS))
        assertNotNull(layout.divider(Axis.SECOND_COLUMNS))
        assertNull(layout.divider(Axis.TRAILING_ROWS))
        assertNull(layout.divider(Axis.SECOND_ROWS))
    }

    @Test
    fun threeColumnsSplitsWidthIntoThreeEqualPanes() {
        val fractions = floatArrayOf(1f / 3f, 0.5f, 0.5f, 2f / 3f, 2f / 3f)
        val layout = ParallelLayout(1200, 800, 2f, 3, fractions, PAIR_AUTO, ParallelLayout.Preset.THREE_COLUMNS)
        assertEquals(3, layout.tileCount())
        assertEquals(layout.tile(0).width(), layout.tile(1).width(), 1f)
        assertEquals(layout.tile(1).width(), layout.tile(2).width(), 1f)
        assertEquals(800f, layout.tile(0).height(), EPSILON)
        assertNotNull(layout.divider(Axis.COLUMNS))
        assertNotNull(layout.divider(Axis.SECOND_COLUMNS))
        assertNull(layout.divider(Axis.ROWS))
    }

    @Test
    fun fourLeftMainPlacesOneTallTileLeftAndThreeStackedRight() {
        val fractions = floatArrayOf(0.5f, 0.5f, 1f / 3f, 2f / 3f, 2f / 3f)
        val layout = ParallelLayout(1200, 800, 2f, 4, fractions, PAIR_AUTO, ParallelLayout.Preset.FOUR_LEFT_MAIN)
        assertEquals(4, layout.tileCount())
        assertEquals(800f, layout.tile(0).height(), EPSILON)
        assertEquals(layout.tile(1).left, layout.tile(2).left, EPSILON)
        assertEquals(layout.tile(2).left, layout.tile(3).left, EPSILON)
        assertNotNull(layout.divider(Axis.COLUMNS))
        assertNotNull(layout.divider(Axis.TRAILING_ROWS))
        assertNotNull(layout.divider(Axis.SECOND_ROWS))
    }

    companion object {
        private const val EPSILON = 0.001f

        private fun assertSoftLimit(layout: ParallelLayout, axis: Axis) {
            assertEquals(0.34f, layout.constrainedFraction(axis, 0.28f), EPSILON)
            assertEquals(0.372f, layout.constrainedFraction(axis, 0.36f), EPSILON)
            assertEquals(0.38f, layout.constrainedFraction(axis, 0.38f), EPSILON)
            assertEquals(0.39f, layout.constrainedFraction(axis, 0.39f), EPSILON)
            assertEquals(0.62f, layout.constrainedFraction(axis, 0.62f), EPSILON)
            assertEquals(0.66f, layout.constrainedFraction(axis, 0.72f), EPSILON)
        }

        private fun assertBounds(actual: StageLayout.Bounds, left: Float, top: Float, right: Float, bottom: Float) {
            assertEquals(left, actual.left, EPSILON)
            assertEquals(top, actual.top, EPSILON)
            assertEquals(right, actual.right, EPSILON)
            assertEquals(bottom, actual.bottom, EPSILON)
        }
    }
}
