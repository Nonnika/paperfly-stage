package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.Window
import android.widget.FrameLayout
import android.window.OnBackInvokedDispatcher
import java.util.function.BooleanSupplier
import java.util.function.Consumer
import java.util.function.Predicate
import kotlin.math.ceil
import kotlin.math.floor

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
                indicator.visibility = View.GONE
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
        indicator.visibility = View.GONE
    }

    fun close() {
        cancel()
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
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var y = 0f
        private var progress = 0f

        fun show(y: Float, progress: Float) {
            this.y = y
            this.progress = progress
            visibility = VISIBLE
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val radius = 19 * density
            val x = width - (12 + progress * 26) * density
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(225, 20, 29, 43)
            canvas.drawCircle(x, y, radius, paint)
            paint.color = if (progress >= 1) WorkbenchUi.ACCENT else Color.WHITE
            paint.strokeWidth = 2.5f * density
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(x + 3 * density, y - 6 * density, x - 3 * density, y, paint)
            canvas.drawLine(x - 3 * density, y, x + 3 * density, y + 6 * density, paint)
        }
    }
}
