package cn.paperfly.workbench.stage

import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import java.util.function.Consumer
import java.util.function.Predicate
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Reserves the middle of the left edge for recovering hidden parallel controls. */
internal class ParallelEdgeGesture(
    private val scene: View,
    private val reveal: Runnable,
    private val preview: Consumer<Float>,
) {
    private val width: Int
    private val height: Int
    private val swipe: EdgeBackGesture
    private val origin = IntArray(2)
    private val exclusion = Rect()
    private var consuming = false

    init {
        val density = scene.resources.displayMetrics.density
        width = (18 * density).roundToInt()
        height = (112 * density).roundToInt()
        swipe = EdgeBackGesture(
            ViewConfiguration.get(scene.context).scaledTouchSlop.toFloat(),
            width.toFloat(), 48 * density,
        )
    }

    fun updateExclusion(enabled: Boolean) {
        val top = max(0, (scene.height - height) / 2)
        val next = if (enabled) {
            Rect(0, top, min(width, scene.width), min(scene.height, top + height))
        } else {
            Rect()
        }
        if (exclusion == next) return
        exclusion.set(next)
        scene.systemGestureExclusionRects = if (next.isEmpty) {
            emptyList()
        } else {
            listOf(next)
        }
    }

    fun dispatch(event: MotionEvent, enabled: Boolean, downstream: Predicate<MotionEvent>): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            cancel()
            if (!enabled || exclusion.isEmpty) return downstream.test(event)
            scene.getLocationOnScreen(origin)
            if (!exclusion.contains(
                    floor(event.rawX - origin[0]).toInt(),
                    floor(event.rawY - origin[1]).toInt(),
                )
            ) {
                return downstream.test(event)
            }
            swipe.begin(mirroredX(event), event.rawY - origin[1], scene.width.toFloat(), scene.height.toFloat(), 0f)
            return downstream.test(event) || swipe.tracking()
        }
        if (!swipe.tracking() && !consuming) return downstream.test(event)
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
            val owned = consuming
            cancel()
            consuming = owned && action != MotionEvent.ACTION_CANCEL
            return owned || downstream.test(event)
        }
        if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            val x = mirroredX(event)
            val y = event.rawY - origin[1]
            swipe.move(x, y)
            if (swipe.claimed() && !consuming) {
                consuming = true
                val cancel = MotionEvent.obtain(event)
                cancel.action = MotionEvent.ACTION_CANCEL
                downstream.test(cancel)
                cancel.recycle()
            }
            if (action == MotionEvent.ACTION_UP) {
                val owned = consuming
                val open = swipe.finish(x, y)
                cancel()
                if (open) reveal.run()
                return owned || downstream.test(event)
            }
            if (consuming) preview.accept(swipe.progress())
        }
        return consuming || downstream.test(event)
    }

    fun cancel() {
        if (consuming) preview.accept(0f)
        consuming = false
        swipe.cancel()
    }

    private fun mirroredX(event: MotionEvent): Float =
        Math.nextDown(scene.width.toFloat()) - (event.rawX - origin[0])
}
