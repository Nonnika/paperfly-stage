package cn.paperfly.workbench

import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.CanvasSize
import cn.paperfly.workbench.stage.PaneLayout
import cn.paperfly.workbench.stage.StageLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.junit.Test

import org.junit.Assert.*

class StageLayoutTest {
    @Test
    fun independentPaneResizeKeepsItsTopAndBottomAnchored() {
        val pose = StageLayout.CardPose()
        for (sx in floatArrayOf(0.25f, 0.5f, 0.8f, 1f)) {
            for (sy in floatArrayOf(0.3f, 0.7f, 1f)) {
                pose.set(400f, 120f, sx, sy, 2400, 0f, 900f)
                assertEquals(400f, pose.translationX + pose.pivotX * (1f - pose.scale), 0.001f)
                assertEquals(120f, pose.translationY + pose.pivotY * (1f - pose.scaleY), 0.001f)
                assertEquals(120f + 1600f * sy, pose.translationY + pose.pivotY * (1f - pose.scaleY) + 1600f * pose.scaleY, 0.001f)
            }
        }
    }

    @Test
    fun independentResizeKeepsTheSharedPerspectiveHorizon() {
        val pose = StageLayout.CardPose()
        for (yaw in floatArrayOf(-StageLayout.SIDE_YAW, 0f, StageLayout.SIDE_YAW)) {
            pose.set(120f, 400f, 0.3f, 0.65f, 1800, yaw, 950f)
            assertEquals(950f, pose.translationY + pose.pivotY, 0.001f)
            pose.set(120f, 400f, 0.3f, 1800, yaw, 950f)
            assertEquals(pose.scale, pose.scaleY, 0f)
        }
    }

    @Test
    fun ordinaryDockBaselineFillsSplitAreaAndPreservesOnlyTheDividerGap() {
        for (portrait in booleanArrayOf(false, true)) {
            for (count in intArrayOf(2, 3)) {
                for (weight in floatArrayOf(0.3f, 0.5f, 0.6f)) {
                    val normal = scene(portrait, false, 4)
                    normal.dockInset = (StageLayout.DOCK_INSET_DP * 2.25f).roundToInt().toFloat()
                    val card = normal.target(0, 0f)
                    val horizontal = !portrait
                    var previous: StageLayout.Bounds? = null
                    for (i in 0 until count) {
                        val pane = normal.member(card, i, count, weight, 0)
                        val size = CanvasSize.pane(pane.width().roundToInt(), pane.height().roundToInt(), 360)
                        val shown = StageLayout.fitCanvas(StageLayout.mapMember(card, card, pane), size.width, size.height)
                        assertEquals(pane.left, shown.left, 2f)
                        assertEquals(pane.right, shown.right, 2f)
                        // Even-sized canvases can leave a few pixels at the long edge of a narrow pane.
                        assertEquals(pane.top, shown.top, 3f)
                        assertEquals(pane.bottom, shown.bottom, 3f)
                        if (previous != null) {
                            assertEquals(9f, if (horizontal) shown.left - previous.right else shown.top - previous.bottom, 3f)
                        }
                        previous = shown
                    }
                }
            }
        }
    }

    @Test
    fun sharedCardTransformKeepsPanesAdjacentAcrossPresentationAndSidebar() {
        for (portrait in booleanArrayOf(false, true)) {
            for (axis in 0..2) {
                val reference = scene(portrait, false, 4)
                reference.dockInset = 140f
                val original = reference.target(0, 0f)
                for (target in arrayOf(
                    scene(portrait, true, 4).target(0, 0f),
                    reference.target(1, 0f),
                    StageLayout.Bounds(0f, 0f, 2400f, 900f),
                )) {
                    val a = StageLayout.mapMember(target, original, reference.member(original, 0, 3, 0.5f, axis))
                    val b = StageLayout.mapMember(target, original, reference.member(original, 1, 3, 0.5f, axis))
                    val scale = min(target.width() / original.width(), target.height() / original.height())
                    val horizontal = axis == 1 || (axis == 0 && !portrait)
                    assertEquals(9f * scale, if (horizontal) b.left - a.right else b.top - a.bottom, 0.001f)
                    assertTrue(
                        a.left >= target.left - 0.01f &&
                            a.top >= target.top - 0.01f &&
                            b.right <= target.right + 0.01f &&
                            b.bottom <= target.bottom + 0.01f,
                    )
                }
            }
        }
    }

    @Test
    fun workspaceFullscreenSplitMappingFillsEveryOuterEdge() {
        for (portrait in booleanArrayOf(false, true)) {
            for (axis in 0..2) {
                for (count in intArrayOf(2, 3)) {
                    val reference = scene(portrait, false, 4)
                    reference.dockInset = 140f
                    val original = reference.target(0, 0f)
                    val target = scene(portrait, true, 4).target(0, 0f)
                    val scaleX = target.width() / original.width()
                    val scaleY = target.height() / original.height()
                    var left = Float.POSITIVE_INFINITY
                    var top = Float.POSITIVE_INFINITY
                    var right = Float.NEGATIVE_INFINITY
                    var bottom = Float.NEGATIVE_INFINITY
                    var previous: StageLayout.Bounds? = null
                    val horizontal = axis == 1 || (axis == 0 && !portrait)
                    for (i in 0 until count) {
                        val mapped = StageLayout.mapMemberFill(target, original, reference.member(original, i, count, 0.6f, axis))
                        left = min(left, mapped.left)
                        top = min(top, mapped.top)
                        right = max(right, mapped.right)
                        bottom = max(bottom, mapped.bottom)
                        if (previous != null) {
                            assertEquals(
                                9f * (if (horizontal) scaleX else scaleY),
                                if (horizontal) mapped.left - previous.right else mapped.top - previous.bottom,
                                0.001f,
                            )
                        }
                        previous = mapped
                    }
                    assertEquals(target.left, left, 0.001f)
                    assertEquals(target.top, top, 0.001f)
                    assertEquals(target.right, right, 0.001f)
                    assertEquals(target.bottom, bottom, 0.001f)
                }
            }
        }
    }

    @Test
    fun dividerPointerMatchesMemberEdgeAndClampsBothOrientations() {
        val card = StageLayout.Bounds(100f, 200f, 1500f, 2100f)
        for (horizontal in booleanArrayOf(false, true)) {
            for (count in intArrayOf(2, 3, 5)) {
                for (weight in floatArrayOf(0.2f, 0.5f, 0.8f)) {
                    val first = PaneLayout.member(card, 0, count, weight, if (horizontal) 1 else 2, 8f)
                    assertEquals(weight, PaneLayout.weightAt(card, first.right + 4f, first.bottom + 4f, count, horizontal, 8f), 0.0001f)
                    assertEquals(0.2f, PaneLayout.weightAt(card, -100f, -100f, count, horizontal, 8f), 0f)
                    assertEquals(0.8f, PaneLayout.weightAt(card, 4000f, 4000f, count, horizontal, 8f), 0f)
                }
            }
        }
    }

    @Test
    fun nativeCanvasFitUsesOneToOnePixelsAndAnIntegerOrigin() {
        val pane = StageLayout.Bounds(495f, 20f, 3180f, 1839f)
        val shown = StageLayout.fitCanvasAtNativeScale(pane, 2684, 1818)
        assertEquals(496f, shown.left, 0f)
        assertEquals(21f, shown.top, 0f)
        assertEquals(3180f, shown.right, 0f)
        assertEquals(1839f, shown.bottom, 0f)
        assertEquals(2684f, shown.width(), 0f)
        assertEquals(1818f, shown.height(), 0f)
        assertEquals(shown.left % 1f, 0f, 0f)
        assertEquals(shown.top % 1f, 0f, 0f)
    }

    @Test
    fun nativeCanvasFitStillLetterboxesDifferentSizes() {
        val pane = StageLayout.Bounds(100f, 200f, 1100f, 1000f)
        val expected = StageLayout.fitCanvas(pane, 2684, 1818)
        val shown = StageLayout.fitCanvasAtNativeScale(pane, 2684, 1818)
        assertEquals(expected.left, shown.left, 0f)
        assertEquals(expected.top, shown.top, 0f)
        assertEquals(expected.right, shown.right, 0f)
        assertEquals(expected.bottom, shown.bottom, 0f)
    }

    @Test
    fun nativeCanvasFitAlignsFractionalSplitWithoutResampling() {
        val pane = StageLayout.Bounds(495f, 20f, 1832.5f, 1839f)
        val shown = StageLayout.fitCanvasAtNativeScale(pane, 1336, 1818)
        assertEquals(496f, shown.left, 0f)
        assertEquals(21f, shown.top, 0f)
        assertEquals(1832f, shown.right, 0f)
        assertEquals(1839f, shown.bottom, 0f)
        assertEquals(1336f, shown.width(), 0f)
        assertEquals(1818f, shown.height(), 0f)
    }

    private fun scene(portrait: Boolean, full: Boolean, count: Int): StageLayout {
        val w = if (portrait) 1440 else 2304
        val h = if (portrait) 2304 else 1440
        val left = if (full) StageLayout.fullPrimaryLeft(w, h, 2.25f, WorkspaceStyle.DEFAULT) else 0
        CanvasSize.workspace(w, h, 360, left)
        return StageLayout(w, if (full) h else h - 120, 2.25f, full, count, WorkspaceStyle.DEFAULT)
    }

    @Test
    fun fullscreenReachesTopBottomRightAndPreservesRail() {
        for (portrait in booleanArrayOf(false, true)) {
            val layout = scene(portrait, true, 9)
            val main = layout.target(0, 0f)
            assertEquals(layout.railWidth() + 18f, main.left, 0f)
            assertEquals(0f, main.top, 0f)
            assertEquals((if (portrait) 1440 else 2304).toFloat(), main.right, 0f)
            assertEquals((if (portrait) 2304 else 1440).toFloat(), main.bottom, 0f)
        }
    }

    @Test
    fun onlyFullscreenRemovesTheOuterMarginOnEitherRailSide() {
        val density = 2.625f
        val margin = 21f
        val base = WorkspaceStyle.DEFAULT
        for (screen in arrayOf(intArrayOf(3200, 2136), intArrayOf(2136, 3200), intArrayOf(1080, 2400))) {
            for (right in booleanArrayOf(false, true)) {
                for (full in booleanArrayOf(false, true)) {
                    for (mode in intArrayOf(
                        WorkspaceStyle.CARDS_DEFAULT,
                        WorkspaceStyle.CARDS_COMPACT,
                        WorkspaceStyle.CARDS_ICONS,
                    )) {
                        val style = WorkspaceStyle(
                            base.backgroundStart, base.backgroundMiddle, base.backgroundEnd,
                            base.portraitRailDp, base.landscapeRailDp, base.maxRailFraction,
                            right, mode, 1f, "", 0f, true,
                        )
                        val layout = StageLayout(screen[0], screen[1], density, full, 5, style)
                        val main = layout.target(0, 0f)
                        val canvas = layout.canvasTarget(0, 0f)
                        val side = layout.target(1, 0f)
                        val railEdge = if (full) (layout.railWidth() + margin).roundToInt().toFloat() else layout.railWidth() + margin
                        for (bounds in arrayOf(main, canvas)) {
                            assertEquals(if (full) 0f else margin, if (right) bounds.left else screen[0] - bounds.right, 0.001f)
                            assertEquals(railEdge, if (right) screen[0] - bounds.right else bounds.left, 0.001f)
                        }
                        assertTrue(side.width() > 0 && side.height() > 0)
                        assertTrue(if (right) side.left >= main.right else side.right <= main.left)
                    }
                }
            }
        }
    }

    @Test
    fun sideCardsAreReachableWithoutTrailingAddCard() {
        for (portrait in booleanArrayOf(false, true)) {
            for (full in booleanArrayOf(false, true)) {
                for (count in intArrayOf(0, 1, 2, 9, 24)) {
                    val layout = scene(portrait, full, count)
                    assertEquals(max(0, count - 1), layout.railEntries())
                    if (count >= 2) {
                        val lastSide = layout.target(count - 1, layout.clampOffset(Float.MAX_VALUE))
                        assertTrue(lastSide.top >= layout.railTop() - 1f)
                        assertTrue(lastSide.bottom <= layout.railBottom() + 1f)
                        assertTrue(lastSide.right > lastSide.left)
                    }
                }
            }
        }
    }

    @Test
    fun scrollChangesOnlySidePositionsNotPrimaryBounds() {
        val layout = scene(false, false, 9)
        val before = layout.target(0, 0f)
        val after = layout.target(0, 500f)
        assertEquals(before.left, after.left, 0f)
        assertEquals(before.top, after.top, 0f)
        assertEquals(500f, layout.target(1, 0f).top - layout.target(1, 500f).top, 0.001f)
        assertEquals(0f, layout.clampOffset(-20f), 0f)
    }

    @Test
    fun styleChangesPlacementAndCanvasUsingTheSameRailPolicy() {
        val style = WorkspaceStyle(0, 0, 0, 90, 150, 0.19f)
        val left = StageLayout.fullPrimaryLeft(2304, 1440, 2.25f, style)
        val layout = StageLayout(2304, 1440, 2.25f, true, 6, style)
        assertEquals(StageLayout.railWidthFor(2304, 1440, 2.25f, style) + 18f, left.toFloat(), 0f)
        assertEquals(left.toFloat(), layout.target(0, 0f).left, 0f)
        val canvas = CanvasSize.workspace(2304, 1440, 360, left)
        assertEquals(1440.0, canvas.height * ((2304.0 - left) / canvas.width), 3.0)
    }

    @Test
    fun normalMainUsesFullHeightWithoutReservingTheRailControlsRow() {
        for (portrait in booleanArrayOf(false, true)) {
            val layout = scene(portrait, false, 5)
            val main = layout.target(0, 0f)
            assertEquals(18f, main.top, 0f)
            assertEquals(((if (portrait) 2304 else 1440) - 120 - 18).toFloat(), main.bottom, 0f)
            assertEquals(layout.railWidth() + 18f, main.left, 0f)
            assertEquals(((if (portrait) 1440 else 2304) - 18).toFloat(), main.right, 0f)
            assertTrue(main.top < layout.railTop())
        }
    }

    @Test
    fun fourPreviewsFitAndFifthAddCardRemainsReachable() {
        for (portrait in booleanArrayOf(false, true)) {
            for (full in booleanArrayOf(false, true)) {
                val layout = scene(portrait, full, 6)
                var bottom = layout.railTop()
                for (slot in 1..4) {
                    val card = layout.target(slot, 0f)
                    assertTrue(card.top >= bottom)
                    assertTrue(card.bottom <= layout.railBottom())
                    assertTrue(card.width() > 60f)
                    assertTrue(card.height() > 60f)
                    bottom = card.bottom
                }
                val fifth = layout.target(5, layout.clampOffset(Float.MAX_VALUE))
                assertTrue(fifth.top >= layout.railTop())
                assertTrue(fifth.bottom <= layout.railBottom())
            }
        }
    }

    @Test
    fun rightRailMirrorsGeometryWithoutCoveringMain() {
        val base = WorkspaceStyle.DEFAULT
        val right = WorkspaceStyle(
            base.backgroundStart, base.backgroundMiddle, base.backgroundEnd,
            112, 190, 0.19f, true, false, 1f, "", 0f, true,
        )
        val left = StageLayout(3040, 1764, 2.75f, false, 5, base)
        val mirrored = StageLayout(3040, 1764, 2.75f, false, 5, right)
        for (slot in 0..5) {
            val a = left.target(slot, 0f)
            val b = mirrored.target(slot, 0f)
            assertEquals(3040f - a.right, b.left, 0.001f)
            assertEquals(a.top, b.top, 0.001f)
        }
        assertTrue(mirrored.target(1, 0f).left >= mirrored.target(0, 0f).right - 0.001f)
    }

    @Test
    fun everyModeKeepsRailAndSideCardsDespiteAspectScaleAndSplitPreferences() {
        val base = WorkspaceStyle.DEFAULT
        for (portrait in booleanArrayOf(false, true)) {
            for (right in booleanArrayOf(false, true)) {
                for (full in booleanArrayOf(false, true)) {
                    val style = WorkspaceStyle(
                        base.backgroundStart, base.backgroundMiddle, base.backgroundEnd,
                        112, 190, 0.19f, right, true, 0.8f, "", 1f, true,
                    )
                    val width = if (portrait) 1440 else 2304
                    val height = if (portrait) 2304 else 1440
                    val layout = StageLayout(width, height, 2.25f, full, 9, style)
                    val main = layout.target(0, 0f)
                    val side = layout.target(1, 0f)
                    assertTrue(main.left >= 0 && main.left < width)
                    assertTrue(main.right > main.left && main.right <= width)
                    assertTrue(side.width() > 0 && side.height() > 0)
                    if (right) assertTrue(side.left >= main.right - 0.01f)
                    else assertTrue(side.right <= main.left + 0.01f)
                }
            }
        }
    }

    @Test
    fun workspaceFullscreenIgnoresPrimaryScaleAndAspectRatio() {
        val base = WorkspaceStyle.DEFAULT
        val style = WorkspaceStyle(
            base.backgroundStart, base.backgroundMiddle, base.backgroundEnd,
            112, 190, 0.19f, false, false, 0.8f, "", 1f, true,
        )
        for (portrait in booleanArrayOf(false, true)) {
            val width = if (portrait) 1440 else 2304
            val height = if (portrait) 2304 else 1440
            val layout = StageLayout(width, height, 2.25f, true, 6, style)
            val main = layout.target(0, 0f)
            assertEquals(StageLayout.fullPrimaryLeft(width, height, 2.25f, style).toFloat(), main.left, 0f)
            assertEquals(0f, main.top, 0f)
            assertEquals(width.toFloat(), main.right, 0f)
            assertEquals(height.toFloat(), main.bottom, 0f)
        }
    }

    @Test
    fun existingCanvasFitIsPreservedForNormalAndWorkspaceModes() {
        for (portrait in booleanArrayOf(false, true)) {
            for (members in intArrayOf(1, 2, 3)) {
                val width = if (portrait) 1440 else 2304
                val height = if (portrait) 2304 else 1440
                val normal = StageLayout(width, height - 120, 2.25f, false, 6, WorkspaceStyle.DEFAULT)
                val immersive = StageLayout(width, height, 2.25f, true, 6, WorkspaceStyle.DEFAULT)
                for (member in 0 until members) {
                    val normalPane = normal.member(normal.target(0, 0f), member, members, 0.6f, 0)
                    val workspacePane = immersive.member(immersive.target(0, 0f), member, members, 0.6f, 0)
                    val canvas = CanvasSize.pane(normalPane.width().roundToInt(), normalPane.height().roundToInt(), 360)
                    val before = StageLayout.fitCanvas(normalPane, canvas.width, canvas.height)
                    for (target in arrayOf(normalPane, workspacePane)) {
                        val shown = StageLayout.fitCanvas(target, canvas.width, canvas.height)
                        assertEquals(canvas.width / canvas.height.toFloat(), shown.width() / shown.height(), 0.001f)
                        assertTrue(shown.left >= target.left - 0.01f && shown.top >= target.top - 0.01f)
                        assertTrue(shown.right <= target.right + 0.01f && shown.bottom <= target.bottom + 0.01f)
                        assertTrue(
                            abs(shown.width() - target.width()) < 0.01f ||
                                abs(shown.height() - target.height()) < 0.01f,
                        )
                    }
                    val after = StageLayout.fitCanvas(normalPane, canvas.width, canvas.height)
                    assertEquals(before.left, after.left, 0f)
                    assertEquals(before.top, after.top, 0f)
                    assertEquals(before.right, after.right, 0f)
                    assertEquals(before.bottom, after.bottom, 0f)
                }
            }
        }
    }

    @Test
    fun displayScaleDoesNotChangeApplicationCanvasOrDensity() {
        val base = WorkspaceStyle.DEFAULT
        for (portrait in booleanArrayOf(false, true)) {
            for (right in booleanArrayOf(false, true)) {
                for (scale in floatArrayOf(0.6f, 0.8f, 1f)) {
                    val style = WorkspaceStyle(
                        base.backgroundStart, base.backgroundMiddle, base.backgroundEnd,
                        112, 190, 0.19f, right, false, scale, "", 0f, true,
                    )
                    val width = if (portrait) 1440 else 2304
                    val height = if (portrait) 2304 else 1440
                    val layout = StageLayout(width, height, 2.25f, false, 4, style)
                    layout.dockInset = 140f
                    val fullStyle = WorkspaceStyle(
                        base.backgroundStart, base.backgroundMiddle, base.backgroundEnd,
                        112, 190, 0.19f, right, false, 1f, "", 0f, true,
                    )
                    val unscaled = StageLayout(width, height, 2.25f, false, 4, fullStyle)
                    unscaled.dockInset = 140f
                    val canvas = layout.canvasTarget(0, 0f)
                    val expected = unscaled.canvasTarget(0, 0f)
                    val shown = layout.target(0, 0f)
                    assertEquals(expected.left, canvas.left, 0f)
                    assertEquals(expected.top, canvas.top, 0f)
                    assertEquals(expected.right, canvas.right, 0f)
                    assertEquals(expected.bottom, canvas.bottom, 0f)
                    assertEquals(canvas.width() * scale, shown.width(), 0.001f)
                    assertEquals(canvas.height() * scale, shown.height(), 0.001f)
                    val before = CanvasSize.paneWithin(
                        expected.width().roundToInt(), expected.height().roundToInt(), 360,
                        expected.width().roundToInt(), expected.height().roundToInt(),
                    )
                    val after = CanvasSize.paneWithin(
                        canvas.width().roundToInt(), canvas.height().roundToInt(), 360,
                        canvas.width().roundToInt(), canvas.height().roundToInt(),
                    )
                    assertEquals(before.width, after.width)
                    assertEquals(before.height, after.height)
                    assertEquals(before.density, after.density)
                }
            }
        }
    }

    @Test
    fun threeCardModesKeepTheSameVisibleGapWithoutCompactDeadSpace() {
        for (portrait in booleanArrayOf(false, true)) {
            for (full in booleanArrayOf(false, true)) {
                for (count in intArrayOf(2, 5, 9)) {
                    val width = if (portrait) 1440 else 2304
                    val height = if (portrait) 2304 else 1440
                    val normal = StageLayout(width, height, 2.25f, full, count, cardMode(WorkspaceStyle.CARDS_DEFAULT))
                    val compact = StageLayout(width, height, 2.25f, full, count, cardMode(WorkspaceStyle.CARDS_COMPACT))
                    val icons = StageLayout(width, height, 2.25f, full, count, cardMode(WorkspaceStyle.CARDS_ICONS))
                    for (layout in arrayOf(normal, compact, icons)) {
                        for (offset in floatArrayOf(0f, layout.clampOffset(Float.MAX_VALUE))) {
                            for (slot in 1 until count) {
                                val current = layout.target(slot, offset)
                                val next = layout.target(slot + 1, offset)
                                assertEquals(27f, next.top - current.bottom, 0.001f)
                                assertEquals(layout.railGap(), layout.railItem() - current.height(), 0.001f)
                            }
                        }
                    }
                    assertTrue(compact.target(1, 0f).height() < normal.target(1, 0f).height())
                    assertEquals(normal.railWidth() * 0.82f, compact.railWidth(), 0.001f)
                    assertTrue(compact.target(0, 0f).width() > normal.target(0, 0f).width())
                    assertEquals(min(normal.railWidth(), (56 + (if (portrait) 8 else 12)) * 2.25f), icons.railWidth(), 0.001f)
                    assertTrue(icons.target(0, 0f).width() > compact.target(0, 0f).width())
                    assertEquals(icons.target(1, 0f).width(), icons.target(1, 0f).height(), 0.001f)
                    assertEquals(icons.target(1, 0f).height(), icons.railBadgeSize(), 0.001f)
                }
            }
        }
    }

    @Test
    fun dockInsetMutationUpdatesCachedPrimaryAndRailGeometry() {
        val base = WorkspaceStyle.DEFAULT
        for (right in booleanArrayOf(false, true)) {
            for (full in booleanArrayOf(false, true)) {
                for (mode in intArrayOf(
                    WorkspaceStyle.CARDS_DEFAULT,
                    WorkspaceStyle.CARDS_COMPACT,
                    WorkspaceStyle.CARDS_ICONS,
                )) {
                    val style = WorkspaceStyle(
                        base.backgroundStart, base.backgroundMiddle, base.backgroundEnd,
                        112, 190, 0.19f, right, mode, 0.85f, "", 0f, true,
                    )
                    val layout = StageLayout(2304, 1440, 2.25f, full, 5, style)
                    for (inset in floatArrayOf(0f, 140f, 0f, 90f)) {
                        layout.dockInset = inset
                        val fresh = StageLayout(2304, 1440, 2.25f, full, 5, style)
                        fresh.dockInset = inset
                        for (slot in 0..4) {
                            val expected = fresh.target(slot, 40f)
                            val actual = layout.target(slot, 40f)
                            assertEquals(expected.left, actual.left, 0f)
                            assertEquals(expected.top, actual.top, 0f)
                            assertEquals(expected.right, actual.right, 0f)
                            assertEquals(expected.bottom, actual.bottom, 0f)
                        }
                        val expectedCanvas = fresh.canvasTarget(0, 0f)
                        val actualCanvas = layout.canvasTarget(0, 0f)
                        assertEquals(expectedCanvas.left, actualCanvas.left, 0f)
                        assertEquals(expectedCanvas.top, actualCanvas.top, 0f)
                        assertEquals(expectedCanvas.right, actualCanvas.right, 0f)
                        assertEquals(expectedCanvas.bottom, actualCanvas.bottom, 0f)
                        assertEquals(fresh.railBadgeSize(), layout.railBadgeSize(), 0f)
                        assertEquals(fresh.railItem(), layout.railItem(), 0f)
                    }
                }
            }
        }
    }

    private fun cardMode(mode: Int): WorkspaceStyle {
        val base = WorkspaceStyle.DEFAULT
        return WorkspaceStyle(
            base.backgroundStart, base.backgroundMiddle, base.backgroundEnd,
            112, 190, 0.19f, false, mode, 1f, "", 0f, true,
        )
    }
}
