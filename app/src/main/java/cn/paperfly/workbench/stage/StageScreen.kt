package cn.paperfly.workbench.stage

import android.app.Dialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Insets
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Choreographer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import android.animation.ValueAnimator
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button
import androidx.activity.ComponentActivity
import androidx.lifecycle.findViewTreeLifecycleOwner
import cn.paperfly.workbench.BuildConfig
import cn.paperfly.workbench.IWorkbenchService
import cn.paperfly.workbench.StageValidation
import cn.paperfly.workbench.ParityValidation
import cn.paperfly.workbench.TabletValidation
import cn.paperfly.workbench.SplitValidation
import cn.paperfly.workbench.DockValidation
import cn.paperfly.workbench.WindowCloseValidation
import cn.paperfly.workbench.RailMergeValidation
import cn.paperfly.workbench.StageWindowHostBridge
import cn.paperfly.workbench.bridge.BridgeState
import cn.paperfly.workbench.data.WorkspacePersistence
import cn.paperfly.workbench.home.AppPanel
import cn.paperfly.workbench.home.RecentEntry
import cn.paperfly.workbench.home.WorkspaceBackground
import cn.paperfly.workbench.live.MemorySamplingPolicy
import cn.paperfly.workbench.live.PackageEvents
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WindowPlacement
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceLibrary.PortraitChoice
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.stage.host.checkPortraitCompatibility
import cn.paperfly.workbench.stage.host.connect
import cn.paperfly.workbench.stage.host.dockVisibilityChanged
import cn.paperfly.workbench.stage.host.genericMotion
import cn.paperfly.workbench.stage.host.handleDockDrag
import cn.paperfly.workbench.stage.host.isDividerDragging
import cn.paperfly.workbench.stage.host.layout
import cn.paperfly.workbench.stage.host.layoutFullscreenFrame
import cn.paperfly.workbench.stage.host.leave
import cn.paperfly.workbench.stage.host.loadParallelLayoutPrefs
import cn.paperfly.workbench.stage.host.railBottom
import cn.paperfly.workbench.stage.host.railTop
import cn.paperfly.workbench.stage.host.railWidth
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.cancelParallelResize
import cn.paperfly.workbench.stage.host.configureFullscreenWindow
import cn.paperfly.workbench.stage.host.dismissDockInteraction
import cn.paperfly.workbench.stage.host.endParallelTileDrag
import cn.paperfly.workbench.stage.host.backFromGesture
import cn.paperfly.workbench.stage.host.advanceLoads
import cn.paperfly.workbench.stage.host.animateFrame
import cn.paperfly.workbench.stage.host.applyAppearance
import cn.paperfly.workbench.stage.host.applyParallelFraction
import cn.paperfly.workbench.stage.host.applyParallelResizePreview
import cn.paperfly.workbench.stage.host.applyStyle
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.backFromGesture
import cn.paperfly.workbench.stage.host.beginDockDrag
import cn.paperfly.workbench.stage.host.beginParallelResize
import cn.paperfly.workbench.stage.host.beginParallelTileDrag
import cn.paperfly.workbench.stage.host.beginRailDrag
import cn.paperfly.workbench.stage.host.canResizeParallel
import cn.paperfly.workbench.stage.host.checkPortraitCompatibility
import cn.paperfly.workbench.stage.host.configurationFailed
import cn.paperfly.workbench.stage.host.configureFullscreenWindow
import cn.paperfly.workbench.stage.host.connect
import cn.paperfly.workbench.stage.host.cycleWindow
import cn.paperfly.workbench.stage.host.dispatchBackTouch
import cn.paperfly.workbench.stage.host.dispatchStageTouch
import cn.paperfly.workbench.stage.host.dockAppLabel
import cn.paperfly.workbench.stage.host.dockVisibilityChanged
import cn.paperfly.workbench.stage.host.endDockDrag
import cn.paperfly.workbench.stage.host.endParallelTileDrag
import cn.paperfly.workbench.stage.host.finishParallelResize
import cn.paperfly.workbench.stage.host.finishSplitPreview
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.focusPicker
import cn.paperfly.workbench.stage.host.groupChanged
import cn.paperfly.workbench.stage.host.handleDockDrag
import cn.paperfly.workbench.stage.host.handleRailTouch
import cn.paperfly.workbench.stage.host.inputTarget
import cn.paperfly.workbench.stage.host.layout
import cn.paperfly.workbench.stage.host.layoutFullscreenFrame
import cn.paperfly.workbench.stage.host.leave
import cn.paperfly.workbench.stage.host.loadParallelLayoutPrefs
import cn.paperfly.workbench.stage.host.moveDockDrag
import cn.paperfly.workbench.stage.host.moveParallelTileDrag
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.packageChanged
import cn.paperfly.workbench.stage.host.parallelLayout
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.positionRestore
import cn.paperfly.workbench.stage.host.previewParallelEdge
import cn.paperfly.workbench.stage.host.previewParallelResize
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.railBottom
import cn.paperfly.workbench.stage.host.railNeedsResume
import cn.paperfly.workbench.stage.host.railTop
import cn.paperfly.workbench.stage.host.railWidth
import cn.paperfly.workbench.stage.host.recentAppsForPicker
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.returnHome
import cn.paperfly.workbench.stage.host.sameSplitPreview
import cn.paperfly.workbench.stage.host.sampleMemory
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.stage.host.showParallelLayoutPicker
import cn.paperfly.workbench.stage.host.showParallelTileMenu
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.splitWindowActions
import cn.paperfly.workbench.stage.host.stageSurfaceBlocksInput
import cn.paperfly.workbench.stage.host.updateDockHold
import cn.paperfly.workbench.stage.host.updateOptions
import cn.paperfly.workbench.stage.host.windowMenu
import cn.paperfly.workbench.stage.host.handleRailTouch
import cn.paperfly.workbench.stage.host.handleTouch
import cn.paperfly.workbench.stage.host.moveDockDrag
import cn.paperfly.workbench.stage.host.moveParallelTileDrag
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.positionRestore
import cn.paperfly.workbench.stage.host.previewParallelEdge
import cn.paperfly.workbench.stage.host.renderFullscreenChrome
import cn.paperfly.workbench.stage.host.reconcileStageTasks
import cn.paperfly.workbench.stage.host.resumeStageUi
import cn.paperfly.workbench.stage.host.release
import cn.paperfly.workbench.stage.host.restoreStageSurfaces
import cn.paperfly.workbench.stage.host.sampleMemory
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.scheduleLoads
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.stage.host.showParallelLayoutPicker
import cn.paperfly.workbench.stage.host.showParallelTileMenu
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.snapshotStageTasks
import cn.paperfly.workbench.stage.host.stopAnimation
import cn.paperfly.workbench.stage.host.parkStageSurfaces
import cn.paperfly.workbench.stage.host.syncParallelEdgeGesture
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.updateDockHold
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.stage.window.AppWindowHost
import cn.paperfly.workbench.stage.window.CanvasUpdate
import cn.paperfly.workbench.stage.window.LoadRequest
import cn.paperfly.workbench.ui.GlassDrawable
import cn.paperfly.workbench.ui.WorkbenchUi
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import java.util.function.Predicate
import kotlin.math.roundToInt

/**
 * The workbench scene: a frame of live application windows, the rail, the Dock and the parallel
 * layout tools, hosted inside the app's single Activity.
 *
 * This view owns nothing but the scene and its derived state; every entry point coming from the
 * Activity is a small, named method ([attach], [detach], [onHostResume], …) so the lifecycle of the
 * scene can be read top to bottom instead of being spread over Activity callbacks.
 */
internal class StageScreen(
    /** The single Activity this scene is mounted in. */
    val host: ComponentActivity,
    attrs: AttributeSet? = null,
) : FrameLayout(host, attrs) {
    val session: IBinder = Binder()
    val worker = Executors.newSingleThreadExecutor()
    val sampler = Executors.newSingleThreadExecutor()
    val icons = Executors.newSingleThreadExecutor()
    val main = Handler(Looper.getMainLooper())
    val stageSurfaceFailures = HashSet<Int>()
    var stageSurfaceGeneration = 0
    var stageSurfacesParked = false
    var stageSurfaceResumePending = false
    var stageReclaimPending = false
    var stageReclaimRunning = false
    /** The narrow contract card views use to ask the stage for decisions. */
    val windowHost: AppWindowHost = StageWindowHostBridge(this)

    var deferredStageSelection: AppWindow? = null
    var deferredStageSelectionAfter: Runnable? = null
    val slots = CardSession()
    val windows = ArrayList<AppWindow>()
    val loads = WindowLoadQueue<LoadRequest>()
    val loadTick = Runnable { advanceLoads() }
    var restoring = false
    val bridgeListener = Runnable { connect() }
    var service: IWorkbenchService? = null
    lateinit var scene: FrameLayout
    lateinit var backdropHost: InsetBackdropHost
    lateinit var splitDivider: SplitDivider
    val parallelTiles = ParallelSession()
    lateinit var parallelDividers: ParallelDividers
    var parallelResizePreview = 0f
    var parallelResizePending = 0f
    var parallelResizeAxis: ParallelLayout.Axis? = null
    var parallelResizeCommitted: ParallelLayout? = null
    val parallelFractionsScratch = FloatArray(ParallelLayout.Axis.entries.size)
    var parallelResizeFramePending = false
    val parallelResizeFrame = Choreographer.FrameCallback {
        parallelResizeFramePending = false
        parallelResizeAxis?.let {
            parallelResizePreview = parallelResizePending
            applyParallelResizePreview()
        }
    }
    var parallelResizeReturn: ValueAnimator? = null
    var splitPreview: WorkspaceCard? = null
    var splitCommitting = false
    // Retain the displayed rectangle across a close and its asynchronous canvas commit.
    var liveReflow = false
    lateinit var restoreButton: Button
    lateinit var parallelTools: ParallelDockHandle
    lateinit var parallelWindowControls: ParallelWindowControls
    val controlLocation = IntArray(2)
    val finishedWindows = ArrayList<AppWindow>()
    val groupBoundsScratch = FloatArray(4)
    var appPanel: AppPanel? = null
    var activeDialog: Dialog? = null
    var memoryDialog: Dialog? = null
    var stageMenuDialog: Dialog? = null
    var memoryRows: LinearLayout? = null
    lateinit var toolbar: StageControls
    lateinit var dock: StageDock
    lateinit var dockDragOverlay: DockDragOverlay
    var activeDockDragItem: StageDock.Item? = null
    lateinit var dockPopover: DockPopover
    lateinit var portraitHint: PortraitLayoutHint
    var portraitChoices: Map<String, PortraitChoice> = emptyMap()
    val savingPortraitChoices = HashSet<String>()
    var portraitProbePending = false
    val portraitTick = Runnable { checkPortraitCompatibility() }
    lateinit var dockFolders: DockFolderEditor
    lateinit var dockCatalog: DockCatalog
    var packageEvents: PackageEvents? = null
    var touchGestures: StageTouchGestures? = null
    var touchGesturesEnabled = true
    val dockRecents = RecentEntry()
    val recentDockApps = ArrayList<String>()
    val dockVisibility = DockAutoHide { dockVisibilityChanged(it) }
    lateinit var dockReveal: View

    var dockShown = true
    var dockHasItems = false
    var railDragArmed = false
    var railDragDirect = false
    var dockDragging = false
    val armRailDrag = Runnable {
        if (trackingRail && touchedSide != null && railGesture!!.tap()) {
            beginRailDrag(false)
            notice("拖到主区域加入当前组")
        }
    }
    var movingWindow: AppWindow? = null
    var dragOriginal: WindowPlacement? = null
    var dragX = 0f
    var dragY = 0f

    var resizing = false
    val railActivity = RailActivityPolicy()
    var railActivityCalls = 0
    val presentation = StagePresentation()
    val fullscreenMotion = StageFullscreenMotion()
    val fullscreenLayout = android.view.ViewTreeObserver.OnPreDrawListener { layoutFullscreenFrame() }
    var fullscreenInsets: Insets = Insets.NONE
    var applyingFullscreenLayout = false
    var fullscreenContentCard: String? = null
    val keyboard = StageKeyboard()
    var parallelFocus: AppWindow? = null
    var parallelSelection: ParallelSelection? = null
    class ParallelSelection(
        @JvmField val window: AppWindow,
        @JvmField val targetCardId: String?,
        @JvmField val drop: Boolean,
        @JvmField val addedForDrop: Boolean,
    )
    var parallelDropTarget: String? = null
    var parallelDropSourceId: String? = null
    var parallelDropLabel: String? = null
    var parallelDropDebug = ""
    var parallelDragWindow: AppWindow? = null
    var parallelDragCardId: String? = null
    var parallelDragStartX = 0f
    var parallelDragStartY = 0f
    var parallelDragOrigin: StageLayout.Bounds? = null
    var parallelInsertPreviewSlot = -1
    var parallelLayoutChanged = false
    var canvasGeneration = 0
    var memoryReport: Bundle? = null
    var sampling = false
    var memoryGeneration = 0
    val memorySampling = MemorySamplingPolicy()
    val memoryTick = Runnable { sampleMemory() }
    var railGesture: RailGesture? = null
    var touchedSide: AppWindow? = null
    var trackingRail = false
    var railOffset = 0f
    var gestureOffset = 0f
    var gestureWidth = 0f
    var gestureWindowLeft = 0f
    var gestureWindowRight = 0f
    var animating = false
    var lastFrameNanos = 0L
    var animationFrames = 0
    val animation = Choreographer.FrameCallback { animateFrame(it) }
    var logicalWidth = 0
    var logicalHeight = 0
    var density = 0
    var nextId = 0
    var pendingSelection = -1
    var ending = false
    /** The scene finished tearing down and the Activity may drop it. */
    var released = false
    var started = false
    var stopped = false
    var initial: Array<AppTarget>? = null
    lateinit var persistence: WorkspacePersistence
    val canvasBudget = CanvasBudget()
    var draft: WorkspaceDraft? = null
    var lastQueuedDraft: WorkspaceDefinition? = null
    var style: WorkspaceStyle = WorkspaceStyle.DEFAULT
    var geometry: StageLayout? = null
    var canvasGeometry: StageLayout? = null
    var namingDefinition: WorkspaceDefinition? = null
    var namingCount = -1
    val cardNames = HashMap<String, String>()
    var saveErrorShown = false
    var externalPicker = false
    var layoutDirty = false
    var imagePicking = false
    var paused = false
    val background = WorkspaceBackground()
    lateinit var backGesture: StageBackGesture
    lateinit var parallelEdgeGesture: ParallelEdgeGesture
    var parallelEdgeProgress = 0f
    var imeLayer: HostImeLayer? = null
    var backRequests = 0
    var railActivityFailed = false
    val dispatchStageTouchPredicate = Predicate<MotionEvent> { dispatchStageTouch(it) }
    val dispatchBackTouchPredicate = Predicate<MotionEvent> { dispatchBackTouch(it) }
    val superDispatchTouchPredicate = Predicate<MotionEvent> { super.dispatchTouchEvent(it) }

    /** Navigation and picker callbacks the scene cannot perform itself. */
    var screenHost: StageScreenHost? = null

    /** The task the Activity lives in; the helper verifies it before opening a display. */
    val hostTask: Int get() = host.taskId


    // region Host lifecycle

    /** Builds the scene. Call once, from the Activity's onCreate. */
    fun attach(state: Bundle?) {
        // Keep a focused host for physical-display navigation; live apps retain input ownership.
        host.window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        host.window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        persistence = WorkspacePersistence.get(host)
        val bounds = host.windowManager.maximumWindowMetrics.bounds
        val initialSize = CanvasSize.from(bounds.width(), bounds.height(), host.resources.displayMetrics.densityDpi)
        logicalWidth = initialSize.width
        logicalHeight = initialSize.height
        density = initialSize.density
        railGesture = RailGesture(android.view.ViewConfiguration.get(host).scaledTouchSlop.toFloat())
        host.window.statusBarColor = Color.TRANSPARENT
        host.window.navigationBarColor = Color.TRANSPARENT
        host.window.isStatusBarContrastEnforced = false
        host.window.isNavigationBarContrastEnforced = false
        host.window.navigationBarDividerColor = Color.TRANSPARENT
        host.window.setDecorFitsSystemWindows(false)
        backdropHost = InsetBackdropHost(host)
        scene = backdropHost.scene
        scene.clipChildren = false
        portraitHint = PortraitLayoutHint(host)
        scene.addView(portraitHint, FrameLayout.LayoutParams(0, 0))
        portraitHint.translationZ = dp(47f).toFloat()
        backdropHost.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR, style.backgroundColors(),
        )
        addView(backdropHost, LayoutParams(-1, -1))
        imeLayer = HostImeLayer(host)
        configureFullscreenWindow()
        host.window.insetsController?.setSystemBarsAppearance(
            0,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
        )
        toolbar = StageControls(host, { returnHome() }, { windowMenu() }, { applyAppearance(style, !parallelMode()) })
        scene.addView(toolbar, FrameLayout.LayoutParams(dp(190f), dp(48f), Gravity.TOP))
        toolbar.translationZ = dp(30f).toFloat()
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
        StageValidation.attach(host)
        ParityValidation.attach(host)
        TabletValidation.attach(host)
        SplitValidation.attach(host)
        DockValidation.attach(host)
        WindowCloseValidation.attach(host)
        RailMergeValidation.attach(host)
    }

    // region Host lifecycle

    /** Called when the user actually enters the workbench (first time or after a resume). */
    fun start() {
        if (started || released) return
        started = true
        scene.post { if (!ending) resumeStageUi() }
    }

    fun onHostStart() {
        stopped = false
    }

    fun onHostResume() {
        paused = false
        stopped = false
        if (stageSurfacesParked && service != null) {
            restoreStageSurfaces(null, 0)
        } else {
            resumeStageUi()
            if (stageReclaimPending && service != null) reconcileStageTasks(null, 0)
        }
    }

    fun onHostPause() {
        splitDivider.cancel()
        cancelParallelResize()
        keyboard.release(service, session)
        paused = true
        main.removeCallbacks(portraitTick)
        portraitHint.hide()
        dismissDockInteraction()
        parallelEdgeGesture.cancel()
        parallelEdgeGesture.updateExclusion(false)
        setParallelControlsVisible(false)
        updateDockHold()
    }

    fun onHostStop() {
        stopped = true
        main.removeCallbacks(memoryTick)
        if (!ending && !externalPicker && !host.isChangingConfigurations) {
            trackingRail = false
            touchedSide = null
            railDragArmed = false
            railDragDirect = false
            main.removeCallbacks(armRailDrag)
            for (w in ArrayList(windows)) {
                w.cancelTouch()
                w.sweep.snap(0.0)
                w.sweepY.snap(0.0)
                w.railDragging = false
                if (w.closing) remove(w)
            }
            arrange(false)
            stopAnimation()
            liveReflow = false
            main.removeCallbacks(loadTick)
            saveState()
        }
        if (StagePresentation.parkBackgroundSurfaces(Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT)) {
            parkStageSurfaces()
        } else {
            snapshotStageTasks()
        }
    }

    fun onHostConfigurationChanged() {
        liveReflow = false
        dismissDockInteraction()
        for (w in windows) w.cancelTouch()
        fullscreenContentCard = null
        if (fullscreenMotion.active()) {
            scene.viewTreeObserver.removeOnPreDrawListener(fullscreenLayout)
            fullscreenMotion.cancelLayout()
            renderFullscreenChrome()
        }
        splitDivider.cancel()
        cancelParallelResize()
        parallelEdgeGesture.cancel()
        backGesture.cancel()
        configureFullscreenWindow()
        layoutDirty = true
        scene.requestLayout()
    }

    /** Back gesture / hardware back routed from the Activity. */
    fun requestSystemBack() = backGesture.systemBack()

    /** Releases the scene. The Activity keeps running so Home can be shown again. */
    fun detach() {
        if (released) return
        released = true
        imeLayer?.close()
        backGesture.close()
        detached(this)
        BridgeState.remove(bridgeListener)
        if (!ending) {
            ending = true
            release()
        }
        worker.shutdown()
        sampler.shutdown()
        icons.shutdownNow()
        background.close()
        dockRecents.close()
        dockVisibility.close()
        dockCatalog.close()
        packageEvents?.close()
    }

    // endregion

    /** Result of the background image picker the stage started through the Activity. */
    fun onBackgroundImagePicked(result: Int, data: Intent?) {
        if (result != android.app.Activity.RESULT_OK && data == null) {
            externalPicker = false
            imagePicking = false
            focusCurrent()
            return
        }
        externalPicker = false
        imagePicking = false
        val uri = data?.data
        if (result == android.app.Activity.RESULT_OK && uri != null) {
            try {
                host.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                applyStyle(
                    WorkspaceStyle(
                        style.backgroundStart, style.backgroundMiddle, style.backgroundEnd,
                        style.portraitRailDp, style.landscapeRailDp, style.maxRailFraction,
                        style.railRight, style.cardMode, style.primaryScale,
                        uri.toString(), style.aspectRatio, false,
                    ),
                )
            } catch (error: Exception) {
                Toast.makeText(host, "未能保存图片访问权限，请重新选择", Toast.LENGTH_LONG).show()
            }
        }
        focusCurrent()
    }

    /** Returns true when the stage consumed the key instead of the Activity. */
    fun dispatchKey(e: KeyEvent): Boolean {
        if (keyboard.commandRelease(e)) return true
        if (activeDialog?.isShowing == true || externalPicker) return host.dispatchKeyEvent(e)
        val key = e.keyCode
        if (dockPopover.isShowing()) {
            if (key == KeyEvent.KEYCODE_ESCAPE && e.action == KeyEvent.ACTION_DOWN) {
                keyboard.commandDown(e)
                dockPopover.dismiss()
                return true
            }
            host.dispatchKeyEvent(e)
            return true
        }
        if (dock.hasFocus() && (key == KeyEvent.KEYCODE_MENU ||
                key == KeyEvent.KEYCODE_F10 && e.isShiftPressed)
        ) {
            return host.dispatchKeyEvent(e)
        }
        val command = e.isAltPressed && (key == KeyEvent.KEYCODE_TAB ||
            e.isCtrlPressed && (key == KeyEvent.KEYCODE_D || key == KeyEvent.KEYCODE_N))
        if (command) {
            if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
                keyboard.commandDown(e)
                keyboard.release(service, session)
                when (key) {
                    KeyEvent.KEYCODE_TAB -> cycleWindow(e.isShiftPressed)
                    KeyEvent.KEYCODE_D -> if (parallelMode()) {
                        setParallelControlsVisible(!presentation.parallelControlsVisible())
                    } else {
                        draft?.let { updateOptions(it.snapshot().options.visible(!it.snapshot().options.dockVisible)) }
                    }
                    KeyEvent.KEYCODE_N -> pickApp()
                }
            }
            return true
        }
        val focusedView = host.currentFocus
        if (parallelDividers.handlesKey(focusedView, e.keyCode)) return host.dispatchKeyEvent(e)
        if (parallelMode() && (focusedView === parallelTools || dock.hasFocus()) &&
            (e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || e.keyCode == KeyEvent.KEYCODE_ENTER ||
                e.keyCode == KeyEvent.KEYCODE_SPACE)
        ) {
            return host.dispatchKeyEvent(e)
        }
        val w = inputTarget()
        if (w != null && w.ready && !stageSurfaceBlocksInput(w) && !railNeedsResume(w) &&
            InputPolicy.allowedKey(e.keyCode) && service != null
        ) {
            if (keyboard.forward(service, session, w.display, e)) return true
        }
        return host.dispatchKeyEvent(e)
    }

    fun dp(n: Float): Int = (n * host.resources.displayMetrics.density).roundToInt()


    // endregion

    companion object {
        const val INTERACTION_FRAME_GRACE_MS = 1200L
        const val PORTRAIT_PROBE_INTERVAL_MS = 1000L
        const val LEGACY_FULLSCREEN_SETTLE_MS = 240L
        const val LEGACY_FULLSCREEN_REVERSE_SETTLE_MS = 720L
        const val LEGACY_FULLSCREEN_PREVIEW_GRACE_MS = 360L

        /** The scene currently attached to the single Activity, if any. */
        @JvmStatic
        var active: WeakReference<StageScreen> = WeakReference(null)
            private set

        @JvmStatic
        internal fun attached(screen: StageScreen) {
            active = WeakReference(screen)
        }

        @JvmStatic
        internal fun detached(screen: StageScreen) {
            if (active.get() === screen) active = WeakReference(null)
        }

        /** A shortcut pin dialog is about to cover the scene: keep it alive for a moment. */
        @JvmStatic
        fun holdForPin() {
            val current = active.get() ?: return
            current.externalPicker = true
            current.main.postDelayed({
                if (current.imagePicking || current.ending) return@postDelayed
                current.externalPicker = false
                if (current.paused) current.leave()
            }, 1500)
        }

        /** True while a retained scene exists and the Activity should show it instead of Home. */
        @JvmStatic
        fun isRetained(): Boolean {
            val current = active.get() ?: return false
            return !current.ending
        }

        @JvmStatic
        fun closeForLaunch() {
            val current = active.get() ?: return
            if (!current.ending) current.leave()
        }
    }
}
