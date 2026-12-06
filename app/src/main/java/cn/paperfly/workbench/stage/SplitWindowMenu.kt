package cn.paperfly.workbench.stage

import android.app.Activity
import android.content.Context
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi

/** On-demand actions for the two windows adjacent to a divider; no persistent canvas controls. */
internal object SplitWindowMenu {
    class Item(
        @JvmField val name: String,
        @JvmField val position: String,
        @JvmField val icon: Drawable?,
        @JvmField val close: Runnable,
    )

    @JvmStatic
    fun create(activity: Activity, anchor: View, items: List<Item>, layout: Runnable): WorkbenchDialog {
        val dialog = WorkbenchDialog(activity, "分屏操作", "拖动分隔条可调整比例", 320).anchoredTo(anchor)
        val c = dialog.context
        for (item in items) {
            val row = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL }
            row.setPadding(dp(c, 8), dp(c, 8), dp(c, 4), dp(c, 8))
            val icon = ImageView(c).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            val drawable = item.icon
            if (drawable == null) {
                icon.setImageResource(android.R.drawable.sym_def_app_icon)
            } else {
                val state = drawable.constantState
                icon.setImageDrawable(
                    if (state == null) drawable else state.newDrawable(c.resources).mutate(),
                )
            }
            icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            row.addView(icon, LinearLayout.LayoutParams(dp(c, 32), dp(c, 32)))
            val words = WorkbenchUi.column(c)
            val name = WorkbenchUi.text(c, item.name, 15, WorkbenchUi.INK).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            words.addView(name)
            val position = WorkbenchUi.text(c, item.position, 12, WorkbenchUi.MUTED)
            position.setPadding(0, dp(c, 5), 0, 0)
            words.addView(position)
            val wp = LinearLayout.LayoutParams(0, -2, 1f)
            wp.leftMargin = dp(c, 12)
            wp.rightMargin = dp(c, 8)
            row.addView(words, wp)
            val close = WorkbenchUi.button(c, "关闭", false)
            close.setTextColor(WorkbenchUi.DANGER)
            close.contentDescription = "关闭 " + item.name + " 窗口"
            close.setOnClickListener { dialog.runAfterDismiss(item.close) }
            row.addView(close, LinearLayout.LayoutParams(dp(c, 64), dp(c, 48)))
            dialog.body.addView(row)
        }
        dialog.divider()
        dialog.row(WorkbenchIcon.Kind.SPLIT, "调整分屏布局", null, true, false, layout)
        return dialog
    }

    private fun dp(c: Context, value: Int): Int = WorkbenchUi.dp(c, value.toFloat())
}
