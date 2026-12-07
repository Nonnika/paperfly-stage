package cn.paperfly.workbench.stage.host

import android.app.Dialog
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.Toast
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.StageScreen.Companion.active
import cn.paperfly.workbench.home.WorkspaceManager
import cn.paperfly.workbench.home.WorkspaceStylePanel
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.ParallelLayout.Axis
import cn.paperfly.workbench.stage.SplitCardPanel
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.byId
import cn.paperfly.workbench.stage.host.cardName
import cn.paperfly.workbench.stage.host.changed
import cn.paperfly.workbench.stage.host.connect
import cn.paperfly.workbench.stage.host.dismissDockInteraction
import cn.paperfly.workbench.stage.host.finishSplitPreview
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.focusPicker
import cn.paperfly.workbench.stage.host.inputTarget
import cn.paperfly.workbench.stage.host.leave
import cn.paperfly.workbench.stage.host.memoryPolicy
import cn.paperfly.workbench.stage.host.onParallelModeChanged
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.parallelTile
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.recoverAfterDialog
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.release
import cn.paperfly.workbench.stage.host.resumeRailCard
import cn.paperfly.workbench.stage.host.sameSplitPreview
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.stage.host.stopAnimation
import cn.paperfly.workbench.stage.host.syncParallelEdgeGesture
import cn.paperfly.workbench.stage.host.updateDockHold
import cn.paperfly.workbench.ui.WorkbenchDialog

internal fun StageScreen.saveState() {
    val components = ArrayList<String>()
    val stats = org.json.JSONArray()
    val inputFocus = inputTarget()
    for (i in 0 until slots.size()) {
        for (w in windows) {
            if (slots.slotOf(w.id) != i) continue
            components.add(w.windowId)
            try {
                stats.put(
                    org.json.JSONObject().put("name", w.name).put("slot", i).put("display", w.display)
                        .put("frames", w.frames).put("component", w.component).put("windowId", w.windowId)
                        .put("logicalWidth", w.canvasWidth).put("logicalHeight", w.canvasHeight)
                        .put("bufferEdge", w.bufferEdge).put("cardId", slots.card(w.id)?.id)
                        .put("focused", slots.primary() == w.id)
                        .put("x", w.x.value).put("y", w.y.value).put("width", w.width.value)
                        .put("parallelTile", if (parallelMode()) parallelTile(w) else -1)
                        .put("inputFocused", w === inputFocus)
                        .put("corners", projectedCorners(w, w.canvasWidth, w.canvasHeight)),
                )
            } catch (ignored: Exception) {
            }
        }
    }
    if (draft != null && started) {
        draft!!.orderVisible(components)
        queueWorkspaceSave()
    }
    host.getSharedPreferences("workspace", android.content.Context.MODE_PRIVATE).edit()
        .putString("visible_components", org.json.JSONArray(components).toString())
        .putString("live_scene", stats.toString()).putBoolean("canvas_resizing", resizing)
        .putInt("animation_frames", animationFrames)
        .putBoolean("live_fullscreen", presentation.workspaceFullscreen())
        .putBoolean("live_parallel", parallelMode())
        .putBoolean("live_parallel_controls_collapsed", parallelMode() && !presentation.parallelControlsVisible())
        .putBoolean("live_parallel_edge_hidden", parallelMode() && presentation.parallelEdgeHidden())
        .putInt("parallel_pair_axis", presentation.parallelPairAxis())
        .putFloat("parallel_columns", presentation.parallelFraction(Axis.COLUMNS))
        .putFloat("parallel_rows", presentation.parallelFraction(Axis.ROWS))
        .putFloat("parallel_trailing_rows", presentation.parallelFraction(Axis.TRAILING_ROWS))
        .putInt("scene_width", scene.width).putInt("scene_height", scene.height).apply()
}

internal fun StageScreen.queueWorkspaceSave() {
    val currentDraft = draft ?: return
    if (!started) return
    val snapshot = currentDraft.snapshot()
    if (snapshot != lastQueuedDraft) {
        lastQueuedDraft = snapshot
        persistence.saveCurrent(snapshot) { saveFailed(it) }
    }
}

internal fun StageScreen.projectedCorners(view: View, width: Int, height: Int): org.json.JSONArray {
    val points = floatArrayOf(0f, 0f, width.toFloat(), 0f, width.toFloat(), height.toFloat(), 0f, height.toFloat())
    view.matrix.mapPoints(points)
    val result = org.json.JSONArray()
    for (i in points.indices) result.put(points[i] + if (i % 2 == 0) view.left else view.top)
    return result
}

/** Lets a showing dialog swap itself out when a panel's options change. */
internal var dialogRefresher: (Runnable) -> Unit = { it.run() }

internal fun StageScreen.showWorkbenchDialog(dialog: Dialog) {
    portraitHint.hide()
    dismissDockInteraction()
    (dialog as? WorkbenchDialog)?.preferHostSurface()
    activeDialog = dialog
    syncParallelEdgeGesture()
    dialogRefresher = { relaunch ->
        dialog.setOnDismissListener(null)
        dialog.dismiss()
        activeDialog = null
        relaunch.run()
    }
    dialog.setOnDismissListener {
        if (activeDialog === dialog) activeDialog = null
        if (stageMenuDialog === dialog) {
            stageMenuDialog = null
            setParallelControlsVisible(false)
        }
        if (memoryDialog === dialog) {
            memoryDialog = null
            memoryRows = null
        }
        if (!memoryPolicy().active()) main.removeCallbacks(memoryTick)
        recoverAfterDialog()
    }
    dialog.show()
    backGesture.watchDialog(dialog)
    focusPicker()
    updateDockHold()
}

internal fun StageScreen.manageWorkspaces() {
    val currentDraft = draft ?: return
    saveState()
    WorkspaceManager(host, currentDraft.snapshot(), { showWorkbenchDialog(it) }, { applyDefinition(it) }).display()
}

internal fun StageScreen.editStyle() {
    if (draft != null) {
        WorkspaceStylePanel.show(host, style, parallelMode(), { showWorkbenchDialog(it) }, { value, parallel ->
            applyAppearance(value, parallel)
        }, { chooseBackground() })
    }
}

internal fun StageScreen.applyAppearance(value: WorkspaceStyle, parallel: Boolean) {
    val modeChanged = presentation.setParallelMode(parallel)
    if (modeChanged) {
        parallelUi.layoutChanged = true
        splitDivider.cancel()
        splitCommitting = false
        splitPreview = null
        pendingSelection = -1
        onParallelModeChanged()
        liveReflow = true
    }
    if (value != style) {
        applyStyle(value)
    } else if (modeChanged) {
        layoutDirty = true
        relayout(true)
    }
}

internal fun StageScreen.applyStyle(value: WorkspaceStyle) {
    style = value
    draft?.style(value)
    background.apply(host, backdropHost, style)
    layoutDirty = true
    relayout(true)
    saveState()
}

internal fun StageScreen.chooseBackground() {
    externalPicker = true
    imagePicking = true
    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
        .addCategory(Intent.CATEGORY_OPENABLE)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    try {
        host.startActivityForResult(intent, 501)
    } catch (error: Exception) {
        externalPicker = false
        imagePicking = false
        Toast.makeText(host, "无法打开图片选择器", Toast.LENGTH_LONG).show()
    }
}

internal fun StageScreen.applyDefinition(definition: WorkspaceDefinition) {
    if (ending) return
    presentation.clearPrimaryCanvasRequest()
    railActivity.invalidate()
    railActivityFailed = false
    stopAnimation()
    loads.clear(SystemClock.uptimeMillis())
    main.removeCallbacks(loadTick)
    pendingSelection = -1
    railGesture.tracking = false
    railGesture.offset = 0f
    dismissDockInteraction()
    parallelSelection = null
    if (parallelUi.focusedId != null) {
        keyboard.release(service, session)
        parallelUi.focusedId = null
    }
    parallelTiles.clear()
    activeDialog?.dismiss()
    for (w in windows) {
        railActivity.forget(w.display)
        w.activityPaused = false
        w.clearRailFrame()
        w.cancelTouch()
        w.removed = true
        scene.removeView(w)
        scene.removeView(w.badge)
        scene.removeView(w.chrome)
    }
    windows.clear()
    draft = WorkspaceDraft(definition)
    slots.bind(draft!!)
    lastQueuedDraft = definition
    persistence.saveCurrent(definition) { saveFailed(it) }
    style = definition.style
    background.apply(host, backdropHost, style)
    initial = draft!!.targets()
    started = false
    val remote = service
    worker.execute {
        try {
            remote?.closeLiveStage(session)
        } catch (ignored: Exception) {
        }
        main.post {
            if (!ending) {
                layoutDirty = true
                relayout()
                connect()
            }
        }
    }
}

internal fun StageScreen.editGroup() {
    val current = primary()
    if (current == null) {
        pickApp()
        return
    }
    val card = slots.card(current.id) ?: return
    val choices = ArrayList<SplitCardPanel.Item>()
    for (w in windows) {
        if (!slots.primaryCard(w.id) && slots.representative(w.id) == w.id) {
            choices.add(SplitCardPanel.Item(w.id, cardName(w)))
        }
    }
    showWorkbenchDialog(
        SplitCardPanel.create(host, card, cardName(current), choices,
            { slots.splitPrimary(); groupChanged() },
            { id ->
                byId(id)?.let { w ->
                    resumeRailCard(w, { slots.mergeIntoPrimary(id); groupChanged() }, null)
                }
            },
            { ratio, axis ->
                slots.splitOptions(ratio, axis)
                groupChanged()
            },
        ),
    )
}

internal fun StageScreen.groupChanged() {
    val w = primary()
    val card = w?.let { slots.card(it.id) }
    val preview = splitPreview
    if (splitCommitting && (!sameSplitPreview(card) || (preview != null && card != null && preview.weights != card.weights))) {
        splitCommitting = false
        splitPreview = null
    }
    railActivity.invalidate()
    railActivityFailed = false
    layoutDirty = true
    relayout(true)
    arrange(true)
    focusCurrent()
    changed()
    finishSplitPreview()
}

internal fun StageScreen.configurationFailed(message: String) {
    if (ending || host.isFinishing || host.isDestroyed) return
    Toast.makeText(host, message, Toast.LENGTH_LONG).show()
    leave()
}

internal fun StageScreen.saveFailed(message: String) {
    lastQueuedDraft = null
    if (ending || host.isFinishing || host.isDestroyed || saveErrorShown) return
    saveErrorShown = true
    Toast.makeText(host, message, Toast.LENGTH_LONG).show()
}
