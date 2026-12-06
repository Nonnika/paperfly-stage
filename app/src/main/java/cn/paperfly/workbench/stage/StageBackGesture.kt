package cn.paperfly.workbench.stage

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.Window
import android.widget.FrameLayout
import android.window.OnBackInvokedDispatcher
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.function.BooleanSupplier
import java.util.function.Consumer
import java.util.function.Predicate
import kotlin.math.min

/** Coordinates system back and a narrow right-edge fallback before scaled app/rail input. */
internal class StageBackGesture(
    private val activity: Activity,
    private val scene: FrameLayout,
    private val back: Runnable,
    private val cancelTouches: Runnable,
    private val blocked: BooleanSupplier,
    private val report: Consumer<String>,
) {
    private val gesture: EdgeBackGesture
    private val indicator: Indicator
    private var callback: Any? = null
    private var consuming = false
    private var fallbackCommittedAt = 0L
    private val windowOrigin = IntArray(2)

    init {
        val density = activity.resources.displayMetrics.density
        gesture = EdgeBackGesture(
            ViewConfiguration.get(activity).scaledTouchSlop.toFloat(),
            24 * density, 56 * density,
        )
        indicator = Indicator(activity, density)
        indicator.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        indicator.visibility = View.GONE
        indicator.translationZ = 100 * density
        scene.addView(indicator, FrameLayout.LayoutParams(-1, -1))
        if (Build.VERSION.SDK_INT >= 34) {
            callback = object : android.window.OnBackAnimationCallback {
                override fun onBackStarted(event: android.window.BackEvent) {
                    fallbackCommittedAt = 0
                    cancel()
                    cancelTouches.run()
                    report.accept("SYSTEM_START_" + event.swipeEdge)
                }

                override fun onBackCancelled() {
                    cancel()
                    report.accept("SYSTEM_CANCEL")
                }

                override fun onBackInvoked() {
                    systemBack()
                }
            }
        } else if (Build.VERSION.SDK_INT >= 33) {
            callback = android.window.OnBackInvokedCallback { systemBack() }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                callback as android.window.OnBackInvokedCallback,
            )
        }
    }

    fun dispatch(event: MotionEvent, downstream: Predicate<MotionEvent>): Boolean {
        val action = event.actionMasked
        val decor = activity.window.decorView
        decor.getLocationOnScreen(windowOrigin)
        val x = event.rawX - windowOrigin[0]
        val y = event.rawY - windowOrigin[1]
        if (blocked.asBoolean) {
            cancel()
            return downstream.test(event)
        }
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                consuming = false
                fallbackCommittedAt = 0
                gesture.begin(x, y, decor.width.toFloat(), decor.height.toFloat(), 40 * indicator.density)
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                val owned = consuming
                cancel()
                if (owned) {
                    consuming = action != MotionEvent.ACTION_CANCEL
                    return true
                }
                return downstream.test(event)
            }
            MotionEvent.ACTION_MOVE -> {
                if (gesture.tracking()) {
                    gesture.move(x, y)
                    if (gesture.claimed()) {
                        if (!consuming) {
                            consuming = true
                            cancelChild(event, downstream)
                        }
                        val origin = IntArray(2)
                        scene.getLocationOnScreen(origin)
                        indicator.show(event.rawY - origin[1], gesture.progress())
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                val owned = consuming
                val commit = gesture.finish(x, y)
                consuming = false
                indicator.retract()
                if (commit) {
                    if (!owned) cancelChild(event, downstream)
                    fallbackCommittedAt = SystemClock.uptimeMillis()
                    report.accept("RIGHT_EDGE")
                    back.run()
                }
                if (owned || commit) return true
            }
        }
        if (consuming) return true
        // Empty scene margins still need the remainder of an edge touch stream.
        return downstream.test(event) || gesture.tracking()
    }

    fun systemBack() {
        cancel()
        cancelTouches.run()
        // Some legacy implementations deliver both the released stream and a back key.
        if (fallbackCommittedAt != 0L && SystemClock.uptimeMillis() - fallbackCommittedAt < 250) return
        report.accept("SYSTEM_INVOKE")
        back.run()
    }

    fun watchDialog(dialog: Dialog) {
        cancel()
        cancelTouches.run()
        // Same-window menus use the Activity's existing dispatch and system-back callback.
        if (dialog is WorkbenchDialog && dialog.inHost()) return
        val window: Window = dialog.window!!
        if (window.callback !is GestureWindowCallback) {
            window.callback = GestureWindowCallback(window.callback, this)
        }
        if (Build.VERSION.SDK_INT >= 34) {
            dialog.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                object : android.window.OnBackAnimationCallback {
                    override fun onBackStarted(event: android.window.BackEvent) {
                        cancel()
                        cancelTouches.run()
                    }

                    override fun onBackInvoked() {
                        report.accept("DIALOG_BACK")
                        dialog.onBackPressed()
                    }
                },
            )
        } else if (Build.VERSION.SDK_INT >= 33) {
            dialog.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                android.window.OnBackInvokedCallback {
                    report.accept("DIALOG_BACK")
                    dialog.onBackPressed()
                },
            )
        }
    }

    fun cancel() {
        gesture.cancel()
        consuming = false
        indicator.retract()
    }

    fun close() {
        gesture.cancel()
        consuming = false
        indicator.hideImmediate()
        val active = callback
        if (Build.VERSION.SDK_INT >= 33 && active != null) {
            activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(
                active as android.window.OnBackInvokedCallback,
            )
        }
    }

    private fun cancelChild(event: MotionEvent, downstream: Predicate<MotionEvent>) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        downstream.test(cancel)
        cancel.recycle()
        cancelTouches.run()
    }

    @SuppressLint("ViewConstructor")
    private class Indicator(activity: Activity, @JvmField val density: Float) : View(activity) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val blobFillShader = LinearGradient(
            0f, 0f, 1f, 1f,
            intArrayOf(0xf5ffffff.toInt(), 0xf0f1f5f9.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        private val blobFillMatrix = Matrix()
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
        }
        private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val blobPath = Path()
        private var y = 0f
        private var progress = 0f
        private var armed = false
        private var retractAnimator: ValueAnimator? = null

        fun show(y: Float, progress: Float) {
            retractAnimator?.cancel()
            retractAnimator = null
            this.y = y
            val clamped = progress.coerceIn(0f, 1.35f)
            val nowArmed = clamped >= 1f
            if (nowArmed && !armed) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            armed = nowArmed
            this.progress = clamped
            visibility = VISIBLE
            invalidate()
        }

        fun retract() {
            if (visibility != VISIBLE) return
            armed = false
            retractAnimator?.cancel()
            if (!UiMotion.animatorsEnabled()) {
                hideImmediate()
                return
            }
            retractAnimator = ValueAnimator.ofFloat(progress, 0f).apply {
                duration = 140L
                interpolator = UiMotion.SILK_OUT
                addUpdateListener {
                    progress = it.animatedValue as Float
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        retractAnimator = null
                        visibility = GONE
                    }
                })
                start()
            }
        }

        fun hideImmediate() {
            retractAnimator?.cancel()
            retractAnimator = null
            armed = false
            progress = 0f
            visibility = GONE
        }

        override fun onDetachedFromWindow() {
            hideImmediate()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val p = progress.coerceIn(0f, 1.35f)
            if (p <= 0.01f) return
            val w = width.toFloat()
            val reach = (18f + 22f * min(1.25f, p)) * density
            val spreadY = (54f - 10f * min(1f, p)) * density
            val peakX = w - reach

            // Organic elastic Bezier edge-droplet emerging from the right screen edge
            blobPath.rewind()
            blobPath.moveTo(w, y - spreadY)
            blobPath.cubicTo(
                w, y - spreadY * 0.45f,
                peakX, y - spreadY * 0.40f,
                peakX, y,
            )
            blobPath.cubicTo(
                peakX, y + spreadY * 0.40f,
                w, y + spreadY * 0.45f,
                w, y + spreadY,
            )
            blobPath.close()

            blobFillMatrix.setScale(kotlin.math.max(1f, w - peakX), kotlin.math.max(1f, spreadY * 1.2f))
            blobFillMatrix.postTranslate(peakX, y - spreadY * 0.6f)
            blobFillShader.setLocalMatrix(blobFillMatrix)
            fillPaint.shader = blobFillShader
            canvas.drawPath(blobPath, fillPaint)
            fillPaint.shader = null

            rimPaint.color = if (p >= 1f) 0x662563eb else 0x2c0f172a
            canvas.drawPath(blobPath, rimPaint)

            val arrowAlpha = (min(1f, p * 1.4f) * 255).toInt().coerceIn(0, 255)
            arrowPaint.color = if (p >= 1f) WorkbenchUi.ACCENT else WorkbenchUi.INK
            arrowPaint.alpha = arrowAlpha
            arrowPaint.strokeWidth = (if (p >= 1f) 2.5f else 2.1f) * density
            val arrowScale = 0.72f + 0.34f * min(1.1f, p)
            val cx = w - reach * 0.48f
            val dx = 4.2f * density * arrowScale
            val dy = 6.2f * density * arrowScale
            canvas.drawLine(cx + dx * 0.6f, y - dy, cx - dx * 0.6f, y, arrowPaint)
            canvas.drawLine(cx - dx * 0.6f, y, cx + dx * 0.6f, y + dy, arrowPaint)
        }
    }
}
