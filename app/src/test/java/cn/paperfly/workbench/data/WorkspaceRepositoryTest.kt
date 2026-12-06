package cn.paperfly.workbench.data

import cn.paperfly.workbench.LegacyWorkspaceFixture
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.model.WorkspaceStyle
import java.io.IOException
import org.json.JSONObject
import org.junit.Test

import cn.paperfly.workbench.model.*

import org.junit.Assert.*

class WorkspaceRepositoryTest {
    private class Disk : WorkspaceStorage {
        var document: String? = null
        var legacy = "[\"a/.Main\",\"b/.Main\"]"
        var writes = 0
        var fail = false

        override fun read(): String? = document
        override fun legacyComponents(): String = legacy

        @Throws(IOException::class)
        override fun write(value: String) {
            if (fail) throw IOException("Disk full")
            document = value
            writes++
        }
    }

    private val codec = WorkspaceCodec()

    @Test
    @Throws(Exception::class)
    fun migrationIsOneTimeAndKeepsOrderAndStableIdsAcrossProcessRestart() {
        val disk = Disk()
        val initial = WorkspaceRepository(disk).load()
        val firstId = initial.current.cards[0].id
        assertEquals("a/a.Main", initial.current.cards[0].apps[0].component)
        assertEquals("b/b.Main", initial.current.cards[1].apps[0].component)
        disk.legacy = "[]"
        val reopened = WorkspaceRepository(disk).load()
        assertEquals(firstId, reopened.current.cards[0].id)
        assertEquals(2, reopened.current.cards.size)
        assertEquals(1, disk.writes)
    }

    @Test
    @Throws(Exception::class)
    fun legacyMigrationKeepsUnavailableNamesAndSkipsInvalidAndDuplicateEntries() {
        val result = codec.migrateLegacy("[\"gone/.Main\",\"a/.Main\",\"a/.Other\",null,42,\"broken\"]")
        assertEquals(2, result.current.cards.size)
        assertEquals("gone/gone.Main", result.current.cards[0].focusedWindowId)
        assertTrue(codec.migrateLegacy("[]").current.cards.isEmpty())
        assertThrows(IOException::class.java) { codec.migrateLegacy("bad json") }
    }

    @Test
    @Throws(Exception::class)
    fun schemaRoundTripPreservesGroupsFocusSavedIdsAndStyle() {
        val current = codec.migrateLegacy("[]").current
        val a = AppTarget("a/.Main")
        val b = AppTarget("b/.Main")
        val group = WorkspaceCard("group", listOf(a, b), b.component)
        val style = WorkspaceStyle(0xff123456.toInt(), 0xffabcdef.toInt(), 0xff778899.toInt(), 90, 170, 0.23f)
        val preset = WorkspaceDefinition("preset-writing", "阅读与笔记", listOf(group), style)
        val reopened = codec.decode(codec.encode(WorkspaceLibrary(current, listOf(preset))))
        val saved = reopened.saved[0]
        assertEquals("preset-writing", saved.id)
        assertEquals("阅读与笔记", saved.name)
        assertEquals("group", saved.cards[0].id)
        assertEquals(2, saved.cards[0].apps.size)
        assertEquals(b.component, saved.cards[0].focusedWindowId)
        assertArrayEquals(style.backgroundColors(), saved.style.backgroundColors())
        assertEquals(170, saved.style.landscapeRailDp)
        assertEquals(0.23f, saved.style.maxRailFraction, 0f)
    }

    @Test
    @Throws(Exception::class)
    fun updatingCurrentDraftDoesNotOverwriteSavedRecipe() {
        val disk = Disk()
        val initial = codec.migrateLegacy(disk.legacy)
        val saved = WorkspaceDefinition("preset", "学习", initial.current.cards, initial.current.style)
        disk.document = codec.encode(WorkspaceLibrary(initial.current, listOf(saved)))
        val repo = WorkspaceRepository(disk)
        val draft = WorkspaceDraft(repo.load().current)
        draft.remove("a/.Main")
        repo.saveCurrent(draft.snapshot())
        val reopened = WorkspaceRepository(disk).load()
        assertEquals(1, reopened.current.cards.size)
        assertEquals(2, reopened.saved[0].cards.size)
        assertEquals("preset", reopened.saved[0].id)
    }

    @Test
    @Throws(Exception::class)
    fun failedWriteKeepsCommittedDataAndCanBeRetried() {
        val disk = Disk()
        val repo = WorkspaceRepository(disk)
        val before = repo.load().current
        val good = disk.document
        val draft = WorkspaceDraft(before)
        draft.add("c/.Main")
        disk.fail = true
        assertThrows(IOException::class.java) { repo.saveCurrent(draft.snapshot()) }
        assertEquals(good, disk.document)
        assertSame(before, repo.load().current)
        disk.fail = false
        repo.saveCurrent(draft.snapshot())
        assertEquals(3, WorkspaceRepository(disk).load().current.cards.size)
    }

    @Test
    @Throws(Exception::class)
    fun failedMigrationDoesNotPublishAnUnsavedCache() {
        val disk = Disk()
        disk.fail = true
        val repo = WorkspaceRepository(disk)
        assertThrows(IOException::class.java) { repo.load() }
        assertNull(disk.document)
        disk.fail = false
        assertEquals(2, repo.load().current.cards.size)
        assertEquals(1, disk.writes)
    }

    @Test
    @Throws(Exception::class)
    fun corruptOrFutureFilesAreNeverReplacedWithLegacyOrEmptyData() {
        val valid = codec.encode(codec.migrateLegacy("[]"))
        val missingCurrent = JSONObject(valid)
        missingCurrent.remove("current")
        val missingAutoImport = JSONObject(valid)
        missingAutoImport.remove("autoImportRecentApps")
        for (invalid in listOf(
            "broken",
            JSONObject(valid).put("schemaVersion", 99).toString(),
            missingCurrent.toString(),
            missingAutoImport.toString(),
            JSONObject(valid).put("autoImportRecentApps", "true").toString(),
        )) {
            val disk = Disk()
            disk.document = invalid
            val repo = WorkspaceRepository(disk)
            assertThrows(IOException::class.java) { repo.load() }
            assertThrows(IOException::class.java) { repo.saveCurrent(codec.migrateLegacy("[]").current) }
            assertThrows(IOException::class.java) { repo.setAutoImportRecentApps(true) }
            assertEquals(invalid, disk.document)
            assertEquals(0, disk.writes)
        }
    }

    @Test
    @Throws(Exception::class)
    fun unchangedSnapshotsDoNotCauseDiskWrites() {
        val disk = Disk()
        val repo = WorkspaceRepository(disk)
        val current = repo.load().current
        repo.saveCurrent(current)
        repo.saveCurrent(current.withCards(current.cards))
        assertEquals(1, disk.writes)
    }

    @Test
    @Throws(Exception::class)
    fun savedCommandsKeepIdsAndDraftIsIndependent() {
        val disk = Disk()
        val repo = WorkspaceRepository(disk)
        val initial = repo.load().current
        val saved = repo.saveAs(initial, "写作")
        val d = WorkspaceDraft(initial)
        d.remove("a/.Main")
        repo.saveCurrent(d.snapshot())
        repo.rename(saved.id, "阅读")
        assertEquals(saved.id, repo.load().saved[0].id)
        val loaded = repo.activate(saved.id)
        assertEquals(2, loaded.cards.size)
        assertEquals("current", loaded.id)
        repo.overwrite(saved.id, d.snapshot())
        assertEquals(1, repo.load().saved[0].cards.size)
        assertEquals(2, repo.load().current.cards.size)
        repo.delete(saved.id)
        assertTrue(repo.load().saved.isEmpty())
        assertEquals(2, repo.load().current.cards.size)
        assertThrows(IOException::class.java) { repo.activate(saved.id) }
    }

    @Test
    @Throws(Exception::class)
    fun schemaOneMigratesToStyleAndSplitDefaultsWithoutLosingIds() {
        val root = JSONObject(codec.encode(codec.migrateLegacy("[\"a/.Main\"]")))
        LegacyWorkspaceFixture.downgrade(root, 1)
        val current = root.getJSONObject("current")
        val style = current.getJSONObject("style")
        val card = current.getJSONArray("cards").getJSONObject(0)
        for (key in arrayOf("railRight", "compactCards", "primaryScale", "backgroundUri")) style.remove(key)
        card.remove("axis")
        card.remove("firstWeight")
        val id = card.getString("id")
        val library = codec.decode(root.toString())
        assertEquals(id, library.current.cards[0].id)
        assertEquals(0.5f, library.current.cards[0].firstWeight, 0f)
        assertFalse(library.current.style.railRight)
        assertEquals(1f, library.current.style.primaryScale, 0f)
        assertEquals(WorkspaceCodec.SCHEMA_VERSION, JSONObject(codec.encode(library)).getInt("schemaVersion"))
    }

    @Test
    @Throws(Exception::class)
    fun schemaTwoPreservesImageRailAndScale() {
        val current = codec.migrateLegacy("[]").current
        val style = WorkspaceStyle(1, 2, 3, 100, 170, 0.25f, true, true, 0.8f, "content://images/1")
        val decoded = codec.decode(
            codec.encode(WorkspaceLibrary(WorkspaceDefinition("current", "custom", current.cards, style), emptyList())),
        )
        assertEquals("content://images/1", decoded.current.style.backgroundUri)
        assertTrue(decoded.current.style.railRight)
        assertTrue(decoded.current.style.compactCards)
        assertEquals(0.8f, decoded.current.style.primaryScale, 0f)
    }

    @Test
    @Throws(Exception::class)
    fun existingSchemaMigrationCommitsBeforeCacheAndRetriesOnWriteFailure() {
        val disk = Disk()
        val old = JSONObject(codec.encode(codec.migrateLegacy(disk.legacy)))
        LegacyWorkspaceFixture.downgrade(old, 2)
        val style = old.getJSONObject("current").getJSONObject("style")
        style.remove("aspectRatio")
        disk.document = old.toString()
        val untouched = disk.document
        val repo = WorkspaceRepository(disk)
        disk.fail = true
        assertThrows(IOException::class.java) { repo.load() }
        assertEquals(untouched, disk.document)
        disk.fail = false
        val id = old.getJSONObject("current").getJSONArray("cards").getJSONObject(0).getString("id")
        assertEquals(id, repo.load().current.cards[0].id)
        assertEquals(WorkspaceCodec.SCHEMA_VERSION, JSONObject(disk.document!!).getInt("schemaVersion"))
    }

    @Test
    @Throws(Exception::class)
    fun savedThreeAppSetOpensAllThreeWithoutChangingTheSavedList() {
        val disk = Disk()
        val repo = WorkspaceRepository(disk)
        val before = repo.load().current
        val selection = WorkspaceDraft(WorkspaceDefinition("current", "选择应用", emptyList(), before.style))
        for (app in listOf("browser/.Main", "notes/.Main", "chat/.Main")) selection.add(app)
        val saved = repo.saveAs(selection.snapshot(), "办公")
        assertSame(before, repo.load().current)
        assertEquals(3, saved.cards.size)
        assertTrue(saved.cards.all { it.apps.size == 1 })
        val first = repo.activate(saved.id)
        assertArrayEquals(
            arrayOf("browser/browser.Main", "notes/notes.Main", "chat/chat.Main"),
            WorkspaceDraft(first).components(),
        )
        val changed = WorkspaceDraft(first)
        changed.add("extra/.Main")
        repo.saveCurrent(changed.snapshot())
        val reopened = WorkspaceRepository(disk).activate(saved.id)
        assertEquals(3, reopened.cards.size)
        assertArrayEquals(WorkspaceDraft(first).components(), WorkspaceDraft(reopened).components())
        assertEquals(saved.id, WorkspaceRepository(disk).load().saved[0].id)
    }

    @Test
    @Throws(Exception::class)
    fun schemaThreeAddsExplicitWallpaperFlagWithoutChangingExistingStyles() {
        val disk = Disk()
        val old = JSONObject(codec.encode(codec.migrateLegacy(disk.legacy)))
        LegacyWorkspaceFixture.downgrade(old, 3)
        val style = old.getJSONObject("current").getJSONObject("style")
        style.remove("wallpaperBackground")
        style.put("backgroundUri", "content://images/kept")
        disk.document = old.toString()
        val original = disk.document
        val repo = WorkspaceRepository(disk)
        disk.fail = true
        assertThrows(IOException::class.java) { repo.load() }
        assertEquals(original, disk.document)
        disk.fail = false
        val migrated = repo.load()
        assertFalse(migrated.current.style.wallpaperBackground)
        assertEquals("content://images/kept", migrated.current.style.backgroundUri)
        assertEquals(
            old.getJSONObject("current").getJSONArray("cards").getJSONObject(0).getString("id"),
            migrated.current.cards[0].id,
        )
        assertEquals(WorkspaceCodec.SCHEMA_VERSION, JSONObject(disk.document!!).getInt("schemaVersion"))
    }

    @Test
    @Throws(Exception::class)
    fun wallpaperRoundTripsAndRecentEntryCannotChangeSavedRecipe() {
        val disk = Disk()
        val repo = WorkspaceRepository(disk)
        val initial = repo.load().current
        assertTrue(initial.style.wallpaperBackground)
        val saved = repo.saveAs(initial, "原来的组合")
        val before = codec.encode(WorkspaceLibrary(initial, listOf(saved)))
        repo.enterRecent(listOf("c/.Main", "b/.Main"))
        val reopened = WorkspaceRepository(disk).load()
        assertEquals(3, reopened.current.cards.size)
        assertEquals("c/c.Main", reopened.current.cards[0].focusedWindowId)
        assertTrue(reopened.current.style.wallpaperBackground)
        assertEquals(before, codec.encode(WorkspaceLibrary(initial, reopened.saved)))
        val committed = disk.document
        disk.fail = true
        assertThrows(IOException::class.java) { repo.enterRecent(listOf("d/.Main")) }
        assertEquals(committed, disk.document)
        assertEquals(3, repo.load().current.cards.size)
        disk.fail = false
        repo.enterRecent(listOf("d/.Main"))
        assertEquals(4, WorkspaceRepository(disk).load().current.cards.size)
    }

    @Test
    @Throws(Exception::class)
    fun invalidWallpaperFieldDoesNotOverwriteTheFile() {
        val disk = Disk()
        val invalid = JSONObject(codec.encode(codec.migrateLegacy(disk.legacy)))
        invalid.getJSONObject("current").getJSONObject("style").remove("wallpaperBackground")
        disk.document = invalid.toString()
        assertThrows(IOException::class.java) { WorkspaceRepository(disk).load() }
        assertEquals(0, disk.writes)
        assertThrows(IllegalArgumentException::class.java) {
            WorkspaceStyle(1, 2, 3, 100, 190, 0.2f, false, false, 1f, "content://photo", 0f, true)
        }
    }

    @Test
    @Throws(Exception::class)
    fun schemaEightCompactFlagMigratesAndThreeModesRoundTrip() {
        val initial = codec.migrateLegacy("[\"a/.Main\"]").current
        val legacy = JSONObject(codec.encode(WorkspaceLibrary(initial, emptyList())))
        LegacyWorkspaceFixture.downgrade(legacy, 8)
        legacy.getJSONObject("current").getJSONObject("style").put("compactCards", true)
        val migrated = codec.decode(legacy.toString())
        assertEquals(WorkspaceStyle.CARDS_COMPACT, migrated.current.style.cardMode)

        val icons = withCardMode(initial.style, WorkspaceStyle.CARDS_ICONS)
        val current = initial.withStyle(icons)
        val saved = initial.named("saved", "紧凑组合").withStyle(withCardMode(initial.style, WorkspaceStyle.CARDS_COMPACT))
        val reopened = codec.decode(codec.encode(WorkspaceLibrary(current, listOf(saved))))
        assertEquals(WorkspaceStyle.CARDS_ICONS, reopened.current.style.cardMode)
        assertEquals(WorkspaceStyle.CARDS_COMPACT, reopened.saved[0].style.cardMode)
        assertFalse(reopened.current.style.compactCards)
        assertTrue(reopened.saved[0].style.compactCards)
    }

    @Test
    @Throws(Exception::class)
    fun invalidCardModePreservesTheSourceFile() {
        val disk = Disk()
        disk.document = codec.encode(codec.migrateLegacy("[\"a/.Main\"]"))
        val invalid = JSONObject(disk.document!!)
        invalid.getJSONObject("current").getJSONObject("style").put("cardMode", 3)
        disk.document = invalid.toString()
        val original = disk.document
        assertThrows(IOException::class.java) { WorkspaceRepository(disk).load() }
        assertEquals(original, disk.document)
        assertEquals(0, disk.writes)
    }

    @Test
    @Throws(Exception::class)
    fun schemaTenMigrationAddsUndecidedPortraitChoicesAndKeepsRecipes() {
        val disk = Disk()
        val current = codec.migrateLegacy(disk.legacy).current
        val saved = current.named("preset", "原来的组合")
        val old = JSONObject(codec.encode(WorkspaceLibrary(current, listOf(saved))))
        LegacyWorkspaceFixture.downgrade(old, 10)
        disk.document = old.toString()
        val source = disk.document
        val repo = WorkspaceRepository(disk)

        disk.fail = true
        assertThrows(IOException::class.java) { repo.load() }
        assertEquals(source, disk.document)

        disk.fail = false
        assertTrue(repo.load().portraitChoices.isEmpty())
        val migrated = JSONObject(disk.document!!)
        assertEquals(WorkspaceCodec.SCHEMA_VERSION, migrated.getInt("schemaVersion"))
        assertEquals(0, migrated.getJSONObject("portraitChoices").length())
        assertEquals(old.getJSONObject("current").toString(), migrated.getJSONObject("current").toString())
        assertEquals(old.getJSONArray("saved").toString(), migrated.getJSONArray("saved").toString())
        assertEquals(1, disk.writes)
    }

    @Test
    @Throws(Exception::class)
    fun schemaElevenDisablesAutomaticImportAndPreservesCardsRecipesAndPortraitChoices() {
        val disk = Disk()
        val initial = codec.migrateLegacy(disk.legacy)
        val saved = initial.current.named("preset", "原来的组合")
        val oldLibrary = initial.withSaved(listOf(saved))
            .withPortraitChoice("a", WorkspaceLibrary.PortraitChoice.PORTRAIT)
        val old = LegacyWorkspaceFixture.downgrade(JSONObject(codec.encode(oldLibrary)), 11)
        disk.document = old.toString()

        val migrated = WorkspaceRepository(disk).load()

        assertFalse(migrated.autoImportRecentApps)
        assertEquals(oldLibrary.portraitChoices, migrated.portraitChoices)
        val rewritten = JSONObject(disk.document!!)
        assertEquals(12, rewritten.getInt("schemaVersion"))
        assertFalse(rewritten.getBoolean("autoImportRecentApps"))
        assertEquals(old.getJSONObject("current").toString(), rewritten.getJSONObject("current").toString())
        assertEquals(old.getJSONArray("saved").toString(), rewritten.getJSONArray("saved").toString())
    }

    @Test
    @Throws(Exception::class)
    fun automaticImportRequiresOptInAndAnEmptyDraft() {
        val disk = Disk()
        disk.legacy = "[]"
        val repo = WorkspaceRepository(disk)
        val empty = repo.load().current
        assertFalse(repo.load().shouldAutoImportRecentApps())
        assertSame(empty, repo.enterRecentIfEnabled(listOf("a/.Main")))

        repo.setAutoImportRecentApps(true)
        val saved = repo.saveAs(empty, "空白组合")
        repo.setPortraitChoice("a", WorkspaceLibrary.PortraitChoice.FOLLOW)
        val reopened = WorkspaceRepository(disk)
        assertTrue(reopened.load().shouldAutoImportRecentApps())
        val imported = reopened.enterRecentIfEnabled(listOf("a/.Main"))
        assertEquals("a/a.Main", imported.cards[0].focusedWindowId)
        assertSame(imported, reopened.enterRecentIfEnabled(listOf("b/.Main")))
        assertTrue(reopened.load().autoImportRecentApps)
        assertEquals(saved.id, reopened.load().saved[0].id)
        assertTrue(reopened.load().saved[0].cards.isEmpty())

        reopened.setAutoImportRecentApps(false)
        reopened.saveCurrent(empty)
        val disabled = WorkspaceRepository(disk)
        assertFalse(disabled.load().autoImportRecentApps)
        assertEquals(1, disabled.enterRecent(listOf("b/.Main")).cards.size)
    }

    @Test
    @Throws(Exception::class)
    fun failedAutomaticImportSettingWriteKeepsTheCommittedValueAndCanBeRetried() {
        val disk = Disk()
        val repo = WorkspaceRepository(disk)
        val before = repo.setAutoImportRecentApps(true)
        val source = disk.document
        disk.fail = true

        assertThrows(IOException::class.java) { repo.setAutoImportRecentApps(false) }
        assertEquals(source, disk.document)
        assertSame(before, repo.load())

        disk.fail = false
        repo.setAutoImportRecentApps(false)
        assertFalse(WorkspaceRepository(disk).load().autoImportRecentApps)
    }

    @Test
    @Throws(Exception::class)
    fun portraitChoicesAreGlobalAcrossDraftAndRecipeWrites() {
        val disk = Disk()
        val repo = WorkspaceRepository(disk)
        val current = repo.load().current
        val saved = repo.saveAs(current, "组合")
        val chosen = repo.setPortraitChoice("org.example.reader", WorkspaceLibrary.PortraitChoice.PORTRAIT)
        repo.setPortraitChoice("org.example.video", WorkspaceLibrary.PortraitChoice.FOLLOW)
        assertSame(current, chosen.current)
        assertSame(saved, chosen.saved[0])

        val draft = WorkspaceDraft(current)
        draft.remove("a/.Main")
        repo.saveCurrent(draft.snapshot())
        repo.rename(saved.id, "新名称")
        repo.overwrite(saved.id, draft.snapshot())
        repo.activate(saved.id)
        repo.delete(saved.id)

        val reopened = WorkspaceRepository(disk).load()
        assertEquals(2, reopened.portraitChoices.size)
        assertEquals(WorkspaceLibrary.PortraitChoice.PORTRAIT, reopened.portraitChoices["org.example.reader"])
        assertEquals(WorkspaceLibrary.PortraitChoice.FOLLOW, reopened.portraitChoices["org.example.video"])
        assertNull(reopened.portraitChoices["org.example.other"])
        assertTrue(reopened.saved.isEmpty())
    }

    @Test
    @Throws(Exception::class)
    fun failedPortraitChoiceWriteRetainsSavedChoiceAndCanBeRetried() {
        val disk = Disk()
        val repo = WorkspaceRepository(disk)
        val before = repo.setPortraitChoice("org.example.reader", WorkspaceLibrary.PortraitChoice.PORTRAIT)
        val source = disk.document

        disk.fail = true
        assertThrows(IOException::class.java) {
            repo.setPortraitChoice("org.example.reader", WorkspaceLibrary.PortraitChoice.FOLLOW)
        }
        assertEquals(source, disk.document)
        assertSame(before, repo.load())

        disk.fail = false
        repo.setPortraitChoice("org.example.reader", WorkspaceLibrary.PortraitChoice.FOLLOW)
        assertEquals(
            WorkspaceLibrary.PortraitChoice.FOLLOW,
            WorkspaceRepository(disk).load().portraitChoices["org.example.reader"],
        )
        repo.setPortraitChoice("org.example.reader", null)
        val writes = disk.writes
        assertTrue(repo.setPortraitChoice("org.example.reader", null).portraitChoices.isEmpty())
        assertEquals(writes, disk.writes)
        assertTrue(WorkspaceRepository(disk).load().portraitChoices.isEmpty())
    }

    @Test
    @Throws(Exception::class)
    fun invalidPortraitChoicesKeepTheOriginalConfiguration() {
        val valid = codec.encode(codec.migrateLegacy("[]"))
        val missing = JSONObject(valid)
        missing.remove("portraitChoices")
        for (malformed in listOf(
            missing.toString(),
            JSONObject(valid).put("portraitChoices", "PORTRAIT").toString(),
            JSONObject(valid).put("portraitChoices", JSONObject().put("org.example.reader", 1)).toString(),
            JSONObject(valid).put("portraitChoices", JSONObject().put("org.example.reader", "UNKNOWN")).toString(),
            JSONObject(valid).put("portraitChoices", JSONObject().put("a/.Main", "FOLLOW")).toString(),
        )) {
            val disk = Disk()
            disk.document = malformed
            val repo = WorkspaceRepository(disk)
            assertThrows(IOException::class.java) {
                repo.setPortraitChoice("org.example.valid", WorkspaceLibrary.PortraitChoice.FOLLOW)
            }
            assertEquals(malformed, disk.document)
            assertEquals(0, disk.writes)
        }
    }

    private fun withCardMode(value: WorkspaceStyle, mode: Int): WorkspaceStyle =
        WorkspaceStyle(
            value.backgroundStart,
            value.backgroundMiddle,
            value.backgroundEnd,
            value.portraitRailDp,
            value.landscapeRailDp,
            value.maxRailFraction,
            value.railRight,
            mode,
            value.primaryScale,
            value.backgroundUri,
            value.aspectRatio,
            value.wallpaperBackground,
        )
}
