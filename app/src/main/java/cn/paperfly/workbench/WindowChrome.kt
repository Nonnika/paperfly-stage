package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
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
        caption.background = WorkbenchUi.glass(context, 12f)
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
            setPadding(dp(12f), 0, dp(6f), 0)
        }
        caption.addView(title, LinearLayout.LayoutParams(0, -1, 1f))
        title.setOnClickListener { actions.focus() }
        title.setOnTouchListener { v, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                titleDownX = e.rawX
                titleDownY = e.rawY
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
        close.background = WorkbenchUi.touch(context, 0, 10f)
        close.setOnClickListener { actions.close() }
        caption.addView(close, LinearLayout.LayoutParams(dp(34f), -1))
        addView(caption, FrameLayout.LayoutParams(-1, dp(28f), Gravity.TOP))
        grip = WorkbenchUi.iconButton(context, WorkbenchIcon.Kind.RESIZE, "调整窗口大小：$name")
        grip.setPadding(dp(7f), dp(7f), dp(7f), dp(7f))
        grip.background = WorkbenchUi.glass(context, 10f)
        addView(grip, FrameLayout.LayoutParams(dp(32f), dp(32f), Gravity.BOTTOM or Gravity.RIGHT))
        grip.setOnClickListener { actions.focus() }
        grip.setOnTouchListener { v, e ->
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
