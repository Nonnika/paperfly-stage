package cn.paperfly.workbench

import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.RecentWorkspace
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceStyle
import org.junit.Test

import cn.paperfly.workbench.model.*
import org.junit.Assert.*

class RecentWorkspaceTest {
    private fun previous(): WorkspaceDefinition = WorkspaceDefinition(
        "current",
        "工作台",
        listOf(
            WorkspaceCard("split", listOf(AppTarget("notes/.Main"), AppTarget("browser/.Main")), "notes/notes.Main", 0.7f, 1),
            WorkspaceCard.single("missing", AppTarget("missing/.Main")),
            WorkspaceCard.single("chat", AppTarget("chat/.Main")),
        ),
        WorkspaceStyle.DEFAULT,
    )

    @Test
    fun recentAppInsideGroupMovesWholeGroupAndFocusesOnlyTheDraft() {
        val before = previous()
        val after = RecentWorkspace.merge(before, listOf("chat/.Main", "browser/.Alias", "notes/.Main", "newapp/.Main"))
        assertEquals("chat", after.cards[0].id)
        assertEquals("split", after.cards[1].id)
        assertEquals(2, after.cards[1].apps.size)
        assertEquals(0.7f, after.cards[1].firstWeight, 0f)
        assertEquals(1, after.cards[1].axis)
        assertEquals("browser/browser.Main", after.cards[1].apps[1].component)
        assertEquals("missing", after.cards[3].id)
        assertEquals("split", before.cards[0].id)
        assertEquals(3, before.cards.size)
        val grouped = RecentWorkspace.merge(before, listOf("browser/.Alias"))
        assertEquals("browser/browser.Main", grouped.cards[0].focusedWindowId)
        assertEquals("notes/notes.Main", before.cards[0].focusedWindowId)
    }

    @Test
    fun entryCapsDistinctAppsAndSkipsMalformedOrDuplicateValues() {
        val empty = WorkspaceDefinition("current", "空白", emptyList(), WorkspaceStyle.DEFAULT)
        val after = RecentWorkspace.merge(
            empty,
            listOf("bad", "a/.Main", "a/.Other", "b/.Main", "c/.Main", "d/.Main", "e/.Main", "f/.Main"),
        )
        assertEquals(5, after.cards.size)
        assertEquals("e/e.Main", after.cards[4].focusedWindowId)
        assertTrue(after.cards.all { it.apps.size == 1 })
    }

    @Test
    fun repeatedEntryKeepsIdentityAndEmptyDiscoveryDoesNotClearAnything() {
        val once = RecentWorkspace.merge(previous(), listOf("newapp/.Main", "chat/.Main"))
        val twice = RecentWorkspace.merge(once, listOf("newapp/.Main", "chat/.Main"))
        for (i in once.cards.indices) assertEquals(once.cards[i].id, twice.cards[i].id)
        assertSame(once, RecentWorkspace.merge(once, emptyList()))
    }
}
