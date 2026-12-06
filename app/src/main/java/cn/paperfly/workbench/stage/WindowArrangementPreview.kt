package cn.paperfly.workbench.stage

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.min

internal class WindowArrangementPreview(private val freeform: Boolean) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pane = RectF()

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        val unit = min(bounds.width() / 120f, bounds.height() / 68f)
        val save = canvas.save()
        canvas.translate(bounds.exactCenterX() - 60 * unit, bounds.exactCenterY() - 34 * unit)
        canvas.scale(unit, unit)
        if (freeform) {
            pane(canvas, 42f, 4f, 112f, 48f, 0xffe2e8f0.toInt(), 0xffcbd5e1.toInt())
            pane(canvas, 23f, 13f, 96f, 59f, 0xffdbeafe.toInt(), 0xff93c5fd.toInt())
            pane(canvas, 4f, 25f, 78f, 66f, 0xff93c5fd.toInt(), 0xff2563eb.toInt())
        } else {
            pane(canvas, 4f, 5f, 56f, 63f, 0xffdbeafe.toInt(), 0xff2563eb.toInt())
            pane(canvas, 64f, 5f, 116f, 63f, 0xffe2e8f0.toInt(), 0xffcbd5e1.toInt())
        }
        canvas.restoreToCount(save)
    }

    private fun pane(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, color: Int, stroke: Int) {
        pane.set(left, top, right, bottom)
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawRoundRect(pane, 6f, 6f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f
        paint.color = stroke
        canvas.drawRoundRect(pane, 6f, 6f, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(filter: ColorFilter?) {
        paint.colorFilter = filter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
