package cn.paperfly.workbench.stage.host

import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.home.ShortcutsPanel
import cn.paperfly.workbench.live.MemorySamplingPolicy
import cn.paperfly.workbench.model.WindowPlacement
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.stage.SplitWindowMenu
import cn.paperfly.workbench.stage.StageMenu
import cn.paperfly.workbench.stage.StageMenuPresentation
import cn.paperfly.workbench.stage.host.adaptFullscreenPrimary
import cn.paperfly.workbench.stage.host.applyAppearance
import cn.paperfly.workbench.stage.host.applyFrame
import cn.paperfly.workbench.stage.host.applyParallelFrame
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.arrangementPanel
import cn.paperfly.workbench.stage.host.changed
import cn.paperfly.workbench.stage.host.dockSettings
import cn.paperfly.workbench.stage.host.editGroup
import cn.paperfly.workbench.stage.host.editStyle
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.focusParallelWindow
import cn.paperfly.workbench.stage.host.groupChanged
import cn.paperfly.workbench.stage.host.handleRailTouch
import cn.paperfly.workbench.stage.host.manageWorkspaces
import cn.paperfly.workbench.stage.host.memoryTotal
import cn.paperfly.workbench.stage.host.newInstance
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.parallelInputReady
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.parallelTile
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.pinApp
import cn.paperfly.workbench.stage.host.pinnedInDock
import cn.paperfly.workbench.stage.host.railNeedsResume
import cn.paperfly.workbench.stage.host.railWidth
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.release
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.renderMemory
import cn.paperfly.workbench.stage.host.resumeRailCard
import cn.paperfly.workbench.stage.host.retryStageWindow
import cn.paperfly.workbench.stage.host.returnHome
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.scheduleMemory
import cn.paperfly.workbench.stage.host.select
import cn.paperfly.workbench.stage.host.setFullscreen
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.stage.host.showMemory
import cn.paperfly.workbench.stage.host.showParallelPairLayout
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.stageSurfaceBlocksInput
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.updateTitle
import cn.paperfly.workbench.stage.host.windowTarget
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import kotlin.math.max

internal fun StageScreen.handleTouch(w: AppWindow, event: MotionEvent): Boolean {
    val action = event.actionMasked
    val down = action == MotionEvent.ACTION_DOWN
    if (down) {
        portraitHint.hide()
        w.portraitInputGeneration++
        w.portraitSourceValid = false
    }
    if (down && !parallelMode()) dockVisibility.interact()
    if (ending || w.closing || w.removed) return false
    val parallel = parallelMode()
    // Side-card gestures belong to the workspace, even when the app surface needs recovery.
    if (!parallel && !slots.primaryCard(w.id)) return handleRailTouch(w, event)
    if (stageSurfaceBlocksInput(w)) {
        if (down) retryStageWindow(w)
        return true
    }
    if (parallel && (parallelTile(w) < 0 || parallelUi.resizeAxis != null)) return false
    // Keep the rest of the stage interactive while another window changes its canvas.
    if (w.inputResize != null || w.fullscreenPreview != null) return true
    if (railNeedsResume(w)) {
        if (down) {
            if (parallel) {
                railActivityFailed = false
                syncRailActivity()
            } else {
                resumeRailCard(w, { focusCurrent() }, null)
            }
        }
        return true
    }
    if (down) {
        if (parallel) {
            parallelSelection = null
            if (!w.ready) {
                select(w)
                return true
            }
            pendingSelection = -1
            if (parallelUi.focusedId != w.id) {
                focusParallelWindow(w)
                applyParallelFrame()
                main.post { saveState() }
            }
        } else if (slots.primary() != w.id) {
            keyboard.release(service, session)
            slots.select(w.id)
            draft?.options(draft!!.snapshot().options.remember(w.component))
            arrange(false)
            saveState()
            updateTitle()
            refreshDock()
        }
        focusCurrent()
    }
    if (!w.ready) return true
    if (down) {
        w.cancelTouch()
        w.touching = true
    }
    if (!w.touching) return true
    forward(w, event)
    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        w.finishTouch()
        adaptFullscreenPrimary()
    } else {
        w.lastTouch?.recycle()
        w.lastTouch = MotionEvent.obtainNoHistory(event)
    }
    return true
}

internal fun StageScreen.forward(w: AppWindow, event: MotionEvent) {
    if (railNeedsResume(w)) return
    try {
        service?.let { if (w.display >= 0) it.liveTouch(w.display, event, session) }
    } catch (error: Exception) {
        notice("输入连接中断")
    }
}

internal fun StageScreen.primary(): AppWindow? {
    for (w in windows) if (w.id == slots.primary()) return w
    return null
}

internal fun StageScreen.inputTarget(): AppWindow? {
    val current = primary()
    if (!parallelMode()) return current
    val focus = parallelUi.focusedId?.let { id -> windows.firstOrNull { it.id == id } }
    if (focus != null && parallelTile(focus) >= 0) return if (parallelInputReady(focus)) focus else null
    if (parallelInputReady(current)) return current
    for (w in windows) if (parallelInputReady(w)) return w
    return null
}

internal fun StageScreen.focusInputTarget() {
    val w = inputTarget()
    try {
        val remote = service ?: return
        if (w != null && w.ready && !stageSurfaceBlocksInput(w) && !railNeedsResume(w)) {
            remote.focusLiveWindow(w.display, session)
        } else {
            remote.focusLiveWindow(0, session)
        }
    } catch (error: Exception) {
        notice("输入连接中断")
    }
}

internal fun StageScreen.focusPicker() {
    try {
        service?.focusLiveWindow(0, session)
    } catch (ignored: Exception) {
    }
}

internal fun StageScreen.sendBack() = sendBack(inputTarget())

internal fun StageScreen.sendBack(w: AppWindow?) {
    if (w == null || w.removed || w.closing || !w.ready || stageSurfaceBlocksInput(w) ||
        railNeedsResume(w) || service == null
    ) {
        return
    }
    w.cancelTouch()
    host.getSharedPreferences("workspace", android.content.Context.MODE_PRIVATE).edit()
        .putInt("back_requests", ++backRequests).putInt("back_display", w.display).apply()
    val remote = service!!
    val display = w.display
    worker.execute {
        try {
            val result = remote.backLiveWindow(display, session)
            main.post {
                if (!ending) {
                    focusCurrent()
                    if (!result.getBoolean("success")) {
                        Toast.makeText(host, "返回未完成，请重试", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        } catch (error: Exception) {
            main.post { if (!ending) notice("返回连接中断") }
        }
    }
}

internal fun StageScreen.backFromGesture() {
    if (parallelWindowControls.cancelSlotPick(true)) return
    if (dockPopover.dismiss()) return
    val dialog = activeDialog
    if (dialog != null && dialog.isShowing) {
        host.getSharedPreferences("workspace", android.content.Context.MODE_PRIVATE).edit()
            .putString("last_back_event", "DIALOG_BACK").apply()
        dialog.onBackPressed()
    } else {
        setParallelControlsVisible(false)
        sendBack()
    }
}

internal fun StageScreen.dispatchStageTouch(event: MotionEvent): Boolean {
    val gestures = touchGestures ?: return dispatchBackTouch(event)
    return gestures.dispatch(event, dispatchBackTouchPredicate)
}

internal fun StageScreen.hitsControl(control: View?, x: Float, y: Float): Boolean {
    if (control == null || !control.isShown) return false
    control.getLocationOnScreen(controlLocation)
    return x >= controlLocation[0] && x < controlLocation[0] + control.width &&
        y >= controlLocation[1] && y < controlLocation[1] + control.height
}

internal fun StageScreen.dispatchBackTouch(event: MotionEvent): Boolean =
    backGesture.dispatch(event, superDispatchTouchPredicate)

internal fun StageScreen.windowMenu() {
    val w = inputTarget()
    val multiMember = w != null && (slots.card(w.id)?.apps?.size ?: 0) > 1
    val currentCardId = w?.let { slots.card(it.id)?.id }
    val showPairAxis = parallelMode() && parallelTiles.size() >= 2
    val dialog = StageMenu.create(
        host,
        if (parallelMode()) dock.parallelMenuAnchor()
        else if (presentation.immersive()) restoreButton else toolbar.menuAnchor(),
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

internal fun StageScreen.splitWindowActions(card: WorkspaceCard, boundary: Int, horizontal: Boolean, anchor: View) {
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
                    SplitWindowMenu.Item(w.name, position, w.badge.icon.drawable) {
                        if (!ending && !w.removed) remove(w)
                    },
                )
                break
            }
        }
    }
    if (items.size == 2) showWorkbenchDialog(SplitWindowMenu.create(host, anchor, items) { editGroup() })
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

internal fun StageScreen.dragWindow(w: AppWindow, e: MotionEvent, resize: Boolean) {
    val action = e.actionMasked
    if (ending || resizing || !slots.primaryCard(w.id)) return
    val card = slots.card(w.id) ?: return
    if (action == MotionEvent.ACTION_DOWN) {
        if (!card.effectiveFreeform()) return
        select(w)
        w.cancelTouch()
        windowDrag.windowId = w.id
        windowDrag.original = card.placements[w.windowId]
        windowDrag.offsetX = e.rawX
        windowDrag.offsetY = e.rawY
        return
    }
    if (windowDrag.windowId != w.id) return
    val original = windowDrag.original ?: return
    if (action == MotionEvent.ACTION_MOVE) {
        val area = target(0)
        val dx = (e.rawX - windowDrag.offsetX) / area.width()
        val dy = (e.rawY - windowDrag.offsetY) / area.height()
        slots.place(
            w.id,
            if (resize) {
                WindowPlacement.bounded(
                    original.x, original.y, original.width + dx, original.height + dy,
                )
            } else {
                WindowPlacement.bounded(original.x + dx, original.y + dy, original.width, original.height)
            },
        )
        val to = windowTarget(w) ?: return
        w.x.snap(to.left.toDouble())
        w.y.snap(to.top.toDouble())
        w.width.snap(to.width().toDouble())
        w.height.snap(to.height().toDouble())
        applyFrame()
    }
    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        if (action == MotionEvent.ACTION_CANCEL) {
            slots.place(w.id, original)
        } else if (!resize) {
            scene.getLocationOnScreen(controlLocation)
            val x = e.rawX - controlLocation[0]
            val y = e.rawY - controlLocation[1]
            if (if (style.railRight) x > scene.width - railWidth() else x < railWidth()) {
                var destination: AppWindow? = null
                for (candidate in windows) {
                    if (slots.primaryCard(candidate.id)) continue
                    val b = target(slots.slotOf(candidate.id))
                    if (y >= b.top && y <= b.bottom) {
                        destination = candidate
                        break
                    }
                }
                if (destination != null) slots.moveMember(w.id, destination.id) else slots.detach(w.id)
                layoutDirty = true
            }
        }
        windowDrag.windowId = null
        windowDrag.original = null
        if (resize || layoutDirty) {
            layoutDirty = true
            relayout(true)
        }
        arrange(true)
        changed()
        focusCurrent()
    }
}

internal fun StageScreen.cycleWindow(reverse: Boolean) {
    if (windows.isEmpty()) return
    val index = max(0, windows.indexOf(inputTarget()))
    val next = (index + (if (reverse) -1 else 1) + windows.size) % windows.size
    select(windows[next]) { arrange(true) }
}

internal fun StageScreen.showShortcuts() {
    ShortcutsPanel.show(host, touchGesturesEnabled, { touchGesturesEnabled = !touchGesturesEnabled }, {
        showWorkbenchDialog(it)
    })
}

internal fun StageScreen.genericMotion(w: AppWindow, e: MotionEvent): Boolean {
    if (ending || !w.ready || w.removed || w.closing || w.inputResize != null ||
        w.fullscreenPreview != null || stageSurfaceBlocksInput(w) || railNeedsResume(w)
    ) {
        return false
    }
    val remote = service ?: return false
    if (if (parallelMode()) parallelTile(w) < 0 else !slots.primaryCard(w.id)) return false
    return try {
        remote.liveTouch(w.display, e, session)
        true
    } catch (error: Exception) {
        false
    }
}
