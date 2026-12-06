package cn.paperfly.workbench.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import kotlin.math.min

/** A shared 24-unit grid with refined optical stroke weight and distinct product icons. */
internal class WorkbenchIcon(private val kind: Kind, color: Int) : Drawable() {
    enum class Kind {
        BACK, MORE, CLOSE, FULLSCREEN, APPS, COLLECTION, APPEARANCE, SPLIT, MEMORY,
        REMOVE, EXIT, PLUS, CHECK, NEXT, SAVE, RENAME, SHORTCUT, TRASH, IMAGE, MENU, SWITCH_MODE, MULTITASK, LAYOUT_GRID,
        FOLDER, SEARCH, SORT, CHEVRON_DOWN, LIVE, DOCK, KEYBOARD, RESIZE,
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        setColor(color)
        strokeWidth = 1.75f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val save = canvas.save()
        val size = min(bounds.width(), bounds.height()).toFloat()
        canvas.translate(bounds.exactCenterX() - size / 2, bounds.exactCenterY() - size / 2)
        canvas.scale(size / 24, size / 24)
        paint.style = Paint.Style.STROKE
        when (kind) {
            Kind.BACK -> line(canvas, 14.5f, 6.5f, 9f, 12f, 14.5f, 17.5f)
            Kind.NEXT -> line(canvas, 9.5f, 6.5f, 15f, 12f, 9.5f, 17.5f)
            Kind.MORE -> {
                paint.style = Paint.Style.FILL
                var x = 6f
                while (x <= 18f) {
                    canvas.drawCircle(x, 12f, 1.6f, paint)
                    x += 6f
                }
            }
            Kind.MENU -> {
                canvas.drawLine(4f, 7f, 20f, 7f, paint)
                canvas.drawLine(4f, 12f, 16.5f, 12f, paint)
                canvas.drawLine(4f, 17f, 20f, 17f, paint)
            }
            Kind.SWITCH_MODE -> {
                line(canvas, 4.5f, 8.5f, 19.5f, 8.5f, 15.5f, 4.5f)
                line(canvas, 19.5f, 15.5f, 4.5f, 15.5f, 8.5f, 19.5f)
            }
            Kind.MULTITASK -> {
                canvas.drawRoundRect(3.5f, 4.5f, 11.2f, 19.5f, 2.2f, 2.2f, paint)
                canvas.drawRoundRect(13.8f, 4.5f, 20.5f, 10.8f, 2.0f, 2.0f, paint)
                canvas.drawRoundRect(13.8f, 13.2f, 20.5f, 19.5f, 2.0f, 2.0f, paint)
            }
            Kind.LAYOUT_GRID -> {
                canvas.drawRoundRect(3.5f, 4.5f, 20.5f, 19.5f, 2.6f, 2.6f, paint)
                canvas.drawLine(3.5f, 11.8f, 20.5f, 11.8f, paint)
                canvas.drawLine(9.5f, 4.5f, 9.5f, 11.8f, paint)
                canvas.drawLine(14.8f, 4.5f, 14.8f, 11.8f, paint)
            }
            Kind.CLOSE -> {
                canvas.drawLine(6.5f, 6.5f, 17.5f, 17.5f, paint)
                canvas.drawLine(17.5f, 6.5f, 6.5f, 17.5f, paint)
            }
            Kind.FULLSCREEN -> {
                line(canvas, 8.5f, 4f, 4.5f, 4f, 4.5f, 8.5f)
                line(canvas, 15.5f, 4f, 19.5f, 4f, 19.5f, 8.5f)
                line(canvas, 4.5f, 15.5f, 4.5f, 19.5f, 8.5f, 19.5f)
                line(canvas, 15.5f, 19.5f, 19.5f, 19.5f, 19.5f, 15.5f)
            }
            Kind.APPS -> {
                var x = 4.5f
                while (x <= 14f) {
                    var y = 4.5f
                    while (y <= 14f) {
                        canvas.drawRoundRect(x, y, x + 6, y + 6, 1.8f, 1.8f, paint)
                        y += 9f
                    }
                    x += 9f
                }
            }
            Kind.LIVE -> line(canvas, 13f, 3.5f, 5.5f, 13f, 12f, 13f, 11f, 20.5f, 18.5f, 11f, 12f, 11f, 13f, 3.5f)
            Kind.DOCK -> {
                canvas.drawRoundRect(3.5f, 14f, 20.5f, 20f, 3f, 3f, paint)
                paint.style = Paint.Style.FILL
                canvas.drawCircle(8f, 17f, 1.2f, paint)
                canvas.drawCircle(12f, 17f, 1.2f, paint)
                canvas.drawCircle(16f, 17f, 1.2f, paint)
                paint.style = Paint.Style.STROKE
                canvas.drawRoundRect(5.5f, 4.5f, 18.5f, 11f, 2f, 2f, paint)
            }
            Kind.KEYBOARD -> {
                canvas.drawRoundRect(3f, 6f, 21f, 18f, 2.8f, 2.8f, paint)
                canvas.drawLine(7.5f, 14.5f, 16.5f, 14.5f, paint)
                paint.style = Paint.Style.FILL
                var x = 7f
                while (x <= 17f) {
                    canvas.drawCircle(x, 10.2f, 1.05f, paint)
                    x += 3.3f
                }
            }
            Kind.RESIZE -> {
                line(canvas, 19f, 11f, 19f, 19f, 11f, 19f)
                canvas.drawLine(18.5f, 18.5f, 12f, 12f, paint)
            }
            Kind.COLLECTION -> {
                canvas.drawRoundRect(3.5f, 7.5f, 16.5f, 20f, 2.5f, 2.5f, paint)
                line(canvas, 7.5f, 4f, 19.5f, 4f, 20.5f, 5f, 20.5f, 16.5f)
            }
            Kind.FOLDER -> line(canvas, 4f, 7f, 9.5f, 7f, 11.5f, 9f, 20f, 9f, 20f, 18.5f, 4f, 18.5f, 4f, 7f)
            Kind.SEARCH -> {
                canvas.drawCircle(10.5f, 10.5f, 6f, paint)
                canvas.drawLine(15f, 15f, 19.5f, 19.5f, paint)
            }
            Kind.SORT -> {
                line(canvas, 4.5f, 7f, 19.5f, 7f)
                line(canvas, 4.5f, 12f, 15f, 12f)
                line(canvas, 4.5f, 17f, 10.5f, 17f)
            }
            Kind.CHEVRON_DOWN -> line(canvas, 6.5f, 9.5f, 12f, 15f, 17.5f, 9.5f)
            Kind.APPEARANCE -> {
                canvas.drawCircle(12f, 12f, 8f, paint)
                paint.style = Paint.Style.FILL
                canvas.drawArc(4f, 4f, 20f, 20f, -90f, 180f, true, paint)
            }
            Kind.SPLIT -> {
                canvas.drawRoundRect(3.5f, 5f, 20.5f, 19f, 2.5f, 2.5f, paint)
                canvas.drawLine(11.5f, 5f, 11.5f, 19f, paint)
            }
            Kind.MEMORY -> {
                canvas.drawRoundRect(6f, 6f, 18f, 18f, 2.2f, 2.2f, paint)
                canvas.drawRoundRect(9.5f, 9.5f, 14.5f, 14.5f, 1f, 1f, paint)
                var x = 8f
                while (x <= 16f) {
                    canvas.drawLine(x, 3f, x, 6f, paint)
                    canvas.drawLine(x, 18f, x, 21f, paint)
                    canvas.drawLine(3f, x, 6f, x, paint)
                    canvas.drawLine(18f, x, 21f, x, paint)
                    x += 4f
                }
            }
            Kind.REMOVE -> {
                canvas.drawRoundRect(4f, 5f, 20f, 19f, 2.5f, 2.5f, paint)
                canvas.drawLine(8f, 12f, 16f, 12f, paint)
            }
            Kind.EXIT -> {
                line(canvas, 10f, 4.5f, 4.5f, 4.5f, 4.5f, 19.5f, 10f, 19.5f)
                canvas.drawLine(10f, 12f, 20.5f, 12f, paint)
                line(canvas, 16.5f, 8f, 20.5f, 12f, 16.5f, 16f)
            }
            Kind.PLUS -> {
                canvas.drawLine(5.5f, 12f, 18.5f, 12f, paint)
                canvas.drawLine(12f, 5.5f, 12f, 18.5f, paint)
            }
            Kind.CHECK -> line(canvas, 5f, 12f, 10f, 17f, 19f, 7f)
            Kind.SAVE -> {
                canvas.drawRoundRect(4f, 4f, 20f, 20f, 2.5f, 2.5f, paint)
                canvas.drawRect(8f, 4f, 16f, 9f, paint)
                canvas.drawRect(8f, 14f, 16f, 20f, paint)
            }
            Kind.RENAME -> {
                line(canvas, 5f, 15f, 16f, 4f, 20f, 8f, 9f, 19f, 4f, 20f, 5f, 15f)
                canvas.drawLine(13f, 7f, 17f, 11f, paint)
            }
            Kind.SHORTCUT -> {
                line(canvas, 13f, 4f, 20f, 4f, 20f, 11f)
                canvas.drawLine(20f, 4f, 10f, 14f, paint)
                line(canvas, 8f, 5f, 4f, 5f, 4f, 20f, 19f, 20f, 19f, 16f)
            }
            Kind.TRASH -> {
                line(canvas, 5f, 7f, 19f, 7f)
                line(canvas, 7f, 7f, 8f, 20f, 16f, 20f, 17f, 7f)
                line(canvas, 9f, 7f, 9f, 4f, 15f, 4f, 15f, 7f)
                canvas.drawLine(11f, 10f, 11f, 16f, paint)
                canvas.drawLine(14f, 10f, 14f, 16f, paint)
            }
            Kind.IMAGE -> {
                canvas.drawRoundRect(3f, 4f, 21f, 20f, 2.5f, 2.5f, paint)
                canvas.drawCircle(8f, 9f, 1.5f, paint)
                line(canvas, 4f, 18f, 10f, 12f, 14f, 16f, 17f, 13f, 20f, 16f)
            }
        }
        canvas.restoreToCount(save)
    }

    private fun line(canvas: Canvas, vararg points: Float) {
        path.rewind()
        path.moveTo(points[0], points[1])
        var i = 2
        while (i < points.size) {
            path.lineTo(points[i], points[i + 1])
            i += 2
        }
        canvas.drawPath(path, paint)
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
