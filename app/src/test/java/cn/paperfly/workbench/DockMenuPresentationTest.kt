package cn.paperfly.workbench

import cn.paperfly.workbench.model.WorkspaceOptions
import cn.paperfly.workbench.stage.DockMenuPresentation
import org.junit.Test

import org.junit.Assert.*

class DockMenuPresentationTest {
    @Test
    fun labelsStayStableInBothStates() {
        val shown = DockMenuPresentation(WorkspaceOptions.DEFAULT.visible(true).autoHide(true))
        val hidden = DockMenuPresentation(WorkspaceOptions.DEFAULT.visible(false).autoHide(false))
        assertEquals("显示 Dock", shown.dockVisible.label)
        assertEquals("显示 Dock", hidden.dockVisible.label)
        assertEquals("自动隐藏", shown.dockAutoHide.label)
        assertEquals("自动隐藏", hidden.dockAutoHide.label)
    }

    @Test
    fun checkedStateDirectlyReflectsPreferences() {
        val presentation = DockMenuPresentation(WorkspaceOptions.DEFAULT.visible(false).autoHide(true))
        assertFalse(presentation.dockVisible.checked)
        assertTrue(presentation.dockAutoHide.checked)
        val opposite = DockMenuPresentation(WorkspaceOptions.DEFAULT.visible(true).autoHide(false))
        assertTrue(opposite.dockVisible.checked)
        assertFalse(opposite.dockAutoHide.checked)
    }

    @Test
    fun visibilityToggleFlipsOnceWithoutMutatingOtherPreferences() {
        val original = WorkspaceOptions.DEFAULT.pin("a/.Main", true).remember("b/.Main")
            .minimized("window-1", true).visible(true).autoHide(true)
        val presentation = DockMenuPresentation(original)
        val changed = presentation.toggleDockVisible()
        assertFalse(changed.dockVisible)
        assertTrue(original.dockVisible)
        assertTrue(changed.dockAutoHide)
        assertEquals(original.pinnedApps, changed.pinnedApps)
        assertEquals(original.recentApps, changed.recentApps)
        assertEquals(original.minimizedWindows, changed.minimizedWindows)
    }

    @Test
    fun autoHideToggleFlipsOnceWithoutMutatingOtherPreferences() {
        val original = WorkspaceOptions.DEFAULT.pin("a/.Main", true).remember("b/.Main")
            .minimized("window-1", true).visible(false).autoHide(false)
        val presentation = DockMenuPresentation(original)
        val changed = presentation.toggleDockAutoHide()
        assertTrue(changed.dockAutoHide)
        assertFalse(original.dockAutoHide)
        assertFalse(changed.dockVisible)
        assertEquals(original.pinnedApps, changed.pinnedApps)
        assertEquals(original.recentApps, changed.recentApps)
        assertEquals(original.minimizedWindows, changed.minimizedWindows)
    }
}
