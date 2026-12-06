package cn.paperfly.workbench

import cn.paperfly.workbench.data.WorkspaceCodec
import cn.paperfly.workbench.data.WorkspaceRepository
import cn.paperfly.workbench.data.WorkspaceStorage
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.model.WorkspaceOptions
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.DockModel
import java.io.IOException
import org.junit.Test

import cn.paperfly.workbench.data.*
import cn.paperfly.workbench.model.*
import org.json.*
import org.junit.Assert.*

class TabletFeaturesTest {
    private class Disk : WorkspaceStorage {
        var value: String? = null
        var fail = false

        override fun read(): String? = value
        override fun legacyComponents(): String = "[]"

        @Throws(IOException::class)
        override fun write(value: String) {
            if (fail) throw IOException("full")
            this.value = value
        }
    }

    private fun workspace(): WorkspaceDefinition = WorkspaceDefinition(
        "current",
        "Original",
        listOf(
            WorkspaceCard.single("a-card", AppTarget("a/.Main")),
            WorkspaceCard.single("b-card", AppTarget("b/.Main")),
        ),
        WorkspaceStyle.DEFAULT,
    )

    @Test
    @Throws(Exception::class)
    fun migrationSixKeepsStableIdentityAndProtectsFailedCommit() {
        val codec = WorkspaceCodec()
        val old = JSONObject(codec.encode(WorkspaceLibrary(workspace(), emptyList())))
        LegacyWorkspaceFixture.downgrade(old, 6)
        val disk = Disk()
        disk.value = old.toString()
        val original = disk.value
        disk.fail = true
        val repo = WorkspaceRepository(disk)
        assertThrows(IOException::class.java) { repo.load() }
        assertEquals(original, disk.value)
        disk.fail = false
        val loaded = repo.load().current
        assertEquals("a-card", loaded.cards[0].id)
        assertTrue(loaded.options.pinnedApps.isEmpty())
        assertTrue(loaded.options.dockVisible)
        assertFalse(loaded.options.dockAutoHide)
        assertEquals(WorkspaceCodec.SCHEMA_VERSION, JSONObject(disk.value!!).getInt("schemaVersion"))
        assertEquals("b-card", WorkspaceRepository(disk).load().current.cards[1].id)
    }

    @Test
    @Throws(Exception::class)
    fun pinsVisibilityAndMinimizeSurviveRestartWithoutMutatingSavedRecipe() {
        val codec = WorkspaceCodec()
        val disk = Disk()
        disk.value = codec.encode(WorkspaceLibrary(workspace(), emptyList()))
        val repo = WorkspaceRepository(disk)
        val options = WorkspaceOptions.DEFAULT.pin("missing/.Main", true).pin("b/.Main", true)
            .movePin(1, -1).remember("a/.Main").minimized("a/a.Main", true).autoHide(true)
        val changed = workspace().withOptions(options)
        repo.saveCurrent(changed)
        val saved = repo.saveAs(changed, "Saved")
        val reopened = WorkspaceRepository(disk).load()
        assertEquals(listOf("b/b.Main", "missing/missing.Main"), reopened.current.options.pinnedApps)
        assertTrue(reopened.current.options.minimizedWindows.contains("a/a.Main"))
        assertTrue(reopened.current.options.dockAutoHide)
        assertTrue(reopened.saved[0].options.minimizedWindows.isEmpty())
        assertTrue(reopened.saved[0].options.recentApps.isEmpty())
        repo.rename(saved.id, "Renamed")
        assertEquals(options.pinnedApps, repo.load().saved[0].options.pinnedApps)
        repo.saveCurrent(changed.withOptions(options.pin("b/.Main", false)))
        assertEquals(2, repo.load().saved[0].options.pinnedApps.size)
        assertTrue(repo.activate(saved.id).options.minimizedWindows.isEmpty())
    }

    @Test
    fun removingWindowsPrunesOnlyTheirMinimizedIdentity() {
        val draft = WorkspaceDraft(
            workspace().withOptions(WorkspaceOptions.DEFAULT.minimized("a/a.Main", true).pin("a/.Main", true)),
        )
        draft.removeWindow("a/a.Main")
        assertTrue(draft.snapshot().options.minimizedWindows.isEmpty())
        assertEquals(listOf("a/a.Main"), draft.snapshot().options.pinnedApps)
        assertEquals("b-card", draft.snapshot().cards[0].id)
    }

    @Test
    @Throws(Exception::class)
    fun corruptPreferencesAndFutureVersionPreserveSource() {
        val codec = WorkspaceCodec()
        val valid = JSONObject(codec.encode(WorkspaceLibrary(workspace(), emptyList())))
        for (type in 0 until 3) {
            val broken = JSONObject(valid.toString())
            val options = broken.getJSONObject("current").getJSONObject("options")
            if (type == 0) broken.put("schemaVersion", 99)
            if (type == 1) options.put("minimizedWindows", JSONArray().put("not-a-member"))
            if (type == 2) {
                options.getJSONArray("dockEntries")
                    .put(JSONObject().put("kind", "app").put("component", "a/.Main"))
                    .put(JSONObject().put("kind", "app").put("component", "a/.Other"))
            }
            val disk = Disk()
            disk.value = broken.toString()
            val original = disk.value
            assertThrows(IOException::class.java) { WorkspaceRepository(disk).load() }
            assertEquals(original, disk.value)
        }
    }

    @Test
    @Throws(Exception::class)
    fun newPreferenceWriteCanRetryWithoutPublishingFailedState() {
        val codec = WorkspaceCodec()
        val disk = Disk()
        disk.value = codec.encode(WorkspaceLibrary(workspace(), emptyList()))
        val repo = WorkspaceRepository(disk)
        val before = repo.load().current
        val original = disk.value
        val changed = before.withOptions(before.options.pin("a/.Main", true))
        disk.fail = true
        assertThrows(IOException::class.java) { repo.saveCurrent(changed) }
        assertSame(before, repo.load().current)
        assertEquals(original, disk.value)
        disk.fail = false
        repo.saveCurrent(changed)
        assertEquals(1, WorkspaceRepository(disk).load().current.options.pinnedApps.size)
    }

    @Test
    fun dockKeepsInstancesButDeduplicatesPinnedAndRecentPackages() {
        val entries = DockModel.entries(
            listOf("a/.Main", "missing/.Main"),
            listOf(DockModel.Window(1, "a/.Main"), DockModel.Window(2, "a/.Main"), DockModel.Window(3, "b/.Main")),
            listOf("a/.Main", "b/.Main", "c/.Main", "c/.Other", "d/.Main", "e/.Main", "f/.Main"),
        )
        assertEquals(7, entries.size)
        assertEquals(1, entries[0].id)
        assertEquals(-1, entries[1].id)
        assertEquals(2, entries[2].id)
        assertEquals("c/c.Main", entries[4].component)
        assertEquals(DockModel.RECENT, entries[6].section)
    }
}
