package cn.paperfly.workbench.home

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import cn.paperfly.workbench.data.WorkspacePersistence
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.function.Consumer
import kotlin.math.max

/** Saved recipes have explicit save/overwrite actions; opening copies into the current draft. */
internal class WorkspaceManager(
    private val activity: Activity,
    private val current: WorkspaceDefinition,
    private val show: Consumer<Dialog>,
    private val open: Consumer<WorkspaceDefinition>,
) {
    private val store = WorkspacePersistence.get(activity)

    @JvmOverloads
    fun display(onDone: Runnable? = null) {
        store.library({ library: WorkspaceLibrary ->
            if (activity.isFinishing) return@library
            val dialog = WorkbenchDialog(activity, "应用组合", "保存常用的应用列表，下次一键打开", 500)
            val c = dialog.context
            val quickRow = LinearLayout(c)
            quickRow.isBaselineAligned = false
            addQuickCard(
                dialog, quickRow, WorkbenchIcon.Kind.PLUS, "新建应用组合", "自由挑选应用保存",
            ) { ApplicationSetEditor(activity, current.style, show) { display() }.display() }
            addQuickCard(
                dialog, quickRow, WorkbenchIcon.Kind.SAVE, "保存当前组合", WorkspaceLabels.summary(activity, current),
            ) {
                name("保存应用组合", current.name) { value ->
                    store.saveAs(current, value, { toast("组合已保存"); display() }) { toast(it) }
                }
            }
            dialog.body.addView(quickRow)

            WorkbenchUi.section(dialog.body, "已保存组合 · " + library.saved.size)
            if (library.saved.isEmpty()) {
                val emptyCard = WorkbenchUi.column(c)
                emptyCard.background = WorkbenchUi.groupCard(c, 16f)
                emptyCard.setPadding(
                    WorkbenchUi.dp(c, 16f), WorkbenchUi.dp(c, 18f),
                    WorkbenchUi.dp(c, 16f), WorkbenchUi.dp(c, 18f),
                )
                val empty = WorkbenchUi.text(c, "还没有已保存的组合。点击上方新建组合，或直接保存当前工作台应用。", 13, WorkbenchUi.MUTED)
                empty.gravity = Gravity.CENTER
                emptyCard.addView(empty)
                dialog.body.addView(emptyCard)
            } else {
                val list = WorkbenchUi.column(c)
                list.background = WorkbenchUi.groupCard(c, 16f)
                list.setPadding(
                    WorkbenchUi.dp(c, 10f), WorkbenchUi.dp(c, 6f),
                    WorkbenchUi.dp(c, 10f), WorkbenchUi.dp(c, 6f),
                )
                for (i in library.saved.indices) {
                    addSavedRow(dialog, list, library.saved[i], i + 1 < library.saved.size)
                }
                dialog.body.addView(list)
            }
            WorkbenchUi.space(dialog.body, 10)
            val blankBox = WorkbenchUi.column(c)
            blankBox.background = WorkbenchUi.groupCard(c, 14f)
            blankBox.setPadding(
                WorkbenchUi.dp(c, 6f), WorkbenchUi.dp(c, 2f), WorkbenchUi.dp(c, 6f), WorkbenchUi.dp(c, 2f),
            )
            val blankRow = WorkbenchUi.row(c, WorkbenchIcon.Kind.APPS, "创建空白工作台", "清空当前应用列表重新开始", false, false)
            blankRow.setOnClickListener {
                dialog.runAfterDismiss {
                    val empty = WorkspaceDefinition(WorkspaceDefinition.CURRENT_ID, "新建工作台", emptyList(), current.style)
                    store.saveCurrent(empty) { toast(it) }
                    open.accept(empty)
                }
            }
            blankBox.addView(blankRow)
            dialog.body.addView(blankBox)
            dialog.action("完成", false) { dialog.dismiss() }
            show.accept(dialog)
        }) { toast(it) }
    }

    private fun addQuickCard(
        dialog: WorkbenchDialog,
        row: LinearLayout,
        icon: WorkbenchIcon.Kind,
        title: String,
        subtitle: String,
        action: Runnable,
    ) {
        val c = dialog.context
        val card = WorkbenchUi.column(c)
        card.background = WorkbenchUi.touchBorder(c, WorkbenchUi.TILE, WorkbenchUi.LINE, 16f)
        card.setPadding(
            WorkbenchUi.dp(c, 14f), WorkbenchUi.dp(c, 12f),
            WorkbenchUi.dp(c, 14f), WorkbenchUi.dp(c, 12f),
        )
        card.isFocusable = true
        val header = LinearLayout(c)
        header.gravity = Gravity.CENTER_VERTICAL
        val badge = FrameLayout(c)
        badge.background = WorkbenchUi.shape(c, 0x1cffffff, 10f)
        badge.addView(
            WorkbenchUi.icon(c, icon, WorkbenchUi.ACCENT),
            FrameLayout.LayoutParams(WorkbenchUi.dp(c, 17f), WorkbenchUi.dp(c, 17f), Gravity.CENTER),
        )
        header.addView(badge, LinearLayout.LayoutParams(WorkbenchUi.dp(c, 30f), WorkbenchUi.dp(c, 30f)))
        val label = WorkbenchUi.text(c, title, 14, WorkbenchUi.INK)
        label.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        label.isSingleLine = true
        label.ellipsize = TextUtils.TruncateAt.END
        val lp = LinearLayout.LayoutParams(0, -2, 1f)
        lp.leftMargin = WorkbenchUi.dp(c, 10f)
        header.addView(label, lp)
        card.addView(header)
        val sub = WorkbenchUi.text(c, subtitle, 12, WorkbenchUi.MUTED)
        sub.maxLines = 1
        sub.ellipsize = TextUtils.TruncateAt.END
        sub.setPadding(0, WorkbenchUi.dp(c, 6f), 0, 0)
        card.addView(sub)
        card.setOnClickListener { dialog.runAfterDismiss(action) }
        val cardLp = LinearLayout.LayoutParams(0, -2, 1f)
        if (row.childCount > 0) cardLp.leftMargin = WorkbenchUi.dp(c, 10f)
        row.addView(card, cardLp)
    }

    private fun addSavedRow(
        dialog: WorkbenchDialog,
        list: LinearLayout,
        definition: WorkspaceDefinition,
        divider: Boolean,
    ) {
        val c = dialog.context
        val count = WorkspaceLabels.apps(activity, definition).size
        val row = LinearLayout(c)
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = WorkbenchUi.dp(c, 60f)
        row.setPadding(
            WorkbenchUi.dp(c, 6f), WorkbenchUi.dp(c, 8f),
            WorkbenchUi.dp(c, 4f), WorkbenchUi.dp(c, 8f),
        )
        row.background = WorkbenchUi.touch(c, 0, 12f)
        row.isFocusable = true

        val badge = FrameLayout(c)
        badge.background = WorkbenchUi.shape(c, WorkbenchUi.FIELD, 11f)
        badge.addView(
            WorkbenchUi.icon(c, WorkbenchIcon.Kind.COLLECTION, WorkbenchUi.ACCENT),
            FrameLayout.LayoutParams(WorkbenchUi.dp(c, 19f), WorkbenchUi.dp(c, 19f), Gravity.CENTER),
        )
        row.addView(badge, LinearLayout.LayoutParams(WorkbenchUi.dp(c, 36f), WorkbenchUi.dp(c, 36f)))

        val words = WorkbenchUi.column(c)
        val titleRow = LinearLayout(c)
        titleRow.gravity = Gravity.CENTER_VERTICAL
        val name = WorkbenchUi.text(c, definition.name, 15, WorkbenchUi.INK)
        name.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        name.maxLines = 1
        name.ellipsize = TextUtils.TruncateAt.END
        titleRow.addView(name, LinearLayout.LayoutParams(-2, -2))
        val pill = WorkbenchUi.text(c, "$count 应用", 11, WorkbenchUi.MUTED)
        pill.setPadding(
            WorkbenchUi.dp(c, 7f), WorkbenchUi.dp(c, 1f), WorkbenchUi.dp(c, 7f), WorkbenchUi.dp(c, 1f),
        )
        pill.background = WorkbenchUi.shape(c, WorkbenchUi.FIELD, 99f)
        val pillLp = LinearLayout.LayoutParams(-2, -2)
        pillLp.leftMargin = WorkbenchUi.dp(c, 8f)
        titleRow.addView(pill, pillLp)
        words.addView(titleRow)
        val summary = WorkbenchUi.text(c, WorkspaceLabels.summary(activity, definition), 12, WorkbenchUi.MUTED)
        summary.maxLines = 1
        summary.ellipsize = TextUtils.TruncateAt.END
        summary.setPadding(0, WorkbenchUi.dp(c, 3f), 0, 0)
        words.addView(summary)
        val wordsLp = LinearLayout.LayoutParams(0, -2, 1f)
        wordsLp.leftMargin = WorkbenchUi.dp(c, 10f)
        row.addView(words, wordsLp)

        val openButton = WorkbenchUi.button(c, "打开", true)
        openButton.textSize = 12f
        openButton.minHeight = WorkbenchUi.dp(c, 34f)
        openButton.minimumHeight = WorkbenchUi.dp(c, 34f)
        openButton.setPadding(WorkbenchUi.dp(c, 14f), 0, WorkbenchUi.dp(c, 14f), 0)
        openButton.background = WorkbenchUi.touch(c, WorkbenchUi.ACCENT, 17f)
        openButton.setOnClickListener {
            dialog.runAfterDismiss { store.activate(definition.id, { open.accept(it) }) { toast(it) } }
        }
        val openLp = LinearLayout.LayoutParams(-2, WorkbenchUi.dp(c, 34f))
        openLp.leftMargin = WorkbenchUi.dp(c, 8f)
        row.addView(openButton, openLp)

        val more: ImageButton = WorkbenchUi.iconButton(c, WorkbenchIcon.Kind.MORE, "管理 " + definition.name)
        more.background = WorkbenchUi.touch(c, 0, 12f)
        more.setPadding(
            WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 8f),
        )
        more.setOnClickListener { dialog.runAfterDismiss { options(definition) } }
        val moreLp = LinearLayout.LayoutParams(WorkbenchUi.dp(c, 36f), WorkbenchUi.dp(c, 36f))
        moreLp.leftMargin = WorkbenchUi.dp(c, 4f)
        row.addView(more, moreLp)

        row.setOnClickListener { dialog.runAfterDismiss { options(definition) } }
        list.addView(row)
        if (divider) {
            val line = View(c)
            line.setBackgroundColor(WorkbenchUi.LINE)
            list.addView(line, LinearLayout.LayoutParams(-1, max(1, WorkbenchUi.dp(c, .6f))))
        }
    }

    private fun options(definition: WorkspaceDefinition) {
        val dialog = WorkbenchDialog(activity, definition.name, WorkspaceLabels.summary(activity, definition), 400)
        dialog.row(WorkbenchIcon.Kind.APPS, "打开组合", null, false, false) {
            store.activate(definition.id, { open.accept(it) }) { toast(it) }
        }
        dialog.row(WorkbenchIcon.Kind.RENAME, "重命名", null, true, false) {
            name("重命名", definition.name) { value ->
                store.rename(definition.id, value, {
                    WorkspaceShortcuts.rename(
                        activity,
                        WorkspaceDefinition(definition.id, value, definition.cards, definition.style),
                    )
                    display()
                }) { toast(it) }
            }
        }
        dialog.row(WorkbenchIcon.Kind.SAVE, "用当前工作台覆盖", null, true, false) {
            confirm("覆盖组合", "将当前应用、分屏配置及样式保存到「" + definition.name + "」。", "覆盖", false) {
                store.overwrite(definition.id, current, { toast("已覆盖保存"); display() }) { toast(it) }
            }
        }
        dialog.row(WorkbenchIcon.Kind.SHORTCUT, "添加桌面快捷方式", null, false, false) {
            WorkspaceShortcuts.pin(activity, definition)
        }
        dialog.divider()
        dialog.row(WorkbenchIcon.Kind.TRASH, "删除组合", null, false, true) {
            confirm("删除组合", "删除「" + definition.name + "」？当前正在使用的工作台会保留。", "删除", true) {
                store.delete(definition.id, {
                    WorkspaceShortcuts.disable(activity, definition.id)
                    display()
                }) { toast(it) }
            }
        }
        show.accept(dialog)
    }

    private fun confirm(title: String, message: String, action: String, danger: Boolean, done: Runnable) {
        val dialog = WorkbenchDialog(activity, title, null, 400)
        val text = WorkbenchUi.text(dialog.context, message, 15, WorkbenchUi.MUTED)
        text.setPadding(
            WorkbenchUi.dp(activity, 8f), WorkbenchUi.dp(activity, 8f),
            WorkbenchUi.dp(activity, 8f), WorkbenchUi.dp(activity, 16f),
        )
        dialog.body.addView(text)
        dialog.action("取消", false) { dialog.dismiss() }
        val positive: Button = dialog.action(action, true) { dialog.runAfterDismiss(done) }
        if (danger) positive.background = WorkbenchUi.touch(dialog.context, WorkbenchUi.DANGER, 14f)
        show.accept(dialog)
    }

    private fun name(title: String, initial: String, done: Consumer<String>) {
        val dialog = WorkbenchDialog(activity, title, "为这组应用起一个名字", 400)
        val input: EditText = WorkbenchUi.input(dialog.context, "例如：办公、阅读、学习")
        input.setText(initial)
        input.contentDescription = "应用组合名称"
        dialog.body.addView(input)
        dialog.action("取消", false) { dialog.dismiss() }
        dialog.action("保存", true) {
            val value = input.text.toString().trim()
            if (value.isEmpty()) {
                input.error = "请输入名称"
                return@action
            }
            dialog.runAfterDismiss { done.accept(value) }
        }
        show.accept(dialog)
    }

    private fun toast(message: String) {
        if (!activity.isFinishing) Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    }
}
