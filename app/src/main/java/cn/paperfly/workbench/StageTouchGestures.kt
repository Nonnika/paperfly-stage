package cn.paperfly.workbench

import android.view.MotionEvent
import java.util.function.BooleanSupplier
import java.util.function.IntConsumer
import java.util.function.Predicate
import kotlin.math.hypot

/** Claims a local four/five-finger stream and cancels the original app before switching. */
internal class StageTouchGestures(
    density: Float,
    private val blocked: BooleanSupplier,
    private val cancelTouches: Runnable,
    private val command: IntConsumer,
) {
    private val gesture = MultitouchGesture(64 * density)
    private val centerOut = FloatArray(3)
    private var owned = false
    private var finished = false

    fun dispatch(event: MotionEvent, downstream: Predicate<MotionEvent>): Boolean {
        val action = event.actionMasked
        val count = event.pointerCount
        if (action == MotionEvent.ACTION_DOWN) {
            owned = false
            finished = false
            gesture.cancel()
        }
        if (blocked.asBoolean && !owned) return downstream.test(event)
        if (blocked.asBoolean) {
            finished = true
            gesture.cancel()
        }
        if (!finished && action == MotionEvent.ACTION_POINTER_DOWN && count in 4..5) {
            if (!owned) {
                val cancel = MotionEvent.obtain(event)
                cancel.action = MotionEvent.ACTION_CANCEL
                downstream.test(cancel)
                cancel.recycle()
                cancelTouches.run()
                owned = true
            }
            val center = center(event)
            gesture.begin(center[0], center[1], center[2])
        }
        if (!owned) return downstream.test(event)
        if (count > 5 || action == MotionEvent.ACTION_CANCEL) {
            finished = true
            gesture.cancel()
        }
        if (!finished && action == MotionEvent.ACTION_POINTER_UP) {
            val center = center(event)
            val intent = gesture.finish(center[0], center[1], center[2])
            finished = true
            if (intent != MultitouchGesture.NONE) command.accept(intent)
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            owned = false
            gesture.cancel()
        }
        return true
    }

    private fun center(event: MotionEvent): FloatArray {
        val n = event.pointerCount
        var x = 0f
        var y = 0f
        for (i in 0 until n) {
            x += event.getX(i)
            y += event.getY(i)
        }
        x /= n
        y /= n
        var radius = 0f
        for (i in 0 until n) radius += hypot(event.getX(i) - x, event.getY(i) - y)
        centerOut[0] = x
        centerOut[1] = y
        centerOut[2] = radius / n
        return centerOut
    }
}
