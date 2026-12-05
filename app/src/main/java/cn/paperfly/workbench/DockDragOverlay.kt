package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Native-style floating drag card and smoothly morphing drop-target overlay for Dock drag-to-split. */
@SuppressLint("ViewConstructor")
internal class DockDragOverlay(context: Context) : FrameLayout(context) {
    private val card: FrameLayout
    private val cardIcon: ImageView
    private val cardBg: GradientDrawable
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val addFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgeRimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val currentRect = RectF()
    private val targetRect = RectF()
    private val addRect = RectF()
    private val decel = DecelerateInterpolator(1.6f)

    private var active = false
    private var animatingFrame = false
    private var hasTarget = false
    private var hasAdd = false
    private var originX = 0f
    private var originY = 0f
    private var lastX = 0f
    private var velocityTilt = 0f
    private var highlightAlpha = 0f
    private var targetAlpha = 0f
    private var cornerRadiusDp = 12f
    private var dropLabel: String? = null

    private val frameTicker = object : Runnable {
        override fun run() {
            animatingFrame = false
            var more = false
            if (hasTarget) {
                if (highlightAlpha < 0.02f) {
                    val inset = dp(10f)
                    currentRect.set(
                        targetRect.left + inset, targetRect.top + inset,
                        targetRect.right - inset, targetRect.bottom - inset,
                    )
                }
                val lerp = 0.28f
                currentRect.left += (targetRect.left - currentRect.left) * lerp
                currentRect.top += (targetRect.top - currentRect.top) * lerp
                currentRect.right += (targetRect.right - currentRect.right) * lerp
                currentRect.bottom += (targetRect.bottom - currentRect.bottom) * lerp
                if (abs(targetRect.left - currentRect.left) > 0.6f ||
                    abs(targetRect.top - currentRect.top) > 0.6f ||
                    abs(targetRect.right - currentRect.right) > 0.6f ||
                    abs(targetRect.bottom - currentRect.bottom) > 0.6f
                ) {
                    more = true
                } else {
                    currentRect.set(targetRect)
                }
            }
            val alphaDiff = targetAlpha - highlightAlpha
            if (abs(alphaDiff) > 0.015f) {
                highlightAlpha += alphaDiff * 0.26f
                more = true
            } else {
                highlightAlpha = targetAlpha
            }
            if (active && abs(velocityTilt) > 0.15f) {
                velocityTilt *= 0.80f
                card.rotation = velocityTilt
                more = true
            } else if (active && velocityTilt != 0f) {
                velocityTilt = 0f
                card.rotation = 0f
            }
            invalidate()
            if (more) {
                animatingFrame = true
                postOnAnimation(this)
            } else if (!active && highlightAlpha <= 0.01f && !hasAdd && card.visibility != VISIBLE) {
                visibility = GONE
            }
        }
    }

    init {
        setWillNotDraw(false)
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        visibility = GONE

        val d = context.resources.displayMetrics.density
        fillPaint.style = Paint.Style.FILL
        fillPaint.color = 0x22f2f4f7
        strokePaint.style = Paint.Style.STROKE
        strokePaint.color = WorkbenchUi.ACCENT
        strokePaint.strokeWidth = 2.2f * d
        addFillPaint.style = Paint.Style.FILL
        addFillPaint.color = 0x18f2f4f7
        badgeBgPaint.style = Paint.Style.FILL
        badgeBgPaint.color = 0xe614171c.toInt()
        badgeRimPaint.style = Paint.Style.STROKE
        badgeRimPaint.color = 0x40ffffff
        badgeRimPaint.strokeWidth = 1f * d
        badgeTextPaint.color = WorkbenchUi.INK
        badgeTextPaint.textAlign = Paint.Align.CENTER
        badgeTextPaint.textSize = 13f * d
        badgeTextPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

        card = FrameLayout(context)
        cardBg = GradientDrawable().apply {
            setColor(0xeb1d2128.toInt())
            cornerRadius = dp(18f)
            setStroke(max(1, (1.2f * d).roundToInt()), 0x58ffffff)
        }
        card.background = cardBg
        card.elevation = dp(18f)
        card.clipToOutline = true
        card.visibility = GONE

        cardIcon = ImageView(context)
        cardIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        val iconPx = dp(ICON_SIZE_DP).roundToInt()
        card.addView(cardIcon, LayoutParams(iconPx, iconPx, Gravity.CENTER))
        val cardPx = dp(CARD_SIZE_DP).roundToInt()
        addView(card, LayoutParams(cardPx, cardPx))
    }

    fun isActive(): Boolean = active

    fun begin(icon: Drawable?, anchorX: Float, anchorY: Float, sceneX: Float, sceneY: Float, radiusDp: Float) {
        removeCallbacks(frameTicker)
        animatingFrame = false
        card.animate().cancel()
        active = true
        cornerRadiusDp = radiusDp
        originX = anchorX
        originY = anchorY
        lastX = sceneX
        velocityTilt = 0f
        hasTarget = false
        hasAdd = false
        dropLabel = null
        highlightAlpha = 0f
        targetAlpha = 0f

        StageDock.bindIcon(cardIcon, icon)
        val half = dp(CARD_SIZE_DP) / 2f
        card.translationX = anchorX - half
        card.translationY = anchorY - half
        card.scaleX = 0.82f
        card.scaleY = 0.82f
        card.alpha = 0.95f
        card.rotation = 0f
        cardBg.setStroke(max(1, dp(1.2f).roundToInt()), 0x58ffffff)
        card.visibility = VISIBLE
        visibility = VISIBLE

        card.animate()
            .translationX(sceneX - half)
            .translationY(sceneY - half - dp(LIFT_Y_DP))
            .scaleX(1.08f).scaleY(1.08f).alpha(1f)
            .setDuration(130).setInterpolator(decel).start()
        invalidate()
    }

    fun move(sceneX: Float, sceneY: Float) {
        if (!active) return
        val half = dp(CARD_SIZE_DP) / 2f
        card.animate().cancel()
        card.translationX = sceneX - half
        card.translationY = sceneY - half - dp(LIFT_Y_DP)
        val dx = sceneX - lastX
        lastX = sceneX
        velocityTilt = max(-7f, min(7f, velocityTilt * 0.65f + dx * 0.22f))
        card.rotation = velocityTilt
        scheduleFrame()
    }

    fun setDropTarget(bounds: StageLayout.Bounds?, label: String?) {
        if (!active) return
        val nextHasTarget = bounds != null
        if (nextHasTarget) {
            targetRect.set(bounds!!.left, bounds.top, bounds.right, bounds.bottom)
            dropLabel = label
        }
        if (nextHasTarget != hasTarget) {
            hasTarget = nextHasTarget
            targetAlpha = if (hasTarget) 1f else 0f
            val targetScale = if (hasTarget) 0.96f else 1.08f
            cardBg.setStroke(max(1, dp(1.4f).roundToInt()), if (hasTarget) 0xb8ffffff.toInt() else 0x58ffffff)
            card.animate().scaleX(targetScale).scaleY(targetScale).setDuration(120).setInterpolator(decel).start()
        } else if (hasTarget) {
            dropLabel = label
        }
        scheduleFrame()
    }

    fun setAddTarget(bounds: StageLayout.Bounds?) {
        if (!active) return
        if (bounds == null) {
            if (hasAdd) {
                hasAdd = false
                invalidate()
            }
            return
        }
        hasAdd = true
        addRect.set(bounds.left, bounds.top, bounds.right, bounds.bottom)
        invalidate()
    }

    fun commitTo(target: StageLayout.Bounds?) {
        if (!active) return
        active = false
        hasTarget = false
        hasAdd = false
        targetAlpha = 0f
        scheduleFrame()

        val half = dp(CARD_SIZE_DP) / 2f
        val endX = if (target != null) (target.left + target.right) / 2f - half else card.translationX
        val endY = if (target != null) (target.top + target.bottom) / 2f - half else card.translationY
        card.animate().cancel()
        card.animate()
            .translationX(endX).translationY(endY)
            .scaleX(1.32f).scaleY(1.32f).rotation(0f).alpha(0f)
            .setDuration(175).setInterpolator(decel)
            .withEndAction {
                if (!active) {
                    card.visibility = GONE
                    if (highlightAlpha <= 0.01f) visibility = GONE
                }
            }.start()
    }

    fun cancelBack() {
        if (!active) return
        active = false
        hasTarget = false
        hasAdd = false
        targetAlpha = 0f
        scheduleFrame()

        val half = dp(CARD_SIZE_DP) / 2f
        card.animate().cancel()
        card.animate()
            .translationX(originX - half).translationY(originY - half)
            .scaleX(0.76f).scaleY(0.76f).rotation(0f).alpha(0f)
            .setDuration(180).setInterpolator(decel)
            .withEndAction {
                if (!active) {
                    card.visibility = GONE
                    if (highlightAlpha <= 0.01f) visibility = GONE
                }
            }.start()
    }

    fun clearImmediate() {
        removeCallbacks(frameTicker)
        animatingFrame = false
        card.animate().cancel()
        active = false
        hasTarget = false
        hasAdd = false
        highlightAlpha = 0f
        targetAlpha = 0f
        dropLabel = null
        card.visibility = GONE
        visibility = GONE
    }

    override fun onDraw(canvas: Canvas) {
        if (hasAdd && active) {
            val r = dp(14f)
            canvas.drawRoundRect(addRect, r, r, addFillPaint)
            strokePaint.alpha = 155
            canvas.drawRoundRect(addRect, r, r, strokePaint)
            drawPillBadge(canvas, "添加新格", addRect.centerX(), addRect.centerY(), addRect.width() - dp(12f), 1f)
        }
        if (highlightAlpha > 0.01f && currentRect.width() > 2f && currentRect.height() > 2f) {
            val inset = dp(1.5f)
            val r = dp(cornerRadiusDp)
            fillPaint.alpha = (0x26 * highlightAlpha).roundToInt()
            strokePaint.alpha = (0xee * highlightAlpha).roundToInt()
            canvas.drawRoundRect(
                currentRect.left + inset, currentRect.top + inset,
                currentRect.right - inset, currentRect.bottom - inset, r, r, fillPaint,
            )
            canvas.drawRoundRect(
                currentRect.left + inset, currentRect.top + inset,
                currentRect.right - inset, currentRect.bottom - inset, r, r, strokePaint,
            )
            val label = dropLabel
            if (!label.isNullOrEmpty()) {
                drawPillBadge(
                    canvas, label, currentRect.centerX(), currentRect.centerY(),
                    max(dp(80f), currentRect.width() - dp(28f)), highlightAlpha,
                )
            }
        }
    }

    private fun drawPillBadge(canvas: Canvas, text: String, cx: Float, cy: Float, maxWidth: Float, alpha: Float) {
        val h = dp(34f)
        val pad = dp(16f)
        val ellipsized = TextUtils.ellipsize(
            text, badgeTextPaint, max(dp(40f), maxWidth - pad * 2), TextUtils.TruncateAt.END,
        ).toString()
        val w = min(maxWidth, badgeTextPaint.measureText(ellipsized) + pad * 2)
        val left = cx - w / 2f
        val top = cy - h / 2f
        val r = h / 2f
        badgeBgPaint.alpha = (0xe8 * alpha).roundToInt()
        badgeRimPaint.alpha = (0x4c * alpha).roundToInt()
        badgeTextPaint.alpha = (0xff * alpha).roundToInt()
        canvas.drawRoundRect(left, top, left + w, top + h, r, r, badgeBgPaint)
        canvas.drawRoundRect(left, top, left + w, top + h, r, r, badgeRimPaint)
        val fm = badgeTextPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(ellipsized, cx, baseline, badgeTextPaint)
    }

    private fun scheduleFrame() {
        if (!animatingFrame) {
            animatingFrame = true
            postOnAnimation(frameTicker)
        }
    }

    private fun dp(n: Float): Float = n * resources.displayMetrics.density

    private companion object {
        private const val CARD_SIZE_DP = 64f
        private const val ICON_SIZE_DP = 42f
        private const val LIFT_Y_DP = 32f
    }
}
