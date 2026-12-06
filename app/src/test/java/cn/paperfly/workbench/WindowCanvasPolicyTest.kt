package cn.paperfly.workbench

import cn.paperfly.workbench.stage.CanvasSize
import cn.paperfly.workbench.stage.WindowCanvasPolicy
import org.junit.Test

import org.junit.Assert.*

class WindowCanvasPolicyTest {
    private val pane = CanvasSize.pane(1766, 1104, 360)

    @Test
    fun honorWechatUsesNativeBoundsAndDensity() {
        val s = WindowCanvasPolicy.resolve("HONOR", "com.tencent.mm/.ui.LauncherUI", pane, 2304, 1440, 360)
        assertEquals(2304, s.width)
        assertEquals(1440, s.height)
        assertEquals(360, s.density)
    }

    @Test
    fun portraitFollowsDeviceRatherThanCard() {
        val s = WindowCanvasPolicy.resolve("honor", "com.tencent.mm/.ui.LauncherUI", pane, 1440, 2304, 360)
        assertEquals(1440, s.width)
        assertEquals(2304, s.height)
    }

    @Test
    fun honorWechatWorkspaceFullscreenKeepsNativeCanvasAndRequiresAspectFit() {
        val s = WindowCanvasPolicy.resolve("HONOR", "com.tencent.mm/.ui.LauncherUI", pane, 2304, 1440, 360)
        assertEquals(2304, s.width)
        assertEquals(1440, s.height)
        assertTrue(WindowCanvasPolicy.requiresNativeCanvas("HONOR", "com.tencent.mm/.ui.LauncherUI"))
    }

    @Test
    fun unrelatedAppsDoNotRequireNativeAspectFit() {
        assertFalse(WindowCanvasPolicy.requiresNativeCanvas("HONOR", "tv.danmaku.bili/.MainActivityV2"))
        assertFalse(WindowCanvasPolicy.requiresNativeCanvas("vivo", "com.tencent.mm/.ui.LauncherUI"))
    }

    @Test
    fun unrelatedAppsAndManufacturersKeepPaneSize() {
        assertSame(pane, WindowCanvasPolicy.resolve("HONOR", "com.tencent.mm.fake/.Main", pane, 2304, 1440, 360))
        assertSame(pane, WindowCanvasPolicy.resolve("vivo", "com.tencent.mm/.Main", pane, 2304, 1440, 360))
    }

    @Test
    fun unsupportedNativeDimensionsKeepValidPane() {
        assertSame(pane, WindowCanvasPolicy.resolve("HONOR", "com.tencent.mm/.Main", pane, 4096, 2560, 360))
    }
}
