package cn.paperfly.workbench.stage

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.min

internal class WindowArrangementPreview @JvmOverloads constructor(
    private val freeform: Boolean,
    private val primaryColor: Int = 0xff4555d2.toInt(),
    private val primaryContainerColor: Int = 0xffe0e4ff.toInt(),
    private val secondaryContainerColor: Int = 0xffdbe1ff.toInt(),
    private val surfaceHighColor: Int = 0xffe7e6f2.toInt(),
    private val outlineColor: Int = 0xffc5c5d6.toInt(),
) : Drawable() {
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
            pane(canvas, 42f, 4f, 112f, 48f, surfaceHighColor, outlineColor)
            pane(canvas, 23f, 13f, 96f, 59f, secondaryContainerColor, primaryColor)
            pane(canvas, 4f, 25f, 78f, 66f, primaryContainerColor, primaryColor)
        } else {
            pane(canvas, 4f, 5f, 56f, 63f, primaryContainerColor, primaryColor)
            pane(canvas, 64f, 5f, 116f, 63f, surfaceHighColor, outlineColor)
        }
        canvas.restoreToCount(save)
    }

    private fun pane(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, color: Int, stroke: Int) {
        pane.set(left, top, right, bottom)
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawRoundRect(pane, 8f, 8f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f
        paint.color = stroke
        canvas.drawRoundRect(pane, 8f, 8f, paint)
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
