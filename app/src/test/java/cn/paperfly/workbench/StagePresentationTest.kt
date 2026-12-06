package cn.paperfly.workbench

import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.CardSession
import cn.paperfly.workbench.stage.StagePresentation
import org.junit.Test

import cn.paperfly.workbench.model.*
import org.junit.Assert.*

class StagePresentationTest {
    @Test
    fun backgroundSurfaceParkingMatchesTheVerifiedZuxosDevice() {
        assertTrue(StagePresentation.parkBackgroundSurfaces("LENOVO", "TB322FC", 36))
        assertFalse(StagePresentation.parkBackgroundSurfaces("Lenovo", "TB323FU", 36))
        assertFalse(StagePresentation.parkBackgroundSurfaces("Lenovo", "TB710FU", 35))
        assertFalse(StagePresentation.parkBackgroundSurfaces("Xiaomi", "piano", 37))
        assertFalse(StagePresentation.parkBackgroundSurfaces("HONOR", "HES-W00", 37))
        assertFalse(StagePresentation.parkBackgroundSurfaces("Lenovo", "TB322FC", 35))
        assertFalse(StagePresentation.parkBackgroundSurfaces("Lenovo", null, 36))
    }

    @Test
    fun taskReclaimAfterStopIsDeviceIndependentUnlessEndingOrRotating() {
        assertTrue(StagePresentation.reclaimTasksAfterStop(false, true, false))
        assertFalse(StagePresentation.reclaimTasksAfterStop(true, true, false))
        assertFalse(StagePresentation.reclaimTasksAfterStop(false, false, false))
        assertFalse(StagePresentation.reclaimTasksAfterStop(false, true, true))
    }

    @Test
    fun workspaceFullscreenIsTheOnlyImmersiveModeAndTransitionsAreIdempotent() {
        val p = StagePresentation()
        assertFalse(p.workspaceFullscreen())
        assertFalse(p.immersive())
        assertTrue(p.showsDock())
        assertTrue(p.setWorkspaceFullscreen(true))
        assertTrue(p.workspaceFullscreen())
        assertTrue(p.immersive())
        assertFalse(p.setWorkspaceFullscreen(true))
        assertTrue(p.immersive())
        assertTrue(p.setWorkspaceFullscreen(false))
        assertFalse(p.immersive())
        assertTrue(p.showsDock())
        assertFalse(p.setWorkspaceFullscreen(false))
        assertFalse(p.immersive())
    }

    @Test
    fun workspaceFullscreenDoesNotChangeSplitOwnershipOrderOrSavedSnapshot() {
        val a = AppTarget("a/.Main")
        val b = AppTarget("b/.Main")
        val split = WorkspaceCard("split", listOf(a, b), b.component, 0.65f, 2)
        val saved = WorkspaceDefinition(
            "saved",
            "Video",
            listOf(split, WorkspaceCard.single("side", AppTarget("c/.Main"))),
            WorkspaceStyle.DEFAULT,
        )
        val draft = WorkspaceDraft(saved)
        val session = CardSession()
        session.bind(draft)
        session.add(10, "a/.Main")
        session.add(11, "b/.Main")
        session.add(12, "c/.Main")
        val before = draft.snapshot()
        val p = StagePresentation()
        assertTrue(p.setWorkspaceFullscreen(true))
        assertSame(before, draft.snapshot())
        assertSame(split, session.card(10))
        assertSame(split, session.card(11))
        assertTrue(p.setWorkspaceFullscreen(false))
        assertSame(before, draft.snapshot())
        assertSame(split, saved.cards[0])
        assertEquals(11, session.primary())
        assertEquals(0, session.slotOf(10))
        assertEquals(1, session.slotOf(12))
        session.select(12)
        assertEquals(1, session.slotOf(10))
        assertEquals(1, session.slotOf(11))
        assertEquals("split", saved.cards[0].id)
        assertEquals(b.component, saved.cards[0].focusedWindowId)
    }

    @Test
    fun freshSessionDoesNotRestoreTransientWorkspaceFullscreen() {
        val old = StagePresentation()
        old.setWorkspaceFullscreen(true)
        val fresh = StagePresentation()
        assertFalse(fresh.immersive())
        assertTrue(fresh.showsDock())
    }

    @Test
    fun workspaceFullscreenAloneCollapsesDockAndExitRestoresItsAvailability() {
        val p = StagePresentation()
        assertTrue(p.showsDock())
        p.setWorkspaceFullscreen(true)
        assertFalse(p.showsDock())
        p.setWorkspaceFullscreen(false)
        assertTrue(p.showsDock())
    }

    @Test
    fun pausedStandardRailPreviewKeepsTheLastFrameVisible() {
        assertEquals(0.73f, StagePresentation.previewAlpha(0.73f, true, false, false), 0f)
        assertEquals(0.73f, StagePresentation.previewAlpha(0.73f, true, false, true), 0f)
    }

    @Test
    fun iconOnlyCardsKeepTheirPreviewHiddenWithoutMinimizedOrAppFullscreenState() {
        assertEquals(0f, StagePresentation.previewAlpha(0.73f, true, true, false), 0f)
        assertEquals(0f, StagePresentation.previewAlpha(0.73f, true, true, true), 0f)
        assertEquals(0.73f, StagePresentation.previewAlpha(0.73f, true, false, false), 0f)
        assertEquals(0.73f, StagePresentation.previewAlpha(0.73f, true, false, true), 0f)
    }

    @Test
    fun pauseDescriptionAppliesToVisibleStandardPausedRailCards() {
        assertTrue(StagePresentation.describesRailPause(true, true, false, true))
        assertFalse(StagePresentation.describesRailPause(false, true, false, true))
        assertFalse(StagePresentation.describesRailPause(true, true, false, false))
        assertFalse(StagePresentation.describesRailPause(true, false, false, true))
        assertFalse(StagePresentation.describesRailPause(true, true, true, true))
    }

    @Test
    fun workspaceFullscreenCoalescesPrimarySwapsWithoutQueuingFocusChanges() {
        val presentation = StagePresentation()
        presentation.deferPrimaryCanvas(false)
        assertFalse(presentation.takePrimaryCanvasRequest())
        presentation.setWorkspaceFullscreen(true)
        presentation.deferPrimaryCanvas(true)
        assertFalse(presentation.takePrimaryCanvasRequest())
        presentation.deferPrimaryCanvas(false)
        presentation.deferPrimaryCanvas(false)
        presentation.deferPrimaryCanvas(true)
        assertTrue(presentation.takePrimaryCanvasRequest())
        assertFalse(presentation.takePrimaryCanvasRequest())
    }

    @Test
    fun leavingFullscreenClearsAnUnsettledSwap() {
        val presentation = StagePresentation()
        presentation.setWorkspaceFullscreen(true)
        presentation.deferPrimaryCanvas(false)
        presentation.setWorkspaceFullscreen(false)
        presentation.setWorkspaceFullscreen(true)
        assertFalse(presentation.takePrimaryCanvasRequest())
    }
}
