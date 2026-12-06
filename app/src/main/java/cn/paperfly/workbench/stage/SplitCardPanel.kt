package cn.paperfly.workbench.stage

import android.app.Activity
import android.widget.LinearLayout
import android.widget.TextView
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.function.BiConsumer
import java.util.function.IntConsumer

/** Group editing presentation; CardSession remains the only source of live group ownership. */
internal object SplitCardPanel {
    class Item(@JvmField val id: Int, @JvmField val name: String)

    @JvmStatic
    fun create(
        activity: Activity,
        card: WorkspaceCard,
        name: String,
        choices: List<Item>,
        split: Runnable,
        merge: IntConsumer,
        apply: BiConsumer<List<Float>, Int>,
    ): WorkbenchDialog {
        val dialog = WorkbenchDialog(activity, "分屏卡片", name + " · " + card.apps.size + " 个应用", 480)
        val c = dialog.context
        val box: LinearLayout = dialog.body
        WorkbenchUi.section(box, "排列方式")
        val axis = WorkbenchUi.Choices(c, arrayOf("自动排列", "左右排列", "上下排列"), card.axis)
        box.addView(axis)

        val weights = ArrayList(card.weights)
        WorkbenchUi.space(box, 20)
        val proportions = WorkbenchUi.text(c, "", 13, WorkbenchUi.ACCENT)
        box.addView(proportions)
        val update = Runnable {
            val values = weights.map { Math.round(it * 100).toString() + "%" }
            proportions.text = android.text.TextUtils.join(" · ", values)
        }
        update.run()
        box.addView(
            WorkbenchUi.text(c, "拖动分隔条，实时调整相邻窗口；轻点分隔条，可单独关闭其中一个应用", 12, WorkbenchUi.MUTED),
        )
        val equal = WorkbenchUi.button(c, "均分所有应用", false)
        equal.setOnClickListener {
            for (i in weights.indices) weights[i] = 1f / weights.size
            update.run()
        }
        box.addView(equal)
        val detach = WorkbenchUi.row(
            c, WorkbenchIcon.Kind.SPLIT, "拆分为独立应用",
            if (card.apps.size > 1) "保留所有应用，分别放回侧栏" else "当前卡片只有一个应用", false, false,
        )
        detach.isEnabled = card.apps.size > 1
        detach.alpha = if (card.apps.size > 1) 1f else .45f
        detach.setOnClickListener { dialog.runAfterDismiss(split) }
        box.addView(detach)
        WorkbenchUi.section(box, "加入当前分屏卡片")
        if (choices.isEmpty()) box.addView(WorkbenchUi.text(c, "先在工作台加入其他应用", 13, WorkbenchUi.MUTED))
        for (item in choices) {
            dialog.row(WorkbenchIcon.Kind.PLUS, item.name, "合并到当前卡片", false, false) {
                merge.accept(item.id)
            }
        }
        dialog.action("完成", false) { dialog.dismiss() }
        dialog.action("应用布局", true) {
            dialog.runAfterDismiss { apply.accept(weights, axis.selected()) }
        }
        return dialog
    }
}
