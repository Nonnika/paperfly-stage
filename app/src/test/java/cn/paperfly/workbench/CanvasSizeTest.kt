package cn.paperfly.workbench

import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.CanvasSize
import cn.paperfly.workbench.stage.StageLayout
import kotlin.math.roundToInt
import org.junit.Test

import org.junit.Assert.*

class CanvasSizeTest {
    @Test
    fun closingHorizontalOrVerticalMembersKeepsPixelScaleAndDensity() {
        for (vertical in booleanArrayOf(false, true)) {
            val cardW = if (vertical) 1550 else 2460
            val cardH = if (vertical) 2460 else 1550
            var before = CanvasSize.paneWithin(
                if (vertical) 1550 else 814,
                if (vertical) 814 else 1550,
                387,
                cardW,
                cardH,
            )
            val originalDensity = before.density
            val unchangedAxis = if (vertical) before.width else before.height
            for (expanded in intArrayOf(1226, 2460)) {
                val next = CanvasSize.paneWithin(
                    if (vertical) 1550 else expanded,
                    if (vertical) expanded else 1550,
                    387,
                    cardW,
                    cardH,
                ).preservingDensityOnExpansion(before.width, before.height, before.density)
                assertEquals(originalDensity, next.density)
                assertEquals(unchangedAxis, if (vertical) next.width else next.height)
                assertTrue(next.width <= 1920 && next.height <= 1920)
                before = next
            }
        }
    }

    @Test
    fun shrinkingStillMakesRoomForControls() {
        val full = CanvasSize.paneWithin(2460, 1550, 387, 2460, 1550)
        val small = CanvasSize.paneWithin(500, 1550, 387, 2460, 1550)
            .preservingDensityOnExpansion(full.width, full.height, full.density)
        assertTrue(small.density < full.density)
        assertTrue(small.width * 160f / small.density >= 360f)
    }

    @Test
    fun sharedProjectionIsEvenAndRetainsFullCardQuality() {
        val full = CanvasSize.pane(2460, 1550, 387)
        val shared = CanvasSize.paneWithin(2460, 1550, 387, 2460, 1550)
        assertEquals(full.width, shared.width)
        assertEquals(full.height, shared.height)
        assertEquals(full.density, shared.density)
        val pane = CanvasSize.paneWithin(813, 1551, 387, 2461, 1551)
        assertEquals(0, pane.width % 2)
        assertEquals(0, pane.height % 2)
        assertThrows(IllegalArgumentException::class.java) { CanvasSize.paneWithin(600, 900, 300, 0, 1200) }
    }

    @Test
    fun removingSideCardsKeepsMemberCanvasAcrossOrientationsAndModes() {
        for (full in booleanArrayOf(false, true)) {
            for (screen in arrayOf(intArrayOf(2304, 1440), intArrayOf(1440, 2304))) {
                val before = StageLayout(screen[0], screen[1], 2.25f, full, 5, WorkspaceStyle.DEFAULT)
                val pane = before.target(0, 0f)
                val original = CanvasSize.pane(pane.width().roundToInt(), pane.height().roundToInt(), 360)
                for (remaining in 1..4) {
                    val after = StageLayout(screen[0], screen[1], 2.25f, full, remaining, WorkspaceStyle.DEFAULT)
                    val next = after.target(0, 0f)
                    val current = CanvasSize.pane(next.width().roundToInt(), next.height().roundToInt(), 360)
                    assertEquals(original.width, current.width)
                    assertEquals(original.height, current.height)
                    assertEquals(original.density, current.density)
                }
            }
        }
    }

    @Test
    fun wideGroupPanesKeepNativeDensityAndReadableWidth() {
        val landscape = CanvasSize.pane(880, 1104, 360)
        val portrait = CanvasSize.pane(992, 886, 360)
        assertEquals(360, landscape.density)
        assertEquals(360, portrait.density)
        assertTrue(landscape.width * 160f / landscape.density >= 360f)
        assertEquals(880, landscape.width)
    }

    @Test
    fun largePanesKeepNativeEffectiveDensityAcrossResolutions() {
        val panes = arrayOf(intArrayOf(1724, 1144, 360), intArrayOf(2462, 1549, 440))
        for (pane in panes) {
            val size = CanvasSize.paneWithin(pane[0], pane[1], pane[2], pane[0], pane[1])
            assertEquals(pane[2].toFloat(), size.density * (pane[0] / size.width.toFloat()), 1f)
            assertTrue(size.width * 160f / size.density >= 360f)
        }
    }

    @Test
    fun fullWorkspaceFillsHeightAndKeepsDeviceDensity() {
        val normal = CanvasSize.from(2304, 1440, 360)
        val full = CanvasSize.workspace(2304, 1440, 360, 455)
        assertEquals(normal.height, full.height)
        assertEquals(normal.density, full.density)
        assertEquals(1440.0, full.height * (1849.0 / full.width), 2.0)
        val portrait = CanvasSize.workspace(1440, 2304, 360, 270)
        assertEquals(300, portrait.density)
        assertEquals(2304.0, portrait.height * (1170.0 / portrait.width), 3.0)
    }

    @Test
    fun singleAppWorkspaceUsesWholeDevice() {
        val size = CanvasSize.workspace(2304, 1440, 360, 0)
        assertEquals(1920, size.width)
        assertEquals(1200, size.height)
        assertThrows(IllegalArgumentException::class.java) { CanvasSize.workspace(1440, 2304, 360, 1440) }
    }

    @Test
    fun rotationSwapsCanvasAxesWithoutChangingDensity() {
        val landscape = CanvasSize.from(2304, 1440, 360)
        val portrait = CanvasSize.from(1440, 2304, 360)
        assertEquals(1920, landscape.width)
        assertEquals(1200, landscape.height)
        assertEquals(landscape.width, portrait.height)
        assertEquals(landscape.height, portrait.width)
        assertEquals(300, portrait.density)
    }

    @Test
    fun phonesKeepTheirResolutionAndTallOrientation() {
        val size = CanvasSize.from(1080, 2400, 420)
        assertEquals(864, size.width)
        assertEquals(1920, size.height)
        assertEquals(336, size.density)
    }

    @Test
    fun buffersAreEvenAndBounded() {
        val size = CanvasSize.from(1601, 2561, 400)
        assertEquals(0, size.width % 2)
        assertEquals(0, size.height % 2)
        assertTrue(size.width >= 320)
        assertTrue(size.height <= 1920)
        assertThrows(IllegalArgumentException::class.java) { CanvasSize.from(0, 1440, 360) }
    }

    @Test
    fun legacyDisplaysCanRenderNativePixelsWithoutChangingLogicalLayout() {
        val before = CanvasSize.paneWithin(2685, 1819, 400, 2685, 1819)
        val nativeSize = CanvasSize.nativePaneWithin(2685, 1819, 400, 2685, 1819)
        assertEquals(1920, before.width)
        assertEquals(1300, before.height)
        assertEquals(286, before.density)
        assertEquals(2684, nativeSize.width)
        assertEquals(1818, nativeSize.height)
        assertEquals(400, nativeSize.density)
        assertEquals(before.width * 160f / before.density, nativeSize.width * 160f / nativeSize.density, 1f)
        assertEquals(before.height * 160f / before.density, nativeSize.height * 160f / nativeSize.density, 1f)
    }

    @Test
    fun nativeCanvasUsesTheExistingServiceEdgeLimitAsItsBudget() {
        val size = CanvasSize.nativePaneWithin(4000, 2200, 480, 4000, 2200)
        assertEquals(3200, size.width)
        assertEquals(1760, size.height)
        assertEquals(384, size.density)
        assertEquals(0, size.width % 2)
        assertEquals(0, size.height % 2)
        assertEquals(1920, CanvasSize.paneWithin(4000, 2200, 480, 4000, 2200).width)
    }

    @Test
    fun stableBufferCoversNormalFullscreenAndBothOrientations() {
        val style = WorkspaceStyle.DEFAULT
        val edge = CanvasSize.stableBufferEdge(3200, 2136, 2.5f, 7, style)
        assertEquals(edge, CanvasSize.stableBufferEdge(2136, 3200, 2.5f, 7, style))
        assertEquals(0, edge % 2)
        assertTrue(edge in 1920..3200)
        for (mode in intArrayOf(
            WorkspaceStyle.CARDS_DEFAULT,
            WorkspaceStyle.CARDS_COMPACT,
            WorkspaceStyle.CARDS_ICONS,
        )) {
            for (portrait in booleanArrayOf(false, true)) {
                for (full in booleanArrayOf(false, true)) {
                    val current = WorkspaceStyle(
                        style.backgroundStart,
                        style.backgroundMiddle,
                        style.backgroundEnd,
                        style.portraitRailDp,
                        style.landscapeRailDp,
                        style.maxRailFraction,
                        false,
                        mode,
                        1f,
                        "",
                        0f,
                        true,
                    )
                    val width = if (portrait) 2136 else 3200
                    val height = if (portrait) 3200 else 2136
                    val layout = StageLayout(width, height, 2.5f, full, 7, current)
                    layout.dockInset = if (full) 0f else (StageLayout.DOCK_INSET_DP * 2.5f).roundToInt().toFloat()
                    val target = layout.canvasTarget(0, 0f)
                    assertTrue(target.width() <= edge)
                    assertTrue(target.height() <= edge)
                }
            }
        }
        assertEquals(1920, CanvasSize.stableBufferEdge(1080, 1920, 2.75f, 3, style))
    }
}
