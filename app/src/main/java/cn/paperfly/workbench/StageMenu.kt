package cn.paperfly.workbench

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Two-column tablet command centre with four quick-toggle cards and mode-aware actions. */
internal object StageMenu {
    interface Actions {
        fun multitask()
        fun freeform()
        fun railActivity()
        fun pairAxis()
        fun focusWorkbench()
        fun replaceTile()
        fun dock()
        fun shortcuts()
        fun back()
        fun fullscreen()
        fun combinations()
        fun appearance()
        fun split()
        fun newWindow()
        fun memory()
        fun remove()
        fun exit()
    }

    private val MEMORY_VALUE_TAG = Any()

    private class Action(
        @JvmField val icon: WorkbenchIcon.Kind,
        @JvmField val label: String,
        @JvmField val description: String,
        @JvmField val status: String?,
        @JvmField val action: Runnable,
    ) {
        constructor(icon: WorkbenchIcon.Kind, label: String, description: String, action: Runnable) :
            this(icon, label, description, null, action)
    }

    @JvmStatic
    fun create(
        activity: Activity,
        anchor: View,
        app: String?,
        memory: String,
        fullscreen: Boolean,
        actions: Actions,
    ): WorkbenchDialog = create(activity, anchor, app, memory, fullscreen, false, actions)

    @JvmStatic
    fun create(
        activity: Activity,
        anchor: View,
        app: String?,
        memory: String,
        fullscreen: Boolean,
        multiMember: Boolean,
        actions: Actions,
    ): WorkbenchDialog = create(activity, anchor, app, memory, fullscreen, multiMember, true, actions)

    @JvmStatic
    fun create(
        activity: Activity,
        anchor: View,
        app: String?,
        memory: String,
        fullscreen: Boolean,
        multiMember: Boolean,
        railActive: Boolean,
        actions: Actions,
    ): WorkbenchDialog = create(activity, anchor, app, memory, fullscreen, multiMember, railActive, true, true, actions)

    @JvmStatic
    fun create(
        activity: Activity,
        anchor: View,
        app: String?,
        memory: String,
        fullscreen: Boolean,
        multiMember: Boolean,
        railActive: Boolean,
        railActivityEditable: Boolean,
        cardCommands: Boolean,
        actions: Actions,
    ): WorkbenchDialog = create(
        activity, anchor, app, memory, fullscreen, multiMember, railActive,
        railActivityEditable, cardCommands, false, false, actions, null, null,
    )

    @JvmStatic
    fun create(
        activity: Activity,
        anchor: View,
        app: String?,
        memory: String,
        fullscreen: Boolean,
        multiMember: Boolean,
        railActive: Boolean,
        railActivityEditable: Boolean,
        cardCommands: Boolean,
        parallelMode: Boolean,
        showPairAxis: Boolean,
        actions: Actions,
        collapseControls: Runnable?,
        revealHint: String?,
    ): WorkbenchDialog {
        val hasApp = app != null
        val presentation = StageMenuPresentation(
            hasApp, multiMember, fullscreen, railActive, railActivityEditable, cardCommands, parallelMode, showPairAxis,
        )
        val dialog = WorkbenchDialog(
            activity,
            if (parallelMode) "多任务" else "工作台",
            if (hasApp) {
                app + (if (parallelMode) " · 当前窗口" else " · 当前应用")
            } else {
                "把常用应用，放在一起"
            },
            600,
        ).anchoredTo(anchor)
        topCards(dialog, presentation.topRows(), parallelMode, actions)
        memoryRow(dialog, memory) { actions.memory() }
        val columns = LinearLayout(dialog.context)
        columns.isBaselineAligned = false
        val columnsParams = LinearLayout.LayoutParams(-1, -2)
        columnsParams.topMargin = WorkbenchUi.dp(dialog.context, 12f)
        if (hasApp) {
            val current = group(
                dialog, if (parallelMode) "当前窗口" else "当前应用",
                presentation.currentApplicationRows(), parallelMode, actions,
            )
            columns.addView(current, LinearLayout.LayoutParams(0, -1, 1f))
        }
        val workspace = group(
            dialog, if (parallelMode) "多任务" else "工作台",
            presentation.workspaceRows(), parallelMode, actions,
        )
        val workspaceParams = LinearLayout.LayoutParams(0, -1, 1f)
        if (hasApp) workspaceParams.leftMargin = WorkbenchUi.dp(dialog.context, 10f)
        columns.addView(workspace, workspaceParams)
        dialog.body.addView(columns, columnsParams)
        if (hasApp) {
            dialog.action("关闭当前窗口", false) { dialog.runAfterDismiss { actions.remove() } }
                .contentDescription = "关闭当前应用窗口，保留其他窗口"
        }
        val exit = dialog.action("退出工作台", false) { dialog.runAfterDismiss { actions.exit() } }
        exit.setTextColor(WorkbenchUi.DANGER)
        exit.background = WorkbenchUi.touchBorder(
            dialog.context, WorkbenchUi.DANGER_SURFACE, 0x44ff8c82, 14f,
        )
        return dialog
    }

    @JvmStatic
    fun updateMemorySummary(dialog: WorkbenchDialog, memory: String) {
        val value = dialog.body.findViewWithTag<TextView>(MEMORY_VALUE_TAG) ?: return
        value.text = memory
        val row = value.parent as View
        row.contentDescription = "内存占用，" + memory + "，点击查看详情"
    }

    private fun topCards(
        dialog: WorkbenchDialog,
        rows: List<StageMenuPresentation.Row>,
        parallelMode: Boolean,
        actions: Actions,
    ) {
        val c = dialog.context
        val cards = LinearLayout(c)
        cards.isBaselineAligned = false
        for (row in rows) {
            val action = action(row, parallelMode, actions)
            val card = WorkbenchUi.column(c)
            card.gravity = Gravity.CENTER
            card.setPadding(
                WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 10f), WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 10f),
            )
            val active = row.accentBackground()
            card.background = WorkbenchUi.touchBorder(
                c, row.backgroundColor(), if (active) 0x66ffffff else WorkbenchUi.LINE, 18f,
            )
            card.isFocusable = true
            card.isEnabled = row.enabled
            card.alpha = if (row.enabled) 1f else .38f
            card.contentDescription = row.contentDescription(action.description)
            card.tooltipText = action.description
            val badge = FrameLayout(c)
            badge.background = WorkbenchUi.shape(c, if (active) 0x1c0b192c else 0x1cffffff, 11f)
            badge.addView(
                WorkbenchUi.icon(c, action.icon, row.iconColor()),
                FrameLayout.LayoutParams(
                    WorkbenchUi.dp(c, 19f), WorkbenchUi.dp(c, 19f), Gravity.CENTER,
                ),
            )
            card.addView(badge, LinearLayout.LayoutParams(WorkbenchUi.dp(c, 32f), WorkbenchUi.dp(c, 32f)))
            val label = WorkbenchUi.text(c, action.label, 13, row.labelColor())
            label.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            label.gravity = Gravity.CENTER
            label.maxLines = 1
            label.ellipsize = android.text.TextUtils.TruncateAt.END
            val labelParams = LinearLayout.LayoutParams(-1, -2)
            labelParams.topMargin = WorkbenchUi.dp(c, 6f)
            card.addView(label, labelParams)
            if (action.status != null) {
                val state = WorkbenchUi.text(
                    c, action.status, 11, if (active) 0xb80b192c.toInt() else WorkbenchUi.MUTED,
                )
                state.gravity = Gravity.CENTER
                state.maxLines = 1
                val stateParams = LinearLayout.LayoutParams(-1, -2)
                stateParams.topMargin = WorkbenchUi.dp(c, 2f)
                card.addView(state, stateParams)
            }
            card.setOnClickListener { dialog.runAfterDismiss(action.action) }
            val cardParams = LinearLayout.LayoutParams(0, WorkbenchUi.dp(c, 100f), 1f)
            if (cards.childCount > 0) cardParams.leftMargin = WorkbenchUi.dp(c, 7f)
            cards.addView(card, cardParams)
        }
        dialog.body.addView(cards)
    }

    private fun memoryRow(dialog: WorkbenchDialog, memory: String, action: Runnable) {
        val c = dialog.context
        val row = WorkbenchUi.row(c, WorkbenchIcon.Kind.MEMORY, "内存占用", null, false, false)
        row.minimumHeight = WorkbenchUi.dp(c, 52f)
        row.background = WorkbenchUi.touchBorder(c, WorkbenchUi.GROUP, 0x1effffff, 14f)
        row.contentDescription = "内存占用，" + memory + "，点击查看详情"
        row.tooltipText = "查看内存详情"
        val value = WorkbenchUi.text(c, memory, 14, WorkbenchUi.ACCENT)
        value.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        value.maxLines = 1
        value.tag = MEMORY_VALUE_TAG
        val valueParams = LinearLayout.LayoutParams(-2, -2)
        valueParams.leftMargin = WorkbenchUi.dp(c, 12f)
        row.addView(value, valueParams)
        val next: ImageView = WorkbenchUi.icon(c, WorkbenchIcon.Kind.NEXT, WorkbenchUi.MUTED)
        val nextParams = LinearLayout.LayoutParams(WorkbenchUi.dp(c, 15f), WorkbenchUi.dp(c, 15f))
        nextParams.leftMargin = WorkbenchUi.dp(c, 6f)
        row.addView(next, nextParams)
        val rowParams = LinearLayout.LayoutParams(-1, -2)
        rowParams.topMargin = WorkbenchUi.dp(c, 10f)
        dialog.body.addView(row, rowParams)
        row.setOnClickListener { dialog.runAfterDismiss(action) }
    }

    private fun group(
        dialog: WorkbenchDialog,
        label: String,
        rows: List<StageMenuPresentation.Row>,
        parallelMode: Boolean,
        actions: Actions,
    ): LinearLayout {
        val c = dialog.context
        val group = WorkbenchUi.column(c)
        group.background = WorkbenchUi.groupCard(c, 16f)
        group.setPadding(
            WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 10f),
            WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 8f),
        )
        val heading = WorkbenchUi.text(c, label, 12, WorkbenchUi.MUTED)
        heading.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        heading.setPadding(WorkbenchUi.dp(c, 8f), 0, 0, WorkbenchUi.dp(c, 6f))
        group.addView(heading)
        for (row in rows) command(dialog, group, action(row, parallelMode, actions))
        return group
    }

    private fun action(
        row: StageMenuPresentation.Row,
        parallelMode: Boolean,
        actions: Actions,
    ): Action = when (row.command) {
        StageMenuPresentation.Command.MULTITASK -> Action(
            WorkbenchIcon.Kind.MULTITASK, row.label,
            if (row.checked) "返回工作台侧栏布局" else "最多四个窗口同时平铺",
            if (row.checked) "已开启" else "工作台",
        ) { actions.multitask() }
        StageMenuPresentation.Command.LAYOUT -> Action(
            WorkbenchIcon.Kind.APPS, row.label, "分屏或自由排列",
        ) { actions.freeform() }
        StageMenuPresentation.Command.SPLIT_CARD -> Action(
            WorkbenchIcon.Kind.SPLIT, row.label, "编辑组内应用",
        ) { actions.split() }
        StageMenuPresentation.Command.NEW_WINDOW -> Action(
            WorkbenchIcon.Kind.PLUS, row.label, "多开一个同应用窗口",
        ) { actions.newWindow() }
        StageMenuPresentation.Command.PARALLEL_PAIR_AXIS -> Action(
            WorkbenchIcon.Kind.LAYOUT_GRID, row.label, "切换 2 / 3 / 4 窗排列",
        ) { actions.pairAxis() }
        StageMenuPresentation.Command.FOCUS_WORKBENCH -> Action(
            WorkbenchIcon.Kind.FULLSCREEN, row.label, "切回工作台并聚焦此应用",
        ) { actions.focusWorkbench() }
        StageMenuPresentation.Command.REPLACE_TILE -> Action(
            WorkbenchIcon.Kind.SWITCH_MODE, row.label, "选择新应用放入此格",
        ) { actions.replaceTile() }
        StageMenuPresentation.Command.BACK_APP -> Action(
            WorkbenchIcon.Kind.BACK, row.label, "发送一次返回",
        ) { actions.back() }
        StageMenuPresentation.Command.WORKSPACE_FULLSCREEN -> Action(
            WorkbenchIcon.Kind.FULLSCREEN, row.label,
            if (parallelMode) {
                if (row.checked) "恢复顶部状态栏" else "隐藏顶部状态栏"
            } else {
                if (row.checked) "恢复 Dock 与普通布局" else "收起 Dock，铺满主区"
            },
            if (parallelMode) {
                if (row.checked) "已隐藏状态栏" else "显示状态栏"
            } else {
                if (row.checked) "已开启" else "常规视图"
            },
        ) { actions.fullscreen() }
        StageMenuPresentation.Command.RAIL_ACTIVITY -> Action(
            WorkbenchIcon.Kind.LIVE, row.label,
            when {
                !row.enabled -> "多任务模式无侧栏"
                row.checked -> "侧栏画面持续更新，功耗增加"
                else -> "暂停侧栏画面，降低功耗，点选时恢复"
            },
            when {
                !row.enabled -> "无侧栏"
                row.checked -> "功耗增加"
                else -> "降低功耗"
            },
        ) { actions.railActivity() }
        StageMenuPresentation.Command.APPEARANCE -> Action(
            WorkbenchIcon.Kind.APPEARANCE, row.label, "外观、背景与显示比例", "定制样式",
        ) { actions.appearance() }
        StageMenuPresentation.Command.DOCK_SETTINGS -> Action(
            WorkbenchIcon.Kind.DOCK, row.label, "固定与自动隐藏",
        ) { actions.dock() }
        StageMenuPresentation.Command.APP_COMBINATIONS -> Action(
            WorkbenchIcon.Kind.COLLECTION, row.label, "保存与一键打开",
        ) { actions.combinations() }
        StageMenuPresentation.Command.SHORTCUTS -> Action(
            WorkbenchIcon.Kind.KEYBOARD, row.label, "查看操作方式",
        ) { actions.shortcuts() }
    }

    private fun command(dialog: WorkbenchDialog, group: LinearLayout, action: Action) {
        val c = dialog.context
        val row = LinearLayout(c)
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = WorkbenchUi.dp(c, 58f)
        row.setPadding(
            WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 6f), WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 6f),
        )
        row.background = WorkbenchUi.touch(c, 0, 12f)
        row.isFocusable = true
        row.contentDescription = action.label + "，" + action.description
        row.tooltipText = action.description
        val badge = FrameLayout(c)
        badge.background = WorkbenchUi.shape(c, WorkbenchUi.FIELD, 10f)
        val icon: ImageView = WorkbenchUi.icon(c, action.icon, WorkbenchUi.ACCENT)
        badge.addView(
            icon,
            FrameLayout.LayoutParams(WorkbenchUi.dp(c, 19f), WorkbenchUi.dp(c, 19f), Gravity.CENTER),
        )
        row.addView(badge, LinearLayout.LayoutParams(WorkbenchUi.dp(c, 36f), WorkbenchUi.dp(c, 36f)))
        val words = WorkbenchUi.column(c)
        val label = WorkbenchUi.text(c, action.label, 15, WorkbenchUi.INK)
        label.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        label.maxLines = 1
        label.ellipsize = android.text.TextUtils.TruncateAt.END
        words.addView(label)
        val detail = WorkbenchUi.text(c, action.description, 12, WorkbenchUi.MUTED)
        detail.maxLines = 2
        detail.ellipsize = android.text.TextUtils.TruncateAt.END
        detail.setPadding(0, WorkbenchUi.dp(c, 3f), 0, 0)
        words.addView(detail)
        val wordsParams = LinearLayout.LayoutParams(0, -2, 1f)
        wordsParams.leftMargin = WorkbenchUi.dp(c, 10f)
        row.addView(words, wordsParams)
        group.addView(row)
        row.setOnClickListener { dialog.runAfterDismiss(action.action) }
    }
}
