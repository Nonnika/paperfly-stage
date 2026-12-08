package cn.paperfly.workbench.stage

import android.app.Activity
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Toast
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.WallpaperBackdrop
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Image decoding stays off the UI/input queue; stale requests cannot replace a newer background. */
internal class WorkspaceBackground : AutoCloseable {
    private val decoder = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0
    private var applied = false
    private var lastWallpaper = false
    private var lastUri = ""
    private var lastStart = 0
    private var lastMiddle = 0
    private var lastEnd = 0
    private val wallpaper = WallpaperBackdrop()

    fun apply(activity: Activity, scene: View, style: WorkspaceStyle) {
        if (applied && lastWallpaper == style.wallpaperBackground && lastUri == style.backgroundUri &&
            lastStart == style.backgroundStart && lastMiddle == style.backgroundMiddle &&
            lastEnd == style.backgroundEnd
        ) {
            return
        }
        applied = true
        lastWallpaper = style.wallpaperBackground
        lastUri = style.backgroundUri
        lastStart = style.backgroundStart
        lastMiddle = style.backgroundMiddle
        lastEnd = style.backgroundEnd
        wallpaper.close()
        val request = ++generation
        val colors = style.backgroundColors()
        scene.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors)
        if (style.wallpaperBackground) {
            wallpaper.apply(activity.window, activity.windowManager, scene)
            applyStatusBarAppearance(activity, isSystemWallpaperLight(activity))
            return
        }
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        applyStatusBarAppearance(activity, isGradientLight(colors))
        if (style.backgroundUri.isEmpty()) return
        decoder.execute {
            try {
                val bitmap = ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(activity.contentResolver, Uri.parse(style.backgroundUri)),
                ) { d, info, _ ->
                    val w = info.size.width
                    val h = info.size.height
                    val factor = min(1f, 2048f / max(w, h))
                    d.setTargetSize(max(1, (w * factor).roundToInt()), max(1, (h * factor).roundToInt()))
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                val lightTop = isTopStripLight(bitmap)
                main.post {
                    if (request != generation || activity.isDestroyed) {
                        bitmap.recycle()
                        return@post
                    }
                    applyStatusBarAppearance(activity, lightTop)
                    scene.background = BitmapFill(bitmap)
                }
            } catch (error: Exception) {
                main.post {
                    if (request == generation && !activity.isDestroyed) {
                        Toast.makeText(activity, "背景图片无法读取，请重新选择", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    override fun close() {
        generation++
        applied = false
        wallpaper.close()
        decoder.shutdown()
    }

    private class BitmapFill(private val bitmap: Bitmap) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        override fun draw(canvas: Canvas) {
            val b = bounds
            val scale = max(b.width() / bitmap.width.toFloat(), b.height() / bitmap.height.toFloat())
            val w = bitmap.width * scale
            val h = bitmap.height * scale
            canvas.drawBitmap(
                bitmap, null,
                RectF(b.centerX() - w / 2, b.centerY() - h / 2, b.centerX() + w / 2, b.centerY() + h / 2),
                paint,
            )
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(filter: ColorFilter?) {
            paint.colorFilter = filter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }

    companion object {
        private const val LIGHT_STATUS_BAR_THRESHOLD = 0.62f

        private fun applyStatusBarAppearance(activity: Activity, lightBackground: Boolean) {
            val controller: WindowInsetsController = activity.window.insetsController ?: return
            controller.setSystemBarsAppearance(
                if (lightBackground) WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS else 0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
            )
        }

        private fun isSystemWallpaperLight(activity: Activity): Boolean = try {
            val colors: WallpaperColors? = WallpaperManager.getInstance(activity)
                .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            if (colors == null) {
                false
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
            } else {
                luminance(colors.primaryColor.toArgb()) > LIGHT_STATUS_BAR_THRESHOLD
            }
        } catch (ignored: Exception) {
            false
        }

        private fun isGradientLight(colors: IntArray?): Boolean {
            if (colors == null || colors.isEmpty()) return false
            var sum = 0f
            val count = min(colors.size, 2)
            for (i in 0 until count) sum += luminance(colors[i])
            return sum / count > LIGHT_STATUS_BAR_THRESHOLD
        }

        private fun isTopStripLight(bitmap: Bitmap): Boolean {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return false
            val stripH = max(1, h / 10)
            val stepX = max(1, w / 16)
            val stepY = max(1, stripH / 4)
            var sum = 0f
            var samples = 0
            var y = 0
            while (y < stripH) {
                var x = 0
                while (x < w) {
                    sum += luminance(bitmap.getPixel(x, y))
                    samples++
                    x += stepX
                }
                y += stepY
            }
            return samples > 0 && sum / samples > LIGHT_STATUS_BAR_THRESHOLD
        }

        private fun luminance(color: Int): Float =
            (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f
    }
}
