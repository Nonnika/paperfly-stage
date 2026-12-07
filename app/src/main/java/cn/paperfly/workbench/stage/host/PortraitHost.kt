package cn.paperfly.workbench.stage.host

import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowInsets
import android.widget.Toast
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.stage.StageScreen.Companion.PORTRAIT_PROBE_INTERVAL_MS
import cn.paperfly.workbench.model.WorkspaceLibrary.PortraitChoice
import cn.paperfly.workbench.stage.CanvasSize
import cn.paperfly.workbench.stage.PortraitCompatibility
import cn.paperfly.workbench.stage.WindowCanvasPolicy
import cn.paperfly.workbench.stage.host.canvasSettling
import cn.paperfly.workbench.stage.host.layout
import cn.paperfly.workbench.stage.host.memberBounds
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.resizeCanvas
import cn.paperfly.workbench.stage.host.setFullscreen
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.windowTarget

internal fun StageScreen.portraitSceneSettled(): Boolean {
    val insets = scene.rootWindowInsets
    return started && !ending && !paused && !stopped && !externalPicker && !restoring && !animating &&
        lastFrameNanos == 0L && !resizing && !layoutDirty && !canvasSettling() && !railGesture.tracking &&
        !dockDragging && windowDrag.windowId == null && splitPreview == null && !parallelMode() &&
        (insets == null || !insets.isVisible(WindowInsets.Type.ime())) &&
        activeDialog?.isShowing != true && !dockPopover.isShowing()
}

internal fun StageScreen.canInspectPortrait(w: AppWindow?): Boolean {
    return w != null && w.ready && w.frames > 0 && w.display > 0 && !w.removed && !w.closing &&
        !w.touching && !w.activityPaused &&
        !WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, w.component)
}

internal fun StageScreen.checkPortraitCompatibility() {
    if (ending || paused || stopped) return
    main.postDelayed(portraitTick, PORTRAIT_PROBE_INTERVAL_MS)
    if (!portraitSceneSettled()) {
        portraitHint.hide()
        return
    }
    if (service == null || portraitProbePending) return
    val focused = primary()
    var next: AppWindow? = null
    val updates = ArrayList<AppWindow>()
    for (w in windows) {
        if (!canInspectPortrait(w)) continue
        if (w.portraitChoiceChanged && !w.portraitImeVisible) {
            w.portraitChoiceChanged = false
            if (w.portraitCanvas || w.portraitChoice == PortraitChoice.PORTRAIT) updates.add(w)
        }
        if (w === focused || w.portraitCanvas || w.portraitChoice == PortraitChoice.PORTRAIT) {
            if (next == null || w.portraitProbedAt < next.portraitProbedAt) next = w
        }
    }
    if (updates.isNotEmpty()) {
        portraitHint.hide()
        resizeCanvas(
            CanvasSize.nativeDisplay(logicalWidth, logicalHeight, density), true,
            presentation.workspaceFullscreen(), false, updates,
        )
        if (resizing) return
    }
    updatePortraitHint(focused)
    next?.let { probePortraitLayout(it) }
}

internal fun StageScreen.probePortraitLayout(w: AppWindow) {
    val remote = service ?: return
    val display = w.display
    val revision = w.canvasRevision
    val width = w.canvasWidth
    val height = w.canvasHeight
    val inputGeneration = w.portraitInputGeneration
    w.portraitProbedAt = SystemClock.uptimeMillis()
    portraitProbePending = true
    worker.execute {
        var response: Bundle
        try {
            response = remote.liveActivityLayout(display, session)
        } catch (error: Exception) {
            response = Bundle.EMPTY
        }
        val report = response
        main.post {
            portraitProbePending = false
            if (!portraitSceneSettled() || service !== remote || !canInspectPortrait(w) ||
                w.display != display || revision != w.canvasRevision ||
                width != w.canvasWidth || height != w.canvasHeight ||
                inputGeneration != w.portraitInputGeneration
            ) {
                return@post
            }
            val component = report.getString("component")
            w.portraitSourceValid = component != null && report.getBoolean("success") &&
                report.getInt("canvasWidth") == width && report.getInt("canvasHeight") == height &&
                report.getInt("densityDpi") == w.canvasDensity
            w.portraitImeKnown = report.containsKey("imeVisible")
            w.portraitImeVisible = report.getBoolean("imeVisible")
            if (w.portraitSourceValid && !w.portraitImeVisible && component != null) {
                val layout = PortraitCompatibility.ActivityLayout(
                    component, report.getBoolean("fixedPortrait"), report.getBoolean("letterboxed"),
                    report.getInt("left"), report.getInt("top"), report.getInt("right"), report.getInt("bottom"),
                )
                if (w.portraitLayout.observe(layout, width, height)) w.portraitChoiceChanged = true
            }
            if (w === primary()) updatePortraitHint(w)
        }
    }
}

internal fun StageScreen.updatePortraitHint(w: AppWindow?) {
    val card = w?.let { slots.card(it.id) }
    if (!canInspectPortrait(w) || card == null || card.effectiveFreeform() ||
        w!!.portraitSourceValid.not() || !w.portraitImeKnown || w.portraitImeVisible ||
        w.portraitChoiceChanged || savingPortraitChoices.contains(w.packageName)
    ) {
        portraitHint.hide()
        return
    }
    if (w.portraitCanvas) {
        if (!presentation.workspaceFullscreen() && !w.portraitFullscreenHintDismissed &&
            PortraitCompatibility.needsMoreHeight(w.canvasWidth, host.resources.displayMetrics.densityDpi)
        ) {
            portraitHint.place(
                memberBounds(w, target(0)), windowTarget(w), true,
                host.resources.displayMetrics.density,
                onAccept = { if (primary() === w && portraitSceneSettled()) setFullscreen(true) },
                onFollow = { w.portraitFullscreenHintDismissed = true },
            )
            return
        }
    } else if (!portraitChoices.containsKey(w.packageName) &&
        w.portraitLayout.isNarrowLetterbox(w.canvasWidth, w.canvasHeight, w.canvasDensity) &&
        w.portraitLayout.canAdapt(w.canvasWidth.toFloat(), w.canvasHeight.toFloat(), w.canvasDensity)
    ) {
        val pane = windowTarget(w) ?: return
        portraitHint.place(
            pane, w.portraitLayout.content(pane, w.canvasWidth, w.canvasHeight), false,
            host.resources.displayMetrics.density,
            onAccept = { choosePortraitFromHint(w, PortraitChoice.PORTRAIT) },
            onFollow = { choosePortraitFromHint(w, PortraitChoice.FOLLOW) },
        )
        return
    }
    portraitHint.hide()
}

internal fun StageScreen.choosePortraitFromHint(w: AppWindow, choice: PortraitChoice) {
    if (primary() === w && portraitSceneSettled() && canInspectPortrait(w) && w.portraitSourceValid) {
        savePortraitChoice(w.packageName, w, choice)
    }
}

internal fun StageScreen.savePortraitChoice(packageName: String, window: AppWindow?, choice: PortraitChoice?) {
    if (!savingPortraitChoices.add(host.packageName)) return
    portraitHint.hide()
    persistence.setPortraitChoice(host.packageName, choice, { library ->
        savingPortraitChoices.remove(host.packageName)
        if (ending) return@setPortraitChoice
        portraitChoices = library.portraitChoices
        if (window != null && !window.removed && windows.contains(window)) {
            window.portraitChoice = choice
            window.portraitChoiceChanged = true
            window.portraitFullscreenHintDismissed = false
            window.portraitProbedAt = 0
        }
        if (!paused && !stopped) {
            main.removeCallbacks(portraitTick)
            main.post(portraitTick)
        }
    }, { message ->
        savingPortraitChoices.remove(host.packageName)
        if (!ending) Toast.makeText(host, message, Toast.LENGTH_LONG).show()
    })
}
