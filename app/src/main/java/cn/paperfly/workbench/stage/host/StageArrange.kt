package cn.paperfly.workbench.stage.host

import android.view.View
import android.view.WindowInsets
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.CanvasSize
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.PaneLayout
import cn.paperfly.workbench.stage.SplitDividerState
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.adaptFullscreenPrimary
import cn.paperfly.workbench.stage.host.canvasSettling
import cn.paperfly.workbench.stage.host.cardName
import cn.paperfly.workbench.stage.host.clampRail
import cn.paperfly.workbench.stage.host.finishFullscreenContent
import cn.paperfly.workbench.stage.host.parallelLayout
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.presentedRailBottom
import cn.paperfly.workbench.stage.host.presentedRailTop
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.resizeCanvas
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.syncParallelTiles
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.updateStageControls
import cn.paperfly.workbench.stage.host.updateTitle
import cn.paperfly.workbench.stage.host.windowTarget
import cn.paperfly.workbench.ui.WorkbenchDialog
import kotlin.math.max

internal fun StageScreen.iconRail(): Boolean = style.cardMode == WorkspaceStyle.CARDS_ICONS

internal fun StageScreen.sideTilt(): Float =
    if (iconRail()) 0f else if (style.railRight) -StageLayout.SIDE_YAW else StageLayout.SIDE_YAW

internal fun StageScreen.layout(): StageLayout {
    val uiDensity = host.resources.displayMetrics.density
    var current = geometry
    if (current == null || !current.matches(
            scene.width, scene.height, uiDensity, presentation.workspaceFullscreen(), slots.size(), style,
        )
    ) {
        current = StageLayout(
            scene.width, scene.height, uiDensity, presentation.workspaceFullscreen(), slots.size(), style,
        )
        geometry = current
    }
    current.dockInset = if (dockShown && presentation.showsDock()) dp(StageLayout.DOCK_INSET_DP).toFloat() else 0f
    return current
}

internal fun StageScreen.canvasLayout(): StageLayout = canvasLayout(false)

internal fun StageScreen.canvasLayout(fullscreen: Boolean): StageLayout {
    // Workspace fullscreen fills the scene edge to edge, so the primary canvas follows the
    // same scene geometry and keeps the pane proportional. Every other presentation change
    // keeps the ordinary safe-area canvas untouched.
    val width: Int
    val height: Int
    if (fullscreen) {
        width = max(1, scene.width)
        height = max(1, scene.height)
    } else {
        val metrics = host.windowManager.currentWindowMetrics
        val bounds = metrics.bounds
        val safe = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        width = max(1, bounds.width() - safe.left - safe.right)
        height = max(1, bounds.height() - safe.top - safe.bottom)
    }
    val uiDensity = host.resources.displayMetrics.density
    var current = canvasGeometry
    if (current == null || !current.matches(width, height, uiDensity, fullscreen, slots.size(), style)) {
        current = StageLayout(width, height, uiDensity, fullscreen, slots.size(), style)
        canvasGeometry = current
    }
    current.dockInset = if (fullscreen) 0f else dp(StageLayout.DOCK_INSET_DP).toFloat()
    return current
}

internal fun StageScreen.arrange(animate: Boolean) {
    if (scene.width == 0) return
    var animateValue = animate
    val parallel = parallelMode()
    if (parallel) {
        syncParallelTiles()
        if (parallelUi.resizeAxis != null) animateValue = false
    }
    clampRail()
    if (!animateValue) stopAnimation()
    val tiles = if (parallel) parallelLayout(true) else null
    var moving = false
    for (w in windows) {
        val to = windowTarget(w, tiles) ?: continue
        val card = slots.card(w.id) ?: continue
        if (w.width.value == 0.0) {
            w.x.snap(to.left.toDouble())
            w.y.snap((to.top + dp(12f)).toDouble())
            w.width.snap((to.width() * .96f).toDouble())
            w.height.snap((to.height() * .96f).toDouble())
        }
        val flatGroup = card.effectiveFreeform()
        val tilt = if (parallelMode() || slots.primaryCard(w.id) || flatGroup) 0f else sideTilt()
        if (animateValue && !(parallelMode() && w.parallelHidden)) {
            w.x.target(to.left.toDouble())
            w.y.target(to.top.toDouble())
            w.width.target(to.width().toDouble())
            w.height.target(to.height().toDouble())
            w.tilt.target(tilt.toDouble())
        } else {
            w.x.snap(to.left.toDouble())
            w.y.snap(to.top.toDouble())
            w.width.snap(to.width().toDouble())
            w.height.snap(to.height().toDouble())
            w.tilt.snap(tilt.toDouble())
        }
        if (parallel && animateValue) {
            moving = moving || w.x.moving() || w.y.moving() || w.width.moving() ||
                w.height.moving() || w.tilt.moving() || w.sweep.moving() || w.sweepY.moving()
        }
        w.translationZ = dp(if (slots.primaryCard(w.id)) 12f else 4f).toFloat()
        if (!parallelMode()) w.overlay.badge(
            w.overlay.badgeVisible.value,
            w.overlay.badgeX.value, w.overlay.badgeY.value, w.overlay.badgeSize.value,
            w.overlay.badgeAlpha.value, cardName(w), card.apps.size,
            w.overlay.badgePaused.value,
        )
    }
    updateTitle()
    if (!animateValue || (parallel && !moving && !animating)) {
        if (parallel && !resizing && !canvasSettling()) liveReflow = false
        finishFullscreenContent()
        applyFrame()
        adaptFullscreenPrimary()
        return
    }
    startAnimation()
}

internal fun StageScreen.updateSplitDivider() {
    val w = primary()
    val card = w?.let { slots.card(it.id) }
    val visible = !parallelMode() && card != null && card.apps.size > 1 &&
        !card.effectiveFreeform() && !resizing && !canvasSettling() && lastFrameNanos == 0L
    if (!visible) {
        splitDivider.hide()
        splitDivider.cancel()
        return
    }
    val canvas = canvasLayout()
    val reference = canvas.canvasTarget(0, 0f)
    val target = target(0)
    val area = if (presentation.workspaceFullscreen()) {
        StageLayout.mapMemberFill(target, reference, reference)
    } else {
        StageLayout.mapMember(target, reference, reference)
    }
    val first = canvas.member(reference, 0, card!!.weights, card.axis)
    val horizontal = first.height() == reference.height()
    val scale = if (horizontal) area.width() / reference.width() else area.height() / reference.height()
    splitDivider.configure(card.id, card.weights, area, horizontal, dp(4f) * scale)
}

internal fun StageScreen.presentedPerspectiveHorizon(): Float = (presentedRailTop() + presentedRailBottom()) / 2f

internal fun StageScreen.relayout() {
    relayout(liveReflow)
}

internal fun StageScreen.relayout(animate: Boolean) {
    portraitHint.hide()
    if (ending || fullscreenMotion.waitingForLayout() || scene.width == 0 || scene.height == 0) return
    if (parallelMode()) syncParallelTiles()
    updateStageControls()
    val bounds = host.windowManager.currentWindowMetrics.bounds
    val size = CanvasSize.from(bounds.width(), bounds.height(), host.resources.displayMetrics.densityDpi)
    val workspaceFullscreen = presentation.workspaceFullscreen()
    if (size.width != logicalWidth || size.height != logicalHeight || size.density != density || layoutDirty) {
        layoutDirty = false
        presentation.clearPrimaryCanvasRequest()
        resizeCanvas(size, animate, workspaceFullscreen, false)
    }
    arrange(animate)
    saveState()
    refreshDock()
    if (appPanel?.isShowing == true) appPanel?.configurationChanged()
    (activeDialog as? WorkbenchDialog)?.fit()
    syncRailActivity()
}

/** Accessibility: move one divider by a small delta (like a seekbar step). */
internal fun StageScreen.stepSplitDivider(
    config: SplitDividerState.Configuration,
    index: Int,
    direction: Float,
) {
    val card = slots.card(primary()?.id ?: return) ?: return
    val length = (if (config.horizontal) config.area.width() else config.area.height()) -
        config.gap * (config.weights.size - 1)
    val coordinate = PaneLayout.divider(config.area, config.weights, index, config.horizontal, config.gap) +
        direction * length * .05f
    val next = PaneLayout.moveDivider(
        config.area, config.weights, index, coordinate, config.horizontal, config.gap, dp(100f).toFloat(),
    )
    slots.splitOptions(next, card.axis)
    layoutDirty = true
    relayout(true)
    changed()
}
