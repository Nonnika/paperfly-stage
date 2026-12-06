package cn.paperfly.workbench.stage

import kotlin.math.max
import kotlin.math.min

/** Keeps the scene anchors and live rail geometry continuous as fullscreen changes the insets. */
internal class StageFullscreenMotion {
    private val progress = StageMotion(0.0)
    private val railTop = StageMotion(0.0)
    private val railBottom = StageMotion(0.0)
    private var sceneLeft = 0
    private var sceneTop = 0
    private var waitingForLayout = false
    private var animateLayout = false
    private var moving = false

    fun begin(fullscreen: Boolean, left: Int, top: Int, currentRailTop: Float, currentRailBottom: Float) {
        if (!waitingForLayout) {
            sceneLeft = left
            sceneTop = top
            if (!moving) {
                railTop.snap(currentRailTop.toDouble())
                railBottom.snap(currentRailBottom.toDouble())
            }
        }
        waitingForLayout = true
        animateLayout = true
        progress.target(if (fullscreen) CHROME_EXTENT else 0.0)
    }

    fun waitingForLayout(): Boolean = waitingForLayout

    fun active(): Boolean = waitingForLayout || moving

    fun shiftX(left: Int): Int = sceneLeft - left

    fun shiftY(top: Int): Int = sceneTop - top

    fun layoutApplied(shiftY: Int, targetRailTop: Float, targetRailBottom: Float): Boolean {
        waitingForLayout = false
        railTop.value += shiftY
        railBottom.value += shiftY
        railTop.target(targetRailTop.toDouble())
        railBottom.target(targetRailBottom.toDouble())
        moving = animateLayout
        if (!moving) finish()
        return moving
    }

    fun step(seconds: Double): Boolean {
        if (waitingForLayout || !moving) return false
        moving = progress.step(seconds) or railTop.step(seconds) or railBottom.step(seconds)
        return moving
    }

    fun finish() {
        animateLayout = false
        moving = false
        progress.snap(progress.target)
        railTop.snap(railTop.target)
        railBottom.snap(railBottom.target)
    }

    fun cancelLayout() {
        waitingForLayout = false
        finish()
    }

    fun progress(): Float = max(0.0, min(1.0, progress.value / CHROME_EXTENT)).toFloat()

    fun railTop(target: Float): Float = if (active()) railTop.value.toFloat() else target

    fun railBottom(target: Float): Float = if (active()) railBottom.value.toFloat() else target

    private companion object {
        // StageMotion's rest thresholds are measured in scene pixels, not normalized opacity.
        private const val CHROME_EXTENT = 100.0
    }
}
