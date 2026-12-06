package cn.paperfly.workbench.stage

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.animation.PathInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared spring-physics solver, tactile choreography curves, and lifecycle-safe animation helpers.
 * All time-stepped springs are frame-rate independent (60/90/120/144Hz).
 */
internal object UiMotion {
    data class Spec(
        @JvmField val stiffness: Double,
        @JvmField val dampingRatio: Double,
    )

    @JvmField val SNAPPY = Spec(520.0, 0.84)
    @JvmField val BOUNCY = Spec(420.0, 0.72)
    @JvmField val SMOOTH = Spec(320.0, 0.88)
    @JvmField val GENTLE = Spec(220.0, 0.92)

    val EMPHASIZED_DECEL: PathInterpolator by lazy { PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f) }
    val EMPHASIZED_ACCEL: PathInterpolator by lazy { PathInterpolator(0.3f, 0.0f, 0.8f, 0.15f) }
    val SPRING_POP: PathInterpolator by lazy { PathInterpolator(0.18f, 1.18f, 0.32f, 1.0f) }
    val SILK_OUT: PathInterpolator by lazy { PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f) }

    /**
     * Exact analytic damped harmonic oscillator supporting underdamped, critically damped, and overdamped specs.
     * Retargeting preserves current position and velocity for interruption-safe motion.
     */
    class Spring @JvmOverloads constructor(
        initial: Double = 0.0,
        private val spec: Spec = SMOOTH,
        private val restThreshold: Double = 0.01,
    ) {
        @JvmField var value: Double = initial
        @JvmField var velocity: Double = 0.0
        @JvmField var target: Double = initial

        private val omega: Double = sqrt(max(1.0, spec.stiffness))
        private val zeta: Double = max(0.05, spec.dampingRatio)
        private val restVelocity: Double = restThreshold * 8.0

        fun snap(v: Double) {
            value = v
            target = v
            velocity = 0.0
        }

        fun target(v: Double) {
            target = v
        }

        fun impulse(dv: Double) {
            velocity += dv
        }

        fun moving(): Boolean = value != target || velocity != 0.0

        fun step(seconds: Double): Boolean {
            if (value == target && velocity == 0.0) return false
            val dt = max(0.0, min(0.05, seconds))
            if (dt == 0.0) return true

            val error = value - target
            val v0 = velocity
            val nextError: Double
            val nextVelocity: Double

            if (abs(zeta - 1.0) < 1e-4) {
                val temp = (v0 + omega * error) * dt
                val decay = exp(-omega * dt)
                nextError = (error + temp) * decay
                nextVelocity = (v0 - omega * temp) * decay
            } else if (zeta < 1.0) {
                val omegaD = omega * sqrt(1.0 - zeta * zeta)
                val alpha = zeta * omega
                val decay = exp(-alpha * dt)
                val a = error
                val b = (v0 + alpha * error) / omegaD
                val angle = omegaD * dt
                val c = cos(angle)
                val s = sin(angle)
                nextError = decay * (a * c + b * s)
                nextVelocity = decay * ((-alpha * a + omegaD * b) * c + (-alpha * b - omegaD * a) * s)
            } else {
                val s = omega * sqrt(zeta * zeta - 1.0)
                val r1 = -zeta * omega + s
                val r2 = -zeta * omega - s
                val c1 = (v0 - r2 * error) / (2.0 * s)
                val c2 = error - c1
                val e1 = exp(r1 * dt)
                val e2 = exp(r2 * dt)
                nextError = c1 * e1 + c2 * e2
                nextVelocity = c1 * r1 * e1 + c2 * r2 * e2
            }

            value = target + nextError
            velocity = nextVelocity

            if (abs(value - target) < restThreshold && abs(velocity) < restVelocity) {
                value = target
                velocity = 0.0
                return false
            }
            return true
        }
    }

    @JvmStatic
    fun animatorsEnabled(): Boolean = try {
        ValueAnimator.areAnimatorsEnabled()
    } catch (_: Throwable) {
        true
    }

    @SuppressLint("ClickableViewAccessibility")
    @JvmStatic
    @JvmOverloads
    fun attachSpringPress(view: View, pressScale: Float = 0.965f, liftDp: Float = 0f) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val ty = if (liftDp != 0f) -liftDp * v.resources.displayMetrics.density else 0f
                    pressDown(v, pressScale, ty)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> pressUp(v)
            }
            false
        }
    }

    @JvmStatic
    @JvmOverloads
    fun pressDown(view: View, scale: Float = 0.94f, translateY: Float = 0f) {
        view.animate().cancel()
        if (!animatorsEnabled()) {
            view.scaleX = scale
            view.scaleY = scale
            if (translateY != 0f) view.translationY = translateY
            return
        }
        val anim = view.animate()
            .scaleX(scale)
            .scaleY(scale)
            .setDuration(75L)
            .setInterpolator(SILK_OUT)
        if (translateY != 0f) anim.translationY(translateY)
        anim.start()
    }

    @JvmStatic
    fun pressUp(view: View) {
        view.animate().cancel()
        if (!animatorsEnabled()) {
            view.scaleX = 1f
            view.scaleY = 1f
            view.translationY = 0f
            return
        }
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(240L)
            .setInterpolator(SPRING_POP)
            .start()
    }

    @JvmStatic
    @JvmOverloads
    fun enterReveal(
        view: View,
        delayMs: Long = 0L,
        slideYPx: Float = 0f,
        startScale: Float = 0.96f,
        durationMs: Long = 340L,
    ) {
        view.animate().cancel()
        if (!animatorsEnabled()) {
            view.alpha = 1f
            view.translationY = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        view.alpha = 0f
        view.translationY = slideYPx
        view.scaleX = startScale
        view.scaleY = startScale
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(delayMs)
            .setDuration(durationMs)
            .setInterpolator(EMPHASIZED_DECEL)
            .start()
    }

    @JvmStatic
    @JvmOverloads
    fun springPopIn(
        view: View,
        slideYPx: Float = 0f,
        startScale: Float = 0.92f,
        durationMs: Long = 260L,
    ) {
        view.animate().cancel()
        if (!animatorsEnabled()) {
            view.alpha = 1f
            view.translationY = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        view.alpha = 0f
        view.translationY = slideYPx
        view.scaleX = startScale
        view.scaleY = startScale
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(durationMs)
            .setInterpolator(SPRING_POP)
            .start()
    }

    @JvmStatic
    @JvmOverloads
    fun springPopOut(
        view: View,
        slideYPx: Float = 0f,
        endScale: Float = 0.93f,
        durationMs: Long = 140L,
        onEnd: (() -> Unit)? = null,
    ) {
        view.animate().cancel()
        if (!animatorsEnabled()) {
            view.alpha = 0f
            view.scaleX = endScale
            view.scaleY = endScale
            view.translationY = slideYPx
            onEnd?.invoke()
            return
        }
        val anim = view.animate()
            .alpha(0f)
            .scaleX(endScale)
            .scaleY(endScale)
            .translationY(slideYPx)
            .setDuration(durationMs)
            .setInterpolator(EMPHASIZED_ACCEL)
        if (onEnd != null) anim.withEndAction(onEnd)
        anim.start()
    }

    @JvmStatic
    @JvmOverloads
    fun animateBlur(
        targets: List<View>,
        fromRadiusPx: Float,
        toRadiusPx: Float,
        fromScale: Float,
        toScale: Float,
        durationMs: Long,
        interpolator: TimeInterpolator,
        onEnd: (() -> Unit)? = null,
    ): ValueAnimator? {
        if (targets.isEmpty()) {
            onEnd?.invoke()
            return null
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !animatorsEnabled()) {
            for (v in targets) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (toRadiusPx <= 0.25f) {
                        v.setRenderEffect(null)
                    } else {
                        v.setRenderEffect(RenderEffect.createBlurEffect(toRadiusPx, toRadiusPx, Shader.TileMode.CLAMP))
                    }
                }
                v.scaleX = toScale
                v.scaleY = toScale
            }
            onEnd?.invoke()
            return null
        }
        return ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            this.interpolator = interpolator
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                val radius = fromRadiusPx + (toRadiusPx - fromRadiusPx) * f
                val scale = fromScale + (toScale - fromScale) * f
                val effect = if (radius <= 0.25f) {
                    null
                } else {
                    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
                }
                for (v in targets) {
                    v.setRenderEffect(effect)
                    v.scaleX = scale
                    v.scaleY = scale
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && toRadiusPx <= 0.25f) {
                            for (v in targets) v.setRenderEffect(null)
                        }
                        onEnd?.invoke()
                    }
                }
            })
            start()
        }
    }

    @JvmStatic
    fun stopBlur(targets: List<View>) {
        for (v in targets) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                v.setRenderEffect(null)
            }
            v.scaleX = 1f
            v.scaleY = 1f
        }
    }
}
