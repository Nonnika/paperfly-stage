package cn.paperfly.workbench

import cn.paperfly.workbench.stage.ParallelSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParallelSessionTest {
    @Test
    fun firstFourCardsAreVisibleAndRevealUsesTheFocusedSlot() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e", "f"))
        assertSlots(session, "a", "b", "c", "d")
        assertEquals(-1, session.indexOf("e"))
        assertEquals(-1, session.indexOf("f"))

        assertTrue(session.reveal("e", "b"))
        assertSlots(session, "a", "e", "c", "d")
        assertEquals(-1, session.indexOf("b"))
        assertFalse(session.reveal("e", "a"))
        assertFalse(session.reveal("unknown", "e"))
        assertSlots(session, "a", "e", "c", "d")

        assertFalse(session.reveal("f", "b"))
        assertSlots(session, "a", "e", "c", "d")
        assertEquals("a", session.replacementTarget("b"))
        assertTrue(session.reveal("b", session.replacementTarget("e")))
        assertSlots(session, "a", "b", "c", "d")
    }

    @Test
    fun syncCompactsVisibleTilesAndDoesNotRevealPreviouslyHiddenCards() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e", "f"))
        session.reveal("f", "b")

        session.sync(listOf("e", "b", "c", "d", "f"))
        assertSlots(session, "f", "c", "d")
        assertEquals(-1, session.indexOf("a"))
        assertEquals(-1, session.indexOf("b"))
        assertEquals(-1, session.indexOf("e"))
        assertFalse(session.reveal("a", "f"))

        assertTrue(session.reveal("e", "f"))
        assertSlots(session, "f", "c", "d", "e")
        session.sync(listOf("e", "c"))
        assertSlots(session, "c", "e")
    }

    @Test
    fun syncAddsNewCardsBeforePreviouslyHiddenCards() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e"))
        session.sync(listOf("b", "c", "e", "f"))
        assertSlots(session, "b", "c", "f")
        assertEquals(-1, session.indexOf("e"))
    }

    @Test
    fun closingTheLastVisibleCardContinuesWithAHiddenCard() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e"))
        session.sync(listOf("a", "e"))
        assertSlots(session, "a")
        session.sync(listOf("e"))
        assertSlots(session, "e")
    }

    @Test
    fun placeSwapsVisibleCardsAndLeavesOtherTilesInOrder() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e"))

        assertTrue(session.place("a", "d"))
        assertSlots(session, "d", "b", "c", "a")
    }

    @Test
    fun placeReplacesTheHitTileWithAHiddenCard() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e"))

        assertTrue(session.place("e", "b"))
        assertSlots(session, "a", "e", "c", "d")
        assertEquals(-1, session.indexOf("b"))
        assertTrue(session.reveal("b", "e"))
        assertSlots(session, "a", "b", "c", "d")
    }

    @Test
    fun placeMovesAnAutomaticallyAddedCardToTheHitTile() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c"))
        session.sync(listOf("a", "b", "c", "d"))

        assertTrue(session.place("d", "b"))
        assertSlots(session, "a", "d", "c", "b")
    }

    @Test
    fun placeRejectsMissingHiddenOrSameTargetsWithoutMutation() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e"))

        assertFalse(session.place("missing", "b"))
        assertFalse(session.place("a", "missing"))
        assertFalse(session.place("a", "e"))
        assertFalse(session.place("a", "a"))
        assertSlots(session, "a", "b", "c", "d")
    }

    @Test
    fun canonicalReorderingKeepsSessionTilesUntilCleared() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e"))
        session.reveal("e", "b")
        val reordered = listOf("b", "e", "c", "d", "a")

        session.sync(reordered)
        assertSlots(session, "a", "e", "c", "d")
        session.clear()
        assertEquals(-1, session.indexOf("a"))
        assertFalse(session.reveal("e", "a"))

        session.sync(reordered)
        assertSlots(session, "b", "e", "c", "d")
    }

    @Test
    fun fullSessionRequiresAnExplicitTargetOnlyForHiddenCards() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e"))
        assertTrue(session.needsReplacementTarget("e"))
        assertTrue(session.needsReplacementTarget("new"))
        assertFalse(session.needsReplacementTarget("a"))

        session.sync(listOf("a", "b", "c", "e"))
        assertFalse(session.needsReplacementTarget("e"))
        assertFalse(session.needsReplacementTarget("new"))
    }

    @Test
    fun visibleCardIdsFollowSlotsAndCannotBeMutatedByThePicker() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e"))
        session.reveal("e", "b")
        assertEquals(listOf("a", "e", "c", "d"), session.visibleCardIds())
        var rejected = false
        try {
            (session.visibleCardIds() as MutableList).clear()
        } catch (_: UnsupportedOperationException) {
            rejected = true
        }
        assertTrue(rejected)
        assertSlots(session, "a", "e", "c", "d")
    }

    @Test
    fun addZoneAddsHiddenCardAndVisibleCardsStillSwap() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e"))
        session.sync(listOf("a", "b", "c", "e"))
        assertTrue(session.drop("e", ParallelSession.ADD_NEW))
        assertSlots(session, "a", "b", "c", "e")

        assertTrue(session.drop("a", "b"))
        assertSlots(session, "b", "a", "c", "e")
    }

    @Test
    fun existingTileIsReplacedEvenWhenSpaceIsAvailable() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e"))
        session.sync(listOf("a", "b", "c", "e"))
        assertTrue(session.drop("e", "a"))
        assertSlots(session, "e", "b", "c")

        session.sync(listOf("e", "b", "c", "d", "a"))
        assertTrue(session.drop("a", "b"))
        assertSlots(session, "e", "a", "c", "d")
    }

    @Test
    fun concealLetsANewCardReplaceItsDropTargetInsteadOfAppending() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c"))
        session.sync(listOf("a", "b", "c", "d"))
        assertSlots(session, "a", "b", "c", "d")
        session.conceal("d")
        assertSlots(session, "a", "b", "c")
        assertTrue(session.drop("d", "a"))
        assertSlots(session, "d", "b", "c")
    }

    @Test
    fun edgeInsertionAddsHiddenCardAtThePreviewedSlot() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "new"))
        session.conceal("new")
        assertTrue(session.drop("new", ParallelSession.insertionTarget(1)))
        assertSlots(session, "a", "new", "b", "c")
    }

    @Test
    fun edgeInsertionRejectsVisibleFullMissingAndInvalidSlots() {
        val session = ParallelSession()
        session.sync(listOf("a", "b", "c", "d", "e"))
        assertFalse(session.drop("a", ParallelSession.insertionTarget(1)))
        assertFalse(session.drop("e", ParallelSession.insertionTarget(4)))
        assertFalse(session.drop("missing", ParallelSession.insertionTarget(1)))
        assertFalse(session.drop("e", ParallelSession.insertionTarget(-1)))
        assertSlots(session, "a", "b", "c", "d")
    }

    @Test
    fun previewSlotsShiftExistingCardsAndHideOverflowingNewCard() {
        assertEquals(0, ParallelSession.displayedSlot(0, 1, 4))
        assertEquals(2, ParallelSession.displayedSlot(1, 1, 4))
        assertEquals(3, ParallelSession.displayedSlot(2, 1, 4))
        assertEquals(-1, ParallelSession.displayedSlot(3, 1, 4))
        assertEquals(2, ParallelSession.displayedSlot(2, -1, 3))
    }

    companion object {
        private fun assertSlots(session: ParallelSession, vararg names: String) {
            assertEquals(names.size, session.size())
            for (index in names.indices) {
                assertEquals(index, session.indexOf(names[index]))
            }
        }
    }
}
