package cn.paperfly.workbench.stage.host

import android.os.Bundle
import android.os.SystemClock
import android.view.Surface
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.window.LoadRequest

/**
 * Attaches one card's [android.view.TextureView] to a live application display.
 *
 * Opening runs on the worker thread because it crosses into the privileged helper; the reply is
 * posted back to the main thread and checked against the request's texture before it is applied,
 * so a late answer can never revive a card the user already closed.
 */
internal fun StageScreen.startLoad(request: LoadRequest) {
        val w = request.window
        if (ending || w.removed || w.activeSurface !== request.texture) {
            loads.failed(request, SystemClock.uptimeMillis())
            return
        }
        request.metadataGeneration = w.metadataGeneration
        if (!w.available) {
            w.failed = true
            w.cover.showStatus("应用暂不可用 · 配置已保留")
            failParallelSelection(w)
            loads.failed(request, SystemClock.uptimeMillis())
            return
        }
        val rebind = w.requested
        w.failed = false
        if (!rebind && w.display < 0 && !w.qualityChosen) {
            resizeSurface(w, false, presentation.workspaceFullscreen())
        }
        w.requested = true
        w.cover.showStatus("正在接续")
        val surface = Surface(request.texture)
        val remote = service
        if (remote == null) {
            surface.release()
            loads.failed(request, SystemClock.uptimeMillis())
            return
        }
        val width = w.canvasWidth
        val height = w.canvasHeight
        val dpi = w.canvasDensity
        val bufferEdge = w.plannedBufferEdge
        android.util.Log.i("WorkbenchLoad", "START id=${w.id} rebind=$rebind ${w.component}")
        worker.execute {
            var response: Bundle
            try {
                response = if (rebind) {
                    remote.rebindInstanceSurface(w.windowId, surface, session)
                } else {
                    remote.openLiveInstanceWithBuffer(
                        w.windowId, w.component, surface, width, height, dpi, hostTask, bufferEdge, session,
                    )
                }
            } catch (error: Exception) {
                response = Bundle().apply { putString("detail", error.toString()) }
            } finally {
                surface.release()
            }
            val result = response
            main.post {
                val now = SystemClock.uptimeMillis()
                request.reusedTask = result.getBoolean("reusedTask")
                if (result.getBoolean("success")) {
                    loads.opened(request, now, request.reusedTask)
                    if (w.activeSurface === request.texture && w.frames > 0) loads.frame(request, now)
                } else {
                    loads.failed(request, now)
                }
                android.util.Log.i(
                    "WorkbenchLoad",
                    "OPENED id=${w.id} ok=${result.getBoolean("success")} " +
                        "reused=${result.getBoolean("reusedTask")} frames=${w.frames}",
                )
                if (ending) return@post
                if (w.removed) {
                    if (result.getBoolean("success")) {
                        worker.execute {
                            try {
                                remote.closeLiveWindow(result.getInt("displayId"), session)
                            } catch (ignored: Exception) {
                            }
                        }
                    }
                    scheduleLoads()
                    return@post
                }
                if (result.getBoolean("success")) {
                    val openedDisplay = result.getInt("displayId")
                    if (w.display != openedDisplay) {
                        railActivity.forget(w.display)
                        railActivity.forget(openedDisplay)
                        w.activityPaused = false
                        railActivityFailed = false
                        w.clearRailFrame()
                        w.portraitLayout.reset()
                        w.portraitSourceValid = false
                        w.portraitImeKnown = false
                        w.portraitImeVisible = false
                        w.portraitProbedAt = 0
                    }
                    w.display = openedDisplay
                    w.bufferEdge = result.getInt("bufferEdge")
                    w.sizeRenderTarget()
                    if (w.reflowAfterOpen) {
                        w.reflowAfterOpen = false
                        layoutDirty = true
                    }
                    if (!w.available || request.metadataGeneration != w.metadataGeneration) {
                        w.failed = true
                        w.ready = false
                        if (w.available) retryWindow(w)
                        scheduleLoads()
                        return@post
                    }
                    if (w.activeSurface === request.texture) {
                        w.ready = true
                        w.showFrame()
                        val choosing = pendingSelection == w.id
                        val selected = parallelSelection
                        if (selected != null && selected.window === w) commitParallelSelection(selected)
                        if (choosing) {
                            pendingSelection = -1
                            select(w)
                        }
                        updateTitle()
                        if (!choosing) focusCurrent()
                    }
                } else {
                    w.requested = false
                    w.failed = true
                    w.reflowAfterOpen = false
                    if (!rebind && w.display < 0) {
                        canvasBudget.release(w.id)
                        w.qualityChosen = false
                        w.plannedBufferEdge = 0
                    }
                    failParallelSelection(w)
                    if (w.activeSurface === request.texture) {
                        w.ready = false
                        w.cover.showStatus(result.getString("userMessage") ?: "暂时无法打开 · 点按重试")
                    }
                }
                host.getSharedPreferences("workspace", android.content.Context.MODE_PRIVATE).edit()
                    .putString("last_stage_report", result.getString("detail")).apply()
                changed()
                scheduleLoads()
            }
        }
}
