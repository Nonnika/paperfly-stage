package cn.paperfly.workbench.stage

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.WorkbenchUi
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/** An inline notice that fits entirely in the unused space beside an app. */
internal class PortraitLayoutHint(context: Context) : LinearLayout(context) {
    private val notice: TextView
    private val primary: Button
    private val secondary: Button
    private var noticeText = 0
    private var acceptAction: Runnable? = null
    private var followAction: Runnable? = null

    init {
        orientation = VERTICAL
        visibility = GONE
        val padding = dp(12)
        setPadding(padding, padding, padding, padding)
        background = WorkbenchUi.panel(context, 16f)
        WorkbenchUi.applySoftShadow(this, 12f, 0x64, 0x30)
        clipToOutline = true

        notice = WorkbenchUi.text(context, "", 13, WorkbenchUi.INK)
        notice.accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        addView(notice, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        primary = WorkbenchUi.button(context, "", true)
        primary.setOnClickListener { acceptAction?.run() }
        addView(primary, actionParams(10))

        secondary = WorkbenchUi.button(context, "", false)
        secondary.setOnClickListener { followAction?.run() }
        addView(secondary, actionParams(6))
    }

    // The scene bounds start at the physical left edge in both layout directions.
    @SuppressLint("RtlHardcoded")
    fun show(
        outer: StageLayout.Bounds,
        content: StageLayout.Bounds?,
        suggestFullscreen: Boolean,
        accept: Runnable,
        follow: Runnable,
    ) {
        if (content == null || content.width() <= 0 || content.height() <= 0 ||
            content.left >= outer.right || content.right <= outer.left
        ) {
            hide()
            return
        }

        val leftSpace = content.left - outer.left
        val rightSpace = outer.right - content.right
        val placeLeft = leftSpace >= rightSpace
        val inset = dp(EDGE_INSET_DP)
        val gapStart = (if (placeLeft) outer.left else content.right).let { ceil(it.toDouble()).toInt() } + inset
        val gapEnd = (if (placeLeft) content.left else outer.right).let { floor(it.toDouble()).toInt() } - inset
        val width = min(dp(MAX_WIDTH_DP), gapEnd - gapStart)
        val position = layoutParams as? FrameLayout.LayoutParams
        if (width < dp(MIN_WIDTH_DP) || position == null) {
            hide()
            return
        }

        setLabels(suggestFullscreen)
        measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        val height = measuredHeight
        val topEdge = ceil(outer.top.toDouble()).toInt() + inset
        val bottomEdge = floor(outer.bottom.toDouble()).toInt() - inset
        if (height > bottomEdge - topEdge) {
            hide()
            return
        }

        val left = gapStart + (gapEnd - gapStart - width) / 2
        val top = topEdge + (bottomEdge - topEdge - height) / 2
        if (position.width != width || position.height != height || position.leftMargin != left ||
            position.topMargin != top || position.gravity != (Gravity.LEFT or Gravity.TOP)
        ) {
            position.gravity = Gravity.LEFT or Gravity.TOP
            position.width = width
            position.height = height
            position.leftMargin = left
            position.topMargin = top
            layoutParams = position
        }
        acceptAction = accept
        followAction = follow
        val wasVisible = visibility == VISIBLE
        visibility = VISIBLE
        if (!wasVisible) {
            UiMotion.springPopIn(this, dp(8).toFloat(), 0.92f, 240L)
        }
    }

    fun hide() {
        acceptAction = null
        followAction = null
        if (visibility != VISIBLE) return
        if (!UiMotion.animatorsEnabled() || !isAttachedToWindow) {
            animate().cancel()
            visibility = GONE
            return
        }
        UiMotion.springPopOut(this, dp(6).toFloat(), 0.94f, 130L) {
            if (acceptAction == null) {
                visibility = GONE
                alpha = 1f
                scaleX = 1f
                scaleY = 1f
                translationY = 0f
            }
        }
    }

    override fun onDetachedFromWindow() {
        animate().cancel()
        super.onDetachedFromWindow()
    }

    private fun setLabels(fullscreen: Boolean) {
        val text = if (fullscreen) R.string.portrait_hint_small else R.string.portrait_hint_narrow
        if (noticeText == text) return
        noticeText = text
        notice.setText(text)
        primary.setText(if (fullscreen) R.string.portrait_hint_fullscreen else R.string.portrait_hint_use_portrait)
        secondary.setText(if (fullscreen) R.string.portrait_hint_dismiss else R.string.portrait_hint_keep_current)
    }

    private fun actionParams(topMarginDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(topMarginDp)
        }

    private fun dp(value: Int): Int = WorkbenchUi.dp(context, value.toFloat())

    private companion object {
        private const val MIN_WIDTH_DP = 150
        private const val MAX_WIDTH_DP = 190
        private const val EDGE_INSET_DP = 8
    }
}
