package cn.paperfly.workbench.stage

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import cn.paperfly.workbench.ui.GlassDrawable
import cn.paperfly.workbench.ui.WorkbenchUi
import kotlin.math.max
import kotlin.math.roundToInt

/** An upright app icon for a preview corner or icon-only card, including a split-member indicator. */
internal class RailAppBadge(context: Context) : FrameLayout(context) {
    @JvmField
    val icon: ImageView
    private val count: TextView
    private var name = ""
    private var memberCount = -1
    private var paused = false

    init {
        clipChildren = false
        icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(2f), dp(2f), dp(2f), dp(2f))
            background = GlassDrawable.card(context, 13f, false)
            clipToOutline = true
        }
        addView(icon, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        count = TextView(context).apply {
            textSize = 9f
            setTextColor(WorkbenchUi.ON_ACCENT)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xfffcfdfe.toInt(), 0xffe4e9f2.toInt()),
            ).apply {
                cornerRadius = dp(8f).toFloat()
                setStroke(max(1, dp(0.75f)), 0x48000000)
            }
        }
        addView(
            count,
            LayoutParams(dp(16f), dp(16f), Gravity.TOP or Gravity.RIGHT).apply {
                topMargin = -dp(3f)
                rightMargin = -dp(3f)
            },
        )
        WorkbenchUi.applySoftShadow(this, 4f, 0x54, 0x28)
        isFocusable = true
    }

    fun describe(name: String, members: Int) {
        if (this.name == name && this.memberCount == members) return
        this.name = name
        this.memberCount = members
        updateDescription()
        tooltipText = name
        val wasVisible = count.visibility == View.VISIBLE
        count.visibility = if (members > 1) View.VISIBLE else View.GONE
        if (members > 1) {
            count.text = members.toString()
            if (!wasVisible && isAttachedToWindow) UiMotion.springPopIn(count, 0f, 0.7f, 180L)
        }
    }

    fun setPausedDescription(value: Boolean) {
        if (paused == value) return
        paused = value
        updateDescription()
    }

    private fun updateDescription() {
        contentDescription = "切换到" + name + if (paused) "，已暂停，点按恢复" else ""
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()
}
