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
import cn.paperfly.workbench.stage.InstancePolicy
import org.json.JSONObject
import org.junit.Test

import cn.paperfly.workbench.model.*

import org.junit.Assert.*

class MultiInstanceTest {
    @Test
    @Throws(Exception::class)
    fun explicitInstancesHaveIndependentIdentityFocusRemovalAndPersistence() {
        val a = AppTarget("browser/.Main")
        val b = AppTarget("12345678-abcd-1234-abcd-123456789abc", "browser/.Main")
        val card = WorkspaceCard("group", listOf(a, b), b.id).withFreeform(true)
        val def = WorkspaceDefinition("current", "Two", listOf(card), WorkspaceStyle.DEFAULT)
        val draft = WorkspaceDraft(def)
        val s = CardSession()
        s.bind(draft)
        s.add(1, a.id)
        s.add(2, b.id)
        assertEquals(2, s.primary())
        s.select(1)
        assertEquals(1, s.primary())
        assertEquals(a.id, s.card(1)!!.focusedWindowId)
        val codec = WorkspaceCodec()
        val read = codec.decode(codec.encode(WorkspaceLibrary(draft.snapshot(), emptyList())))
        assertEquals(b.id, read.current.cards[0].apps[1].id)
        s.remove(1)
        assertEquals(b.id, draft.snapshot().cards[0].apps[0].id)
        assertEquals(2, def.cards[0].apps.size)
    }

    @Test
    fun singletonTaskModesCannotBeAdvertisedAsNewWindows() {
        assertFalse(InstancePolicy.supports(2))
        assertFalse(InstancePolicy.supports(3))
        assertFalse(InstancePolicy.supports(-1))
        assertTrue(InstancePolicy.supports(0))
        assertTrue(InstancePolicy.supports(1))
        assertTrue(InstancePolicy.supports(4))
    }

    @Test
    fun identitiesCannotAliasAcrossCards() {
        val a = AppTarget("a/.Main")
        assertThrows(IllegalArgumentException::class.java) {
            WorkspaceDefinition(
                "current",
                "",
                listOf(WorkspaceCard.single("1", a), WorkspaceCard.single("2", a)),
                WorkspaceStyle.DEFAULT,
            )
        }
    }

    @Test
    @Throws(Exception::class)
    fun schemaFiveMigrationRetainsGeometryAndAddsWindowIdentity() {
        val card = WorkspaceCard.single("stable", AppTarget("a/.Main"))
            .withFreeform(true)
            .withPlacement("a/a.Main", WindowPlacement(0.2f, 0.1f, 0.6f, 0.8f))
        val d = WorkspaceDefinition("current", "Old", listOf(card), WorkspaceStyle.DEFAULT)
        val codec = WorkspaceCodec()
        val json = LegacyWorkspaceFixture.downgrade(
            JSONObject(codec.encode(WorkspaceLibrary(d, emptyList()))),
            5,
        )
        json.getJSONObject("current").getJSONArray("cards").getJSONObject(0)
            .getJSONObject("placements").getJSONObject("a/a.Main").remove("order")
        val migrated = codec.decode(json.toString()).current.cards[0]
        assertEquals("stable", migrated.id)
        assertEquals("a/a.Main", migrated.focusedWindowId)
        assertEquals(0.6f, migrated.placements["a/a.Main"]!!.width, 0f)
        assertEquals(0, migrated.placements["a/a.Main"]!!.order)
    }
}
