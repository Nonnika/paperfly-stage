package cn.paperfly.workbench

import cn.paperfly.workbench.home.domain.AppPanelGeometry
import org.junit.Test

import org.junit.Assert.*

class AppPanelGeometryTest {
    @Test
    fun landscapePickerIsCappedInsteadOfFillingTheScreen() {
        assertEquals(2205, AppPanelGeometry.width(3200, 2052, 2205))
        assertEquals(1539, AppPanelGeometry.height(2052, 2052, 0))
    }

    @Test
    fun portraitPickerUsesMostButNotAllOfTheWidth() {
        assertEquals(1922, AppPanelGeometry.width(2136, 3114, 2205))
        assertEquals(2336, AppPanelGeometry.height(3114, 3114, 0))
    }

    @Test
    fun keyboardAndMarginsReducePickerHeight() {
        assertEquals(900, AppPanelGeometry.height(2052, 950, 50))
        assertEquals(1, AppPanelGeometry.height(2052, 20, 50))
    }
}
