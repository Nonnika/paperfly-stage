package cn.paperfly.workbench

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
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
            setPadding(dp(1f), dp(1f), dp(1f), dp(1f))
            background = GradientDrawable().apply {
                setColor(0x2416181d)
                cornerRadius = dp(12f).toFloat()
                setStroke(max(1, dp(.5f)), 0x14ffffff)
            }
            clipToOutline = true
        }
        addView(icon, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        count = TextView(context).apply {
            textSize = 9f
            setTextColor(WorkbenchUi.ON_ACCENT)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(WorkbenchUi.ACCENT)
                cornerRadius = dp(8f).toFloat()
            }
        }
        addView(
            count,
            LayoutParams(dp(16f), dp(16f), Gravity.TOP or Gravity.RIGHT).apply {
                topMargin = -dp(3f)
                rightMargin = -dp(3f)
            },
        )
        elevation = dp(2f).toFloat()
        isFocusable = true
    }

    fun describe(name: String, members: Int) {
        if (this.name == name && this.memberCount == members) return
        this.name = name
        this.memberCount = members
        updateDescription()
        tooltipText = name
        count.visibility = if (members > 1) View.VISIBLE else View.GONE
        if (members > 1) count.text = members.toString()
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
