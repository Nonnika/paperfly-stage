package cn.paperfly.workbench.model

import org.junit.Assert.*
import org.junit.Test

class WorkspaceDraftTest {
    private fun card(name: String): WorkspaceCard =
        WorkspaceCard.single("card-$name", AppTarget("$name/.Main"))

    private fun definition(vararg cards: WorkspaceCard): WorkspaceDefinition =
        WorkspaceDefinition("current", "写作", cards.toList(), WorkspaceStyle.DEFAULT)

    @Test
    fun swappingKeepsCardIdentityAndStyleAndDoesNotDropUnavailableApps() {
        val a = card("a")
        val b = card("b")
        val missing = card("missing")
        val draft = WorkspaceDraft(definition(a, b, missing))
        draft.orderVisible(listOf("b/.Main", "a/.Main"))
        assertEquals(listOf(b, a, missing), draft.snapshot().cards)
        assertEquals("写作", draft.snapshot().name)
        assertSame(WorkspaceStyle.DEFAULT, draft.snapshot().style)
        val stable = draft.snapshot()
        draft.orderVisible(listOf("b/.Main", "a/.Main"))
        assertSame(stable, draft.snapshot())
    }

    @Test
    fun addDeduplicatesPackageAndOnlyExplicitRemoveDeletesIt() {
        val a = card("a")
        val draft = WorkspaceDraft(definition(a))
        draft.add("a/.Main")
        draft.add("b/.Main")
        assertEquals(2, draft.snapshot().cards.size)
        draft.orderVisible(emptyList())
        assertEquals(2, draft.snapshot().cards.size)
        draft.remove("b/.Main")
        assertEquals(listOf(a), draft.snapshot().cards)
    }

    @Test
    fun readdingAnUnavailableAppWithNewLauncherKeepsItsCardIdentity() {
        val a = card("a")
        val draft = WorkspaceDraft(definition(a, card("b")))
        draft.add("a/.NewLauncher")
        assertEquals(2, draft.snapshot().cards.size)
        assertEquals(a.id, draft.snapshot().cards[0].id)
        assertEquals("a/a.NewLauncher", draft.snapshot().cards[0].focusedWindowId)
        draft.orderVisible(listOf("a/.NewLauncher", "b/.Main"))
        assertEquals(a.id, draft.snapshot().cards[0].id)
    }

    @Test
    fun snapshotsCannotBeMutatedByFollowingEditsOrCallers() {
        val draft = WorkspaceDraft(definition(card("a")))
        val before = draft.snapshot()
        draft.add("b/.Main")
        assertEquals(1, before.cards.size)
        assertThrows(UnsupportedOperationException::class.java) { (before.cards as MutableList).clear() }
        val apps = ArrayList(listOf(AppTarget("c/.Main")))
        val card = WorkspaceCard("id", apps, apps[0].component)
        apps.clear()
        assertEquals(1, card.apps.size)
        assertThrows(UnsupportedOperationException::class.java) { (card.apps as MutableList).clear() }
    }

    @Test
    fun groupSurvivesDraftLoadingAndProvidesAllLaunchTargets() {
        val a = AppTarget("a/.Main")
        val b = AppTarget("b/.Main")
        val group = WorkspaceCard("group", listOf(a, b), b.component)
        assertEquals(b.component, group.focusedWindowId)
        val draft = WorkspaceDraft(definition(group))
        assertSame(group, draft.snapshot().cards[0])
        assertArrayEquals(arrayOf(a.component, b.component), draft.components())
    }

    @Test
    fun invalidOwnershipAndFocusedAppAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            definition(card("a"), WorkspaceCard.single("other", AppTarget("a/.Other")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkspaceCard("id", listOf(AppTarget("a/.Main")), "b/b.Main")
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkspaceCard("id", emptyList(), "a/a.Main")
        }
    }

    @Test
    fun invalidComponentsAndLayoutValuesAreRejected() {
        for (value in listOf("a", "/Main", "a/", "a/b/c", "a/.M ain")) {
            assertThrows(IllegalArgumentException::class.java) { AppTarget(value) }
        }
        assertEquals(AppTarget("a/a.Main"), AppTarget("a/.Main"))
        assertThrows(IllegalArgumentException::class.java) { WorkspaceStyle(0, 0, 0, 0, 190, 0.19f) }
        assertThrows(IllegalArgumentException::class.java) { WorkspaceStyle(0, 0, 0, 112, 190, Float.NaN) }
    }
}
