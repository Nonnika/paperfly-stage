package cn.paperfly.workbench.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.max
import kotlin.math.min

/**
 * Crisp Modern Flat surface drawable with clean solid/translucent porcelain fill
 * and 1dp hairline border. Zero heavy 3D gloss, zero black outer chrome.
 */
internal class GlassDrawable(
    private val radiusPx: Float,
    private val density: Float,
    private val fillColor: Int,
    private val borderColor: Int,
    private val strokeDp: Float = 1f,
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = borderColor
    }
    private val rect = RectF()
    private val borderRect = RectF()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        if (bounds.isEmpty) return
        val stroke = max(1f, strokeDp * density)
        borderPaint.strokeWidth = stroke
        rect.set(bounds)
        val half = stroke * 0.5f
        borderRect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half)
    }

    override fun draw(canvas: Canvas) {
        if (rect.width() <= 0f || rect.height() <= 0f) return
        val r = min(radiusPx, min(rect.width(), rect.height()) * 0.5f)
        if (fillColor ushr 24 != 0) {
            canvas.drawRoundRect(rect, r, r, fillPaint)
        }
        if (borderColor ushr 24 != 0) {
            val br = max(0f, r - borderPaint.strokeWidth * 0.5f)
            canvas.drawRoundRect(borderRect, br, br, borderPaint)
        }
    }

    override fun getOutline(outline: Outline) {
        if (bounds.isEmpty) return
        val r = min(radiusPx, min(bounds.width(), bounds.height()) * 0.5f)
        outline.setRoundRect(bounds, r)
        outline.alpha = 1f
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = (((fillColor ushr 24) / 255f) * alpha).toInt()
        borderPaint.alpha = (((borderColor ushr 24) / 255f) * alpha).toInt()
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        borderPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        @JvmStatic
        fun bar(c: Context, radiusDp: Float): GlassDrawable {
            val d = c.resources.displayMetrics.density
            return GlassDrawable(radiusDp * d, d, 0xeef8fafc.toInt(), 0x220f172a, 1f)
        }

        @JvmStatic
        fun dockFrosted(c: Context, radiusDp: Float): GlassDrawable {
            val d = c.resources.displayMetrics.density
            return GlassDrawable(radiusDp * d, d, 0x8ef8fafc.toInt(), 0x300f172a, 1f)
        }

        @JvmStatic
        @JvmOverloads
        fun panel(c: Context, radiusDp: Float, frosted: Boolean = false): GlassDrawable {
            val d = c.resources.displayMetrics.density
            val fill = if (frosted) 0xdff8fafc.toInt() else 0xfaf8fafc.toInt()
            val border = if (frosted) 0x240f172a else 0x220f172a
            return GlassDrawable(radiusDp * d, d, fill, border, 1f)
        }

        @JvmStatic
        @JvmOverloads
        fun card(c: Context, radiusDp: Float, selected: Boolean = false): GlassDrawable {
            val d = c.resources.displayMetrics.density
            val fill = if (selected) 0x162563eb else 0xfff1f5f9.toInt()
            val border = if (selected) 0x662563eb else 0x1a0f172a
            return GlassDrawable(radiusDp * d, d, fill, border, if (selected) 1.25f else 1f)
        }

        @JvmStatic
        fun pill(c: Context, radiusDp: Float): GlassDrawable {
            val d = c.resources.displayMetrics.density
            return GlassDrawable(radiusDp * d, d, 0xf0f8fafc.toInt(), 0x220f172a, 1f)
        }

        @JvmStatic
        fun well(c: Context, radiusDp: Float, focused: Boolean): GlassDrawable {
            val d = c.resources.displayMetrics.density
            val fill = if (focused) 0xffffffff.toInt() else 0xffeef2f6.toInt()
            val border = if (focused) 0xff2563eb.toInt() else 0x1c0f172a
            return GlassDrawable(radiusDp * d, d, fill, border, if (focused) 1.5f else 1f)
        }
    }
}

/**
 * Pure hairline flat border drawable for live Surface containers (zero interior fill).
 */
internal class SpecularRimDrawable(
    private val density: Float,
    private var radiusPx: Float,
) : Drawable() {
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1f, 1f * density)
        color = 0x2a0f172a
    }
    private val rimRect = RectF()
    private var intensity = 1f

    fun setCornerRadiusPx(px: Float) {
        if (radiusPx == px) return
        radiusPx = px
        invalidateSelf()
    }

    fun setIntensity(alphaFraction: Float) {
        val clamped = alphaFraction.coerceIn(0f, 1f)
        if (intensity == clamped) return
        intensity = clamped
        rimPaint.alpha = (0x2a * clamped).toInt()
        invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        if (bounds.isEmpty) return
        val inset = rimPaint.strokeWidth * 0.5f
        rimRect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
    }

    override fun draw(canvas: Canvas) {
        if (intensity <= 0.01f || radiusPx <= 0.5f || rimRect.width() <= 0f || rimRect.height() <= 0f) return
        val r = min(radiusPx, min(rimRect.width(), rimRect.height()) * 0.5f)
        canvas.drawRoundRect(rimRect, r, r, rimPaint)
    }

    override fun setAlpha(alpha: Int) {
        rimPaint.alpha = ((0x2a / 255f) * alpha * intensity).toInt()
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        rimPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Crisp Modern Flat Cobalt primary surface for primary CTAs and active command toggles.
 */
internal class LuminousAccentDrawable(
    private val radiusPx: Float,
    private val density: Float,
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = WorkbenchUi.ACCENT
    }
    private val rect = RectF()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        if (!bounds.isEmpty) rect.set(bounds)
    }

    override fun draw(canvas: Canvas) {
        if (rect.width() <= 0f || rect.height() <= 0f) return
        val r = min(radiusPx, min(rect.width(), rect.height()) * 0.5f)
        canvas.drawRoundRect(rect, r, r, fillPaint)
    }

    override fun getOutline(outline: Outline) {
        if (bounds.isEmpty) return
        val r = min(radiusPx, min(bounds.width(), bounds.height()) * 0.5f)
        outline.setRoundRect(bounds, r)
        outline.alpha = 1f
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
