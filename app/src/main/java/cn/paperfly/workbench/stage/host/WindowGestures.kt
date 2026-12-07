package cn.paperfly.workbench.stage.host

import android.view.MotionEvent
import cn.paperfly.workbench.model.WindowPlacement
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.adaptFullscreenPrimary
import cn.paperfly.workbench.stage.host.applyFrame
import cn.paperfly.workbench.stage.host.applyParallelFrame
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.changed
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.focusParallelWindow
import cn.paperfly.workbench.stage.host.handleRailTouch
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.parallelTile
import cn.paperfly.workbench.stage.host.railNeedsResume
import cn.paperfly.workbench.stage.host.railWidth
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.release
import cn.paperfly.workbench.stage.host.resumeRailCard
import cn.paperfly.workbench.stage.host.retryStageWindow
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.select
import cn.paperfly.workbench.stage.host.stageSurfaceBlocksInput
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.updateTitle
import cn.paperfly.workbench.stage.host.windowTarget
import cn.paperfly.workbench.stage.window.AppWindow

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
    if (w.inputResize != null || w.fullscreenPreviewBitmap != null) return true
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
