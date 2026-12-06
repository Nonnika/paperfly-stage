package cn.paperfly.workbench.stage

import cn.paperfly.workbench.model.WindowPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The scene keeps its interactions in small holders instead of loose fields. These tests pin the
 * reset rules: a cancelled interaction must not leave a half-set flag behind, because the next
 * gesture would then behave unpredictably.
 */
class StageUiStatesTest {

    @Test
    fun parallelSelectionResetsEveryField() {
        val state = ParallelUiState()
        state.selectionId = 1
        state.selectionTargetCardId = "card"
        state.selectionIsDrop = true
        state.selectionAddedForDrop = true

        state.cancelSelection()

        assertNull(state.selectionId)
        assertNull(state.selectionTargetCardId)
        assertFalse(state.selectionIsDrop)
        assertFalse(state.selectionAddedForDrop)
    }

    @Test
    fun parallelDropResetKeepsResizeInProgress() {
        val state = ParallelUiState()
        state.dropTargetCardId = "target"
        state.dropSourceCardId = "source"
        state.dropLabel = "label"
        state.resizeAxis = ParallelLayout.Axis.COLUMNS

        state.cancelDrop()

        assertNull(state.dropTargetCardId)
        assertNull(state.dropSourceCardId)
        assertNull(state.dropLabel)
        assertEquals(ParallelLayout.Axis.COLUMNS, state.resizeAxis)
    }

    @Test
    fun tileDragResetKeepsPreviewSlotAtNone() {
        val state = ParallelUiState()
        state.dragId = 1
        state.dragCardId = "card"
        state.dragStartX = 12f
        state.dragStartY = 34f
        state.insertPreviewSlot = 2

        state.cancelTileDrag()

        assertNull(state.dragId)
        assertNull(state.dragCardId)
        assertNull(state.dragOrigin)
        assertEquals(-1, state.insertPreviewSlot)
    }

    @Test
    fun windowDragClearDropsOriginalPlacement() {
        val state = WindowDragState()
        state.windowId = 1
        state.original = WindowPlacement(0.1f, 0.2f, 0.3f, 0.2f)
        state.resizing = true

        state.clear()

        assertNull(state.windowId)
        assertNull(state.original)
        assertFalse(state.resizing)
    }

    @Test
    fun railGestureClearTrackingKeepsGestureGeometry() {
        val state = RailGestureState()
        state.cardId = 1
        state.tracking = true
        state.dragArmed = true
        state.offset = 42f
        state.gestureWidth = 320f

        state.clearTracking()

        assertNull(state.cardId)
        assertFalse(state.tracking)
        assertFalse(state.dragArmed)
        // The offset is what the next arrange() renders, so it must survive until reflow finishes.
        assertEquals(42f, state.offset, 0.001f)
        assertEquals(320f, state.gestureWidth, 0.001f)
    }
}
