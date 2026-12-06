package cn.paperfly.workbench.stage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.TextureView
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One in-memory frame, captured before hiding a task can clear its real display buffer. */
internal class RailFramePreview private constructor(
    texture: TextureView,
    private val image: Bitmap,
    private val source: Rect,
    private val contentWidth: Int,
    private val contentHeight: Int,
) : View(texture.context) {
    private val destination = RectF()
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun onDraw(canvas: Canvas) {
        val scale = min(width.toFloat() / contentWidth, height.toFloat() / contentHeight)
        val left = (width - contentWidth * scale) / 2f
        val top = (height - contentHeight * scale) / 2f
        destination.set(left, top, width - left, height - top)
        canvas.drawBitmap(image, source, destination, imagePaint)
    }

    companion object {
        private const val MAX_BUFFER_EDGE = 512

        @JvmStatic
        fun capture(texture: TextureView, canvasWidth: Int, canvasHeight: Int): RailFramePreview? {
            val width = texture.width
            val height = texture.height
            if (!texture.isAvailable || width <= 0 || height <= 0) return null

            val scale = min(1f, MAX_BUFFER_EDGE.toFloat() / max(width, height))
            val image = try {
                texture.getBitmap(
                    max(1, (width * scale).roundToInt()),
                    max(1, (height * scale).roundToInt()),
                )
            } catch (unavailable: IllegalStateException) {
                return null
            } ?: return null

            // Stable canvases use the upper-left part of a square TextureView.
            val contentWidth = min(width, canvasWidth)
            val contentHeight = min(height, canvasHeight)
            val right = max(1, (image.width * contentWidth / width.toFloat()).roundToInt())
            val bottom = max(1, (image.height * contentHeight / height.toFloat()).roundToInt())
            if (Color.alpha(image.getPixel(right / 2, bottom / 2)) == 0) {
                // TextureView can return the unchanged transparent bitmap on a failed readback.
                image.recycle()
                return null
            }
            return RailFramePreview(
                texture, image, Rect(0, 0, right, bottom), contentWidth, contentHeight,
            ).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        }
    }
}
