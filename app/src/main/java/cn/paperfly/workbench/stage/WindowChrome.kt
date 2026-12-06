package cn.paperfly.workbench.stage

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import cn.paperfly.workbench.ui.GlassDrawable
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Small Aero glass window controls above the live canvas; never owns or replaces its Surface. */
internal class WindowChrome(context: Context, name: String, private val actions: Actions) : FrameLayout(context) {
    interface Actions {
        fun focus()
        fun close()
        fun drag(event: MotionEvent, resize: Boolean)
    }

    private val caption: LinearLayout
    private val grip: ImageButton
    private val title: TextView
    private var titleDownX = 0f
    private var titleDownY = 0f

    init {
        clipChildren = false
        clipToPadding = false
        caption = LinearLayout(context)
        caption.gravity = Gravity.CENTER_VERTICAL
        caption.background = GlassDrawable.bar(context, 13f)
        WorkbenchUi.applySoftShadow(caption, 6f, 0x52, 0x24)

        val handlePill = View(context)
        handlePill.background = WorkbenchUi.shape(context, 0x330f172a, 2f)
        handlePill.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val pillLp = LinearLayout.LayoutParams(dp(18f), dp(3.5f))
        pillLp.marginStart = dp(10f)
        caption.addView(handlePill, pillLp)

        title = TextView(context).apply {
            text = name
            setTextColor(WorkbenchUi.INK)
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER_VERTICAL
            contentDescription = "移动窗口：$name"
            isFocusable = true
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(8f), 0, dp(6f), 0)
        }
        caption.addView(title, LinearLayout.LayoutParams(0, -1, 1f))
        title.setOnClickListener { actions.focus() }
        title.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    titleDownX = e.rawX
                    titleDownY = e.rawY
                    UiMotion.pressDown(caption, 0.985f)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    UiMotion.pressUp(caption)
                }
            }
            actions.drag(e, false)
            if (e.actionMasked == MotionEvent.ACTION_UP &&
                hypot(e.rawX - titleDownX, e.rawY - titleDownY) <
                ViewConfiguration.get(context).scaledTouchSlop
            ) {
                v.performClick()
            }
            true
        }
        val close: ImageButton = WorkbenchUi.iconButton(context, WorkbenchIcon.Kind.CLOSE, "移出 $name")
        close.setPadding(dp(7f), dp(7f), dp(7f), dp(7f))
        close.background = RippleDrawable(
            ColorStateList.valueOf(0x44ff6e64),
            WorkbenchUi.shape(context, 0, 10f),
            WorkbenchUi.shape(context, 0xffffffff.toInt(), 10f),
        )
        close.setOnClickListener { actions.close() }
        caption.addView(close, LinearLayout.LayoutParams(dp(34f), -1))
        addView(caption, FrameLayout.LayoutParams(-1, dp(28f), Gravity.TOP))

        grip = WorkbenchUi.iconButton(context, WorkbenchIcon.Kind.RESIZE, "调整窗口大小：$name")
        grip.setPadding(dp(7f), dp(7f), dp(7f), dp(7f))
        grip.background = GlassDrawable.bar(context, 11f)
        WorkbenchUi.applySoftShadow(grip, 6f, 0x52, 0x24)
        addView(grip, FrameLayout.LayoutParams(dp(32f), dp(32f), Gravity.BOTTOM or Gravity.RIGHT))
        grip.setOnClickListener { actions.focus() }
        grip.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> UiMotion.pressDown(grip, 0.88f)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> UiMotion.pressUp(grip)
            }
            actions.drag(e, true)
            if (e.actionMasked == MotionEvent.ACTION_UP) v.performClick()
            true
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun name(value: String) {
        title.text = value
        title.contentDescription = "移动窗口：$value"
    }

    fun position(x: Float, y: Float, width: Float, height: Float, z: Float) {
        val p = layoutParams as FrameLayout.LayoutParams
        val w = max(1, width.roundToInt())
        val h = max(dp(60f), height.roundToInt() + dp(28f))
        if (p.width != w || p.height != h) {
            p.width = w
            p.height = h
            layoutParams = p
        }
        translationX = x
        translationY = y - dp(28f)
        translationZ = z
    }

    private fun dp(value: Float): Int = WorkbenchUi.dp(context, value)
}
