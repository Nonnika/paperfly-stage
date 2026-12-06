package cn.paperfly.workbench.stage

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import cn.paperfly.workbench.ui.GlassDrawable
import cn.paperfly.workbench.ui.WorkbenchUi
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Native-style floating drag card and spring-driven morphing drop-target overlay for Dock drag-to-split. */
@SuppressLint("ViewConstructor")
internal class DockDragOverlay(context: Context) : FrameLayout(context) {
    private val card: FrameLayout
    private val cardIcon: ImageView
    private val cardGlass: GlassDrawable
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val addFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgeRimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgeRimShader = LinearGradient(
        0f, 0f, 1f, 1f,
        intArrayOf(0x300f172a, 0x1c0f172a, 0x280f172a),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val badgeRimMatrix = Matrix()
    private val badgeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

    private val leftSpring = UiMotion.Spring(0.0, UiMotion.SNAPPY, 0.35)
    private val topSpring = UiMotion.Spring(0.0, UiMotion.SNAPPY, 0.35)
    private val rightSpring = UiMotion.Spring(0.0, UiMotion.SNAPPY, 0.35)
    private val bottomSpring = UiMotion.Spring(0.0, UiMotion.SNAPPY, 0.35)
    private val alphaSpring = UiMotion.Spring(0.0, UiMotion.SNAPPY, 0.005)
    private val tiltSpring = UiMotion.Spring(0.0, UiMotion.BOUNCY, 0.05)

    private val targetRect = RectF()
    private val addRect = RectF()
    private val currentRect = RectF()
    private val badgeRect = RectF()
    private val decel = DecelerateInterpolator(1.6f)

    private var active = false
    private var animatingFrame = false
    private var hasTarget = false
    private var hasAdd = false
    private var originX = 0f
    private var originY = 0f
    private var lastX = 0f
    private var lastFrameNanos = 0L
    private var cornerRadiusDp = 12f
    private var dropLabel: String? = null

    private val frameTicker = object : Runnable {
        override fun run() {
            animatingFrame = false
            val now = System.nanoTime()
            val dt = if (lastFrameNanos == 0L) 1.0 / 60.0 else (now - lastFrameNanos) / 1e9
            lastFrameNanos = now

            var more = false
            if (hasTarget) {
                more = leftSpring.step(dt) or
                    topSpring.step(dt) or
                    rightSpring.step(dt) or
                    bottomSpring.step(dt)
                currentRect.set(
                    leftSpring.value.toFloat(),
                    topSpring.value.toFloat(),
                    rightSpring.value.toFloat(),
                    bottomSpring.value.toFloat(),
                )
            }
            more = alphaSpring.step(dt) or more
            if (active && tiltSpring.moving()) {
                more = tiltSpring.step(dt) or more
                card.rotation = tiltSpring.value.toFloat()
            }
            invalidate()
            if (more) {
                animatingFrame = true
                postOnAnimation(this)
            } else {
                lastFrameNanos = 0L
                if (!active && alphaSpring.value <= 0.01 && !hasAdd && card.visibility != VISIBLE) {
                    visibility = GONE
                }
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
        fillPaint.color = 0x202563eb
        glowStrokePaint.style = Paint.Style.STROKE
        glowStrokePaint.color = 0x382563eb
        glowStrokePaint.strokeWidth = 6f * d
        strokePaint.style = Paint.Style.STROKE
        strokePaint.color = WorkbenchUi.ACCENT
        strokePaint.strokeWidth = 2.2f * d
        addFillPaint.style = Paint.Style.FILL
        addFillPaint.color = 0x162563eb
        badgeBgPaint.style = Paint.Style.FILL
        badgeBgPaint.color = 0xf5ffffff.toInt()
        badgeRimPaint.style = Paint.Style.STROKE
        badgeRimPaint.strokeWidth = 1f * d
        badgeTextPaint.color = WorkbenchUi.INK
        badgeTextPaint.textAlign = Paint.Align.CENTER
        badgeTextPaint.textSize = 13f * d
        badgeTextPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

        card = FrameLayout(context)
        cardGlass = GlassDrawable.pill(context, 18f)
        card.background = cardGlass
        WorkbenchUi.applySoftShadow(card, 22f, 0x80, 0x40)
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
        lastFrameNanos = 0L
        card.animate().cancel()
        active = true
        cornerRadiusDp = radiusDp
        originX = anchorX
        originY = anchorY
        lastX = sceneX
        tiltSpring.snap(0.0)
        hasTarget = false
        hasAdd = false
        dropLabel = null
        alphaSpring.snap(0.0)

        StageDock.bindIcon(cardIcon, icon)
        val half = dp(CARD_SIZE_DP) / 2f
        card.translationX = anchorX - half
        card.translationY = anchorY - half
        card.scaleX = 0.80f
        card.scaleY = 0.80f
        card.alpha = 0.95f
        card.rotation = 0f
        card.visibility = VISIBLE
        visibility = VISIBLE

        if (UiMotion.animatorsEnabled()) {
            card.animate()
                .translationX(sceneX - half)
                .translationY(sceneY - half - dp(LIFT_Y_DP))
                .scaleX(1.10f).scaleY(1.10f).alpha(1f)
                .setDuration(190L).setInterpolator(UiMotion.SPRING_POP).start()
        } else {
            card.translationX = sceneX - half
            card.translationY = sceneY - half - dp(LIFT_Y_DP)
            card.scaleX = 1.10f
            card.scaleY = 1.10f
            card.alpha = 1f
        }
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
        val nextTilt = max(-8.0, min(8.0, tiltSpring.value * 0.55 + dx * 0.25))
        tiltSpring.value = nextTilt
        tiltSpring.target(0.0)
        card.rotation = nextTilt.toFloat()
        scheduleFrame()
    }

    fun setDropTarget(bounds: StageLayout.Bounds?, label: String?) {
        if (!active) return
        val nextHasTarget = bounds != null
        if (nextHasTarget) {
            targetRect.set(bounds!!.left, bounds.top, bounds.right, bounds.bottom)
            dropLabel = label
            if (!hasTarget || alphaSpring.value < 0.05) {
                val inset = dp(12f)
                leftSpring.snap((targetRect.left + inset).toDouble())
                topSpring.snap((targetRect.top + inset).toDouble())
                rightSpring.snap((targetRect.right - inset).toDouble())
                bottomSpring.snap((targetRect.bottom - inset).toDouble())
                currentRect.set(
                    leftSpring.value.toFloat(),
                    topSpring.value.toFloat(),
                    rightSpring.value.toFloat(),
                    bottomSpring.value.toFloat(),
                )
            }
            leftSpring.target(targetRect.left.toDouble())
            topSpring.target(targetRect.top.toDouble())
            rightSpring.target(targetRect.right.toDouble())
            bottomSpring.target(targetRect.bottom.toDouble())
        }
        if (nextHasTarget != hasTarget) {
            hasTarget = nextHasTarget
            alphaSpring.target(if (hasTarget) 1.0 else 0.0)
            val targetScale = if (hasTarget) 0.94f else 1.10f
            if (UiMotion.animatorsEnabled()) {
                card.animate().scaleX(targetScale).scaleY(targetScale)
                    .setDuration(170L).setInterpolator(UiMotion.SPRING_POP).start()
            } else {
                card.scaleX = targetScale
                card.scaleY = targetScale
            }
        } else if (hasTarget) {
            dropLabel = label
        }
        if (!UiMotion.animatorsEnabled() && hasTarget) {
            leftSpring.snap(targetRect.left.toDouble())
            topSpring.snap(targetRect.top.toDouble())
            rightSpring.snap(targetRect.right.toDouble())
            bottomSpring.snap(targetRect.bottom.toDouble())
            alphaSpring.snap(1.0)
            currentRect.set(targetRect)
            invalidate()
            return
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
        alphaSpring.target(0.0)
        scheduleFrame()

        val half = dp(CARD_SIZE_DP) / 2f
        val endX = if (target != null) (target.left + target.right) / 2f - half else card.translationX
        val endY = if (target != null) (target.top + target.bottom) / 2f - half else card.translationY
        card.animate().cancel()
        if (!UiMotion.animatorsEnabled()) {
            card.visibility = GONE
            if (alphaSpring.value <= 0.01) visibility = GONE
            return
        }
        card.animate()
            .translationX(endX).translationY(endY)
            .scaleX(1.36f).scaleY(1.36f).rotation(0f).alpha(0f)
            .setDuration(190L).setInterpolator(UiMotion.EMPHASIZED_DECEL)
            .withEndAction {
                if (!active) {
                    card.visibility = GONE
                    if (alphaSpring.value <= 0.01) visibility = GONE
                }
            }.start()
    }

    fun cancelBack() {
        if (!active) return
        active = false
        hasTarget = false
        hasAdd = false
        alphaSpring.target(0.0)
        scheduleFrame()

        val half = dp(CARD_SIZE_DP) / 2f
        card.animate().cancel()
        if (!UiMotion.animatorsEnabled()) {
            card.visibility = GONE
            if (alphaSpring.value <= 0.01) visibility = GONE
            return
        }
        card.animate()
            .translationX(originX - half).translationY(originY - half)
            .scaleX(0.76f).scaleY(0.76f).rotation(0f).alpha(0f)
            .setDuration(200L).setInterpolator(decel)
            .withEndAction {
                if (!active) {
                    card.visibility = GONE
                    if (alphaSpring.value <= 0.01) visibility = GONE
                }
            }.start()
    }

    fun clearImmediate() {
        removeCallbacks(frameTicker)
        animatingFrame = false
        lastFrameNanos = 0L
        card.animate().cancel()
        active = false
        hasTarget = false
        hasAdd = false
        alphaSpring.snap(0.0)
        tiltSpring.snap(0.0)
        dropLabel = null
        card.visibility = GONE
        visibility = GONE
    }

    override fun onDetachedFromWindow() {
        clearImmediate()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (hasAdd && active) {
            val r = dp(14f)
            canvas.drawRoundRect(addRect, r, r, addFillPaint)
            glowStrokePaint.alpha = 52
            canvas.drawRoundRect(addRect, r, r, glowStrokePaint)
            strokePaint.alpha = 185
            canvas.drawRoundRect(addRect, r, r, strokePaint)
            drawPillBadge(canvas, "添加新格", addRect.centerX(), addRect.centerY(), addRect.width() - dp(12f), 1f)
        }
        val highlightAlpha = alphaSpring.value.toFloat().coerceIn(0f, 1f)
        if (highlightAlpha > 0.01f && currentRect.width() > 2f && currentRect.height() > 2f) {
            val inset = dp(1.5f)
            val r = dp(cornerRadiusDp)
            val l = currentRect.left + inset
            val t = currentRect.top + inset
            val ri = currentRect.right - inset
            val b = currentRect.bottom - inset
            fillPaint.alpha = (0x2a * highlightAlpha).roundToInt()
            glowStrokePaint.alpha = (0x38 * highlightAlpha).roundToInt()
            strokePaint.alpha = (0xf0 * highlightAlpha).roundToInt()
            canvas.drawRoundRect(l, t, ri, b, r, r, fillPaint)
            canvas.drawRoundRect(l, t, ri, b, r, r, glowStrokePaint)
            canvas.drawRoundRect(l, t, ri, b, r, r, strokePaint)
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
        val popScale = 0.90f + 0.10f * alpha
        val h = dp(36f)
        val pad = dp(18f)
        val ellipsized = TextUtils.ellipsize(
            text, badgeTextPaint, max(dp(40f), maxWidth - pad * 2), TextUtils.TruncateAt.END,
        ).toString()
        val w = min(maxWidth, badgeTextPaint.measureText(ellipsized) + pad * 2)
        val left = cx - w / 2f
        val top = cy - h / 2f
        val r = h / 2f
        badgeRect.set(left, top, left + w, top + h)

        val save = canvas.save()
        canvas.scale(popScale, popScale, cx, cy)
        badgeBgPaint.alpha = (0xf0 * alpha).roundToInt()
        badgeRimMatrix.setScale(max(1f, w), max(1f, h))
        badgeRimMatrix.postTranslate(left, top)
        badgeRimShader.setLocalMatrix(badgeRimMatrix)
        badgeRimPaint.shader = badgeRimShader
        badgeRimPaint.alpha = (0xff * alpha).roundToInt()
        badgeTextPaint.alpha = (0xff * alpha).roundToInt()
        canvas.drawRoundRect(badgeRect, r, r, badgeBgPaint)
        canvas.drawRoundRect(badgeRect, r, r, badgeRimPaint)
        val fm = badgeTextPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(ellipsized, cx, baseline, badgeTextPaint)
        canvas.restoreToCount(save)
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
