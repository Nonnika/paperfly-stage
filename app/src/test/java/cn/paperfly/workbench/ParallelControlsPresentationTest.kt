package cn.paperfly.workbench

import org.junit.Assert.*
import org.junit.Test

class ParallelControlsPresentationTest {
    @Test
    fun dockActionsUseLabelsOnlyWhenTheAvailableWidthCanFitThem() {
        assertTrue(ParallelControlsPresentation.showsActionLabels(840f))
        assertFalse(ParallelControlsPresentation.showsActionLabels(839.9f))
        assertFalse(ParallelControlsPresentation.showsActionLabels(Float.NaN))
    }
}
