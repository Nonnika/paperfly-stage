package cn.paperfly.workbench.stage.host

import android.content.ComponentName
import android.os.SystemClock
import cn.paperfly.workbench.home.AppLaunchEntries
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.finishSplitPreview
import cn.paperfly.workbench.stage.host.loadAppIcon
import cn.paperfly.workbench.stage.host.loadDockRecents
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.resizeSurface
import cn.paperfly.workbench.stage.host.updateTitle
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.stage.window.LoadRequest

internal fun StageScreen.packageChanged(packageName: String) {
    if (ending) return
    dockCatalog.invalidate()
    loadDockRecents()
    refreshDock()
    val packages = host.packageManager
    for (w in ArrayList(windows)) {
        if (w.packageName != host.packageName) continue
        val generation = ++w.metadataGeneration
        icons.execute {
            val info = AppLaunchEntries.find(packages, ComponentName.unflattenFromString(w.component))
            val readyToRetry = info != null
            val label = if (readyToRetry) {
                AppLaunchEntries.label(packages, info!!)
            } else {
                host.packageName + " · 暂不可用"
            }
            val title = label + if (w.additionalInstance) " · 新窗口" else ""
            val loadedIcon = if (readyToRetry) loadAppIcon(info!!) else null
            main.post {
                if (ending || w.removed || generation != w.metadataGeneration) return@post
                w.available = readyToRetry
                w.name = title
                w.name = title
                w.overlay.chrome(
                    w.overlay.chromeVisible.value, w.overlay.chromeX.value, w.overlay.chromeY.value,
                    w.overlay.chromeWidth.value, w.overlay.chromeHeight.value, w.overlay.chromeZ.value, title,
                )
                w.cover.name(title)
                w.contentDescription = "应用窗口：$title"
                namingDefinition = null
                if (loadedIcon != null) {
                    w.icon = loadedIcon
                    w.overlay.badgeIconChanged()
                    w.cover.icon(loadedIcon)
                }
                if (!readyToRetry) {
                    w.cancelTouch()
                    w.load?.let { loads.cancel(it, SystemClock.uptimeMillis()) }
                    w.failed = true
                    w.ready = false
                    w.cover.showStatus("应用暂不可用 · 配置已保留")
                } else if (w.failed) {
                    retryWindow(w)
                }
                updateTitle()
                refreshDock()
                arrange(false)
            }
        }
    }
}

internal fun StageScreen.retryWindow(w: AppWindow) {
    if (ending || w.removed || w.activeSurface == null || w.retrying || !w.available) return
    val remote = service
    if (w.failed && w.display >= 0 && remote != null) {
        w.retrying = true
        val display = w.display
        worker.execute {
            var closed = false
            try {
                closed = "会话已结束" != remote.closeLiveWindow(display, session)
            } catch (ignored: Exception) {
            }
            val completed = closed
            main.post {
                w.retrying = false
                if (ending || w.removed) return@post
                if (!completed) {
                    w.cover.showStatus("连接中断 · 点按重试")
                    return@post
                }
                w.display = -1
                w.requested = false
                w.frames = 0
                if (w.canvasCommits.interactionDeferred()) {
                    // This is a fresh producer. Open it at the current layout instead of
                    // applying a frame condition that belonged to the released display.
                    w.canvasRevision++
                    w.canvasCommits.clear()
                    w.requestedCanvas = null
                    w.cover.showStatus("正在接续")
                    resizeSurface(w, false, presentation.workspaceFullscreen())
                    finishSplitPreview()
                }
                enqueueRetry(w)
            }
        }
    } else {
        enqueueRetry(w)
    }
}

internal fun StageScreen.enqueueRetry(w: AppWindow) {
    if (w.activeSurface == null || ending || w.removed || !w.available) return
    w.load?.let { loads.cancel(it, SystemClock.uptimeMillis()) }
    w.failed = false
    val request = LoadRequest(w, w.activeSurface!!)
    w.load = request
    loads.add(request)
    loads.prioritize(request)
    scheduleLoads()
}
