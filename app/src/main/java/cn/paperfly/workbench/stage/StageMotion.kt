package cn.paperfly.workbench.stage

import kotlin.math.abs
import kotlin.math.exp

/** Analytic critically damped motion. Retargeting retains position and velocity. */
internal class StageMotion(value: Double) {
    @JvmField var value = value
    @JvmField var velocity = 0.0
    @JvmField var target = value

    init {
        snap(value)
    }

    fun snap(value: Double) {
        this.value = value
        target = value
        velocity = 0.0
    }

    fun target(value: Double) {
        target = value
    }

    fun moving(): Boolean = value != target || velocity != 0.0

    fun step(seconds: Double): Boolean {
        if (value == target && velocity == 0.0) return false
        val dt = clampDt(seconds)
        return stepWithDecay(dt, decayFor(dt))
    }

    fun stepWithDecay(clampedDt: Double, decay: Double): Boolean {
        if (value == target && velocity == 0.0) return false
        val error = value - target
        val temp = (velocity + OMEGA * error) * clampedDt
        value = target + (error + temp) * decay
        velocity = (velocity - OMEGA * temp) * decay
        if (abs(value - target) < .2 && abs(velocity) < 3) {
            value = target
            velocity = 0.0
            return false
        }
        return true
    }

    companion object {
        const val OMEGA = 26.0

        fun clampDt(seconds: Double): Double = maxOf(0.0, minOf(.05, seconds))

        fun decayFor(clampedDt: Double): Double = exp(-OMEGA * clampedDt)
    }
}
