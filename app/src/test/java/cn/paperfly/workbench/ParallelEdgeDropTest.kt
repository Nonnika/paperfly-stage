package cn.paperfly.workbench

import cn.paperfly.workbench.stage.ParallelEdgeDrop
import cn.paperfly.workbench.stage.ParallelLayout
import org.junit.Test

import org.junit.Assert.*

class ParallelEdgeDropTest {
    @Test
    fun onlyTheActualEdgeBandsTriggerInsertion() {
        assertEquals(ParallelEdgeDrop.Edge.LEFT, ParallelEdgeDrop.at(20f, 400f, 1200, 800, 2f))
        assertEquals(ParallelEdgeDrop.Edge.RIGHT, ParallelEdgeDrop.at(1180f, 400f, 1200, 800, 2f))
        assertEquals(ParallelEdgeDrop.Edge.TOP, ParallelEdgeDrop.at(500f, 10f, 1200, 800, 2f))
        assertEquals(ParallelEdgeDrop.Edge.BOTTOM, ParallelEdgeDrop.at(500f, 790f, 1200, 800, 2f))
        assertNull(ParallelEdgeDrop.at(500f, 400f, 1200, 800, 2f))
    }

    @Test
    fun cornersUseTheClosestPhysicalEdge() {
        assertEquals(ParallelEdgeDrop.Edge.LEFT, ParallelEdgeDrop.at(5f, 20f, 1200, 800, 2f))
        assertEquals(ParallelEdgeDrop.Edge.TOP, ParallelEdgeDrop.at(20f, 5f, 1200, 800, 2f))
    }

    @Test
    fun secondTileFollowsTheCurrentPairDirection() {
        assertEquals(0, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.LEFT, 0f, 400f, 1200, 800, 2, ParallelLayout.PAIR_AUTO))
        assertEquals(1, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.RIGHT, 1200f, 400f, 1200, 800, 2, ParallelLayout.PAIR_AUTO))
        assertEquals(0, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.TOP, 500f, 0f, 800, 1200, 2, ParallelLayout.PAIR_AUTO))
        assertEquals(1, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.BOTTOM, 500f, 1200f, 800, 1200, 2, ParallelLayout.PAIR_AUTO))
        assertEquals(1, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.LEFT, 0f, 1000f, 800, 1200, 2, ParallelLayout.PAIR_AUTO))
        assertEquals(0, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.TOP, 500f, 0f, 1200, 800, 2, ParallelLayout.PAIR_SIDE_BY_SIDE))
    }

    @Test
    fun thirdTileUsesTheLandscapeLargeSideAndTwoStackedSlots() {
        assertEquals(0, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.LEFT, 0f, 700f, 1200, 800, 3, ParallelLayout.PAIR_AUTO))
        assertEquals(1, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.RIGHT, 1200f, 100f, 1200, 800, 3, ParallelLayout.PAIR_AUTO))
        assertEquals(2, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.RIGHT, 1200f, 700f, 1200, 800, 3, ParallelLayout.PAIR_AUTO))
        assertEquals(1, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.TOP, 1000f, 0f, 1200, 800, 3, ParallelLayout.PAIR_AUTO))
        assertEquals(0, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.BOTTOM, 100f, 800f, 1200, 800, 3, ParallelLayout.PAIR_AUTO))
        assertEquals(2, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.BOTTOM, 1000f, 800f, 1200, 800, 3, ParallelLayout.PAIR_AUTO))
    }

    @Test
    fun thirdTileUsesPortraitTopAndBottomSlots() {
        assertEquals(0, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.RIGHT, 800f, 100f, 800, 1200, 3, ParallelLayout.PAIR_AUTO))
        assertEquals(2, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.RIGHT, 800f, 1000f, 800, 1200, 3, ParallelLayout.PAIR_AUTO))
        assertEquals(1, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.BOTTOM, 100f, 1200f, 800, 1200, 3, ParallelLayout.PAIR_AUTO))
        assertEquals(2, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.BOTTOM, 700f, 1200f, 800, 1200, 3, ParallelLayout.PAIR_AUTO))
        assertEquals(0, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.TOP, 500f, 0f, 800, 1200, 3, ParallelLayout.PAIR_AUTO))
    }

    @Test
    fun fourthTileUsesThePointerQuadrant() {
        assertEquals(0, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.LEFT, 0f, 100f, 1200, 800, 4, ParallelLayout.PAIR_AUTO))
        assertEquals(1, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.TOP, 1000f, 0f, 1200, 800, 4, ParallelLayout.PAIR_AUTO))
        assertEquals(2, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.LEFT, 0f, 700f, 1200, 800, 4, ParallelLayout.PAIR_AUTO))
        assertEquals(3, ParallelEdgeDrop.slot(ParallelEdgeDrop.Edge.BOTTOM, 1000f, 800f, 1200, 800, 4, ParallelLayout.PAIR_AUTO))
    }
}
