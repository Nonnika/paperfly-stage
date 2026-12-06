package cn.paperfly.workbench

import cn.paperfly.workbench.stage.StageMenuPresentation
import cn.paperfly.workbench.ui.WorkbenchUi
import org.junit.Test

import org.junit.Assert.*

class StageMenuPresentationTest {
    @Test
    fun singleMemberContainsSplitCardNewWindowAndBackWithoutLayoutCommand() {
        val presentation = StageMenuPresentation(true, false, false, true)
        assertEquals(
            listOf(
                StageMenuPresentation.Command.SPLIT_CARD,
                StageMenuPresentation.Command.NEW_WINDOW,
                StageMenuPresentation.Command.BACK_APP,
            ),
            commands(presentation.currentApplicationRows()),
        )
    }

    @Test
    fun multiMemberPrependsLayoutCommand() {
        val presentation = StageMenuPresentation(true, true, false, true)
        assertEquals(
            listOf(
                StageMenuPresentation.Command.LAYOUT,
                StageMenuPresentation.Command.SPLIT_CARD,
                StageMenuPresentation.Command.BACK_APP,
            ),
            commands(presentation.currentApplicationRows()),
        )
    }

    @Test
    fun parallelModeShowsFocusWorkbenchReplaceTileAndOptionalPairAxis() {
        val twoTiles = StageMenuPresentation(true, false, false, false, false, false, true, true)
        assertEquals(
            listOf(
                StageMenuPresentation.Command.PARALLEL_PAIR_AXIS,
                StageMenuPresentation.Command.FOCUS_WORKBENCH,
                StageMenuPresentation.Command.REPLACE_TILE,
                StageMenuPresentation.Command.BACK_APP,
            ),
            commands(twoTiles.currentApplicationRows()),
        )
        assertEquals("沉浸全屏", row(twoTiles, StageMenuPresentation.Command.WORKSPACE_FULLSCREEN).label)
        val threeTiles = StageMenuPresentation(true, false, false, false, false, false, true, false)
        assertEquals(
            listOf(
                StageMenuPresentation.Command.FOCUS_WORKBENCH,
                StageMenuPresentation.Command.REPLACE_TILE,
                StageMenuPresentation.Command.BACK_APP,
            ),
            commands(threeTiles.currentApplicationRows()),
        )
    }

    @Test
    fun emptyStageHasNoCurrentApplicationRows() {
        val presentation = StageMenuPresentation(false, false, false, true)
        assertEquals(emptyList<StageMenuPresentation.Command>(), presentation.currentApplicationRows())
    }

    @Test
    fun topRowsContainFourHighFrequencyCommandsInOrder() {
        val presentation = StageMenuPresentation(true, false, false, true)
        assertEquals(4, presentation.topRows().size)
        assertEquals(
            listOf(
                StageMenuPresentation.Command.MULTITASK,
                StageMenuPresentation.Command.WORKSPACE_FULLSCREEN,
                StageMenuPresentation.Command.RAIL_ACTIVITY,
                StageMenuPresentation.Command.APPEARANCE,
            ),
            commands(presentation.topRows()),
        )
    }

    @Test
    fun topRowsUseThreeTogglesAndAnAppearanceAction() {
        val presentation = StageMenuPresentation(true, false, false, true)
        var toggles = 0
        for (row in presentation.topRows()) {
            if (row.toggle) toggles++
            assertEquals(row.command != StageMenuPresentation.Command.APPEARANCE, row.toggle)
        }
        assertEquals(3, toggles)
    }

    @Test
    fun fullscreenTopCardIsDisabledOnlyWithoutAnAppAndBeforeFullscreen() {
        assertFalse(row(StageMenuPresentation(false, false, false, true), StageMenuPresentation.Command.WORKSPACE_FULLSCREEN).enabled)
        assertTrue(row(StageMenuPresentation(false, false, true, true), StageMenuPresentation.Command.WORKSPACE_FULLSCREEN).enabled)
        assertTrue(row(StageMenuPresentation(true, false, false, true), StageMenuPresentation.Command.WORKSPACE_FULLSCREEN).enabled)
    }

    @Test
    fun workspaceRowsContainOnlyRemainingCommandsWithoutDuplicates() {
        val presentation = StageMenuPresentation(true, false, false, true)
        assertEquals(
            listOf(
                StageMenuPresentation.Command.DOCK_SETTINGS,
                StageMenuPresentation.Command.APP_COMBINATIONS,
                StageMenuPresentation.Command.SHORTCUTS,
            ),
            commands(presentation.workspaceRows()),
        )
        for (row in presentation.workspaceRows()) assertFalse(row.toggle)
    }

    @Test
    fun switchLabelsStayStableAndCheckedReflectsBothStates() {
        val off = StageMenuPresentation(true, false, false, false)
        val on = StageMenuPresentation(true, false, true, true, true, true, false, false)
        val multiOnPresentation = StageMenuPresentation(true, false, true, true, true, true, true, false)
        val multiOff = row(off, StageMenuPresentation.Command.MULTITASK)
        val multiOn = row(multiOnPresentation, StageMenuPresentation.Command.MULTITASK)
        val fullscreenOff = row(off, StageMenuPresentation.Command.WORKSPACE_FULLSCREEN)
        val fullscreenOn = row(on, StageMenuPresentation.Command.WORKSPACE_FULLSCREEN)
        val railOff = row(off, StageMenuPresentation.Command.RAIL_ACTIVITY)
        val railOn = row(on, StageMenuPresentation.Command.RAIL_ACTIVITY)
        assertEquals("多任务", multiOff.label)
        assertEquals(multiOff.label, multiOn.label)
        assertFalse(multiOff.checked)
        assertTrue(multiOn.checked)
        assertEquals("工作台全屏", fullscreenOff.label)
        assertEquals(fullscreenOff.label, fullscreenOn.label)
        assertEquals("沉浸全屏", row(multiOnPresentation, StageMenuPresentation.Command.WORKSPACE_FULLSCREEN).label)
        assertFalse(fullscreenOff.checked)
        assertTrue(fullscreenOn.checked)
        assertEquals("侧栏活跃", railOff.label)
        assertEquals(railOff.label, railOn.label)
        assertFalse(railOff.checked)
        assertTrue(railOn.checked)
    }

    @Test
    fun enabledCheckedStateCardsUseAccentAndDarkContent() {
        val presentation = StageMenuPresentation(true, false, true, true, true, true, true, false)
        for (command in listOf(
            StageMenuPresentation.Command.MULTITASK,
            StageMenuPresentation.Command.WORKSPACE_FULLSCREEN,
            StageMenuPresentation.Command.RAIL_ACTIVITY,
        )) {
            val row = row(presentation, command)
            assertTrue(row.accentBackground())
            assertEquals(WorkbenchUi.ACCENT, row.backgroundColor())
            assertEquals(WorkbenchUi.ON_ACCENT, row.iconColor())
            assertEquals(WorkbenchUi.ON_ACCENT, row.labelColor())
        }
    }

    @Test
    fun uncheckedStateCardsAndAppearanceKeepDefaultColors() {
        val presentation = StageMenuPresentation(true, false, false, false)
        for (row in presentation.topRows()) {
            assertFalse(row.accentBackground())
            assertEquals(WorkbenchUi.TILE, row.backgroundColor())
            assertEquals(WorkbenchUi.ACCENT, row.iconColor())
            assertEquals(WorkbenchUi.INK, row.labelColor())
        }
    }

    @Test
    fun checkedButDisabledStateCardDoesNotUseAccent() {
        val row = StageMenuPresentation.Row(
            StageMenuPresentation.Command.WORKSPACE_FULLSCREEN,
            "工作台全屏",
            true,
            true,
            false,
        )
        assertFalse(row.accentBackground())
        assertEquals(WorkbenchUi.TILE, row.backgroundColor())
        assertEquals(WorkbenchUi.ACCENT, row.iconColor())
        assertEquals(WorkbenchUi.INK, row.labelColor())
    }

    @Test
    fun onlyStateCardsAnnounceOnOffInTheirContentDescription() {
        val off = StageMenuPresentation(true, false, false, false)
        val on = StageMenuPresentation(true, false, true, true, true, true, true, false)
        assertEquals("多任务，已开启，详情", row(on, StageMenuPresentation.Command.MULTITASK).contentDescription("详情"))
        assertEquals("多任务，已关闭，详情", row(off, StageMenuPresentation.Command.MULTITASK).contentDescription("详情"))
        assertEquals("沉浸全屏，已开启，详情", row(on, StageMenuPresentation.Command.WORKSPACE_FULLSCREEN).contentDescription("详情"))
        assertEquals("工作台全屏，已关闭，详情", row(off, StageMenuPresentation.Command.WORKSPACE_FULLSCREEN).contentDescription("详情"))
        assertEquals("侧栏活跃，已开启，详情", row(on, StageMenuPresentation.Command.RAIL_ACTIVITY).contentDescription("详情"))
        assertEquals("侧栏活跃，已关闭，详情", row(off, StageMenuPresentation.Command.RAIL_ACTIVITY).contentDescription("详情"))
        assertEquals("外观比例，详情", row(on, StageMenuPresentation.Command.APPEARANCE).contentDescription("详情"))
    }

    @Test
    fun memorySummaryIsSamplingBeforeTheFirstResult() {
        assertEquals("正在采样", StageMenuPresentation.memorySummary(-1, false))
    }

    @Test
    fun memorySummaryIsUnavailableAfterAnEmptyResult() {
        assertEquals("暂不可用", StageMenuPresentation.memorySummary(-1, true))
    }

    @Test
    fun memorySummaryFormatsMegabytesAndGigabytes() {
        assertEquals("约 512 MB", StageMenuPresentation.memorySummary(512L * 1024, true))
        assertEquals("约 1.50 GB", StageMenuPresentation.memorySummary(1536L * 1024, true))
    }

    companion object {
        private fun row(
            presentation: StageMenuPresentation,
            command: StageMenuPresentation.Command,
        ): StageMenuPresentation.Row {
            for (row in presentation.topRows()) if (row.command == command) return row
            throw AssertionError("Missing $command")
        }

        private fun commands(rows: List<StageMenuPresentation.Row>): List<StageMenuPresentation.Command> =
            rows.map { it.command }
    }
}
