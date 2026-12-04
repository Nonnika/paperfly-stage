package cn.paperfly.workbench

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
        val dt = maxOf(0.0, minOf(.05, seconds))
        val omega = 26.0
        val error = value - target
        val temp = (velocity + omega * error) * dt
        val decay = exp(-omega * dt)
        value = target + (error + temp) * decay
        velocity = (velocity - omega * temp) * decay
        if (abs(value - target) < .2 && abs(velocity) < 3) {
            value = target
            velocity = 0.0
            return false
        }
        return true
    }
}
