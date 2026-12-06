package cn.paperfly.workbench.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.stage.UiMotion
import cn.paperfly.workbench.ui.WorkbenchUi
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Clean Modern Flat mini-stage preview of real saved cards; never captures or starts an application. */
@SuppressLint("ViewConstructor")
internal class HomeWorkspacePreview @JvmOverloads constructor(
    c: Context,
    private val definition: WorkspaceDefinition?,
    private val assets: Map<String, HomeAppAssets.Entry>,
    private val dark: Boolean = false,
) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val iconBounds = RectF()
    private val clipPath = Path()
    private val railCard = Path()
    private var phase = 0f
    private var lastTickMs = 0L
    private var animating = false

    private val ticker = Choreographer.FrameCallback {
        animating = false
        val now = SystemClock.uptimeMillis()
        if (lastTickMs != 0L) {
            val dt = ((now - lastTickMs).coerceIn(0L, 50L)) / 1000f
            phase = (phase + dt * 0.28f) % 1f
        }
        lastTickMs = now
        invalidate()
        scheduleTick()
    }

    init {
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isShown && UiMotion.animatorsEnabled()) scheduleTick()
    }

    override fun onDetachedFromWindow() {
        stopTick()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && isAttachedToWindow && UiMotion.animatorsEnabled()) {
            scheduleTick()
        } else {
            stopTick()
        }
    }

    private fun scheduleTick() {
        if (animating || !isAttachedToWindow || visibility != VISIBLE || !UiMotion.animatorsEnabled()) return
        animating = true
        Choreographer.getInstance().postFrameCallback(ticker)
    }

    private fun stopTick() {
        if (!animating) return
        animating = false
        lastTickMs = 0L
        Choreographer.getInstance().removeFrameCallback(ticker)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val save = canvas.save()
        val scale = min(width / 320f, height / 210f)
        canvas.translate((width - 320 * scale) / 2, (height - 210 * scale) / 2)
        canvas.scale(scale, scale)

        val breath = if (UiMotion.animatorsEnabled()) sin(phase * 2.0 * PI).toFloat() else 0f
        val floatY = breath * 1.4f

        val bezelBg = if (dark) 0xff141821.toInt() else 0xffeef2f7.toInt()
        val bezelStroke = if (dark) 0xff2a303c.toInt() else 0xffdbe2ec.toInt()
        val cardSurface = if (dark) 0xff1f2430.toInt() else 0xffffffff.toInt()
        val cardStroke = if (dark) 0xff323946.toInt() else 0xffd5dde8.toInt()
        val railSurface = if (dark) 0xff242a38.toInt() else 0xfff8fafc.toInt()
        val dockBg = if (dark) 0xf01f2430.toInt() else 0xf2ffffff.toInt()
        val linePrimary = if (dark) 0xff384254.toInt() else 0xffcbd5e1.toInt()
        val lineSecondary = if (dark) 0xff2b3342.toInt() else 0xffe2e8f0.toInt()

        // Flat tablet stage frame
        round(canvas, 6f, 8f, 314f, 202f, 16f, bezelBg)
        strokeRound(canvas, 6.5f, 8.5f, 313.5f, 201.5f, 16f, 1f, bezelStroke)

        val populated = definition != null && definition.cards.isNotEmpty()
        val railCount = if (populated) min(3, definition!!.cards.size - 1) else 2
        for (i in 1..railCount) {
            val top = 24f + (i - 1) * 48 - floatY * (0.4f + i * 0.15f)
            drawPerspectiveRail(canvas, 18f, top, 72f, top + 38, railSurface, cardStroke)
            if (populated) {
                drawCard(canvas, definition!!.cards[i], 36f, top + 20, 18, false)
            } else {
                round(canvas, 26f, top + 14, 44f, top + 30, 5f, linePrimary)
            }
        }

        // Main flat rounded window card
        val cardTop = 16f + floatY
        val cardBottom = 160f + floatY
        round(canvas, 84f, cardTop, 296f, cardBottom, 14f, cardSurface)
        strokeRound(canvas, 84.5f, cardTop + 0.5f, 295.5f, cardBottom - 0.5f, 14f, 1f, cardStroke)

        // Subtle Cobalt header bar indicator
        round(canvas, 176f, cardTop + 8f, 204f, cardTop + 11.5f, 1.75f, WorkbenchUi.ACCENT)

        if (populated) {
            drawCard(canvas, definition!!.cards[0], 190f, cardTop + 66f, 42, true)
        } else {
            round(canvas, 170f, cardTop + 46f, 210f, cardTop + 86f, 11f, WorkbenchUi.ACCENT)
            paint.color = 0xffffffff.toInt()
            paint.strokeWidth = 2.4f
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(190f, cardTop + 57f, 190f, cardTop + 75f, paint)
            canvas.drawLine(181f, cardTop + 66f, 199f, cardTop + 66f, paint)
        }
        round(canvas, 138f, cardTop + 106f, 242f, cardTop + 111f, 2.5f, linePrimary)
        round(canvas, 160f, cardTop + 117f, 220f, cardTop + 121f, 2f, lineSecondary)

        // Flat mini-Dock bar at bottom
        round(canvas, 96f, 172f, 224f, 193f, 10.5f, dockBg)
        strokeRound(canvas, 96.5f, 172.5f, 223.5f, 192.5f, 10.5f, 1f, cardStroke)
        round(canvas, 104f, 177f, 134f, 188f, 5.5f, WorkbenchUi.ACCENT)
        for (i in 0 until 4) {
            round(canvas, 142f + i * 18, 177f, 153f + i * 18, 188f, 4f, linePrimary)
        }
        canvas.restoreToCount(save)
    }

    private fun drawPerspectiveRail(
        canvas: Canvas,
        l: Float,
        t: Float,
        r: Float,
        b: Float,
        fill: Int,
        stroke: Int,
    ) {
        railCard.rewind()
        railCard.moveTo(l, t)
        railCard.lineTo(r, t + 3)
        railCard.lineTo(r, b - 3)
        railCard.lineTo(l, b)
        railCard.close()
        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawPath(railCard, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = stroke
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
            val radius = size * 0.25f
            val entry = assets[app.component]
            if (entry != null && entry.icon != null) {
                iconBounds.set(left, top, left + size, top + size)
                val clipSave = canvas.save()
                clipPath.rewind()
                clipPath.addRoundRect(iconBounds, radius, radius, Path.Direction.CW)
                canvas.clipPath(clipPath)
                canvas.drawBitmap(entry.icon, null, iconBounds, paint)
                canvas.restoreToCount(clipSave)
                if (primary) strokeRound(canvas, left, top, left + size, top + size, radius, 0.8f, 0x1a0f172a)
            } else {
                round(canvas, left, top, left + size, top + size, radius, WorkbenchUi.ACCENT)
            }
        }
        if (card.apps.size > count) {
            paint.textSize = (if (primary) 11 else 9).toFloat()
            paint.color = WorkbenchUi.ACCENT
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
