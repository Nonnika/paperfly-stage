package cn.paperfly.workbench

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.min
import kotlin.math.roundToInt

/** Static app identity while waiting; a single fade reveals the real Surface's first frame. */
internal class StageLoadingView(context: Context, name: String) : View(context) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var name: String = name
    private var status: String = ""
    private var title = ""
    private var icon: Drawable? = null
    private val iconBounds = Rect()
    private var background: Shader? = null
    private var revealing = false
    private var generation = 0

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
        visibility = VISIBLE
        invalidate()
    }

    fun reveal() {
        if (visibility != VISIBLE || revealing) return
        revealing = true
        val expected = ++generation
        animate().alpha(0f).setDuration(200).setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (generation == expected) {
                    visibility = GONE
                    revealing = false
                }
            }.start()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        background = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            0xff1e2127.toInt(), 0xff131519.toInt(), Shader.TileMode.CLAMP,
        )
        paint.typeface = MEDIUM
        paint.textSize = 24 * min(w, h) / 640f
        title = TextUtils.ellipsize(name, paint, w * .8f, TextUtils.TruncateAt.END).toString()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.shader = background
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        val unit = min(width, height) / 640f
        val cx = width / 2f
        val cy = height / 2f
        val size = 88 * unit
        val top = cy - 96 * unit
        val current = icon
        if (current != null) {
            // Drawables without ConstantState may also be used by the rail badge.
            current.copyBounds(iconBounds)
            current.setBounds(
                (cx - size / 2f).roundToInt(), top.roundToInt(),
                (cx + size / 2f).roundToInt(), (top + size).roundToInt(),
            )
            current.draw(canvas)
            current.bounds = iconBounds
        } else {
            paint.color = 0xff52656b.toInt()
            canvas.drawRoundRect(cx - size / 2, top, cx + size / 2, top + size, 22 * unit, 22 * unit, paint)
        }
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = MEDIUM
        paint.textSize = 24 * unit
        paint.color = 0xfff0f4f4.toInt()
        canvas.drawText(title, cx, cy + 37 * unit, paint)
        paint.typeface = REGULAR
        paint.textSize = 16 * unit
        paint.color = 0xffbbcbd0.toInt()
        canvas.drawText(status, cx, cy + 70 * unit, paint)
    }

    override fun onDetachedFromWindow() {
        generation++
        animate().cancel()
        revealing = false
        super.onDetachedFromWindow()
    }

    private companion object {
        private val MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        private val REGULAR = Typeface.create("sans-serif", Typeface.NORMAL)
    }
}
