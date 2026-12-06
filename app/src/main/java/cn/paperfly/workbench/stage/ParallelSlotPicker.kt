package cn.paperfly.workbench.stage

import android.app.Activity
import android.app.Dialog
import android.widget.LinearLayout
import android.widget.TextView
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.function.Consumer

internal object ParallelSlotPicker {
    class Slot(@JvmField val cardId: String, @JvmField val title: String, @JvmField val number: Int)

    @JvmStatic
    fun show(activity: Activity, slots: List<Slot>, select: Consumer<String>, show: Consumer<Dialog>) {
        val dialog = WorkbenchDialog(activity, "选择替换格位", "四个格位都已占用", 440)
        val explanation = WorkbenchUi.text(activity, "新应用将替换所选格位，原应用仍可从 Dock 调回。", 13, WorkbenchUi.MUTED)
        explanation.maxLines = 2
        dialog.body.addView(explanation)
        val rows = WorkbenchUi.column(activity)
        rows.setPadding(0, WorkbenchUi.dp(activity, 8f), 0, 0)
        for (slot in slots) {
            val row = WorkbenchUi.row(
                activity, WorkbenchIcon.Kind.APPS,
                "格位 " + slot.number + " · " + slot.title, "替换这个格位", true, false,
            )
            row.setOnClickListener { dialog.runAfterDismiss { select.accept(slot.cardId) } }
            rows.addView(row)
        }
        dialog.body.addView(rows)
        dialog.action("取消", false) { dialog.dismiss() }
        show.accept(dialog)
    }
}
