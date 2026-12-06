package cn.paperfly.workbench

import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.StageLayout
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Test

import org.junit.Assert.*

class StagePerspectiveTest {
    // Independent camera projection of the public View properties produced by the geometry policy.
    private fun point(p: StageLayout.CardPose, x: Float, y: Float): FloatArray {
        val a = Math.toRadians(p.yaw.toDouble())
        val dx = ((x - p.pivotX) * p.scale).toDouble()
        val dy = ((y - p.pivotY) * p.scale).toDouble()
        val depth = 1.0 + dx * sin(a) / p.cameraDistance
        return floatArrayOf(
            (p.pivotX + p.translationX + dx * cos(a) / depth).toFloat(),
            (p.pivotY + p.translationY + dy / depth).toFloat(),
        )
    }

    @Test
    fun reproducesThreeMeasuredIqooQuadsWithoutRollingVerticalEdges() {
        // Native dumpsys, 2026-11-11: TL, TR, BR, BL in a 2304 x 1440 scene.
        val reference = arrayOf(
            floatArrayOf(145f, 89f, 465f, 138f, 465f, 363f, 145f, 335f),
            floatArrayOf(145f, 373f, 465f, 399f, 465f, 624f, 145f, 619f),
            floatArrayOf(145f, 657f, 465f, 659f, 465f, 884f, 145f, 903f),
        )
        val scale = 246f / 1440f
        for (expected in reference) {
            val p = StageLayout.CardPose()
            p.set(305f - 2304f * scale / 2f, expected[1], scale, 2304, StageLayout.SIDE_YAW, 678f)
            val actual = arrayOf(point(p, 0f, 0f), point(p, 2304f, 0f), point(p, 2304f, 1440f), point(p, 0f, 1440f))
            for (i in 0 until 4) {
                for (axis in 0 until 2) {
                    assertEquals(expected[2 * i + axis], actual[i][axis], 2f)
                }
            }
            assertEquals(actual[0][0], actual[3][0], 0.001f)
            assertEquals(actual[1][0], actual[2][0], 0.001f)
        }
    }

    @Test
    fun mainWindowHasExactUnprojectedBoundsAtEitherScale() {
        for (scale in floatArrayOf(0.24f, 1.28f)) {
            val p = StageLayout.CardPose()
            p.set(556f, 22f, scale, 1920, 0f, 948f)
            assertArrayEquals(floatArrayOf(556f, 22f), point(p, 0f, 0f), 0.001f)
            assertArrayEquals(floatArrayOf(556f + 1920f * scale, 22f + 1342f * scale), point(p, 1920f, 1342f), 0.001f)
        }
    }

    @Test
    fun rightRailIsExactMirrorThroughoutTransition() {
        for (yaw in floatArrayOf(0f, 0.01f, 7f, 14f, 28f)) {
            val left = StageLayout.CardPose()
            val right = StageLayout.CardPose()
            left.set(33f, 351f, 0.255f, 1920, yaw, 948f)
            right.set(3040f - 33f - 1920f * 0.255f, 351f, 0.255f, 1920, -yaw, 948f)
            for (x in floatArrayOf(0f, 960f, 1920f)) {
                for (y in floatArrayOf(0f, 671f, 1342f)) {
                    val a = point(left, x, y)
                    val b = point(right, 1920f - x, y)
                    assertEquals(3040f - a[0], b[0], 0.002f)
                    assertEquals(a[1], b[1], 0.002f)
                }
            }
        }
    }

    @Test
    fun addAndAppShareProjectionRegardlessOfLogicalCanvasSize() {
        val app = StageLayout.CardPose()
        val add = StageLayout.CardPose()
        app.set(33f, 1176f, 0.25f, 1920, 28f, 948f)
        add.set(33f, 1176f, 1f, 480, 28f, 948f)
        for (x in floatArrayOf(0f, 960f, 1920f)) {
            for (y in floatArrayOf(0f, 672f, 1344f)) {
                assertArrayEquals(point(app, x, y), point(add, x * 0.25f, y * 0.25f), 0.001f)
            }
        }
    }

    @Test
    fun visibleCardsAndScrolledAddStayInsideRailInBothModesAndOrientations() {
        for (portrait in booleanArrayOf(false, true)) {
            for (full in booleanArrayOf(false, true)) {
                val layout = StageLayout(
                    if (portrait) 1904 else 3040,
                    if (portrait) 2900 else 1764,
                    2.75f,
                    full,
                    6,
                    WorkspaceStyle.DEFAULT,
                )
                for (slot in 1..5) {
                    val b = layout.target(slot, if (slot == 5) layout.clampOffset(Float.MAX_VALUE) else 0f)
                    val p = StageLayout.CardPose()
                    p.set(b.left, b.top, b.width() / 1920f, 1920, 28f, layout.perspectiveHorizon())
                    for (x in floatArrayOf(0f, 1920f)) {
                        for (y in floatArrayOf(0f, b.height() * 1920f / b.width())) {
                            val corner = point(p, x, y)
                            assertTrue(corner[0] >= b.left - 0.01f && corner[0] <= b.right + 0.01f)
                            assertTrue(corner[1] >= layout.railTop() - 0.01f && corner[1] <= layout.railBottom() + 0.01f)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun splitMembersShareOnePlaneAndContinuousDivider() {
        for (yaw in floatArrayOf(-28f, 0f, 7f, 28f)) {
            val whole = StageLayout.CardPose()
            val left = StageLayout.CardPose()
            val right = StageLayout.CardPose()
            whole.set(100f, 200f, 0.25f, 2000, yaw, 500f)
            val pivot = if (yaw < 0f) 600f else 100f
            left.setShared(100f, 200f, 0.25f, 0.25f, 800, yaw, 500f, 500f, pivot)
            right.setShared(300f, 200f, 0.25f, 0.25f, 1200, yaw, 500f, 500f, pivot)
            for (y in floatArrayOf(0f, 600f, 1200f)) {
                assertArrayEquals(point(whole, 800f, y), point(left, 800f, y), 0.001f)
                assertArrayEquals(point(left, 800f, y), point(right, 0f, y), 0.001f)
                assertArrayEquals(point(whole, 2000f, y), point(right, 1200f, y), 0.001f)
            }
        }
    }
}
