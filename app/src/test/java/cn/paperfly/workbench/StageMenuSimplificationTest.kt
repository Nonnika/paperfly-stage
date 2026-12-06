package cn.paperfly.workbench

import cn.paperfly.workbench.data.WorkspaceCodec
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.model.WorkspaceOptions
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.StageDock
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.StageMenu
import cn.paperfly.workbench.stage.StagePresentation
import cn.paperfly.workbench.stage.WindowChrome
import org.junit.Test

import org.junit.Assert.*

class StageMenuSimplificationTest {
    @Test
    @Throws(Exception::class)
    fun topCardsAreColorTogglesWithoutSwitchForwarding() {
        val resource = StageMenu::class.java.name.replace('.', '/') + ".class"
        StageMenu::class.java.classLoader!!.getResourceAsStream(resource).use { input ->
            assertNotNull(resource, input)
            val bytecode = String(input!!.readAllBytes(), Charsets.ISO_8859_1)
            assertFalse("Top cards must use color state, not android.widget.Switch", bytecode.contains("android/widget/Switch"))
            assertFalse("Top cards must not forward clicks through performClick", bytecode.contains("performClick"))
            assertTrue("Card actions must retain the existing dismiss-first action path", bytecode.contains("runAfterDismiss"))
        }
    }

    @Test
    fun presentationHasNoAppFullscreenOrMinimizedStateApi() {
        assertNoMethods(
            StagePresentation::class.java,
            "appFullscreen", "enterApp", "leaveApp", "isFullscreenApp",
            "minimized", "minimize", "restore", "resetWindows", "windowRemoved", "showsWindow",
        )
        assertNoFields(StagePresentation::class.java, "appWindow", "minimized")
    }

    @Test
    fun layoutHasNoAppFullscreenOrHiddenRailApi() {
        assertNoMethods(StageLayout::class.java, "fullscreenApp")
        assertNoFields(StageLayout::class.java, "railHidden")
    }

    @Test
    fun menuAndWindowActionsNoLongerExposeDeletedCommands() {
        assertNoMethods(StageMenu.Actions::class.java, "appFullscreen", "minimize", "rail", "apps")
        assertNoMethods(WindowChrome.Actions::class.java, "fullscreen", "minimize")
        assertNoMethods(
            cn.paperfly.workbench.stage.StageScreen::class.java,
            "enterAppFullscreen", "leaveAppFullscreen", "minimizeWindow", "minimizeNow",
            "toggleRail", "revealRail", "updateRailReveal", "isWindowShown",
        )
        assertNoFields(cn.paperfly.workbench.stage.StageScreen::class.java, "railReveal", "railAutoHide", "hideRailAgain", "railCollapsed")
    }

    @Test
    fun dockItemsHaveNoMinimizedVisualState() {
        assertNoFields(StageDock.Item::class.java, "minimized")
        assertNoMethods(StageDock.Item::class.java, "minimized", "isMinimized")
    }

    @Test
    @Throws(Exception::class)
    fun legacyMinimizedIdsRemainPersistentCompatibilityDataOnly() {
        val app = AppTarget("a/.Main")
        val definition = WorkspaceDefinition(
            "current",
            "Current",
            listOf(WorkspaceCard.single("card", app)),
            WorkspaceStyle.DEFAULT,
            WorkspaceOptions.DEFAULT.minimized(app.id, true),
        )
        val codec = WorkspaceCodec()
        val decoded = codec.decode(codec.encode(WorkspaceLibrary(definition, emptyList())))
        assertEquals(setOf(app.id), decoded.current.options.minimizedWindows)
        val presentation = StagePresentation()
        assertFalse(presentation.immersive())
        assertTrue(presentation.showsDock())
    }

    companion object {
        private fun assertNoMethods(type: Class<*>, vararg removed: String) {
            val actual = type.declaredMethods.map { it.name }.toSet()
            val forbidden = removed.toMutableSet()
            forbidden.retainAll(actual)
            assertEquals("${type.name} must not retain deleted operations", emptySet<String>(), forbidden)
        }

        private fun assertNoFields(type: Class<*>, vararg removed: String) {
            val actual = type.declaredFields.map { it.name }.toSet()
            val forbidden = removed.toMutableSet()
            forbidden.retainAll(actual)
            assertEquals("${type.name} must not retain deleted state", emptySet<String>(), forbidden)
        }
    }
}
