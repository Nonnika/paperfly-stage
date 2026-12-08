package cn.paperfly.workbench

import cn.paperfly.workbench.data.WorkspaceCodec
import cn.paperfly.workbench.data.WorkspaceRepository
import cn.paperfly.workbench.data.WorkspaceStorage
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WindowPlacement
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.CardSession
import cn.paperfly.workbench.stage.PaneLayout
import cn.paperfly.workbench.stage.StageLayout
import java.io.IOException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitWeightsTest {
    private val apps = listOf(
        AppTarget("a/.Main"),
        AppTarget("b/.Main"),
        AppTarget("missing/.Main"),
        AppTarget("f082f015-b5dc-4ade-8df6-6f63439a334b", "a/.Main"),
    )

    private fun card(): WorkspaceCard =
        WorkspaceCard("group", apps, apps[1].id).withSplit(listOf(0.3f, 0.2f, 0.1f, 0.4f), 0)

    private fun definition(): WorkspaceDefinition =
        WorkspaceDefinition("current", "Test", listOf(card()), WorkspaceStyle.DEFAULT)

    private class Disk : WorkspaceStorage {
        var value: String? = null
        var fail = false
        var writes = 0

        override fun read(): String? = value
        override fun legacyComponents(): String = "[]"

        @Throws(IOException::class)
        override fun write(value: String) {
            if (fail) throw IOException("full")
            this.value = value
            writes++
        }
    }

    @Test
    fun everyDividerChangesOnlyItsTwoNeighborsAndKeepsTotalArea() {
        val rect = StageLayout.Bounds(100f, 200f, 2500f, 1800f)
        val weights = card().weights
        for (horizontal in booleanArrayOf(true, false)) {
            for (index in 0 until 3) {
                for (shift in floatArrayOf(-5000f, -80f, 80f, 5000f)) {
                    val point = PaneLayout.divider(rect, weights, index, horizontal, 8f)
                    val moved = PaneLayout.moveDivider(rect, weights, index, point + shift, horizontal, 8f, 120f)
                    var total = 0f
                    for (i in moved.indices) {
                        total += moved[i]
                        assertTrue(moved[i] > 0f)
                        if (i != index && i != index + 1) assertEquals(weights[i], moved[i])
                    }
                    assertEquals(1f, total, 0.000001f)
                    assertEquals(weights[index] + weights[index + 1], moved[index] + moved[index + 1], 0.000001f)
                    for (i in 0 until 3) {
                        if (i != index) {
                            assertEquals(
                                PaneLayout.divider(rect, weights, i, horizontal, 8f),
                                PaneLayout.divider(rect, moved, i, horizontal, 8f),
                                0.001f,
                            )
                        }
                    }
                    val last = PaneLayout.member(rect, 3, moved, if (horizontal) 1 else 2, 8f)
                    assertEquals(rect.right, last.right, 0.001f)
                    assertEquals(rect.bottom, last.bottom, 0.001f)
                }
            }
        }
    }

    @Test
    fun dividerDoesNotJumpOnInitialGrab() {
        val rect = StageLayout.Bounds(20f, 40f, 1020f, 1440f)
        for (i in 0 until 3) {
            val moved = PaneLayout.moveDivider(
                rect,
                card().weights,
                i,
                PaneLayout.divider(rect, card().weights, i, true, 4f),
                true,
                4f,
                100f,
            )
            for (j in 0 until 4) assertEquals(card().weights[j], moved[j], 0.000001f)
        }
    }

    @Test
    fun reorderingFocusAndFreeformKeepWeightsAttachedToStableWindows() {
        val original = card()
        val reversed = ArrayList(apps)
        reversed.reverse()
        val moved = original.withApps(reversed, apps[3].id)
            .withFocus(apps[0].id)
            .withFreeform(true)
            .withPlacement(apps[0].id, WindowPlacement.initial(0, 4))
        assertEquals(original.paneWeights, moved.paneWeights)
        assertEquals(original.id, moved.id)
        assertEquals(0.4f, moved.weights[0], 0.000001f)
    }

    @Test
    fun joiningGroupsPreservesRelativeSharesInBothGroups() {
        val first = WorkspaceCard("g1", apps.subList(0, 2), apps[0].id, 0.7f, 0)
        val second = WorkspaceCard("g2", apps.subList(2, 4), apps[2].id, 0.3f, 0)
        val draft = WorkspaceDraft(WorkspaceDefinition("current", "", listOf(first, second), WorkspaceStyle.DEFAULT))
        val session = CardSession()
        session.bind(draft)
        for (i in 0 until 4) session.add(i + 1, apps[i].id)
        session.mergeIntoPrimary(3, true)
        val merged = session.card(1)!!
        assertEquals(listOf(0.35f, 0.15f, 0.15f, 0.35f), merged.weights)
        assertEquals("g1", merged.id)
        session.detach(4)
        val remaining = session.card(1)!!
        assertEquals(0.35f / 0.15f, remaining.weights[0] / remaining.weights[1], 0.00001f)
        assertEquals(1f, session.card(4)!!.weights[0], 0f)
    }

    @Test
    fun appAddedAfterCustomRatiosGetsShareWithoutResettingExistingPairs() {
        val three = card().withApps(apps.subList(0, 3), apps[0].id)
        val ratio = three.weights[1] / three.weights[2]
        val four = three.withApps(apps, apps[0].id)
        assertEquals(0.25f, four.weights[3], 0.000001f)
        assertEquals(ratio, four.weights[1] / four.weights[2], 0.000001f)
    }

    @Test
    @Throws(Exception::class)
    fun allLegacySchemasMigrateWithoutLosingStableIdentityFocusOrSavedRecipes() {
        val codec = WorkspaceCodec()
        val legacyApps = apps.subList(0, 3)
        val legacy = WorkspaceCard("kept", legacyApps, apps[1].id, 0.6f, 2)
        val original = WorkspaceDefinition("current", "old", listOf(legacy), WorkspaceStyle.DEFAULT)
        for (version in 1..7) {
            val root = LegacyWorkspaceFixture.downgrade(
                JSONObject(codec.encode(WorkspaceLibrary(original, listOf(original.named("saved", "Saved"))))),
                version,
            )
            val disk = Disk()
            disk.value = root.toString()
            val migrated = WorkspaceRepository(disk).load()
            assertEquals(WorkspaceCodec.SCHEMA_VERSION, JSONObject(disk.value!!).getInt("schemaVersion"))
            assertEquals("kept", migrated.current.cards[0].id)
            assertEquals(apps[1].id, migrated.current.cards[0].focusedWindowId)
            assertEquals(if (version == 1) 0.5f else 0.6f, migrated.current.cards[0].weights[0], 0.00001f)
            assertEquals(3, migrated.current.cards[0].apps.size)
            assertEquals("saved", migrated.saved[0].id)
            assertEquals(migrated.current.cards[0].paneWeights, WorkspaceRepository(disk).load().current.cards[0].paneWeights)
        }
    }

    @Test
    @Throws(Exception::class)
    fun migrationFailureAndCustomRatioWriteFailureBothKeepSourceAndRetry() {
        val codec = WorkspaceCodec()
        val disk = Disk()
        disk.value = LegacyWorkspaceFixture.downgrade(
            JSONObject(codec.encode(WorkspaceLibrary(definition(), emptyList()))),
            7,
        ).toString()
        val old = disk.value
        val repo = WorkspaceRepository(disk)
        disk.fail = true
        assertThrows(IOException::class.java) { repo.load() }
        assertEquals(old, disk.value)
        assertEquals(0, disk.writes)
        disk.fail = false
        val loaded = repo.load().current
        val migrated = disk.value
        val changed = loaded.withCards(listOf(loaded.cards[0].withSplit(listOf(0.25f, 0.2f, 0.15f, 0.4f), 1)))
        disk.fail = true
        assertThrows(IOException::class.java) { repo.saveCurrent(changed) }
        assertEquals(migrated, disk.value)
        assertSame(loaded, repo.load().current)
        disk.fail = false
        repo.saveCurrent(changed)
        assertEquals(changed.cards[0].paneWeights, WorkspaceRepository(disk).load().current.cards[0].paneWeights)
    }

    @Test
    @Throws(Exception::class)
    fun malformedWeightsAndFutureSchemaNeverOverwriteGoodSource() {
        val codec = WorkspaceCodec()
        val valid = codec.encode(WorkspaceLibrary(definition(), emptyList()))
        for (kind in 0 until 7) {
            val json = JSONObject(valid)
            val weights = json.getJSONObject("current").getJSONArray("cards").getJSONObject(0).getJSONObject("paneWeights")
            if (kind == 0) weights.remove(apps[0].id)
            if (kind == 1) weights.put("unknown", 0.1)
            if (kind == 2) weights.put(apps[0].id, 0)
            if (kind == 3) weights.put(apps[0].id, -0.1)
            if (kind == 4) weights.put(apps[0].id, 0.5)
            if (kind == 5) weights.put(apps[0].id, "NaN")
            if (kind == 6) json.put("schemaVersion", 99)
            val disk = Disk()
            disk.value = json.toString()
            val original = disk.value
            assertThrows(IOException::class.java) { WorkspaceRepository(disk).load() }
            assertEquals(original, disk.value)
            assertEquals(0, disk.writes)
        }
    }

    @Test
    @Throws(Exception::class)
    fun customWeightsSurviveRestartAndDoNotMutateExplicitlySavedCombination() {
        val codec = WorkspaceCodec()
        val disk = Disk()
        disk.value = codec.encode(WorkspaceLibrary(definition(), emptyList()))
        val repo = WorkspaceRepository(disk)
        val saved = repo.saveAs(repo.load().current, "Saved")
        val changed = card().withSplit(listOf(0.3f, 0.15f, 0.15f, 0.4f), 2)
        repo.saveCurrent(definition().withCards(listOf(changed)))
        val reopened = WorkspaceRepository(disk).load()
        assertEquals(changed.paneWeights, reopened.current.cards[0].paneWeights)
        assertEquals(card().paneWeights, reopened.saved[0].cards[0].paneWeights)
        assertEquals(saved.id, reopened.saved[0].id)
    }
}
