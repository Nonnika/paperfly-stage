package cn.paperfly.workbench

import cn.paperfly.workbench.stage.ParallelControlsPresentation
import org.junit.Test

import org.junit.Assert.*

class ParallelControlsPresentationTest {
    @Test
    fun dockActionsUseLabelsOnlyWhenTheAvailableWidthCanFitThem() {
        assertTrue(ParallelControlsPresentation.showsActionLabels(840f))
        assertFalse(ParallelControlsPresentation.showsActionLabels(839.9f))
        assertFalse(ParallelControlsPresentation.showsActionLabels(Float.NaN))
    }
}
