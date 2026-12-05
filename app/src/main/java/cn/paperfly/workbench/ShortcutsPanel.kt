package cn.paperfly.workbench

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.util.function.Consumer
import kotlin.math.max

/** Structured touch-gesture and hardware-keyboard shortcuts reference panel with keycap badges. */
internal object ShortcutsPanel {
    @JvmStatic
    fun show(activity: Activity, gesturesEnabled: Boolean, toggleGestures: Runnable, show: Consumer<Dialog>) {
        val dialog = WorkbenchDialog(activity, "手势与快捷键", "触控手势与外接键盘效率操作", 480)
        val c = dialog.context
        val box = dialog.body

        dialog.switchRow(
            WorkbenchIcon.Kind.SHORTCUT, "多指手势",
            "四指或五指横滑切窗、捏合回桌面（仅本次会话生效）", gesturesEnabled, toggleGestures,
        )

        WorkbenchUi.section(box, "触控手势")
        val gestures = groupBox(c)
        gestureRow(c, gestures, "四指 / 五指横滑", "切换相邻应用窗口", true)
        gestureRow(c, gestures, "四指 / 五指捏合", "返回系统桌面", true)
        gestureRow(c, gestures, "Dock 上滑 / 长按拖出", "拖拽分屏或替换指定格位", true)
        gestureRow(c, gestures, "双击分屏分隔条", "恢复 50% 等分比例", false)
        box.addView(gestures)

        WorkbenchUi.section(box, "外接键盘快捷键")
        val keys = groupBox(c)
        shortcutRow(c, keys, "切换到下一个窗口", arrayOf("Alt", "Tab"), true)
        shortcutRow(c, keys, "切换到上一个窗口", arrayOf("Alt", "Shift", "Tab"), true)
        shortcutRow(c, keys, "显示 / 隐藏 Dock 栏", arrayOf("Ctrl", "Alt", "D"), true)
        shortcutRow(c, keys, "添加应用到工作台", arrayOf("Ctrl", "Alt", "N"), false)
        box.addView(keys)

        dialog.action("完成", false) { dialog.dismiss() }
        show.accept(dialog)
    }

    private fun groupBox(c: Context): LinearLayout {
        val group = WorkbenchUi.column(c)
        group.background = WorkbenchUi.groupCard(c, 16f)
        group.setPadding(
            WorkbenchUi.dp(c, 14f), WorkbenchUi.dp(c, 4f),
            WorkbenchUi.dp(c, 14f), WorkbenchUi.dp(c, 4f),
        )
        return group
    }

    private fun gestureRow(c: Context, parent: LinearLayout, gesture: String, effect: String, divider: Boolean) {
        val row = LinearLayout(c)
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = WorkbenchUi.dp(c, 44f)
        row.setPadding(0, WorkbenchUi.dp(c, 6f), 0, WorkbenchUi.dp(c, 6f))
        val title = WorkbenchUi.text(c, gesture, 13, WorkbenchUi.INK)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        row.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        val desc = WorkbenchUi.text(c, effect, 12, WorkbenchUi.MUTED)
        desc.gravity = Gravity.END
        row.addView(desc, LinearLayout.LayoutParams(-2, -2))
        parent.addView(row)
        if (divider) addHairline(c, parent)
    }

    private fun shortcutRow(
        c: Context,
        parent: LinearLayout,
        action: String,
        caps: Array<String>,
        divider: Boolean,
    ) {
        val row = LinearLayout(c)
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = WorkbenchUi.dp(c, 44f)
        row.setPadding(0, WorkbenchUi.dp(c, 6f), 0, WorkbenchUi.dp(c, 6f))
        val title = WorkbenchUi.text(c, action, 13, WorkbenchUi.INK)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        row.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        val capRow = LinearLayout(c)
        capRow.gravity = Gravity.CENTER_VERTICAL
        for (i in caps.indices) {
            if (i > 0) {
                val plus = WorkbenchUi.text(c, "+", 11, WorkbenchUi.MUTED)
                plus.setPadding(WorkbenchUi.dp(c, 4f), 0, WorkbenchUi.dp(c, 4f), 0)
                capRow.addView(plus)
            }
            val cap = WorkbenchUi.text(c, caps[i], 11, WorkbenchUi.ACCENT)
            cap.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            cap.setPadding(
                WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 3f),
                WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 3f),
            )
            val capBg = WorkbenchUi.shape(c, WorkbenchUi.TILE, 7f)
            capBg.setStroke(max(1, WorkbenchUi.dp(c, 1f)), WorkbenchUi.RIM)
            cap.background = capBg
            capRow.addView(cap)
        }
        row.addView(capRow)
        parent.addView(row)
        if (divider) addHairline(c, parent)
    }

    private fun addHairline(c: Context, parent: LinearLayout) {
        val line = View(c)
        line.setBackgroundColor(WorkbenchUi.LINE)
        parent.addView(line, LinearLayout.LayoutParams(-1, max(1, WorkbenchUi.dp(c, .6f))))
    }
}
