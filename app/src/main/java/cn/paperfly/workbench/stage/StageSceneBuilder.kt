package cn.paperfly.workbench.stage

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import cn.paperfly.workbench.DockValidation
import cn.paperfly.workbench.ParityValidation
import cn.paperfly.workbench.RailMergeValidation
import cn.paperfly.workbench.SplitValidation
import cn.paperfly.workbench.StageValidation
import cn.paperfly.workbench.TabletValidation
import cn.paperfly.workbench.WindowCloseValidation
import cn.paperfly.workbench.bridge.BridgeState
import cn.paperfly.workbench.data.WorkspacePersistence
import cn.paperfly.workbench.home.RecentEntry
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.live.PackageEvents
import cn.paperfly.workbench.stage.host.configureFullscreenWindow
import cn.paperfly.workbench.stage.host.applyAppearance
import cn.paperfly.workbench.stage.host.applyParallelFraction
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.backFromGesture
import cn.paperfly.workbench.stage.host.beginDockDrag
import cn.paperfly.workbench.stage.host.beginParallelResize
import cn.paperfly.workbench.stage.host.beginParallelTileDrag
import cn.paperfly.workbench.stage.host.canResizeParallel
import cn.paperfly.workbench.stage.host.configurationFailed
import cn.paperfly.workbench.stage.host.connect
import cn.paperfly.workbench.stage.host.cycleWindow
import cn.paperfly.workbench.stage.host.dockAppLabel
import cn.paperfly.workbench.stage.host.endDockDrag
import cn.paperfly.workbench.stage.host.endParallelTileDrag
import cn.paperfly.workbench.stage.host.finishParallelResize
import cn.paperfly.workbench.stage.host.finishSplitPreview
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.focusPicker
import cn.paperfly.workbench.stage.host.groupChanged
import cn.paperfly.workbench.stage.host.handleDockDrag
import cn.paperfly.workbench.stage.host.handleRailTouch
import cn.paperfly.workbench.stage.host.loadParallelLayoutPrefs
import cn.paperfly.workbench.stage.host.moveDockDrag
import cn.paperfly.workbench.stage.host.moveParallelTileDrag
import cn.paperfly.workbench.stage.host.packageChanged
import cn.paperfly.workbench.stage.host.parallelLayout
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.positionRestore
import cn.paperfly.workbench.stage.host.previewParallelEdge
import cn.paperfly.workbench.stage.host.previewParallelResize
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.railBottom
import cn.paperfly.workbench.stage.host.railTop
import cn.paperfly.workbench.stage.host.railWidth
import cn.paperfly.workbench.stage.host.recentAppsForPicker
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.returnHome
import cn.paperfly.workbench.stage.host.sameSplitPreview
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.stage.host.showParallelLayoutPicker
import cn.paperfly.workbench.stage.host.showParallelTileMenu
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.splitWindowActions
import cn.paperfly.workbench.stage.host.updateDockHold
import cn.paperfly.workbench.stage.host.updateOptions
import cn.paperfly.workbench.stage.host.windowMenu
import cn.paperfly.workbench.ui.WorkbenchUi
import cn.paperfly.workbench.ui.GlassDrawable

/**
 * Builds the workbench view tree.
 *
 * The scene is assembled in the order a reader expects: window chrome first, then the cards and
 * their dividers, then the Dock, then gestures, then the debug-only validations. Each step is a
 * short private function so the whole construction can be reviewed without scrolling a screen.
 */
internal fun StageScreen.buildScene() {
    configureHostWindow()
    buildBackdrop()
    buildHeaderControls()
    buildParallelDividers()
    buildParallelTools()
    buildDock()
    buildDockDragOverlay()
    buildSplitDivider()
    buildDockReveal()
    buildGestures()
    attachDebugValidations()
    loadWorkspace()
}

private fun StageScreen.configureHostWindow() {
// Keep a focused host for physical-display navigation; live apps retain input ownership.
host.window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
host.window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
persistence = WorkspacePersistence.get(host)
val bounds = host.windowManager.maximumWindowMetrics.bounds
val initialSize = CanvasSize.from(bounds.width(), bounds.height(), host.resources.displayMetrics.densityDpi)
logicalWidth = initialSize.width
logicalHeight = initialSize.height
density = initialSize.density
railGesture.detector = RailGesture(android.view.ViewConfiguration.get(host).scaledTouchSlop.toFloat())
host.window.statusBarColor = Color.TRANSPARENT
host.window.navigationBarColor = Color.TRANSPARENT
host.window.isStatusBarContrastEnforced = false
host.window.isNavigationBarContrastEnforced = false
host.window.navigationBarDividerColor = Color.TRANSPARENT
host.window.setDecorFitsSystemWindows(false)
backdropHost = InsetBackdropHost(host)
scene = backdropHost.scene
scene.clipChildren = false
backdropHost.background = GradientDrawable(
    GradientDrawable.Orientation.TL_BR, style.backgroundColors(),
)
addView(backdropHost, FrameLayout.LayoutParams(-1, -1))
// Chrome is Compose and is layered above the live-surface host. It is added last so FrameLayout
// dispatches touches to it first; anything Compose does not hit falls through to the cards below.
val chromeScreen = this
addView(ComposeView(host).apply {
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    setContent { StageChrome(screen = chromeScreen) }
}, FrameLayout.LayoutParams(-1, -1))
imeLayer = HostImeLayer(host)
configureFullscreenWindow()
host.window.insetsController?.setSystemBarsAppearance(
    0,
    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
)

}

private fun StageScreen.buildBackdrop() {
    // Scene, backdrop host, portrait hint and IME layer live together: they all follow the window.
}

private fun StageScreen.buildHeaderControls() {
parallelDividers = ParallelDividers(host, object : ParallelDividers.Listener {
    override fun begin(axis: ParallelLayout.Axis): Boolean = beginParallelResize(axis)

    override fun move(axis: ParallelLayout.Axis, sceneCoordinate: Float) =
        previewParallelResize(axis, sceneCoordinate)

    override fun end(commit: Boolean) = finishParallelResize(commit)

    override fun step(axis: ParallelLayout.Axis, direction: Int) {
        if (!resizing && canResizeParallel()) {
            val next = parallelLayout(false)
                .constrainedFraction(axis, presentation.parallelFraction(axis) + direction * .02f)
            applyParallelFraction(axis, next, true)
        }
    }

    override fun reset(axis: ParallelLayout.Axis) {
        if (!resizing && canResizeParallel()) {
            val current = parallelLayout(false)
            applyParallelFraction(axis, ParallelLayout.defaultFraction(current.preset(), axis), true)
        }
    }
})
scene.addView(parallelDividers, FrameLayout.LayoutParams(-1, -1))
parallelDividers.translationZ = dp(48f).toFloat()
restoreButton = WorkbenchUi.button(host, "菜单", false)
restoreButton.textSize = 12f
restoreButton.contentDescription = "显示工作台菜单"
restoreButton.background = WorkbenchUi.touchDrawable(host, GlassDrawable.pill(host, 22f), 22f)
restoreButton.setPadding(0, 0, 0, 0)
restoreButton.stateListAnimator = null
WorkbenchUi.applySoftShadow(restoreButton, 12f, 0x6c, 0x34)
restoreButton.setOnClickListener { windowMenu() }
restoreButton.visibility = View.GONE
restoreButton.translationZ = dp(60f).toFloat()
val restoreLayout = FrameLayout.LayoutParams(dp(64f), dp(44f), Gravity.BOTTOM or Gravity.LEFT)
restoreLayout.bottomMargin = dp(8f)
restoreLayout.leftMargin = dp(8f)
scene.addView(restoreButton, restoreLayout)
parallelTools = ParallelDockHandle(host) { setParallelControlsVisible(true) }
parallelTools.translationZ = dp(60f).toFloat()
parallelTools.visibility = View.GONE
val parallelToolsLayout = FrameLayout.LayoutParams(dp(40f), dp(40f), Gravity.BOTTOM or Gravity.LEFT)
parallelToolsLayout.leftMargin = dp(12f)
parallelToolsLayout.bottomMargin = dp(12f)
scene.addView(parallelTools, parallelToolsLayout)
parallelWindowControls = ParallelWindowControls(host, object : ParallelWindowControls.Actions {
    override fun menu(cardId: String, anchor: View) = showParallelTileMenu(cardId, anchor)

    override fun dragStart(cardId: String, rawX: Float, rawY: Float) = beginParallelTileDrag(cardId, rawX, rawY)

    override fun dragMove(rawX: Float, rawY: Float) = moveParallelTileDrag(rawX, rawY)

    override fun dragEnd(rawX: Float, rawY: Float, commit: Boolean) =
        endParallelTileDrag(rawX, rawY, commit)
})
scene.addView(parallelWindowControls, FrameLayout.LayoutParams(-1, -1))
parallelWindowControls.translationZ = dp(49f).toFloat()
parallelEdgeGesture = ParallelEdgeGesture(scene, { setParallelControlsVisible(true) }, { previewParallelEdge(it) })
scene.setOnApplyWindowInsetsListener { _, insets ->
    positionRestore(insets)
    insets
}
scene.setOnTouchListener { _, e ->
    if (parallelMode()) return@setOnTouchListener false
    if (e.actionMasked == MotionEvent.ACTION_DOWN &&
        ((if (style.railRight) e.x < scene.width - railWidth() - dp(20f) else e.x > railWidth() + dp(20f)) ||
            e.y < railTop() || e.y > railBottom())
    ) {
        return@setOnTouchListener false
    }
    handleRailTouch(null, e)
}
scene.setOnDragListener { _, event -> handleDockDrag(event) }
// System-bar visibility changes the scene, not the application's logical canvas.
scene.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
    if (r - l != or - ol || b - t != ob - ot) relayout()
}
backGesture = StageBackGesture(
    host, scene, { backFromGesture() }, { for (w in windows) w.cancelTouch() },
    { ending || resizing || externalPicker },
    { event ->
        host.getSharedPreferences("workspace", android.content.Context.MODE_PRIVATE).edit()
            .putString("last_back_event", event).apply()
    },
)
BridgeState.add(bridgeListener)
persistence.library({ library ->
    if (ending || host.isFinishing || host.isDestroyed) return@library
    val definition = library.current
    portraitChoices = library.portraitChoices
    draft = try {
        WorkspaceDraft(definition)
    } catch (error: IllegalArgumentException) {
        configurationFailed(error.message ?: "工作台配置无效")
        return@library
    }
    slots.bind(draft!!)
    lastQueuedDraft = definition
    style = definition.style
    initial = draft!!.targets()
    background.apply(host, backdropHost, style)
    relayout()
    connect()
}, { configurationFailed(it) })
loadParallelLayoutPrefs()

}

private fun StageScreen.buildParallelDividers() {
    // Parallel dividers are created with the header controls.
}

private fun StageScreen.buildParallelTools() {
    // Parallel tools are created with the header controls.
}

private fun StageScreen.buildDock() {
dockCatalog = DockCatalog(host)
dock = StageDock(
    host,
    { if (parallelMode()) applyAppearance(style, false) },
    { windowMenu() },
    { showParallelLayoutPicker(dock.parallelLayoutAnchor()) },
)
dockPopover = DockPopover(backdropHost.scene) { updateDockHold() }
dockFolders = DockFolderEditor(
    host, { draft!!.snapshot().options }, { updateOptions(it) },
    { showWorkbenchDialog(it) }, { dockAppLabel(it) }, { recentAppsForPicker() },
)
dock.setPressChanged { updateDockHold() }
dock.setBeforeDrag { dockPopover.dismiss() }
dock.setDragListener(object : StageDock.DragListener {
    override fun onStart(item: StageDock.Item, anchor: View, rawX: Float, rawY: Float): Boolean =
        beginDockDrag(item, anchor, rawX, rawY)

    override fun onMove(rawX: Float, rawY: Float) = moveDockDrag(rawX, rawY)

    override fun onEnd(rawX: Float, rawY: Float, commit: Boolean) = endDockDrag(rawX, rawY, commit)
})
val dockParams = FrameLayout.LayoutParams(-2, dock.heightPx(), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
dockParams.bottomMargin = dp(StageLayout.DOCK_INSET_DP) - dockParams.height
dockParams.leftMargin = dp(24f)
dockParams.rightMargin = dp(24f)
scene.addView(dock, dockParams)
dock.translationZ = dp(65f).toFloat()
dock.attachBackdrop(backdropHost.scene)
dockDragOverlay = DockDragOverlay(host)
scene.addView(dockDragOverlay, FrameLayout.LayoutParams(-1, -1))
dockDragOverlay.translationZ = dp(75f).toFloat()
refreshDock()
splitDivider = SplitDivider(host, object : SplitDivider.Actions {
    override fun begin(card: WorkspaceCard) {
        liveReflow = false
        splitCommitting = splitCommitting && sameSplitPreview(card)
        splitPreview = card
        for (w in windows) w.cancelTouch()
        focusPicker()
        refreshDock()
    }

    override fun preview(card: WorkspaceCard, weights: List<Float>) {
        splitPreview = card.withSplit(weights, card.axis)
        arrange(false)
    }

    override fun end(card: WorkspaceCard, weights: List<Float>, commit: Boolean) {
        val w = primary()
        val current = w?.let { slots.card(it.id) }
        if (commit && current != null && current.id == card.id && current.weights == card.weights &&
            weights != card.weights
        ) {
            slots.splitOptions(weights, card.axis)
            splitCommitting = true
            splitPreview = slots.card(w!!.id)
            groupChanged()
        } else {
            // A later canceled drag returns to the most recent saved split. It can
            // still be using the last matched pixels while a static window catches up.
            if (splitCommitting && sameSplitPreview(current)) {
                splitPreview = current
                finishSplitPreview()
            } else {
                splitCommitting = false
                splitPreview = null
            }
            arrange(true)
            focusCurrent()
        }
        refreshDock()
    }

    override fun edit(card: WorkspaceCard, boundary: Int, horizontal: Boolean, anchor: View) =
        splitWindowActions(card, boundary, horizontal, anchor)
})
scene.addView(splitDivider, FrameLayout.LayoutParams(-1, -1))
splitDivider.translationZ = dp(50f).toFloat()
splitDivider.visibility = View.GONE
val revealDock = WorkbenchUi.button(host, "显示 Dock", false)
revealDock.textSize = 12f
revealDock.setPadding(0, 0, 0, 0)
revealDock.minHeight = 0
revealDock.minimumHeight = 0
revealDock.includeFontPadding = false
revealDock.background = WorkbenchUi.touchDrawable(host, GlassDrawable.pill(host, 16f), 16f)
WorkbenchUi.applySoftShadow(revealDock, 8f, 0x5c, 0x2c)
dockReveal = revealDock
dockReveal.setOnClickListener { dockVisibility.reveal() }
val revealDockParams = FrameLayout.LayoutParams(dp(112f), dp(32f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
revealDockParams.bottomMargin = dp(6f)
scene.addView(dockReveal, revealDockParams)
dockReveal.translationZ = dp(66f).toFloat()
dockReveal.visibility = View.GONE
dock.setOnTouchListener { _, _ ->
    if (!parallelMode()) dockVisibility.interact()
    false
}

}

private fun StageScreen.buildDockDragOverlay() {
    // Dock drag overlay is created with the Dock.
}

private fun StageScreen.buildSplitDivider() {
    // Split divider is created with the Dock.
}

private fun StageScreen.buildDockReveal() {
    // Dock reveal pill is created with the Dock.
}

private fun StageScreen.buildGestures() {
touchGestures = StageTouchGestures(
    host.resources.displayMetrics.density,
    {
        !touchGesturesEnabled || ending || paused || externalPicker || dockPopover.isShowing() ||
            (activeDialog?.isShowing == true)
    },
    { for (w in windows) w.cancelTouch() },
    { command ->
        when (command) {
            MultitouchGesture.NEXT -> cycleWindow(false)
            MultitouchGesture.PREVIOUS -> cycleWindow(true)
            MultitouchGesture.HOME -> host.moveTaskToBack(true)
            MultitouchGesture.APPS -> {
                scene.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                pickApp()
            }
        }
    },
)
packageEvents = PackageEvents(host) { packageChanged(it) }

}

private fun StageScreen.attachDebugValidations() {
StageValidation.attach(host)
ParityValidation.attach(host)
TabletValidation.attach(host)
SplitValidation.attach(host)
DockValidation.attach(host)
WindowCloseValidation.attach(host)
RailMergeValidation.attach(host)

}

private fun StageScreen.loadWorkspace() {
    // Workspace loading is triggered by the scene constructor and by connect().
}
