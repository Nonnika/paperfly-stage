package cn.paperfly.workbench

import cn.paperfly.workbench.home.data.AppCatalog
import cn.paperfly.workbench.home.domain.AppListOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppListOrderTest {
    private val browser = app("浏览器", "browser", "Liu Lan Qi")
    private val notes = app("笔记", "notes", "Bi Ji")
    private val settings = app("设置", "settings", "She Zhi")
    private val directory = listOf(settings, notes, browser)

    @Test
    fun recentComponentsRankByPackage() {
        val recent = listOf("browser/.Alias", "settings/.Main", "browser/.Main")
        assertEquals(
            listOf(browser, settings, notes),
            AppListOrder.sorted(directory, AppListOrder.Mode.RECENT, recent, emptyMap()),
        )
    }

    @Test
    fun recentWithoutHistoryAndNameUseThePinyinIndex() {
        assertEquals(
            listOf(notes, browser, settings),
            AppListOrder.sorted(directory, AppListOrder.Mode.RECENT, emptyList(), emptyMap()),
        )
        assertEquals(
            listOf(notes, browser, settings),
            AppListOrder.sorted(directory, AppListOrder.Mode.NAME, listOf("browser/.Main"), emptyMap()),
        )
        assertTrue(browser.searchKey.contains("llq"))
        assertTrue(notes.searchKey.contains("biji"))
    }

    @Test
    fun installDatesSortNewestFirstWithStableNameFallback() {
        assertEquals(
            listOf(settings, notes, browser),
            AppListOrder.sorted(
                directory,
                AppListOrder.Mode.INSTALLED,
                emptyList(),
                mapOf("notes" to 12L, "settings" to 19L),
            ),
        )
        assertEquals(
            listOf(notes, settings, browser),
            AppListOrder.sorted(
                directory,
                AppListOrder.Mode.INSTALLED,
                emptyList(),
                mapOf("notes" to 12L, "settings" to 12L),
            ),
        )
    }

    private fun app(name: String, packageName: String, romanized: String): AppCatalog.Entry =
        AppCatalog.Entry(name, "$packageName/.Main", packageName, romanized)
}
