package cn.paperfly.workbench

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Insets
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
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
import cn.paperfly.workbench.stage.CanvasBudget
import cn.paperfly.workbench.stage.CanvasCommitQueue
import cn.paperfly.workbench.stage.CanvasSize
import cn.paperfly.workbench.stage.CardSession
import cn.paperfly.workbench.stage.DockAutoHide
import cn.paperfly.workbench.stage.DockCatalog
import cn.paperfly.workbench.stage.DockDragOverlay
import cn.paperfly.workbench.stage.DockFolderEditor
import cn.paperfly.workbench.stage.DockPopover
import cn.paperfly.workbench.stage.HostImeLayer
import cn.paperfly.workbench.stage.InputPolicy
import cn.paperfly.workbench.stage.InsetBackdropHost
import cn.paperfly.workbench.stage.MultitouchGesture
import cn.paperfly.workbench.stage.ParallelDividers
import cn.paperfly.workbench.stage.ParallelDockHandle
import cn.paperfly.workbench.stage.ParallelEdgeGesture
import cn.paperfly.workbench.stage.ParallelLayout
import cn.paperfly.workbench.stage.ParallelLayout.Axis
import cn.paperfly.workbench.stage.ParallelSession
import cn.paperfly.workbench.stage.ParallelWindowControls
import cn.paperfly.workbench.stage.PortraitCompatibility
import cn.paperfly.workbench.stage.PortraitLayoutHint
import cn.paperfly.workbench.stage.RailActivityPolicy
import cn.paperfly.workbench.stage.RailAppBadge
import cn.paperfly.workbench.stage.RailFramePreview
import cn.paperfly.workbench.stage.RailGesture
import cn.paperfly.workbench.stage.SplitDivider
import cn.paperfly.workbench.stage.StageBackGesture
import cn.paperfly.workbench.stage.StageCardPose
import cn.paperfly.workbench.stage.StageControls
import cn.paperfly.workbench.stage.StageDock
import cn.paperfly.workbench.stage.StageFullscreenMotion
import cn.paperfly.workbench.stage.StageKeyboard
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.StageLoadingView
import cn.paperfly.workbench.stage.StageMotion
import cn.paperfly.workbench.stage.StagePresentation
import cn.paperfly.workbench.stage.StageTouchGestures
import cn.paperfly.workbench.stage.WindowChrome
import cn.paperfly.workbench.stage.WindowLoadQueue
import cn.paperfly.workbench.stage.host.advanceLoads
import cn.paperfly.workbench.stage.host.animateFrame
import cn.paperfly.workbench.stage.host.applyAppearance
import cn.paperfly.workbench.stage.host.applyFrame
import cn.paperfly.workbench.stage.host.applyParallelFraction
import cn.paperfly.workbench.stage.host.applyParallelResizePreview
import cn.paperfly.workbench.stage.host.applyStyle
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.window.AppWindow
import cn.paperfly.workbench.stage.window.AppWindowHost
import cn.paperfly.workbench.stage.window.CanvasUpdate
import cn.paperfly.workbench.stage.window.LoadRequest
import cn.paperfly.workbench.stage.host.backFromGesture
import cn.paperfly.workbench.stage.host.beginDockDrag
import cn.paperfly.workbench.stage.host.beginParallelResize
import cn.paperfly.workbench.stage.host.beginParallelTileDrag
import cn.paperfly.workbench.stage.host.beginRailDrag
import cn.paperfly.workbench.stage.host.canResizeParallel
import cn.paperfly.workbench.stage.host.cancelParallelResize
import cn.paperfly.workbench.stage.host.changed
import cn.paperfly.workbench.stage.host.checkPortraitCompatibility
import cn.paperfly.workbench.stage.host.commitParallelSelection
import cn.paperfly.workbench.stage.host.configurationFailed
import cn.paperfly.workbench.stage.host.configureFullscreenWindow
import cn.paperfly.workbench.stage.host.connect
import cn.paperfly.workbench.stage.host.cycleWindow
import cn.paperfly.workbench.stage.host.dismissDockInteraction
import cn.paperfly.workbench.stage.host.dispatchBackTouch
import cn.paperfly.workbench.stage.host.dispatchStageTouch
import cn.paperfly.workbench.stage.host.dockAppLabel
import cn.paperfly.workbench.stage.host.dockVisibilityChanged
import cn.paperfly.workbench.stage.host.dragWindow
import cn.paperfly.workbench.stage.host.endDockDrag
import cn.paperfly.workbench.stage.host.endParallelTileDrag
import cn.paperfly.workbench.stage.host.failParallelSelection
import cn.paperfly.workbench.stage.host.finishParallelResize
import cn.paperfly.workbench.stage.host.finishSplitPreview
import cn.paperfly.workbench.stage.host.focusCurrent
import cn.paperfly.workbench.stage.host.focusPicker
import cn.paperfly.workbench.stage.host.forward
import cn.paperfly.workbench.stage.host.genericMotion
import cn.paperfly.workbench.stage.host.groupChanged
import cn.paperfly.workbench.stage.host.handleDockDrag
import cn.paperfly.workbench.stage.host.handleRailTouch
import cn.paperfly.workbench.stage.host.handleTouch
import cn.paperfly.workbench.stage.host.hitsControl
import cn.paperfly.workbench.stage.host.inputTarget
import cn.paperfly.workbench.stage.host.layout
import cn.paperfly.workbench.stage.host.layoutFullscreenFrame
import cn.paperfly.workbench.stage.host.leave
import cn.paperfly.workbench.stage.host.loadParallelLayoutPrefs
import cn.paperfly.workbench.stage.host.moveDockDrag
import cn.paperfly.workbench.stage.host.moveParallelTileDrag
import cn.paperfly.workbench.stage.host.notice
import cn.paperfly.workbench.stage.host.packageChanged
import cn.paperfly.workbench.stage.host.parallelEdgeAvailable
import cn.paperfly.workbench.stage.host.parallelLayout
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.parkStageSurfaces
import cn.paperfly.workbench.stage.host.pickApp
import cn.paperfly.workbench.stage.host.positionRestore
import cn.paperfly.workbench.stage.host.previewParallelEdge
import cn.paperfly.workbench.stage.host.previewParallelResize
import cn.paperfly.workbench.stage.host.previewing
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.railBottom
import cn.paperfly.workbench.stage.host.railNeedsResume
import cn.paperfly.workbench.stage.host.railTop
import cn.paperfly.workbench.stage.host.railWidth
import cn.paperfly.workbench.stage.host.recentAppsForPicker
import cn.paperfly.workbench.stage.host.reconcileStageTasks
import cn.paperfly.workbench.stage.host.refreshDock
import cn.paperfly.workbench.stage.host.relayout
import cn.paperfly.workbench.stage.host.release
import cn.paperfly.workbench.stage.host.remove
import cn.paperfly.workbench.stage.host.renderFullscreenChrome
import cn.paperfly.workbench.stage.host.resizeSurface
import cn.paperfly.workbench.stage.host.restoreStageSurfaces
import cn.paperfly.workbench.stage.host.resumeStageUi
import cn.paperfly.workbench.stage.host.retryWindow
import cn.paperfly.workbench.stage.host.returnHome
import cn.paperfly.workbench.stage.host.sameSplitPreview
import cn.paperfly.workbench.stage.host.sampleMemory
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.scheduleLoads
import cn.paperfly.workbench.stage.host.select
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.stage.host.showParallelLayoutPicker
import cn.paperfly.workbench.stage.host.showParallelTileMenu
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.snapshotStageTasks
import cn.paperfly.workbench.stage.host.splitWindowActions
import cn.paperfly.workbench.stage.host.stageSurfaceBlocksInput
import cn.paperfly.workbench.stage.host.stopAnimation
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.host.updateDockHold
import cn.paperfly.workbench.stage.host.updateOptions
import cn.paperfly.workbench.stage.host.updateSplitDivider
import cn.paperfly.workbench.stage.host.updateTitle
import cn.paperfly.workbench.stage.host.windowMenu
import cn.paperfly.workbench.ui.GlassDrawable
import cn.paperfly.workbench.ui.SpecularRimDrawable
import cn.paperfly.workbench.ui.WorkbenchUi
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import java.util.function.Predicate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Persistent live surfaces share one scene. A swap never restores an OEM freeform task. */
class StageActivity : ComponentActivity() {
    internal val session: IBinder = Binder()
    internal val worker = Executors.newSingleThreadExecutor()
    internal val sampler = Executors.newSingleThreadExecutor()
    internal val icons = Executors.newSingleThreadExecutor()
    internal val main = Handler(Looper.getMainLooper())
    internal val stageSurfaceFailures = HashSet<Int>()
    internal var stageSurfaceGeneration = 0
    internal var stageSurfacesParked = false
    internal var stageSurfaceResumePending = false
    internal var stageReclaimPending = false
    internal var stageReclaimRunning = false
    /** The narrow contract card views use to ask the stage for decisions. */
    internal val windowHost: AppWindowHost = object : AppWindowHost by StageWindowHostBridge(this) {}

    internal var deferredStageSelection: AppWindow? = null
    internal var deferredStageSelectionAfter: Runnable? = null
    internal val slots = CardSession()
    internal val windows = ArrayList<AppWindow>()
    internal val loads = WindowLoadQueue<LoadRequest>()
    internal val loadTick = Runnable { advanceLoads() }
    internal var restoring = false
    internal val bridgeListener = Runnable { connect() }
    internal var service: IWorkbenchService? = null
    internal lateinit var scene: FrameLayout
    internal lateinit var backdropHost: InsetBackdropHost
    internal lateinit var splitDivider: SplitDivider
    internal val parallelTiles = ParallelSession()
    internal lateinit var parallelDividers: ParallelDividers
    internal var parallelResizePreview = 0f
    internal var parallelResizePending = 0f
    internal var parallelResizeAxis: Axis? = null
    internal var parallelResizeCommitted: ParallelLayout? = null
    internal val parallelFractionsScratch = FloatArray(Axis.entries.size)
    internal var parallelResizeFramePending = false
    internal val parallelResizeFrame = Choreographer.FrameCallback {
        parallelResizeFramePending = false
        parallelResizeAxis?.let {
            parallelResizePreview = parallelResizePending
            applyParallelResizePreview()
        }
    }
    internal var parallelResizeReturn: ValueAnimator? = null
    internal var splitPreview: WorkspaceCard? = null
    internal var splitCommitting = false
    // Retain the displayed rectangle across a close and its asynchronous canvas commit.
    internal var liveReflow = false
    internal lateinit var restoreButton: Button
    internal lateinit var parallelTools: ParallelDockHandle
    internal lateinit var parallelWindowControls: ParallelWindowControls
    internal val controlLocation = IntArray(2)
    internal val finishedWindows = ArrayList<AppWindow>()
    internal val groupBoundsScratch = FloatArray(4)
    internal var appPanel: AppPanel? = null
    internal var activeDialog: Dialog? = null
    internal var memoryDialog: Dialog? = null
    internal var stageMenuDialog: Dialog? = null
    internal var memoryRows: LinearLayout? = null
    internal lateinit var toolbar: StageControls
    internal lateinit var dock: StageDock
    internal lateinit var dockDragOverlay: DockDragOverlay
    internal var activeDockDragItem: StageDock.Item? = null
    internal lateinit var dockPopover: DockPopover
    internal lateinit var portraitHint: PortraitLayoutHint
    internal var portraitChoices: Map<String, PortraitChoice> = emptyMap()
    internal val savingPortraitChoices = HashSet<String>()
    internal var portraitProbePending = false
    internal val portraitTick = Runnable { checkPortraitCompatibility() }
    internal lateinit var dockFolders: DockFolderEditor
    internal lateinit var dockCatalog: DockCatalog
    internal var packageEvents: PackageEvents? = null
    internal var touchGestures: StageTouchGestures? = null
    internal var touchGesturesEnabled = true
    internal val dockRecents = RecentEntry()
    internal val recentDockApps = ArrayList<String>()
    internal val dockVisibility = DockAutoHide { dockVisibilityChanged(it) }
    internal lateinit var dockReveal: View

    internal var dockShown = true
    internal var dockHasItems = false
    internal var railDragArmed = false
    internal var railDragDirect = false
    internal var dockDragging = false
    internal val armRailDrag = Runnable {
        if (trackingRail && touchedSide != null && railGesture!!.tap()) {
            beginRailDrag(false)
            notice("拖到主区域加入当前组")
        }
    }
    internal var movingWindow: AppWindow? = null
    internal var dragOriginal: WindowPlacement? = null
    internal var dragX = 0f
    internal var dragY = 0f

    internal var resizing = false
    internal val railActivity = RailActivityPolicy()
    internal var railActivityCalls = 0
    internal val presentation = StagePresentation()
    internal val fullscreenMotion = StageFullscreenMotion()
    internal val fullscreenLayout = android.view.ViewTreeObserver.OnPreDrawListener { layoutFullscreenFrame() }
    internal var fullscreenInsets: Insets = Insets.NONE
    internal var applyingFullscreenLayout = false
    internal var fullscreenContentCard: String? = null
    internal val keyboard = StageKeyboard()
    internal var parallelFocus: AppWindow? = null
    internal var parallelSelection: ParallelSelection? = null
    internal class ParallelSelection(
        @JvmField val window: AppWindow,
        @JvmField val targetCardId: String?,
        @JvmField val drop: Boolean,
        @JvmField val addedForDrop: Boolean,
    )
    internal var parallelDropTarget: String? = null
    internal var parallelDropSourceId: String? = null
    internal var parallelDropLabel: String? = null
    internal var parallelDropDebug = ""
    internal var parallelDragWindow: AppWindow? = null
    internal var parallelDragCardId: String? = null
    internal var parallelDragStartX = 0f
    internal var parallelDragStartY = 0f
    internal var parallelDragOrigin: StageLayout.Bounds? = null
    internal var parallelInsertPreviewSlot = -1
    internal var parallelLayoutChanged = false
    internal var canvasGeneration = 0
    internal var memoryReport: Bundle? = null
    internal var sampling = false
    internal var memoryGeneration = 0
    internal val memorySampling = MemorySamplingPolicy()
    internal val memoryTick = Runnable { sampleMemory() }
    internal var railGesture: RailGesture? = null
    internal var touchedSide: AppWindow? = null
    internal var trackingRail = false
    internal var railOffset = 0f
    internal var gestureOffset = 0f
    internal var gestureWidth = 0f
    internal var gestureWindowLeft = 0f
    internal var gestureWindowRight = 0f
    internal var animating = false
    internal var lastFrameNanos = 0L
    internal var animationFrames = 0
    internal val animation = Choreographer.FrameCallback { animateFrame(it) }
    internal var logicalWidth = 0
    internal var logicalHeight = 0
    internal var density = 0
    internal var nextId = 0
    internal var pendingSelection = -1
    internal var ending = false
    internal var started = false
    internal var stopped = false
    internal var initial: Array<AppTarget>? = null
    internal lateinit var persistence: WorkspacePersistence
    internal val canvasBudget = CanvasBudget()
    internal var draft: WorkspaceDraft? = null
    internal var lastQueuedDraft: WorkspaceDefinition? = null
    internal var style: WorkspaceStyle = WorkspaceStyle.DEFAULT
    internal var geometry: StageLayout? = null
    internal var canvasGeometry: StageLayout? = null
    internal var namingDefinition: WorkspaceDefinition? = null
    internal var namingCount = -1
    internal val cardNames = HashMap<String, String>()
    internal var saveErrorShown = false
    internal var externalPicker = false
    internal var layoutDirty = false
    internal var imagePicking = false
    internal var paused = false
    internal val background = WorkspaceBackground()
    internal lateinit var backGesture: StageBackGesture
    internal lateinit var parallelEdgeGesture: ParallelEdgeGesture
    internal var parallelEdgeProgress = 0f
    internal var imeLayer: HostImeLayer? = null
    internal var backRequests = 0
    internal var railActivityFailed = false
    internal val dispatchStageTouchPredicate = Predicate<MotionEvent> { dispatchStageTouch(it) }
    internal val dispatchBackTouchPredicate = Predicate<MotionEvent> { dispatchBackTouch(it) }
    internal val superDispatchTouchPredicate = Predicate<MotionEvent> { super.dispatchTouchEvent(it) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        active = WeakReference(this)
        // Keep a focused host for physical-display navigation; live apps retain input ownership.
        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        persistence = WorkspacePersistence.get(this)
        val bounds = windowManager.maximumWindowMetrics.bounds
        val initialSize = CanvasSize.from(bounds.width(), bounds.height(), resources.displayMetrics.densityDpi)
        logicalWidth = initialSize.width
        logicalHeight = initialSize.height
        density = initialSize.density
        railGesture = RailGesture(android.view.ViewConfiguration.get(this).scaledTouchSlop.toFloat())
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false
        window.navigationBarDividerColor = Color.TRANSPARENT
        window.setDecorFitsSystemWindows(false)
        backdropHost = InsetBackdropHost(this)
        scene = backdropHost.scene
        scene.clipChildren = false
        portraitHint = PortraitLayoutHint(this)
        scene.addView(portraitHint, FrameLayout.LayoutParams(0, 0))
        portraitHint.translationZ = dp(47f).toFloat()
        backdropHost.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR, style.backgroundColors(),
        )
        setContentView(backdropHost)
        imeLayer = HostImeLayer(this)
        configureFullscreenWindow()
        window.insetsController?.setSystemBarsAppearance(
            0,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
        )
        toolbar = StageControls(this, { returnHome() }, { windowMenu() }, { applyAppearance(style, !parallelMode()) })
        scene.addView(toolbar, FrameLayout.LayoutParams(dp(190f), dp(48f), Gravity.TOP))
        toolbar.translationZ = dp(30f).toFloat()
        parallelDividers = ParallelDividers(this, object : ParallelDividers.Listener {
            override fun begin(axis: Axis): Boolean = beginParallelResize(axis)

            override fun move(axis: Axis, sceneCoordinate: Float) = previewParallelResize(axis, sceneCoordinate)

            override fun end(commit: Boolean) = finishParallelResize(commit)

            override fun step(axis: Axis, direction: Int) {
                if (!resizing && canResizeParallel()) {
                    val next = parallelLayout(false)
                        .constrainedFraction(axis, presentation.parallelFraction(axis) + direction * .02f)
                    applyParallelFraction(axis, next, true)
                }
            }

            override fun reset(axis: Axis) {
                if (!resizing && canResizeParallel()) {
                    val current = parallelLayout(false)
                    applyParallelFraction(axis, ParallelLayout.defaultFraction(current.preset(), axis), true)
                }
            }
        })
        scene.addView(parallelDividers, FrameLayout.LayoutParams(-1, -1))
        parallelDividers.translationZ = dp(48f).toFloat()
        restoreButton = WorkbenchUi.button(this, "菜单", false)
        restoreButton.textSize = 12f
        restoreButton.contentDescription = "显示工作台菜单"
        restoreButton.background = WorkbenchUi.touchDrawable(this, GlassDrawable.pill(this, 22f), 22f)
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
        parallelTools = ParallelDockHandle(this) { setParallelControlsVisible(true) }
        parallelTools.translationZ = dp(60f).toFloat()
        parallelTools.visibility = View.GONE
        val parallelToolsLayout = FrameLayout.LayoutParams(dp(40f), dp(40f), Gravity.BOTTOM or Gravity.LEFT)
        parallelToolsLayout.leftMargin = dp(12f)
        parallelToolsLayout.bottomMargin = dp(12f)
        scene.addView(parallelTools, parallelToolsLayout)
        parallelWindowControls = ParallelWindowControls(this, object : ParallelWindowControls.Actions {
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
            this, scene, { backFromGesture() }, { for (w in windows) w.cancelTouch() },
            { ending || resizing || externalPicker },
            { event ->
                getSharedPreferences("workspace", MODE_PRIVATE).edit()
                    .putString("last_back_event", event).apply()
            },
        )
        BridgeState.add(bridgeListener)
        persistence.library({ library ->
            if (ending || isFinishing || isDestroyed) return@library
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
            background.apply(this, backdropHost, style)
            relayout()
            connect()
        }, { configurationFailed(it) })
        loadParallelLayoutPrefs()
        dockCatalog = DockCatalog(this)
        dock = StageDock(
            this,
            { if (parallelMode()) applyAppearance(style, false) },
            { windowMenu() },
            { showParallelLayoutPicker(dock.parallelLayoutAnchor()) },
        )
        dockPopover = DockPopover(backdropHost.scene) { updateDockHold() }
        dockFolders = DockFolderEditor(
            this, { draft!!.snapshot().options }, { updateOptions(it) },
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
        dockDragOverlay = DockDragOverlay(this)
        scene.addView(dockDragOverlay, FrameLayout.LayoutParams(-1, -1))
        dockDragOverlay.translationZ = dp(75f).toFloat()
        refreshDock()
        splitDivider = SplitDivider(this, object : SplitDivider.Actions {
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
        val revealDock = WorkbenchUi.button(this, "显示 Dock", false)
        revealDock.textSize = 12f
        revealDock.setPadding(0, 0, 0, 0)
        revealDock.minHeight = 0
        revealDock.minimumHeight = 0
        revealDock.includeFontPadding = false
        revealDock.background = WorkbenchUi.touchDrawable(this, GlassDrawable.pill(this, 16f), 16f)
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
            resources.displayMetrics.density,
            {
                !touchGesturesEnabled || ending || paused || externalPicker || dockPopover.isShowing() ||
                    (activeDialog?.isShowing == true)
            },
            { for (w in windows) w.cancelTouch() },
            { command ->
                when (command) {
                    MultitouchGesture.NEXT -> cycleWindow(false)
                    MultitouchGesture.PREVIOUS -> cycleWindow(true)
                    MultitouchGesture.HOME -> moveTaskToBack(true)
                    MultitouchGesture.APPS -> {
                        scene.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                        pickApp()
                    }
                }
            },
        )
        packageEvents = PackageEvents(this) { packageChanged(it) }
        StageValidation.attach(this)
        ParityValidation.attach(this)
        TabletValidation.attach(this)
        SplitValidation.attach(this)
        DockValidation.attach(this)
        WindowCloseValidation.attach(this)
        RailMergeValidation.attach(this)
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request != 501) return
        externalPicker = false
        imagePicking = false
        val uri = data?.data
        if (result == RESULT_OK && uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                applyStyle(
                    WorkspaceStyle(
                        style.backgroundStart, style.backgroundMiddle, style.backgroundEnd,
                        style.portraitRailDp, style.landscapeRailDp, style.maxRailFraction,
                        style.railRight, style.cardMode, style.primaryScale,
                        uri.toString(), style.aspectRatio, false,
                    ),
                )
            } catch (error: Exception) {
                Toast.makeText(this, "未能保存图片访问权限，请重新选择", Toast.LENGTH_LONG).show()
            }
        }
        focusCurrent()
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (keyboard.commandRelease(e)) return true
        if (activeDialog?.isShowing == true || externalPicker) return super.dispatchKeyEvent(e)
        val key = e.keyCode
        if (dockPopover.isShowing()) {
            if (key == KeyEvent.KEYCODE_ESCAPE && e.action == KeyEvent.ACTION_DOWN) {
                keyboard.commandDown(e)
                dockPopover.dismiss()
                return true
            }
            super.dispatchKeyEvent(e)
            return true
        }
        if (dock.hasFocus() && (key == KeyEvent.KEYCODE_MENU ||
                key == KeyEvent.KEYCODE_F10 && e.isShiftPressed)
        ) {
            return super.dispatchKeyEvent(e)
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
        val focusedView = currentFocus
        if (parallelDividers.handlesKey(focusedView, e.keyCode)) return super.dispatchKeyEvent(e)
        if (parallelMode() && (focusedView === parallelTools || dock.hasFocus()) &&
            (e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || e.keyCode == KeyEvent.KEYCODE_ENTER ||
                e.keyCode == KeyEvent.KEYCODE_SPACE)
        ) {
            return super.dispatchKeyEvent(e)
        }
        val w = inputTarget()
        if (w != null && w.ready && !stageSurfaceBlocksInput(w) && !railNeedsResume(w) &&
            InputPolicy.allowedKey(e.keyCode) && service != null
        ) {
            if (keyboard.forward(service, session, w.display, e)) return true
        }
        return super.dispatchKeyEvent(e)
    }

    internal fun dp(n: Float): Int = (n * resources.displayMetrics.density).roundToInt()

    companion object {
        internal const val INTERACTION_FRAME_GRACE_MS = 1200L
        internal const val PORTRAIT_PROBE_INTERVAL_MS = 1000L
        internal const val LEGACY_FULLSCREEN_SETTLE_MS = 240L
        internal const val LEGACY_FULLSCREEN_REVERSE_SETTLE_MS = 720L
        internal const val LEGACY_FULLSCREEN_PREVIEW_GRACE_MS = 360L

        @JvmStatic
        internal var active = WeakReference<StageActivity>(null)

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

        @JvmStatic
        fun resumeRetained(from: android.content.Context): Boolean {
            val current = active.get() ?: return false
            if (current.ending || current.isFinishing) return false
            from.startActivity(
                Intent(from, StageActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
            return true
        }

        @JvmStatic
        fun closeForLaunch() {
            val current = active.get() ?: return
            if (!current.ending) current.leave()
        }
    }
}
