package cn.paperfly.workbench.stage.host

import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.StageScreen.Companion.active
import cn.paperfly.workbench.stage.CanvasSize
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.host.applyFrame
import cn.paperfly.workbench.stage.host.cancelParallelResize
import cn.paperfly.workbench.stage.host.dismissDockInteraction
import cn.paperfly.workbench.stage.host.endParallelTileDrag
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.layout
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.previewParallelEdge
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.railBottom
import cn.paperfly.workbench.stage.host.railTop
import cn.paperfly.workbench.stage.host.railWidth
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.resizeCanvas
import cn.paperfly.workbench.stage.host.syncParallelEdgeGesture
import cn.paperfly.workbench.stage.host.target
import kotlin.math.max
import kotlin.math.roundToInt

internal fun StageScreen.setFullscreen(value: Boolean) {
    if (ending || presentation.workspaceFullscreen() == value) return
    if (value && primary() == null) {
        pickApp()
        return
    }
    splitDivider.cancel()
    splitPreview = null
    splitCommitting = false
    val scheduleLayout = !fullscreenMotion.waitingForLayout()
    fullscreenMotion.begin(value, scene.left, scene.top, railTop(), railBottom())
    cancelPresentationTouches()
    presentation.setWorkspaceFullscreen(value)
    updatePresentation(scheduleLayout)
}

internal fun StageScreen.cancelPresentationTouches() {
    dismissDockInteraction()
    if (parallelUi.dragId != null) endParallelTileDrag(0f, 0f, false)
    parallelWindowControls.cancelSlotPick(false)
    cancelParallelResize()
    parallelEdgeGesture.cancel()
    backGesture.cancel()
    railGesture.tracking = false
    railGesture.cardId = null
    railGesture.dragArmed = false
    railGesture.dragDirect = false
    main.removeCallbacks(armRailDrag)
    for (w in ArrayList(windows)) {
        w.cancelTouch()
        w.railDragging = false
        if (w.closing) {
            remove(w)
            continue
        }
        w.x.value += w.sweep.value
        w.x.velocity += w.sweep.velocity
        w.sweep.snap(0.0)
        w.y.value += w.sweepY.value
        w.y.velocity += w.sweepY.velocity
        w.sweepY.snap(0.0)
    }
}

internal fun StageScreen.updatePresentation(scheduleLayout: Boolean) {
    railActivity.invalidate()
    scene.rootWindowInsets?.let {
        fullscreenInsets = it.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
    }
    updateStageControls()
    configureFullscreenWindow()
    layoutDirty = true
    // Both directions can change the scene origin. Retarget after its new bounds are known.
    if (scheduleLayout) scene.viewTreeObserver.addOnPreDrawListener(fullscreenLayout)
    scene.requestLayout()
    refreshDock()
    focusCurrent()
}

internal fun StageScreen.layoutFullscreenFrame(): Boolean {
    scene.viewTreeObserver.removeOnPreDrawListener(fullscreenLayout)
    if (ending) {
        fullscreenMotion.cancelLayout()
        return true
    }
    val current = primary()
    fullscreenContentCard = current?.let { slots.card(it.id)?.id }
    val dx = fullscreenMotion.shiftX(scene.left).toDouble()
    val dy = fullscreenMotion.shiftY(scene.top).toDouble()
    val animate = fullscreenMotion.layoutApplied(
        fullscreenMotion.shiftY(scene.top), railTop(), railBottom(),
    ) && !paused && !stopped
    for (w in windows) {
        w.x.value += dx
        w.x.target += dx
        w.y.value += dy
        w.y.target += dy
    }
    applyingFullscreenLayout = true
    try {
        relayout(animate)
        for (w in windows) w.commitCanvasFrame()
        applyFrame()
    } finally {
        applyingFullscreenLayout = false
    }
    return true
}

internal fun StageScreen.finishFullscreenContent() {
    if (fullscreenContentCard == null || fullscreenMotion.waitingForLayout()) return
    for (w in windows) {
        val card = slots.card(w.id)
        if (w.requestedCanvas != null && card != null && fullscreenContentCard == card.id) return
    }
    fullscreenContentCard = null
}

internal fun StageScreen.stepFullscreenChrome(dt: Double): Boolean {
    if (!fullscreenMotion.active()) return false
    val moving = fullscreenMotion.step(dt)
    renderFullscreenChrome()
    return moving
}

internal fun StageScreen.finishFullscreenChrome() {
    if (!fullscreenMotion.active()) return
    fullscreenMotion.finish()
    renderFullscreenChrome()
}

internal fun StageScreen.renderFullscreenChrome() {
    val fullscreen = presentation.immersive()
    val transitioning = fullscreenMotion.active()
    val full = fullscreenMotion.progress()
    val normal = 1 - full
    val interactive = !fullscreen
    val toolbarInset = if (transitioning && fullscreen) fullscreenInsets.top.toFloat() else 0f
    val dockInset = if (transitioning && fullscreen) fullscreenInsets.bottom.toFloat() else 0f
    val restoreInset = if (transitioning && !fullscreen) fullscreenInsets.bottom.toFloat() else 0f
    val distance = dp(10f).toFloat()
    // The navigation pill is Compose now: publish its presentation instead of setting View fields.
    val toolbarWidthDp = chrome.toolbarWidthDp.value
    var toolbarShift = 0f
    if (transitioning && fullscreen) {
        toolbarShift = (if (style.railRight) -fullscreenInsets.right else fullscreenInsets.left).toFloat()
    }
    chrome.toolbar(
        visible = !presentation.immersive() && !parallelMode(),
        widthDp = toolbarWidthDp,
        shiftPx = toolbarShift,
        alpha = if (transitioning) normal else 1f,
    )
    chrome.interactive(interactive)
    val dockReady = parallelMode() || dockHasItems
    val showDock = interactive && dockShown && dockReady
    val showReveal = interactive && dockVisibility.revealAvailable() && dockReady
    renderChrome(dock, showDock || transitioning && dockShown && dockReady, normal, full * distance - dockInset)
    dock.setChromeInteractive(showDock)
    renderChrome(
        dockReveal, showReveal || transitioning && dockVisibility.revealAvailable(), normal,
        full * distance - dockInset,
    )
    setChromeButtonInteractive(dockReveal, showReveal)
    renderChrome(restoreButton, fullscreen || transitioning, full, restoreInset + normal * distance)
    setChromeButtonInteractive(restoreButton, fullscreen)
    val dockX = if (transitioning && fullscreen) {
        (fullscreenInsets.left - fullscreenInsets.right) / 2f
    } else {
        0f
    }
    dock.translationX = dockX
    dockReveal.translationX = dockX
    restoreButton.translationX = if (transitioning && !fullscreen) -fullscreenInsets.left.toFloat() else 0f
}

internal fun StageScreen.renderChrome(view: View?, visible: Boolean, alpha: Float, translationY: Float) {
    if (view == null) return
    view.alpha = alpha
    view.translationY = translationY
    view.visibility = if (visible) View.VISIBLE else View.GONE
}

internal fun StageScreen.setChromeButtonInteractive(button: View?, interactive: Boolean) {
    if (button == null || button.isClickable == interactive) return
    button.isClickable = interactive
    button.isFocusable = interactive
    button.importantForAccessibility =
        if (interactive) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

internal fun StageScreen.configureFullscreenWindow() {
    host.window.setDecorFitsSystemWindows(false)
    val attributes = host.window.attributes
    // Keep cutout policy constant so fullscreen does not change the host configuration.
    attributes.layoutInDisplayCutoutMode =
        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    host.window.attributes = attributes
    val controller = host.window.insetsController
    if (controller != null) {
        controller.systemBarsBehavior =
            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (presentation.immersive()) {
            controller.hide(WindowInsets.Type.systemBars())
        } else {
            controller.show(WindowInsets.Type.systemBars())
        }
    }
    backdropHost.fullscreen(presentation.immersive())
}

internal fun StageScreen.positionRestore(insets: WindowInsets) {
    val cutout = insets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout())
    val layout = restoreButton.layoutParams as FrameLayout.LayoutParams
    val bottom = cutout.bottom + dp(8f)
    var left = cutout.left + dp(8f)
    var right = cutout.right + dp(8f)
    var dockSafeBottom = 0
    if (parallelMode()) {
        val systemSpace = insets.getInsetsIgnoringVisibility(
            WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout(),
        )
        val sceneInsets = scene.layoutParams as FrameLayout.LayoutParams
        // Keep tap targets centered above Home's gesture region, and the complete bar
        // above any actual system navigation buttons or cutout.
        val touchBottom = insets.getMandatorySystemGestureInsets().bottom - dp(22f)
        dockSafeBottom = max(0, max(systemSpace.bottom, touchBottom) - sceneInsets.bottomMargin)
        left = dp(8f) + max(0, systemSpace.left - sceneInsets.leftMargin)
        right = dp(8f) + max(0, systemSpace.right - sceneInsets.rightMargin)
        val tools = parallelTools.layoutParams as FrameLayout.LayoutParams
        val handleBottom = dp(2f) + dockSafeBottom
        if (tools.bottomMargin != handleBottom) {
            tools.bottomMargin = handleBottom
            parallelTools.layoutParams = tools
        }
    }
    if (layout.bottomMargin != bottom || layout.leftMargin != left) {
        layout.bottomMargin = bottom
        layout.leftMargin = left
        restoreButton.layoutParams = layout
    }
    val dockParams = dock.layoutParams as FrameLayout.LayoutParams
    val dockBottom = dp(StageLayout.DOCK_INSET_DP) - dockParams.height + dockSafeBottom
    val dockSide = if (parallelMode()) max(left, right) + dp(16f) else dp(24f)
    if (dockParams.bottomMargin != dockBottom || dockParams.leftMargin != dockSide ||
        dockParams.rightMargin != dockSide
    ) {
        dockParams.bottomMargin = dockBottom
        dockParams.leftMargin = dockSide
        dockParams.rightMargin = dockSide
        dock.layoutParams = dockParams
    }
}

internal fun StageScreen.updateStageControls() {
    val parallel = parallelMode()
    val controlsVisible = presentation.parallelControlsVisible()
    val cornerMenu = !parallel && presentation.immersive()
    chrome.toolbar(
        visible = !parallel && !presentation.immersive(),
        widthDp = chrome.toolbarWidthDp.value,
        shiftPx = chrome.toolbarShiftPx.value,
        alpha = chrome.toolbarAlpha.value,
    )
    restoreButton.visibility = if (cornerMenu) View.VISIBLE else View.GONE
    previewParallelEdge(parallelEdgeProgress)
    syncParallelEdgeGesture()
    parallelTools.isSelected = controlsVisible
    scene.rootWindowInsets?.let { positionRestore(it) }
    if (parallel || cornerMenu) return
    // The pill's width and side come from the rail layout; Compose only renders the result.
    val barWidth = railWidth()
    chrome.toolbar(
        visible = true,
        widthDp = (barWidth / host.resources.displayMetrics.density),
        shiftPx = if (style.railRight) (scene.width - barWidth) else 0f,
        alpha = 1f,
    )
}

internal fun StageScreen.adaptFullscreenPrimary() {
    if (parallelMode() || ending || paused || stopped || resizing || animating || layoutDirty || railGesture.tracking) {
        return
    }
    for (w in windows) if (w.touching && slots.primaryCard(w.id)) return
    if (!presentation.takePrimaryCanvasRequest()) return
    resizeCanvas(CanvasSize.nativeDisplay(logicalWidth, logicalHeight, density), true, true, true)
}
