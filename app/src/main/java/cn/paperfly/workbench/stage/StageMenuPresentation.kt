package cn.paperfly.workbench.stage

import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.Locale

internal class StageMenuPresentation {
    enum class Command {
        LAYOUT, SPLIT_CARD, NEW_WINDOW, PARALLEL_PAIR_AXIS, FOCUS_WORKBENCH, REPLACE_TILE, BACK_APP,
        MULTITASK, WORKSPACE_FULLSCREEN, RAIL_ACTIVITY, APPEARANCE, DOCK_SETTINGS, APP_COMBINATIONS, SHORTCUTS,
    }

    class Row @JvmOverloads constructor(
        @JvmField val command: Command,
        @JvmField val label: String,
        @JvmField val toggle: Boolean,
        @JvmField val checked: Boolean,
        @JvmField val enabled: Boolean = true,
    ) {
        fun accentBackground(): Boolean = toggle && checked && enabled

        fun backgroundColor(): Int = if (accentBackground()) WorkbenchUi.ACCENT else WorkbenchUi.TILE

        fun iconColor(): Int = if (accentBackground()) ON_ACCENT else WorkbenchUi.ACCENT

        fun labelColor(): Int = if (accentBackground()) ON_ACCENT else WorkbenchUi.INK

        fun contentDescription(description: String): String =
            label + "，" + (if (toggle) (if (checked) "已开启" else "已关闭") + "，" else "") + description

        private companion object {
            private val ON_ACCENT = WorkbenchUi.ON_ACCENT
        }
    }

    private val topRows: List<Row>
    private val currentApplicationRows: List<Row>
    private val workspaceRows: List<Row>

    @JvmOverloads
    constructor(
        hasApp: Boolean,
        multiMember: Boolean,
        fullscreen: Boolean,
        railActive: Boolean,
        railActivityEditable: Boolean = true,
        cardCommands: Boolean = true,
        parallelMode: Boolean = !cardCommands,
        showPairAxis: Boolean = false,
    ) {
        val top = ArrayList<Row>()
        top.add(Row(Command.MULTITASK, "多任务", true, parallelMode, true))
        top.add(
            Row(
                Command.WORKSPACE_FULLSCREEN, if (parallelMode) "沉浸全屏" else "工作台全屏",
                true, fullscreen, hasApp || fullscreen,
            ),
        )
        top.add(Row(Command.RAIL_ACTIVITY, "侧栏活跃", true, railActive, railActivityEditable))
        top.add(Row(Command.APPEARANCE, "外观比例", false, false))
        topRows = java.util.Collections.unmodifiableList(top)

        val current = ArrayList<Row>()
        if (hasApp) {
            if (cardCommands) {
                if (multiMember) current.add(Row(Command.LAYOUT, "布局方式", false, false))
                current.add(Row(Command.SPLIT_CARD, "分屏卡片", false, false))
                if (!multiMember) current.add(Row(Command.NEW_WINDOW, "新建窗口", false, false))
            } else {
                if (showPairAxis) current.add(Row(Command.PARALLEL_PAIR_AXIS, "多窗布局", false, false))
                current.add(Row(Command.FOCUS_WORKBENCH, "放大查看", false, false))
                current.add(Row(Command.REPLACE_TILE, "替换此格应用", false, false))
            }
            current.add(Row(Command.BACK_APP, "返回应用", false, false))
        }
        currentApplicationRows = java.util.Collections.unmodifiableList(current)

        val workspace = ArrayList<Row>()
        workspace.add(Row(Command.DOCK_SETTINGS, "Dock 设置", false, false))
        workspace.add(Row(Command.APP_COMBINATIONS, "应用组合", false, false))
        workspace.add(Row(Command.SHORTCUTS, "手势快捷键", false, false))
        workspaceRows = java.util.Collections.unmodifiableList(workspace)
    }

    fun topRows(): List<Row> = topRows

    fun currentApplicationRows(): List<Row> = currentApplicationRows

    fun workspaceRows(): List<Row> = workspaceRows

    companion object {
        @JvmStatic
        fun memorySummary(totalKb: Long, hasReport: Boolean): String =
            if (totalKb >= 0) "约 " + memorySize(totalKb)
            else if (hasReport) "暂不可用" else "正在采样"

        @JvmStatic
        fun memorySize(kb: Long): String {
            if (kb < 0) return "暂不可用"
            return if (kb >= 1024 * 1024) {
                String.format(Locale.ROOT, "%.2f GB", kb / 1048576.0)
            } else {
                "${Math.round(kb / 1024.0)} MB"
            }
        }
    }
}
