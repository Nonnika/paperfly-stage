package cn.paperfly.workbench

import cn.paperfly.workbench.data.WorkspaceCodec
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WindowPlacement
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.CardSession
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.StagePresentation
import java.io.IOException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeWindowTest {
    private fun original(): WorkspaceDefinition = WorkspaceDefinition(
        "current",
        "Original",
        listOf(
            WorkspaceCard("group", listOf(AppTarget("a/.Main"), AppTarget("b/.Main")), "a/a.Main")
                .withFreeform(true)
                .withPlacement("b/b.Main", WindowPlacement(0.3f, 0.1f, 0.6f, 0.8f)),
            WorkspaceCard.single("side", AppTarget("c/.Main")),
        ),
        WorkspaceStyle.DEFAULT,
    )

    @Test
    fun focusAndMemberMovePreserveSavedLayoutAndStableCardIdentity() {
        val saved = original()
        val d = WorkspaceDraft(saved)
        val s = CardSession()
        s.bind(d)
        s.add(1, "a/.Main")
        s.add(2, "b/.Main")
        s.add(3, "c/.Main")
        s.select(2)
        assertEquals(0.3f, s.card(2)!!.placements["b/b.Main"]!!.x, 0f)
        assertTrue(s.card(2)!!.freeform)
        s.moveMember(2, 3, true)
        assertEquals("group", s.card(1)!!.id)
        assertEquals("side", s.card(2)!!.id)
        assertEquals(2, s.card(3)!!.apps.size)
        assertTrue(s.card(3)!!.freeform)
        assertEquals(2, saved.cards[0].apps.size)
        assertEquals("a/a.Main", saved.cards[0].focusedWindowId)
        assertTrue(s.detach(2))
        assertEquals(1, s.card(2)!!.apps.size)
        assertNotEquals("side", s.card(2)!!.id)
    }

    @Test
    fun placementClampsToViewportAndRejectsCorruption() {
        val p = WindowPlacement.bounded(2f, -1f, 2f, 0.1f)
        assertEquals(0f, p.x, 0f)
        assertEquals(0f, p.y, 0f)
        assertEquals(1f, p.width, 0f)
        assertEquals(0.15f, p.height, 0f)
        assertThrows(IllegalArgumentException::class.java) { WindowPlacement(Float.NaN, 0f, 0.5f, 0.5f) }
        assertThrows(IllegalArgumentException::class.java) { WindowPlacement(0.8f, 0f, 0.5f, 0.5f) }
    }

    @Test
    @Throws(Exception::class)
    fun migrationPreservesOldGroupsAndRoundTripRetainsNewLayouts() {
        val codec = WorkspaceCodec()
        val definition = original()
        val encoded = codec.encode(
            WorkspaceLibrary(
                definition,
                listOf(WorkspaceDefinition("saved", "Saved", definition.cards, definition.style)),
            ),
        )
        val reopened = codec.decode(encoded)
        assertEquals(0.3f, reopened.current.cards[0].placements["b/b.Main"]!!.x, 0f)
        assertTrue(reopened.saved[0].cards[0].freeform)
        val legacy = LegacyWorkspaceFixture.downgrade(JSONObject(encoded), 4)
        for (root in arrayOf("current")) {
            val card = legacy.getJSONObject(root).getJSONArray("cards").getJSONObject(0)
            card.remove("freeform")
            card.remove("placements")
        }
        val migrated = codec.decode(legacy.toString())
        assertFalse(migrated.current.cards[0].freeform)
        assertEquals("group", migrated.current.cards[0].id)
        assertEquals(2, migrated.current.cards[0].apps.size)
        val broken = JSONObject(encoded)
        broken.getJSONObject("current").getJSONArray("cards").getJSONObject(0)
            .getJSONObject("placements").getJSONObject("b/b.Main").put("width", -1)
        assertThrows(IOException::class.java) { codec.decode(broken.toString()) }
    }

    @Test
    fun workspaceFullscreenDoesNotChangeFreeformPlacement() {
        val definition = original()
        val card = definition.cards[0]
        val p = StagePresentation()
        p.setWorkspaceFullscreen(true)
        assertTrue(card.effectiveFreeform())
        assertEquals(0.3f, card.placements["b/b.Main"]!!.x, 0f)
        assertFalse(p.showsDock())
        p.setWorkspaceFullscreen(false)
        assertSame(card, definition.cards[0])
        assertTrue(p.showsDock())
    }

    @Test
    fun freeBoundsStayWithinCardInBothOrientations() {
        for (size in arrayOf(intArrayOf(2560, 1600), intArrayOf(1600, 2560))) {
            val l = StageLayout(size[0], size[1], 2f, false, 3, WorkspaceStyle.DEFAULT)
            val card = l.target(0, 0f)
            val b = l.freeMember(card, WindowPlacement(0.2f, 0.1f, 0.6f, 0.8f))
            assertTrue(b.left >= card.left)
            assertTrue(b.right <= card.right + 0.1f)
            assertTrue(b.top > card.top)
            assertTrue(b.bottom <= card.bottom + 0.1f)
        }
    }

    @Test
    fun singleMemberFreeformPresentsAsTiledWithoutClearingRawLayout() {
        val a = AppTarget("a/.Main")
        val card = WorkspaceCard.single("group", a).withFreeform(true)
            .withPlacement(a.id, WindowPlacement(0.2f, 0.1f, 0.6f, 0.8f))
        assertTrue(card.freeform)
        assertFalse(card.effectiveFreeform())
        assertEquals(0.2f, card.placements[a.id]!!.x, 0f)
    }

    @Test
    fun addingSecondMemberRestoresEffectiveFreeform() {
        val a = AppTarget("a/.Main")
        val b = AppTarget("b/.Main")
        val single = WorkspaceCard.single("group", a).withFreeform(true)
            .withPlacement(a.id, WindowPlacement(0.2f, 0.1f, 0.6f, 0.8f))
        val group = single.withApps(listOf(a, b), a.id)
        assertTrue(group.freeform)
        assertTrue(group.effectiveFreeform())
        assertEquals(0.2f, group.placements[a.id]!!.x, 0f)
    }

    @Test
    fun multiMemberSplitRemainsTiled() {
        val a = AppTarget("a/.Main")
        val b = AppTarget("b/.Main")
        val group = WorkspaceCard("group", listOf(a, b), a.id).withSplit(listOf(0.25f, 0.75f), 2)
        assertFalse(group.freeform)
        assertFalse(group.effectiveFreeform())
        assertEquals(2, group.axis)
        assertEquals(listOf(0.25f, 0.75f), group.weights)
    }

    @Test
    @Throws(Exception::class)
    fun currentAndSavedRoundTripRetainRawLayoutFields() {
        val a = AppTarget("a/.Main")
        val b = AppTarget("b/.Main")
        val c = AppTarget("c/.Main")
        val single = WorkspaceCard.single("legacy", a).withFreeform(true)
            .withPlacement(a.id, WindowPlacement(0.2f, 0.1f, 0.6f, 0.8f))
        val split = WorkspaceCard("split", listOf(b, c), b.id).withSplit(listOf(0.25f, 0.75f), 2)
        val cards = listOf(single, split)
        val codec = WorkspaceCodec()
        val reopened = codec.decode(
            codec.encode(
                WorkspaceLibrary(
                    WorkspaceDefinition("current", "Current", cards, WorkspaceStyle.DEFAULT),
                    listOf(WorkspaceDefinition("saved", "Saved", cards, WorkspaceStyle.DEFAULT)),
                ),
            ),
        )
        for (definition in listOf(reopened.current, reopened.saved[0])) {
            val legacy = definition.cards[0]
            assertTrue(legacy.freeform)
            assertFalse(legacy.effectiveFreeform())
            assertEquals(0.2f, legacy.placements[a.id]!!.x, 0f)
            assertEquals(1f, legacy.paneWeights[a.id]!!, 0f)
            assertEquals(0, legacy.axis)
            val tiled = definition.cards[1]
            assertFalse(tiled.freeform)
            assertFalse(tiled.effectiveFreeform())
            assertEquals(2, tiled.axis)
            assertEquals(0.25f, tiled.paneWeights[b.id]!!, 0f)
            assertEquals(0.75f, tiled.paneWeights[c.id]!!, 0f)
        }
    }
}
