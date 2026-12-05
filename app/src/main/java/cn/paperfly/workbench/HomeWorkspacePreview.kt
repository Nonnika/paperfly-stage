package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import kotlin.math.min

/** A static, symbolic Aero Stage preview of real saved cards; never captures or starts an application. */
@SuppressLint("ViewConstructor")
internal class HomeWorkspacePreview(
    c: Context,
    private val definition: WorkspaceDefinition?,
    private val assets: Map<String, HomeAppAssets.Entry>,
) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glow = RadialGradient(
        210f, 96f, 165f, intArrayOf(0x28ffffff, 0x00ffffff), null, Shader.TileMode.CLAMP,
    )
    private val iconBounds = RectF()
    private val railCard = Path()

    init {
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val save = canvas.save()
        val scale = min(width / 320f, height / 210f)
        canvas.translate((width - 320 * scale) / 2, (height - 210 * scale) / 2)
        canvas.scale(scale, scale)
        // Subtle stage container frame with ambient blue glow
        round(canvas, 6f, 8f, 314f, 202f, 18f, 0x420b121c)
        strokeRound(canvas, 6f, 8f, 314f, 202f, 18f, 1f, 0x28ffffff)
        paint.shader = glow
        canvas.drawRoundRect(6f, 8f, 314f, 202f, 18f, 18f, paint)
        paint.shader = null
        val populated = definition != null && definition.cards.isNotEmpty()
        val railCount = if (populated) min(3, definition!!.cards.size - 1) else 2
        for (i in 1..railCount) {
            val top = 24f + (i - 1) * 48
            drawPerspectiveRail(canvas, 18f, top, 72f, top + 38)
            if (populated) drawCard(canvas, definition!!.cards[i], 36f, top + 22, 16, false)
            else round(canvas, 26f, top + 16, 44f, top + 32, 4f, 0x66e6e9ef)
        }
        // Main rounded window card
        round(canvas, 88f, 20f, 300f, 164f, 15f, 0x3005070a)
        round(canvas, 84f, 16f, 296f, 160f, 15f, 0xfff4f5f7.toInt())
        strokeRound(canvas, 84f, 16f, 296f, 160f, 15f, 1f, 0x55ffffff)
        if (populated) {
            drawCard(canvas, definition!!.cards[0], 190f, 82f, 42, true)
        } else {
            round(canvas, 170f, 62f, 210f, 102f, 10f, 0xff22252b.toInt())
            paint.color = 0xfff5f6f8.toInt()
            paint.strokeWidth = 2.4f
            canvas.drawLine(190f, 73f, 190f, 91f, paint)
            canvas.drawLine(181f, 82f, 199f, 82f, paint)
        }
        round(canvas, 136f, 122f, 244f, 127f, 2.5f, 0xffd0d4dc.toInt())
        round(canvas, 158f, 133f, 222f, 137f, 2f, 0xffdfe2e8.toInt())
        // Floating frosted Dock bar at bottom
        round(canvas, 96f, 172f, 224f, 193f, 10.5f, 0xa816181d.toInt())
        strokeRound(canvas, 96f, 172f, 224f, 193f, 10.5f, 1f, 0x34ffffff)
        round(canvas, 104f, 177f, 134f, 188f, 5.5f, 0xfff2f4f7.toInt())
        for (i in 0 until 4) {
            round(canvas, 142f + i * 18, 177f, 153f + i * 18, 188f, 4f, 0x77e6e9ef)
        }
        canvas.restoreToCount(save)
    }

    private fun drawPerspectiveRail(canvas: Canvas, l: Float, t: Float, r: Float, b: Float) {
        railCard.rewind()
        railCard.moveTo(l, t)
        railCard.lineTo(r, t + 3)
        railCard.lineTo(r, b - 3)
        railCard.lineTo(l, b)
        railCard.close()
        paint.style = Paint.Style.FILL
        paint.color = 0x44ffffff
        canvas.drawPath(railCard, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = 0x38ffffff
        canvas.drawPath(railCard, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawCard(canvas: Canvas, card: WorkspaceCard, x: Float, y: Float, size: Int, primary: Boolean) {
        val count = if (primary) min(3, card.apps.size) else 1
        val gap = (size + 10).toFloat()
        for (i in 0 until count) {
            var app: AppTarget = card.apps[i]
            if (!primary) {
                for (member in card.apps) {
                    if (member.id == card.focusedWindowId) {
                        app = member
                        break
                    }
                }
            }
            val left = x - (count - 1) * gap / 2 + i * gap - size / 2f
            val top = y - size / 2f
            val entry = assets[app.component]
            if (entry != null && entry.icon != null) {
                iconBounds.set(left, top, left + size, top + size)
                canvas.drawBitmap(entry.icon, null, iconBounds, paint)
            } else {
                round(canvas, left, top, left + size, top + size, size * .24f, 0xff74b2ff.toInt())
            }
        }
        if (card.apps.size > count) {
            paint.textSize = (if (primary) 11 else 9).toFloat()
            paint.color = if (primary) 0xff2864b8.toInt() else 0xfff5f8fc.toInt()
            canvas.drawText("+" + (card.apps.size - count), x + size * .6f, y + size * .5f, paint)
        }
    }

    private fun round(c: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        c.drawRoundRect(l, t, r, b, radius, radius, paint)
    }

    private fun strokeRound(
        c: Canvas,
        l: Float,
        t: Float,
        r: Float,
        b: Float,
        radius: Float,
        width: Float,
        color: Int,
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        paint.color = color
        c.drawRoundRect(l, t, r, b, radius, radius, paint)
        paint.style = Paint.Style.FILL
    }
}
