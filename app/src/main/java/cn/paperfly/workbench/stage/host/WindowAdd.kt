package cn.paperfly.workbench.stage.host

import android.content.ComponentName
import android.widget.FrameLayout
import cn.paperfly.workbench.home.AppLaunchEntries
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.stage.InstancePolicy
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.changed
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.requestParallelSelection
import cn.paperfly.workbench.stage.host.resizeSurface
import cn.paperfly.workbench.stage.host.showParallelSlotPicker
import cn.paperfly.workbench.stage.host.syncParallelTiles
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.window.AppWindow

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

internal fun StageScreen.byId(id: Int): AppWindow? {
    for (w in windows) if (w.id == id) return w
    return null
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
