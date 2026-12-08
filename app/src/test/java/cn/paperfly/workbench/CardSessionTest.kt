package cn.paperfly.workbench

import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.SplitWeights
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.CardSession
import cn.paperfly.workbench.stage.PaneLayout
import cn.paperfly.workbench.stage.StageLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CardSessionTest {
    @Test
    fun closeMiddleInstancePreservesFocusWeightsSavedGroupAndRemainingIdentities() {
        val a = AppTarget("a/.Main")
        val b = AppTarget("00000000-0000-0000-0000-000000000001", "a/.Main")
        val c = AppTarget("c/.Main")
        val side = AppTarget("side/.Main")
        val group = WorkspaceCard("split", listOf(a, b, c), c.id).withSplit(listOf(0.4f, 0.1f, 0.5f), 1)
        val saved = WorkspaceDefinition(
            "current",
            "test",
            listOf(group, WorkspaceCard.single("side", side)),
            WorkspaceStyle.DEFAULT,
        )
        val d = WorkspaceDraft(saved)
        val s = CardSession()
        s.bind(d)
        s.add(1, a.id)
        s.add(2, b.id)
        s.add(3, c.id)
        s.add(4, side.id)
        s.remove(2)
        val remaining = d.snapshot().cards[0]
        assertEquals(listOf(a, c), remaining.apps)
        assertEquals("split", remaining.id)
        assertEquals(3, s.primary())
        assertEquals(0.4f / 0.9f, remaining.weights[0], 0.00001f)
        assertEquals(0.5f / 0.9f, remaining.weights[1], 0.00001f)
        assertSame(group, saved.cards[0])
        assertEquals(3, saved.cards[0].apps.size)
        assertEquals(1, s.slotOf(4))
        s.remove(2)
        assertSame(remaining, d.snapshot().cards[0])
        s.remove(3)
        assertEquals(1, s.primary())
        assertEquals(listOf(a), d.snapshot().cards[0].apps)
        assertEquals(1f, d.snapshot().cards[0].weights[0], 0f)
        s.remove(1)
        assertEquals(4, s.primary())
        assertEquals("side", d.snapshot().cards[0].id)
        assertEquals(1, s.size())
        s.remove(4)
        assertEquals(-1, s.primary())
        assertEquals(0, s.size())
        assertTrue(d.snapshot().cards.isEmpty())
    }

    private fun draft(): WorkspaceDraft {
        val cards = ArrayList<WorkspaceCard>()
        for (p in arrayOf("a", "b", "c", "missing")) {
            cards.add(WorkspaceCard.single(p, AppTarget("$p/.Main")))
        }
        return WorkspaceDraft(WorkspaceDefinition("current", "test", cards, WorkspaceStyle.DEFAULT))
    }

    @Test
    fun mergeSwitchFocusAndSplitPreserveAppsAndIndependentOtherCards() {
        val draft = draft()
        val s = CardSession()
        s.bind(draft)
        s.add(1, "a/.Main")
        s.add(2, "b/.Main")
        s.add(3, "c/.Main")
        s.mergeIntoPrimary(2, true)
        assertTrue(draft.snapshot().cards[0].freeform)
        assertEquals(2, s.size())
        assertEquals(0, s.slotOf(2))
        assertEquals(1, s.representative(2))
        assertEquals(2, draft.snapshot().cards[0].apps.size)
        assertEquals("missing", draft.snapshot().cards[2].id)
        s.select(2)
        assertEquals(2, s.primary())
        assertEquals(0, s.slotOf(1))
        s.select(3)
        assertEquals(3, s.primary())
        assertEquals(1, s.slotOf(1))
        assertEquals(1, s.slotOf(2))
        s.select(1)
        s.splitPrimary()
        assertEquals(3, s.size())
        assertEquals(4, draft.snapshot().cards.size)
        assertEquals("a", draft.snapshot().cards[0].id)
    }

    @Test
    fun mergeSeedsIndependentWindowsFromSplitShares() {
        val draft = draft()
        val s = CardSession()
        s.bind(draft)
        s.add(1, "a/.Main")
        s.add(2, "b/.Main")
        s.mergeIntoPrimary(2, horizontal = true)
        val card = draft.snapshot().cards[0]
        assertTrue(card.freeform)
        assertEquals(0f, card.placements.getValue(card.apps[0].id).x, 0f)
        assertEquals(.5f, card.placements.getValue(card.apps[0].id).width, 0f)
        assertEquals(.5f, card.placements.getValue(card.apps[1].id).x, 0f)
        assertEquals(.5f, card.placements.getValue(card.apps[1].id).width, 0f)
    }

    @Test
    fun mergeClampsSharesBelowThePlacementMinimum() {
        val apps = listOf("a", "b", "c", "d").map { AppTarget("$it/.Main") }
        val group = WorkspaceCard(
            "g", apps, apps[0].id, SplitWeights.ordered(apps, listOf(.1f, .3f, .3f, .3f)), 1, false, emptyMap(),
        )
        val draft = WorkspaceDraft(
            WorkspaceDefinition(
                "current", "test",
                listOf(group, WorkspaceCard.single("e", AppTarget("e/.Main"))),
                WorkspaceStyle.DEFAULT,
            ),
        )
        val s = CardSession()
        s.bind(draft)
        for ((index, app) in apps.withIndex()) s.add(index + 1, app.id)
        s.add(5, "e/.Main")
        s.mergeIntoPrimary(5, horizontal = true)
        val card = draft.snapshot().cards[0]
        assertTrue(card.freeform)
        for (app in card.apps) {
            assertTrue(card.placements.getValue(app.id).width >= .15f)
        }
    }

    @Test
    fun removingFocusedMemberKeepsRestOfGroupAndFallsBackFocus() {
        val draft = draft()
        val s = CardSession()
        s.bind(draft)
        s.add(1, "a/.Main")
        s.add(2, "b/.Main")
        s.mergeIntoPrimary(2, true)
        s.select(2)
        s.remove(2)
        assertEquals(1, s.primary())
        assertEquals(1, s.size())
        assertEquals(3, draft.snapshot().cards.size)
        assertEquals(1, draft.snapshot().cards[0].apps.size)
    }

    @Test
    fun groupingDoesNotChangePreviouslySavedSnapshot() {
        val d = draft()
        val before = d.snapshot()
        val s = CardSession()
        s.bind(d)
        s.add(1, "a/.Main")
        s.add(2, "b/.Main")
        s.mergeIntoPrimary(2, true)
        s.splitOptions(0.7f, 2)
        assertEquals(4, before.cards.size)
        assertEquals(1, before.cards[0].apps.size)
        assertEquals(0.7f, d.snapshot().cards[0].firstWeight, 0f)
        assertEquals(2, d.snapshot().cards[0].axis)
    }

    @Test
    fun paneWeightsTileParentWithoutOverlapInBothDirections() {
        val parent = StageLayout.Bounds(10f, 20f, 1010f, 820f)
        for (axis in intArrayOf(1, 2)) {
            val a = PaneLayout.member(parent, 0, 3, 0.6f, axis, 4f)
            val b = PaneLayout.member(parent, 1, 3, 0.6f, axis, 4f)
            val c = PaneLayout.member(parent, 2, 3, 0.6f, axis, 4f)
            if (axis == 1) {
                assertEquals(parent.left, a.left, 0f)
                assertEquals(4f, b.left - a.right, 0.001f)
                assertEquals(4f, c.left - b.right, 0.001f)
                assertEquals(parent.right, c.right, 0.001f)
                assertEquals(3f, a.width() / b.width(), 0.001f)
            } else {
                assertEquals(parent.top, a.top, 0f)
                assertEquals(4f, b.top - a.bottom, 0.001f)
                assertEquals(4f, c.top - b.bottom, 0.001f)
                assertEquals(parent.bottom, c.bottom, 0.001f)
            }
        }
    }
}
