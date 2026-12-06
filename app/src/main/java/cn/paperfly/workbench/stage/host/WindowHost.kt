package cn.paperfly.workbench.stage.host

import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.widget.FrameLayout
import android.widget.Toast
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.home.AppLaunchEntries
import cn.paperfly.workbench.home.AppPanel
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WindowArrangements
import cn.paperfly.workbench.model.WindowPlacement
import cn.paperfly.workbench.stage.InstancePolicy
import cn.paperfly.workbench.stage.ParallelSession
import cn.paperfly.workbench.stage.WindowArrangementPanel
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.cardMembers
import cn.paperfly.workbench.stage.host.cardName
import cn.paperfly.workbench.stage.host.changed
import cn.paperfly.workbench.stage.host.dismissDockInteraction
import cn.paperfly.workbench.stage.host.editGroup
import cn.paperfly.workbench.stage.host.finishSplitPreview
import cn.paperfly.workbench.stage.host.focusInputTarget
import cn.paperfly.workbench.stage.host.focusPicker
import cn.paperfly.workbench.stage.host.focusedParallelCardId
import cn.paperfly.workbench.stage.host.groupChanged
import cn.paperfly.workbench.stage.host.inputTarget
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.railNeedsResume
import cn.paperfly.workbench.stage.host.recentAppsForPicker
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.release
import cn.paperfly.workbench.stage.host.requestParallelSelection
import cn.paperfly.workbench.stage.host.resizeSurface
import cn.paperfly.workbench.stage.host.resumeRailCard
import cn.paperfly.workbench.stage.host.retryStageWindow
import cn.paperfly.workbench.stage.host.retryWindow
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.scheduleLoads
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.stage.host.showParallelSlotPicker
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.stageSurfaceBlocksInput
import cn.paperfly.workbench.stage.host.syncParallelEdgeGesture
import cn.paperfly.workbench.stage.host.syncParallelTiles
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.updateDockHold

internal fun StageScreen.addApp(component: String) = addApp(component, null)

internal fun StageScreen.addApp(component: String, targetCardId: String?) {
    if (AppTarget(component).packageName == host.packageName) return
    for (w in windows) {
        if (AppTarget(w.component).packageName == AppTarget(component).packageName) {
            selectFromPicker(w, targetCardId)
            return
        }
    }
    if (parallelMode() && targetCardId == null && parallelTiles.needsReplacementTarget(component)) {
        showParallelSlotPicker(null, component)
        return
    }
    val added = addTarget(AppTarget(component))
    if (added != null) {
        if (!parallelMode()) slots.select(added.id)
        selectFromPicker(added, targetCardId)
    }
}

internal fun StageScreen.selectFromPicker(w: AppWindow, targetCardId: String?) {
    if (parallelMode()) {
        val card = slots.card(w.id)
        if (targetCardId == null && card != null && parallelTiles.needsReplacementTarget(card.id)) {
            showParallelSlotPicker(w, null)
            return
        }
        requestParallelSelection(w, targetCardId)
    } else {
        select(w)
    }
}

internal fun StageScreen.addTarget(target: AppTarget): AppWindow? {
    val component = target.component
    val name = ComponentName.unflattenFromString(component)
    if (name == null || name.packageName == host.packageName) return null
    for (w in windows) {
        if (w.windowId == target.id) {
            select(w)
            return null
        }
    }
    val packages = host.packageManager
    val info = AppLaunchEntries.find(packages, name)
    val label = if (info == null) name.packageName + " · 暂不可用" else AppLaunchEntries.label(packages, info)
    val w = AppWindow(windowHost, nextId++, target, label)
    windows.add(w)
    draft?.addInstance(target)
    slots.add(w.id, target.id)
    if (parallelMode()) {
        syncParallelTiles()
        layoutDirty = true
    }
    resizeSurface(w, false, presentation.workspaceFullscreen())
    w.available = info != null
    scene.addView(w, FrameLayout.LayoutParams(w.canvasWidth, w.canvasHeight))
    scene.addView(w.badge, FrameLayout.LayoutParams(dp(30f), dp(30f)))
    scene.addView(w.chrome, FrameLayout.LayoutParams(1, 1))
    if (info != null) {
        val generation = w.metadataGeneration
        icons.execute {
            val icon = loadAppIcon(info)
            main.post {
                if (!ending && !w.removed && generation == w.metadataGeneration && icon != null) {
                    w.badge.icon.setImageDrawable(icon)
                    w.cover.icon(icon)
                    refreshDock()
                }
            }
        }
    }
    if (!restoring) {
        arrange(true)
        changed()
    }
    return w
}

internal fun StageScreen.select(w: AppWindow) = select(w, null)

internal fun StageScreen.select(w: AppWindow, after: Runnable?) {
    if (ending || w.removed || w.closing) return
    if (stageSurfaceBlocksInput(w)) {
        if (stageSurfaceResumePending) {
            deferredStageSelection = w
            deferredStageSelectionAfter = after
        } else {
            retryStageWindow(w)
        }
        return
    }
    if (parallelMode()) {
        requestParallelSelection(w, focusedParallelCardId())
        return
    }
    resumeRailCard(w, { if (!parallelMode()) selectNow(w, after) }, null)
}

internal fun StageScreen.selectNow(w: AppWindow, after: Runnable?) {
    if (ending || w.removed || w.closing) return
    keyboard.release(service, session)
    draft?.options(draft!!.snapshot().options.remember(w.component))
    if (!w.ready) {
        saveState()
        arrange(true)
        refreshDock()
        pendingSelection = w.id
        if (w.failed) {
            retryWindow(w)
            return
        }
        w.load?.let { loads.prioritize(it) }
        scheduleLoads()
        notice("正在打开 " + w.name)
        syncRailActivity()
        return
    }
    pendingSelection = -1
    for (other in windows) other.cancelTouch()
    val wasPrimary = slots.primaryCard(w.id)
    val selected = slots.select(w.id)
    if (selected) {
        presentation.deferPrimaryCanvas(wasPrimary)
        arrange(true)
        if (!wasPrimary) finishSplitPreview()
        android.util.Log.i(
            "WorkbenchScene", "SELECT id=${w.id} display=${w.display} at=${SystemClock.uptimeMillis()}",
        )
    }
    focusCurrent()
    updateTitle()
    refreshDock()
    saveState()
    appPanel?.refresh()
    after?.run()
    syncRailActivity()
}

internal fun StageScreen.notice(message: String) {
    if (!ending) Toast.makeText(host, message, Toast.LENGTH_SHORT).show()
}

internal fun StageScreen.updateTitle() {
    for (w in windows) if (w.id == slots.primary()) toolbar.appName(cardName(w))
}

internal fun StageScreen.remove(w: AppWindow) {
    if (w.removed) return
    if (parallelSelection?.window === w) parallelSelection = null
    if (parallelUi.focusedId == w.id) {
        keyboard.release(service, session)
        parallelUi.focusedId = null
    }
    val previousPrimary = slots.primary()
    stageSurfaceFailures.remove(w.display)
    if (deferredStageSelection === w) {
        deferredStageSelection = null
        deferredStageSelectionAfter = null
    }
    railActivity.invalidate()
    railActivity.forget(w.display)
    railActivityFailed = false
    liveReflow = true
    w.clearRailFrame()
    w.removed = true
    w.load?.let { loads.cancel(it, SystemClock.uptimeMillis()) }
    w.cancelTouch()
    canvasBudget.release(w.id)
    windows.remove(w)
    slots.remove(w.id)
    layoutDirty = true
    scene.removeView(w)
    scene.removeView(w.badge)
    scene.removeView(w.chrome)
    if (pendingSelection == w.id) pendingSelection = -1
    if (railGesture.cardId == w.id) {
        railGesture.cardId = null
        railGesture.tracking = false
    }
    val remote = service
    if (remote != null && w.display >= 0) {
        worker.execute {
            try {
                remote.closeLiveWindow(w.display, session)
            } catch (ignored: Exception) {
            } finally {
                main.post { focusCurrent() }
            }
        }
    }
    val promoted = primary()
    arrange(true)
    if (promoted != null && promoted.id != previousPrimary && railNeedsResume(promoted)) {
        resumeRailCard(promoted, { focusCurrent() }, null)
    } else {
        focusCurrent()
    }
    changed()
}

internal fun StageScreen.byId(id: Int): AppWindow? {
    for (w in windows) if (w.id == id) return w
    return null
}

internal fun StageScreen.pickApp() = pickApp(null)

internal fun StageScreen.pickApp(targetCardId: String?) {
    if (ending) return
    if (appPanel?.isShowing == true) return
    dismissDockInteraction()
    setParallelControlsVisible(false)
    parallelSelection = null
    val panel = AppPanel(host, object : AppPanel.Host {
        override fun selected(): List<AppPanel.Item> {
            val result = ArrayList<AppPanel.Item>()
            for (i in 0 until slots.size()) {
                for (w in windows) {
                    if (slots.slotOf(w.id) != i) continue
                    val card = slots.card(w.id)
                    result.add(
                        AppPanel.Item(
                            w.id, w.component,
                            w.name + if ((card?.apps?.size ?: 0) > 1) " · 组合" else "",
                            if (parallelMode()) w === inputTarget() else i == 0,
                            w.ready, w.failed, i, slots.size(),
                        ),
                    )
                }
            }
            return result
        }

        override fun add(component: String) = addApp(component, targetCardId)

        override fun remove(id: Int) {
            byId(id)?.let { this@pickApp.remove(it) }
        }

        override fun move(id: Int, delta: Int) {
            if (slots.moveSide(id, delta)) {
                arrange(true)
                changed()
            }
        }

        override fun select(id: Int) {
            byId(id)?.let { selectFromPicker(it, targetCardId) }
        }
    }).forWorkbench { recentAppsForPicker() }
    if (targetCardId != null) {
        for (w in windows) {
            if (slots.card(w.id)?.id == targetCardId) {
                panel.replacing(cardName(w))
                break
            }
        }
    } else if (parallelMode() && parallelTiles.size() == ParallelSession.MAX_VISIBLE) {
        panel.replacingAny()
    }
    appPanel = panel
    activeDialog = panel
    syncParallelEdgeGesture()
    panel.setOnDismissListener {
        if (activeDialog === panel) activeDialog = null
        if (appPanel === panel) appPanel = null
        recoverAfterDialog()
    }
    panel.show()
    backGesture.watchDialog(panel)
    focusPicker()
    updateDockHold()
}

internal fun StageScreen.focusCurrent() {
    if (ending || externalPicker || paused || stopped || stageSurfaceResumePending) return
    if (activeDialog?.isShowing == true) focusPicker() else focusInputTarget()
}

internal fun StageScreen.recoverAfterDialog() {
    updateDockHold()
    syncParallelEdgeGesture()
    focusCurrent()
    syncRailActivity()
}

internal fun StageScreen.newInstance(w: AppWindow) {
    try {
        val info = AppLaunchEntries.find(host.packageManager, ComponentName.unflattenFromString(w.component))
        if (info == null) {
            notice("暂时无法新建窗口")
            return
        }
        if (!InstancePolicy.supports(info.launchMode)) {
            notice("此应用限制单一任务，无法新建独立窗口")
            return
        }
        addTarget(AppTarget(java.util.UUID.randomUUID().toString(), w.component))
    } catch (error: Exception) {
        notice("暂时无法新建窗口")
    }
}

internal fun StageScreen.toggleFreeform() {
    val w = primary() ?: return
    val card = slots.card(w.id) ?: return
    if (card.apps.size < 2) return
    slots.freeform(w.id, !card.effectiveFreeform())
    groupChanged()
}

internal fun StageScreen.arrangementPanel() {
    val current = primary() ?: return
    val card = slots.card(current.id) ?: return
    if (card.apps.size < 2) return
    showWorkbenchDialog(
        WindowArrangementPanel.create(host, card.effectiveFreeform(), object : WindowArrangementPanel.Actions {
            override fun split() = editGroup()
            override fun freeform() = toggleFreeform()
            override fun tile() = arrangeGroup(false)
            override fun cascade() = arrangeGroup(true)
        }),
    )
}

internal fun StageScreen.arrangeGroup(cascade: Boolean) {
    val current = primary() ?: return
    val members = cardMembers(current)
    if (members.size < 2) return
    if (members.size > 36 && !cascade) {
        notice("请先将此组拆分后平铺")
        return
    }
    slots.freeform(current.id, true)
    for (i in members.indices) {
        slots.place(
            members[i].id,
            if (cascade) {
                WindowPlacement.initial(i, members.size)
            } else {
                cn.paperfly.workbench.model.WindowArrangements.tile(
                    i, members.size, scene.width > scene.height,
                )
            },
        )
    }
    groupChanged()
}

internal fun StageScreen.loadAppIcon(info: ActivityInfo): Drawable? = try {
    info.loadIcon(host.packageManager)
} catch (unavailable: RuntimeException) {
    null
}
