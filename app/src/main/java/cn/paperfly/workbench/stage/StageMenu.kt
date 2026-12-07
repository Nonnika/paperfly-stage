package cn.paperfly.workbench.stage

import android.app.Activity
import android.view.View
import cn.paperfly.workbench.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.ui.FlatCard
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.WorkbenchUi
import cn.paperfly.workbench.ui.flatReveal
import cn.paperfly.workbench.ui.flatSpringPress

/** Two-column tablet command centre rendered in Jetpack Compose with Modern Flat toggle cards. */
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
        anchor: Any,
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
        ).also { dialog ->
            when (anchor) {
                is View -> dialog.anchoredTo(anchor)
                is android.graphics.Rect -> dialog.anchoredTo(anchor)
            }
        }
        val memoryState = mutableStateOf(memory)
        memoryTag = memoryState

        val topItems = presentation.topRows().map { row -> row to action(row, parallelMode, actions) }
        val appItems = if (hasApp) {
            presentation.currentApplicationRows().map { action(it, parallelMode, actions) }
        } else {
            emptyList()
        }
        val workspaceItems = presentation.workspaceRows().map { action(it, parallelMode, actions) }

        dialog.setComposeContent {
            StageMenuComposeBody(
                topItems = topItems,
                memoryText = memoryState.value,
                hasApp = hasApp,
                appSectionTitle = if (parallelMode) "当前窗口" else "当前应用",
                appItems = appItems,
                workspaceSectionTitle = if (parallelMode) "多任务" else "工作台",
                workspaceItems = workspaceItems,
                onDismissAndRun = { runnable -> dialog.runAfterDismiss(runnable) },
                onMemory = { dialog.runAfterDismiss { actions.memory() } },
            )
        }

        if (hasApp) {
            dialog.action(activity.getString(R.string.stage_menu_close_window), false) {
                dialog.runAfterDismiss { actions.remove() }
            }
        }
        dialog.action(activity.getString(R.string.stage_menu_exit), false) {
            dialog.runAfterDismiss { actions.exit() }
        }
        return dialog
    }

    /** The live memory summary of the currently open stage menu, if any. */
    @JvmStatic
    var memoryTag: MutableState<String>? = null

    @JvmStatic
    fun updateMemorySummary(@Suppress("UNUSED_PARAMETER") dialog: WorkbenchDialog, memory: String) {
        memoryTag?.value = memory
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

    @Composable
    private fun StageMenuComposeBody(
        topItems: List<Pair<StageMenuPresentation.Row, Action>>,
        memoryText: String,
        hasApp: Boolean,
        appSectionTitle: String,
        appItems: List<Action>,
        workspaceSectionTitle: String,
        workspaceItems: List<Action>,
        onDismissAndRun: (Runnable) -> Unit,
        onMemory: () -> Unit,
    ) {
        val c = FlatTheme.colors
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top 4 quick-toggle cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                topItems.forEachIndexed { index, (row, action) ->
                    val active = row.accentBackground()
                    val containerBg = if (active) c.accent else c.surfaceSubtle
                    val strokeColor = if (active) c.accentPressed else c.border
                    val iconTint = if (active) c.onAccent else c.accent
                    val labelColor = if (active) c.onAccent else c.ink
                    val statusColor = if (active) c.onAccent.copy(alpha = 0.82f) else c.inkMuted
                    val desc = row.contentDescription(action.description)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(100.dp)
                            .flatReveal(delayMillis = index * 24, offsetYDp = 8f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(containerBg)
                            .border(1.dp, strokeColor, RoundedCornerShape(18.dp))
                            .alpha(if (row.enabled) 1f else 0.38f)
                            .semantics { contentDescription = desc }
                            .flatSpringPress(
                                pressedScale = 0.94f,
                                enabled = row.enabled,
                                role = Role.Button,
                                onClick = { onDismissAndRun(action.action) },
                            )
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (active) Color(0x28FFFFFF) else c.surface)
                                .border(
                                    0.75.dp,
                                    if (active) Color(0x33FFFFFF) else c.border,
                                    RoundedCornerShape(11.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            FlatIcon(
                                kind = action.icon,
                                tint = iconTint,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = action.label,
                            color = labelColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (action.status != null) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = action.status,
                                color = statusColor,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Memory summary row
            val memDesc = "内存占用，$memoryText，点击查看详情"
            FlatCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .flatReveal(delayMillis = 80, offsetYDp = 8f)
                    .semantics { contentDescription = memDesc }
                    .flatSpringPress(pressedScale = 0.98f, role = Role.Button, onClick = onMemory),
                cornerRadius = 14.dp,
                backgroundColor = c.surfaceSubtle,
                borderColor = c.border,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.surface)
                            .border(1.dp, c.border, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        FlatIcon(
                            kind = WorkbenchIcon.Kind.MEMORY,
                            tint = c.accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "内存占用",
                        color = c.ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(c.accentSoft)
                            .border(1.dp, c.accentBorder, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = memoryText,
                            color = c.accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    FlatIcon(
                        kind = WorkbenchIcon.Kind.NEXT,
                        tint = c.inkMuted,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Two-column command groups
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val twoColumns = hasApp && maxWidth >= 420.dp
                if (twoColumns) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CommandGroupCard(
                            title = appSectionTitle,
                            items = appItems,
                            onDismissAndRun = onDismissAndRun,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .flatReveal(delayMillis = 105, offsetYDp = 8f),
                        )
                        CommandGroupCard(
                            title = workspaceSectionTitle,
                            items = workspaceItems,
                            onDismissAndRun = onDismissAndRun,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .flatReveal(delayMillis = 135, offsetYDp = 8f),
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (hasApp) {
                            CommandGroupCard(
                                title = appSectionTitle,
                                items = appItems,
                                onDismissAndRun = onDismissAndRun,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .flatReveal(delayMillis = 105, offsetYDp = 8f),
                            )
                        }
                        CommandGroupCard(
                            title = workspaceSectionTitle,
                            items = workspaceItems,
                            onDismissAndRun = onDismissAndRun,
                            modifier = Modifier
                                .fillMaxWidth()
                                .flatReveal(delayMillis = 130, offsetYDp = 8f),
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun CommandGroupCard(
        title: String,
        items: List<Action>,
        onDismissAndRun: (Runnable) -> Unit,
        modifier: Modifier = Modifier,
    ) {
        val c = FlatTheme.colors
        FlatCard(
            modifier = modifier,
            cornerRadius = 16.dp,
            backgroundColor = c.surfaceSubtle,
            borderColor = c.border,
        ) {
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
                Text(
                    text = title,
                    color = c.inkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
                )
                items.forEach { action ->
                    val desc = "${action.label}，${action.description}"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .semantics { contentDescription = desc }
                            .flatSpringPress(
                                pressedScale = 0.975f,
                                role = Role.Button,
                                onClick = { onDismissAndRun(action.action) },
                            )
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(c.surface)
                                .border(1.dp, c.border, RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            FlatIcon(
                                kind = action.icon,
                                tint = c.accent,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = action.label,
                                color = c.ink,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = action.description,
                                color = c.inkMuted,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
