package cn.paperfly.workbench.stage

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.Choreographer
import android.view.View
import cn.paperfly.workbench.ui.WorkbenchUi
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Living app identity while waiting; a crisp spatial fade reveals the real Surface's first frame. */
internal class StageLoadingView(context: Context, name: String) : View(context) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var name: String = name
    private var status: String = ""
    private var title = ""
    private var icon: Drawable? = null
    private val iconBounds = Rect()
    private val wellRect = RectF()
    private val clipPath = Path()
    private val shimmerShader = LinearGradient(
        0f, 0f, 1f, 1f,
        intArrayOf(0x002563eb, 0x1c2563eb, 0x002563eb),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val shimmerMatrix = Matrix()
    private var background: Shader? = null
    private var glow: Shader? = null
    private var revealing = false
    private var generation = 0
    private var phase = 0f
    private var lastTickMs = 0L
    private var shimmering = false

    private val ticker = Choreographer.FrameCallback {
        shimmering = false
        val now = SystemClock.uptimeMillis()
        if (lastTickMs != 0L) {
            val dt = ((now - lastTickMs).coerceIn(0L, 50L)) / 1000f
            phase = (phase + dt * 0.55f) % 1f
        }
        lastTickMs = now
        invalidate()
        scheduleShimmer()
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        showStatus("正在打开")
    }

    fun icon(drawable: Drawable) {
        val state = drawable.constantState
        icon = if (state == null) drawable else state.newDrawable(resources).mutate()
        invalidate()
    }

    fun name(value: String) {
        name = value
        onSizeChanged(width, height, width, height)
        contentDescription = "$name，$status"
        invalidate()
    }

    fun showStatus(value: String) {
        generation++
        animate().cancel()
        revealing = false
        status = value
        contentDescription = "$name，$value"
        alpha = 1f
        scaleX = 1f
        scaleY = 1f
        visibility = VISIBLE
        scheduleShimmer()
        invalidate()
    }

    fun reveal() {
        if (visibility != VISIBLE || revealing) return
        revealing = true
        stopShimmer()
        val expected = ++generation
        if (!UiMotion.animatorsEnabled()) {
            visibility = GONE
            revealing = false
            return
        }
        animate()
            .alpha(0f)
            .scaleX(1.04f)
            .scaleY(1.04f)
            .setDuration(240L)
            .setInterpolator(UiMotion.EMPHASIZED_DECEL)
            .withEndAction {
                if (generation == expected) {
                    visibility = GONE
                    scaleX = 1f
                    scaleY = 1f
                    revealing = false
                }
            }.start()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (visibility == VISIBLE && !revealing) scheduleShimmer()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && !revealing && isAttachedToWindow) scheduleShimmer() else stopShimmer()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        background = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(0xfff8fafc.toInt(), 0xfff1f5f9.toInt(), 0xffeef2f6.toInt()),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )
        glow = RadialGradient(
            w * 0.5f, h * 0.44f, min(w, h) * 0.45f,
            intArrayOf(0x182563eb, 0x082563eb, 0x002563eb),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        paint.typeface = MEDIUM
        paint.textSize = 24 * min(w, h) / 640f
        title = TextUtils.ellipsize(name, paint, w * .8f, TextUtils.TruncateAt.END).toString()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.style = Paint.Style.FILL
        paint.shader = background
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = glow
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null

        val unit = min(width, height) / 640f
        if (unit <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val size = 88 * unit
        val top = cy - 98 * unit
        val wellPad = 14 * unit
        val wellRadius = 28 * unit
        wellRect.set(cx - size / 2f - wellPad, top - wellPad, cx + size / 2f + wellPad, top + size + wellPad)

        // Clean Porcelain squircle icon well + diagonal Cobalt shimmer sweep
        paint.color = 0xffffffff.toInt()
        canvas.drawRoundRect(wellRect, wellRadius, wellRadius, paint)
        if (UiMotion.animatorsEnabled()) {
            val shimmerX = wellRect.left - wellRect.width() + phase * wellRect.width() * 3f
            val save = canvas.save()
            clipPath.rewind()
            clipPath.addRoundRect(wellRect, wellRadius, wellRadius, Path.Direction.CW)
            canvas.clipPath(clipPath)
            shimmerMatrix.setScale(
                kotlin.math.max(1f, wellRect.width() * 0.7f),
                kotlin.math.max(1f, wellRect.height()),
            )
            shimmerMatrix.postTranslate(shimmerX, wellRect.top)
            shimmerShader.setLocalMatrix(shimmerMatrix)
            paint.shader = shimmerShader
            canvas.drawRoundRect(wellRect, wellRadius, wellRadius, paint)
            paint.shader = null
            canvas.restoreToCount(save)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * unit
        paint.color = 0xffe2e8f0.toInt()
        canvas.drawRoundRect(wellRect, wellRadius, wellRadius, paint)
        paint.style = Paint.Style.FILL

        val current = icon
        if (current != null) {
            current.copyBounds(iconBounds)
            current.setBounds(
                (cx - size / 2f).toInt(), top.toInt(),
                (cx + size / 2f).toInt(), (top + size).toInt(),
            )
            current.draw(canvas)
            current.bounds = iconBounds
        } else {
            paint.color = 0xffdbeafe.toInt()
            canvas.drawRoundRect(cx - size / 2, top, cx + size / 2, top + size, 22 * unit, 22 * unit, paint)
        }

        paint.textAlign = Paint.Align.CENTER
        paint.typeface = MEDIUM
        paint.textSize = 24 * unit
        paint.color = WorkbenchUi.INK
        canvas.drawText(title, cx, cy + 44 * unit, paint)
        paint.typeface = REGULAR
        paint.textSize = 15 * unit
        paint.color = WorkbenchUi.MUTED
        canvas.drawText(status, cx, cy + 74 * unit, paint)

        // Subtle 3-dot wave pulse below status
        if (UiMotion.animatorsEnabled()) {
            val dotY = cy + 100 * unit
            val spacing = 10 * unit
            for (i in -1..1) {
                val wave = 0.5f + 0.5f * sin((phase * 2.0 * PI) - i * 0.85).toFloat()
                val r = (2.1f + 0.9f * wave) * unit
                paint.color = WorkbenchUi.ACCENT
                paint.alpha = (85 + 150 * wave).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx + i * spacing, dotY, r, paint)
            }
            paint.alpha = 255
        }
    }

    override fun onDetachedFromWindow() {
        generation++
        animate().cancel()
        stopShimmer()
        revealing = false
        super.onDetachedFromWindow()
    }

    private fun scheduleShimmer() {
        if (shimmering || !isAttachedToWindow || visibility != VISIBLE || revealing || !UiMotion.animatorsEnabled()) {
            return
        }
        shimmering = true
        Choreographer.getInstance().postFrameCallback(ticker)
    }

    private fun stopShimmer() {
        if (!shimmering) return
        shimmering = false
        lastTickMs = 0L
        Choreographer.getInstance().removeFrameCallback(ticker)
    }

    private companion object {
        private val MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        private val REGULAR = Typeface.create("sans-serif", Typeface.NORMAL)
    }
}
