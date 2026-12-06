package cn.paperfly.workbench

import cn.paperfly.workbench.data.WorkspaceCodec
import cn.paperfly.workbench.data.WorkspaceRepository
import cn.paperfly.workbench.data.WorkspaceStorage
import cn.paperfly.workbench.model.DockEntry
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.model.WorkspaceOptions
import cn.paperfly.workbench.stage.DockModel
import java.io.IOException
import org.json.JSONObject
import org.junit.Test

import org.junit.Assert.*

class DockFolderTest {
    @Test
    fun creatingEditingAndDissolvingMaintainFixedEntryOrder() {
        val options = WorkspaceOptions.DEFAULT.pin("a/.Main", true).pin("b/.Main", true).pin("c/.Main", true)
        val grouped = options.createDockFolder(" 创作 ", listOf("c/.Main", "a/.Main", "missing/.Main"))
        val folder = grouped.dockEntries[0]
        assertEquals("创作", folder.name)
        assertEquals(listOf("c/c.Main", "a/a.Main", "missing/missing.Main"), folder.members)
        assertEquals(listOf("b/b.Main"), grouped.pinnedApps)
        assertEquals("app:b", grouped.dockEntries[1].id)
        assertEquals(4, grouped.dockAppCount())
        assertSame(grouped, grouped.pin("a/.Other", true))

        val edited = grouped.editDockFolder(folder.id, "阅读", listOf("missing/.Main", "b/.Main"))
        assertEquals(listOf("c/c.Main", "a/a.Main"), edited.pinnedApps)
        assertEquals(folder.id, edited.dockEntries[0].id)
        assertEquals("阅读", edited.dockEntries[0].name)
        assertEquals("app:c", edited.moveDockEntry(folder.id, 1).dockEntries[0].id)
        assertEquals(
            listOf("missing/missing.Main", "b/b.Main", "c/c.Main", "a/a.Main"),
            edited.dissolveDockFolder(folder.id).pinnedApps,
        )
        assertEquals(3, options.dockAppCount())
    }

    @Test
    fun movingBetweenFoldersKeepsDestinationIdentityAndPrunesEmptyFolder() {
        val original = WorkspaceOptions.DEFAULT.createDockFolder("甲", listOf("a/.Main"))
            .createDockFolder("乙", listOf("b/.Main"))
        val source = original.dockLocation("a/.Other")!!
        val destination = original.dockLocation("b/.Main")!!
        val moved = original.moveToDockFolder(destination.id, "a/.Main")
        assertNull(moved.dockEntry(source.id))
        assertEquals(destination.id, moved.dockLocation("a/.Main")!!.id)
        assertEquals(listOf("b/b.Main", "a/a.Main"), moved.dockEntries[0].members)
        val removed = moved.removeFromDockFolder(destination.id, "b/.Other")
            .removeFromDockFolder(destination.id, "a/.Main")
        assertNull(removed.dockEntry(destination.id))
        assertEquals(listOf("a/a.Main", "b/b.Main"), removed.pinnedApps)
    }

    @Test
    fun membersAndStandalonePinsShareOneLimitAndPackageIdentity() {
        var options = WorkspaceOptions.DEFAULT
        for (i in 0 until WorkspaceOptions.MAX_DOCK_APPS) {
            options = options.pin("app$i/.Main", true)
        }
        val full = options.createDockFolder("项目", listOf("app0/.Main", "app1/.Main"))
        val folder = full.dockEntries[0]
        assertEquals(options.dockAppCount(), full.dockAppCount())
        assertThrows(IllegalArgumentException::class.java) { full.moveToDockFolder(folder.id, "extra/.Main") }
        assertThrows(IllegalArgumentException::class.java) {
            WorkspaceOptions.fromDockEntries(
                listOf(folder, DockEntry.app("app0/.Other")),
                emptyList(),
                emptySet(),
                true,
                false,
            )
        }
    }

    @Test
    fun dockResolvesFolderMembersAndLeavesExtraInstancesIndependent() {
        val options = WorkspaceOptions.DEFAULT.createDockFolder("阅读", listOf("a/.Main", "missing/.Main"))
            .pin("x/.Main", true)
        val entries = DockModel.entries(
            options,
            listOf(DockModel.Window(1, "a/.Main"), DockModel.Window(2, "a/.Main"), DockModel.Window(3, "b/.Main")),
            listOf("a/.Main", "missing/.Main", "c/.Main", "d/.Main", "e/.Main", "f/.Main"),
        )
        assertEquals(7, entries.size)
        val folder = entries[0]
        assertEquals(options.dockEntries[0].id, folder.key)
        assertEquals(1, folder.children[0].id)
        assertEquals("app:a", folder.children[0].key)
        assertEquals(-1, folder.children[1].id)
        assertEquals("missing/missing.Main", folder.children[1].component)
        assertEquals("app:x", entries[1].key)
        assertEquals("window:2", entries[2].key)
        assertEquals("window:3", entries[3].key)
        assertEquals("app:c", entries[4].key)
        assertEquals("app:e", entries[6].key)
    }

    @Test
    @Throws(Exception::class)
    fun schemaNineMigrationPreservesBothListsAndRetriesAnUncommittedWrite() {
        val codec = WorkspaceCodec()
        val existing = codec.migrateLegacy("[\"a/.Main\"]").current
        val current = existing.withOptions(existing.options.pin("b/.Main", true).pin("a/.Main", true).autoHide(true))
        val saved = existing.named("saved", "原组合").withOptions(existing.options.pin("missing/.Main", true))
        val legacy = JSONObject(codec.encode(WorkspaceLibrary(current, listOf(saved))))
        LegacyWorkspaceFixture.downgrade(legacy, 9)
        val source = legacy.toString()
        val disk = Disk(source)
        disk.fail = true
        val repo = WorkspaceRepository(disk)
        assertThrows(IOException::class.java) { repo.load() }
        assertEquals(source, disk.value)
        disk.fail = false
        val migrated = repo.load()
        assertEquals(current.cards[0].id, migrated.current.cards[0].id)
        assertEquals("app:b", migrated.current.options.dockEntries[0].id)
        assertEquals(current.options.pinnedApps, migrated.current.options.pinnedApps)
        assertTrue(migrated.current.options.dockAutoHide)
        assertEquals("saved", migrated.saved[0].id)
        assertEquals(saved.options.pinnedApps, migrated.saved[0].options.pinnedApps)
        assertEquals(WorkspaceCodec.SCHEMA_VERSION, JSONObject(disk.value!!).getInt("schemaVersion"))
    }

    @Test
    @Throws(Exception::class)
    fun savedFolderSnapshotSurvivesEditsAndCorruptMembersPreserveSource() {
        val codec = WorkspaceCodec()
        val existing = codec.migrateLegacy("[\"a/.Main\"]").current
        val options = WorkspaceOptions.DEFAULT.createDockFolder("原名称", listOf("missing/.Main", "a/.Main"))
            .remember("a/.Main").minimized(existing.cards[0].focusedWindowId, true)
        val current = existing.withOptions(options)
        val folder = options.dockEntries[0]
        val disk = Disk(codec.encode(WorkspaceLibrary(current, emptyList())))
        val repo = WorkspaceRepository(disk)
        repo.saveAs(current, "组合")
        repo.saveCurrent(current.withOptions(options.editDockFolder(folder.id, "新名称", listOf("a/.Main"))))
        val reopened = WorkspaceRepository(disk).load()
        assertEquals("新名称", reopened.current.options.dockEntry(folder.id)!!.name)
        assertEquals(listOf("missing/missing.Main"), reopened.current.options.pinnedApps)
        assertEquals(folder, reopened.saved[0].options.dockEntry(folder.id))
        assertTrue(reopened.saved[0].options.minimizedWindows.isEmpty())
        assertTrue(reopened.saved[0].options.recentApps.isEmpty())

        val invalid = JSONObject(disk.value!!)
        invalid.getJSONObject("current").getJSONObject("options").getJSONArray("dockEntries")
            .getJSONObject(0).getJSONArray("members").put("a/.Other")
        disk.value = invalid.toString()
        val source = disk.value
        assertThrows(IOException::class.java) { WorkspaceRepository(disk).load() }
        assertEquals(source, disk.value)
    }

    private class Disk(var value: String?) : WorkspaceStorage {
        var fail = false

        override fun read(): String? = value
        override fun legacyComponents(): String = "[]"

        @Throws(IOException::class)
        override fun write(next: String) {
            if (fail) throw IOException("full")
            value = next
        }
    }
}
