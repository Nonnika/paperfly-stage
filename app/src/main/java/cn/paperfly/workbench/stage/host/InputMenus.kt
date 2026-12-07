package cn.paperfly.workbench.stage.host

import android.view.View
import cn.paperfly.workbench.live.MemorySamplingPolicy
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.stage.SplitWindowMenu
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.StageMenu
import cn.paperfly.workbench.stage.StageMenuPresentation
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.applyAppearance
import cn.paperfly.workbench.stage.host.arrangementPanel
import cn.paperfly.workbench.stage.host.dockSettings
import cn.paperfly.workbench.stage.host.editGroup
import cn.paperfly.workbench.stage.host.editStyle
import cn.paperfly.workbench.stage.host.groupChanged
import cn.paperfly.workbench.stage.host.manageWorkspaces
import cn.paperfly.workbench.stage.host.memoryTotal
import cn.paperfly.workbench.stage.host.newInstance
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.parallelTile
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.pinApp
import cn.paperfly.workbench.stage.host.pinnedInDock
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.renderMemory
import cn.paperfly.workbench.stage.host.returnHome
import cn.paperfly.workbench.stage.host.scheduleMemory
import cn.paperfly.workbench.stage.host.select
import cn.paperfly.workbench.stage.host.setFullscreen
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.stage.host.showMemory
import cn.paperfly.workbench.stage.host.showParallelPairLayout
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon

internal fun StageScreen.windowMenu() {
    val w = inputTarget()
    val multiMember = w != null && (slots.card(w.id)?.apps?.size ?: 0) > 1
    val currentCardId = w?.let { slots.card(it.id)?.id }
    val showPairAxis = parallelMode() && parallelTiles.size() >= 2
    val dialog = StageMenu.create(
        host,
        if (parallelMode()) dock.parallelMenuAnchor()
        else if (presentation.immersive()) restoreAnchor() else scene,
        w?.name,
        StageMenuPresentation.memorySummary(memoryTotal(), memoryReport != null),
        presentation.workspaceFullscreen(),
        multiMember,
        railActivity.effectiveKeepActive(),
        !parallelMode(),
        !parallelMode(),
        parallelMode(),
        showPairAxis,
        object : StageMenu.Actions {
            override fun multitask() = applyAppearance(style, !parallelMode())
            override fun freeform() = arrangementPanel()
            override fun railActivity() {
                railActivityFailed = false
                for (window in windows) window.railPreviewUnavailable = false
                railActivity.setKeepActive(!railActivity.keepActive())
                syncRailActivity()
            }
            override fun pairAxis() = showParallelPairLayout()
            override fun focusWorkbench() {
                if (w != null) {
                    slots.select(w.id)
                    applyAppearance(style, false)
                }
            }
            override fun replaceTile() {
                if (currentCardId != null) pickApp(currentCardId) else pickApp()
            }
            override fun dock() = dockSettings()
            override fun shortcuts() = showShortcuts()
            override fun back() {
                if (w != null) sendBack(w)
            }
            override fun fullscreen() = setFullscreen(!presentation.workspaceFullscreen())
            override fun combinations() = manageWorkspaces()
            override fun appearance() = editStyle()
            override fun split() = editGroup()
            override fun newWindow() {
                if (w != null) newInstance(w)
            }
            override fun memory() = showMemory()
            override fun remove() {
                if (w != null) this@windowMenu.remove(w)
            }
            override fun exit() = returnHome()
        },
        if (presentation.parallelControlsVisible()) ({ setParallelControlsVisible(false) }) else null,
        "轻点悬浮球打开",
    )
    stageMenuDialog = dialog
    showWorkbenchDialog(dialog)
    renderMemory()
    scheduleMemory(MemorySamplingPolicy.Trigger.OPEN, false)
}

internal fun StageScreen.splitWindowActions(
    card: WorkspaceCard,
    boundary: Int,
    horizontal: Boolean,
    anchorBounds: StageLayout.Bounds,
) {
    val current = primary()
    if (ending || resizing || current == null || slots.card(current.id)?.id != card.id ||
        boundary < 0 || boundary + 1 >= card.apps.size
    ) {
        return
    }
    val items = ArrayList<SplitWindowMenu.Item>()
    for (i in boundary..boundary + 1) {
        val windowId = card.apps[i].id
        for (w in windows) {
            if (w.windowId == windowId && !w.removed && !w.closing) {
                val position = if (horizontal) {
                    if (i == boundary) "左侧窗口" else "右侧窗口"
                } else {
                    if (i == boundary) "上方窗口" else "下方窗口"
                }
                items.add(
                    SplitWindowMenu.Item(w.name, position, w.icon) {
                        if (!ending && !w.removed) remove(w)
                    },
                )
                break
            }
        }
    }
    if (items.size == 2) {
        val anchorRect = android.graphics.Rect(
            anchorBounds.left.toInt(), anchorBounds.top.toInt(),
            anchorBounds.right.toInt(), anchorBounds.bottom.toInt(),
        )
        showWorkbenchDialog(SplitWindowMenu.create(host, anchorRect, items) { editGroup() })
    }
}

internal fun StageScreen.windowActions(w: AppWindow) {
    val dialog = WorkbenchDialog(host, w.name, "窗口操作", 320)
    dialog.row(WorkbenchIcon.Kind.APPS, "切换到窗口", null, false, false) { select(w) }
    dialog.row(WorkbenchIcon.Kind.PLUS, "新建此应用窗口", null, false, false) { newInstance(w) }
    val pinned = pinnedInDock(w.component)
    dialog.row(
        WorkbenchIcon.Kind.COLLECTION, if (pinned) "取消 Dock 固定" else "固定到 Dock", null, false, false,
    ) { pinApp(w.component, !pinned) }
    if ((slots.card(w.id)?.apps?.size ?: 0) > 1) {
        dialog.row(WorkbenchIcon.Kind.SPLIT, "移出分组，保留窗口", null, false, false) {
            slots.detach(w.id)
            groupChanged()
        }
    }
    if (parallelMode() && parallelTiles.size() == 2 && parallelTile(w) >= 0) {
        dialog.row(WorkbenchIcon.Kind.SPLIT, "双窗排列", null, true, false) { showParallelPairLayout() }
    }
    dialog.row(WorkbenchIcon.Kind.CLOSE, "关闭此窗口", "仅移出这个应用，其他窗口保留", false, true) {
        remove(w)
    }
    showWorkbenchDialog(dialog)
}

/**
 * Screen rect of the Compose-rendered corner menu button, for anchoring the menu dialog.
 * The button occupies the bottom-left safe area; the stage already computed those insets.
 */
internal fun StageScreen.restoreAnchor(): android.graphics.Rect {
    val (left, bottom) = chromeRestoreInsets
    val density = host.resources.displayMetrics.density
    val width = (64 * density).toInt()
    val height = (44 * density).toInt()
    val sceneLocation = IntArray(2)
    scene.getLocationOnScreen(sceneLocation)
    return android.graphics.Rect(
        sceneLocation[0] + left,
        sceneLocation[1] + scene.height - bottom - height,
        sceneLocation[0] + left + width,
        sceneLocation[1] + scene.height - bottom,
    )
}
