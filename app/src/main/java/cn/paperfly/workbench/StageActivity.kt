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

    internal inner class AppWindow(
        @JvmField val id: Int,
        target: AppTarget,
        windowName: String,
    ) : FrameLayout(this@StageActivity), TextureView.SurfaceTextureListener {
        @JvmField val component: String = target.component
        @JvmField val windowId: String = target.id
        @JvmField val packageName: String = target.packageName
        @JvmField val additionalInstance: Boolean = target.additionalInstance()
        @JvmField var name: String = windowName + if (additionalInstance) " · 新窗口" else ""
        @JvmField var texture: TextureView
        @JvmField var activeSurface: SurfaceTexture? = null
        @JvmField val cover: StageLoadingView
        @JvmField val badge: RailAppBadge
        @JvmField val chrome: WindowChrome
        @JvmField var canvasWidth = logicalWidth
        @JvmField var canvasHeight = logicalHeight
        @JvmField var canvasDensity = density
        @JvmField var bufferEdge = 0
        @JvmField var plannedBufferEdge = 0
        @JvmField var canvasRevision = 0
        @JvmField var qualityChosen = false
        @JvmField var nativePixels = false
        @JvmField val portraitLayout = PortraitCompatibility.Window()
        @JvmField var portraitChoice: PortraitChoice?
        @JvmField var portraitProbedAt = 0L
        @JvmField var portraitInputGeneration = 0
        @JvmField var portraitSourceValid = false
        @JvmField var portraitChoiceChanged = false
        @JvmField var portraitCanvas = false
        @JvmField var portraitFullscreenHintDismissed = false
        @JvmField var portraitImeKnown = false
        @JvmField var portraitImeVisible = false
        @JvmField var requestedCanvas: CanvasSize? = null
        @JvmField var inputResize: CanvasUpdate? = null
        @JvmField var fullscreenCanvasFailed = false
        @JvmField var fullscreenPreview: ImageView? = null
        @JvmField var fullscreenPreviewUpdate: CanvasUpdate? = null
        @JvmField var fullscreenPreviewAfter = 0L
        @JvmField var railPreview: RailFramePreview? = null
        @JvmField var railPreviewAfter = 0L
        @JvmField var railPreviewUnavailable = false
        @JvmField var railPreviewHeldForResize = false
        @JvmField val canvasCommits = CanvasCommitQueue()
        @JvmField val pauseFrameGate = RailActivityPolicy.FrameGate()
        @JvmField val x = StageMotion(0.0)
        @JvmField val y = StageMotion(0.0)
        @JvmField val width = StageMotion(0.0)
        @JvmField val height = StageMotion(0.0)
        @JvmField val sweep = StageMotion(0.0)
        @JvmField val sweepY = StageMotion(0.0)
        @JvmField val tilt = StageMotion(0.0)
        @JvmField val badgeAnchor = FloatArray(2)
        @JvmField val pose = StageCardPose()
        @JvmField var display = -1
        @JvmField var frames = 0
        @JvmField var metadataGeneration = 0
        @JvmField var available = true
        @JvmField var requested = false
        @JvmField var ready = false
        @JvmField var touching = false
        @JvmField var removed = false
        @JvmField var failed = false
        @JvmField var closing = false
        @JvmField var retrying = false
        @JvmField var railDragging = false
        @JvmField var activityPaused = false
        @JvmField var parallelHidden = false
        @JvmField var reflowAfterOpen = false
        @JvmField var lastTouch: MotionEvent? = null
        @JvmField var load: LoadRequest? = null
        @JvmField var outlineWidth = -1
        @JvmField var outlineHeight = -1
        @JvmField var outlineRadius = Float.NaN
        private val clipRect = Rect()
        private var hasClipBounds = false
        @JvmField val specularRim = SpecularRimDrawable(resources.displayMetrics.density, dp(18f).toFloat())

        fun syncOutline(radiusPx: Float) {
            val effectiveRadius = radiusPx / max(.1f, scaleX)
            specularRim.setCornerRadiusPx(effectiveRadius)
            if (outlineWidth == canvasWidth && outlineHeight == canvasHeight && outlineRadius == effectiveRadius) return
            outlineWidth = canvasWidth
            outlineHeight = canvasHeight
            outlineRadius = effectiveRadius
            invalidateOutline()
        }

        fun setClipRect(left: Int, top: Int, right: Int, bottom: Int) {
            if (hasClipBounds && clipRect.left == left && clipRect.top == top &&
                clipRect.right == right && clipRect.bottom == bottom
            ) {
                return
            }
            hasClipBounds = true
            clipRect.set(left, top, right, bottom)
            clipBounds = clipRect
        }

        fun clearClipRect() {
            if (!hasClipBounds) return
            hasClipBounds = false
            clipBounds = null
        }

        init {
            portraitChoice = portraitChoices[packageName]
            pivotX = 0f
            pivotY = 0f
            clipToOutline = true
            setBackgroundColor(Color.rgb(39, 48, 61))
            foreground = specularRim
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) {
                    val corner = if (!outlineRadius.isNaN()) {
                        outlineRadius
                    } else {
                        val primaryCard = slots.primaryCard(id)
                        val radius = when {
                            parallelMode() -> dp(10f).toFloat()
                            presentation.immersive() && primaryCard -> 0f
                            else -> dp(if (primaryCard) 18f else 14f).toFloat()
                        }
                        radius / max(.1f, scaleX)
                    }
                    o.setRoundRect(0, 0, canvasWidth, canvasHeight, corner)
                    o.alpha = 0f
                }
            }
            texture = TextureView(this@StageActivity)
            texture.isOpaque = true
            texture.surfaceTextureListener = this
            addView(texture, FrameLayout.LayoutParams(-1, -1))
            cover = StageLoadingView(this@StageActivity, name)
            addView(cover, FrameLayout.LayoutParams(-1, -1))
            badge = RailAppBadge(this@StageActivity)
            badge.describe(name, 1)
            badge.setOnClickListener { select(this) }
            badge.setOnTouchListener { _, e ->
                handleRailTouch(this, e)
            }
            chrome = WindowChrome(this@StageActivity, name, object : WindowChrome.Actions {
                override fun focus() = select(this@AppWindow)
                override fun close() = remove(this@AppWindow)
                override fun drag(event: MotionEvent, resize: Boolean) = dragWindow(this@AppWindow, event, resize)
            })
            chrome.visibility = View.GONE
            setOnGenericMotionListener { _, e -> genericMotion(this, e) }
            setOnHoverListener { _, e -> genericMotion(this, e) }
            contentDescription = "应用窗口：$name"
            setOnClickListener { select(this) }
            setOnTouchListener { _, event -> handleTouch(this, event) }
        }

        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
            activeSurface = st
            frames = 0
            railPreviewUnavailable = false
            st.setDefaultBufferSize(
                if (bufferEdge > 0) bufferEdge else canvasWidth,
                if (bufferEdge > 0) bufferEdge else canvasHeight,
            )
            if (service == null || ending) return
            load?.let { loads.cancel(it, SystemClock.uptimeMillis()) }
            val request = LoadRequest(this, st)
            load = request
            loads.add(request)
            if (slots.primary() == id || pendingSelection == id ||
                parallelSelection?.window === this
            ) {
                loads.prioritize(request)
            }
            cover.showStatus("正在打开 · 轻点优先加载")
            scheduleLoads()
        }

        fun showFrame() {
            if (ready && frames > 0 && !resizing && requestedCanvas == null &&
                !stageSurfaceFailures.contains(display)
            ) {
                cover.reveal()
            }
        }

        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
            if (st !== activeSurface) return
            frames++
            val pauseFrameArrived = pauseFrameGate.onFrame(frames)
            commitCanvasFrame()
            revealFullscreenFrame()
            revealRailFrame()
            if (frames == 1) android.util.Log.i("WorkbenchLoad", "FRAME id=$id $component")
            load?.let { loads.frame(it, SystemClock.uptimeMillis()) }
            showFrame()
            if (pauseFrameArrived) {
                railPreviewUnavailable = false
                // TextureView delivers this callback while drawing. Capture afterwards.
                main.post { syncRailActivity() }
            }
        }

        fun retainRailFrame(): Boolean {
            val existing = railPreview
            if (existing != null && (railPreviewAfter == 0L || railPreviewHeldForResize)) return true
            val frame = RailFramePreview.capture(texture, canvasWidth, canvasHeight)
            if (frame == null) {
                railPreviewUnavailable = true
                return false
            }
            clearRailFrame()
            railPreview = frame
            addView(frame, indexOfChild(cover), FrameLayout.LayoutParams(-1, -1))
            return true
        }

        fun awaitRailFrame(frameAfter: Long) {
            if (railPreview == null) return
            railPreviewHeldForResize = false
            railPreviewAfter = frameAfter
            revealRailFrame()
        }

        fun resumeRailFrameForResize(frameAfter: Long) {
            if (railPreview == null) return
            // A temporary wake can submit a cleared buffer while the app changes orientation.
            // Keep the frame the user last saw if the card will return to its paused state.
            if (!railActivity.effectiveKeepActive() && !slots.primaryCard(id)) {
                railPreviewHeldForResize = true
                railPreviewAfter = frameAfter
            } else {
                awaitRailFrame(frameAfter)
            }
        }

        fun revealRailFrame() {
            val preview = railPreview ?: return
            val after = railPreviewAfter
            val surface = activeSurface ?: return
            if (after <= 0 || railPreviewHeldForResize || requestedCanvas != null ||
                surface.timestamp < after
            ) {
                return
            }
            main.post {
                if (railPreview === preview && railPreviewAfter == after && !railPreviewHeldForResize) {
                    clearRailFrame()
                }
            }
        }

        fun clearRailFrame() {
            railPreview?.let { removeView(it) }
            railPreview = null
            railPreviewAfter = 0
            railPreviewHeldForResize = false
        }

        fun retainFullscreenFrame(update: CanvasUpdate) {
            if (fullscreenPreview == null && frames > 0 && texture.isAvailable) {
                val scale = min(1f, 960f / max(canvasWidth, canvasHeight))
                val image = texture.getBitmap(
                    max(1, (canvasWidth * scale).roundToInt()),
                    max(1, (canvasHeight * scale).roundToInt()),
                )
                if (image != null) {
                    val preview = ImageView(this@StageActivity)
                    preview.scaleType = ImageView.ScaleType.FIT_CENTER
                    preview.setBackgroundColor(Color.rgb(39, 48, 61))
                    preview.setImageBitmap(image)
                    fullscreenPreview = preview
                    addView(preview, 1, FrameLayout.LayoutParams(-1, -1))
                }
            }
            if (fullscreenPreview != null) {
                fullscreenPreviewUpdate = update
                fullscreenPreviewAfter = 0
            }
        }

        fun revealFullscreenFrame() {
            val update = fullscreenPreviewUpdate ?: return
            val surface = activeSurface ?: return
            if (requestedCanvas != update.size && fullscreenPreviewAfter > 0 &&
                surface.timestamp >= fullscreenPreviewAfter
            ) {
                postClearFullscreenPreview()
            }
        }

        fun postClearFullscreenPreview() {
            val update = fullscreenPreviewUpdate ?: return
            fullscreenPreviewAfter = 0
            // TextureView delivers its frame callback while its parent is drawing its children.
            main.post { if (fullscreenPreviewUpdate === update) clearFullscreenPreview() }
        }

        fun clearFullscreenPreview() {
            val preview = fullscreenPreview ?: return
            removeView(preview)
            preview.setImageDrawable(null)
            fullscreenPreview = null
            fullscreenPreviewUpdate = null
            if (!ending && !removed) updateSplitDivider()
        }

        fun commitCanvasFrame() {
            val surface = activeSurface ?: return
            if (frames == 0 || removed || ending || fullscreenMotion.waitingForLayout()) return
            val size = canvasCommits.ready(surface.timestamp) ?: return
            cancelTouch()
            layoutCanvas(size)
            if (requestedCanvas === size) requestedCanvas = null
            if (inputResize?.fullscreenFrame == true && inputResize!!.size === size) inputResize = null
            // Retarget from the current pane as matching pixels and canvas dimensions arrive.
            val dragging = splitDivider.dragging() || parallelDividers.dragging()
            arrange(!dragging && !paused && !stopped)
            if (!dragging) applyFrame()
            showFrame()
            finishSplitPreview()
        }

        fun layoutCanvas(size: CanvasSize) {
            applyCanvasSize(size)
            if (bufferEdge == 0) {
                measure(
                    MeasureSpec.makeMeasureSpec(canvasWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(canvasHeight, MeasureSpec.EXACTLY),
                )
            }
            layout(left, top, left + canvasWidth, top + canvasHeight)
        }

        fun applyCanvasSize(size: CanvasSize) {
            fullscreenCanvasFailed = false
            if (canvasWidth != size.width || canvasHeight != size.height || canvasDensity != size.density) {
                railPreviewUnavailable = false
            }
            canvasWidth = size.width
            canvasHeight = size.height
            canvasDensity = size.density
            portraitCanvas = size.portraitCompatibility
            layoutParams = FrameLayout.LayoutParams(canvasWidth, canvasHeight)
            sizeRenderTarget()
        }

        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}

        fun sizeRenderTarget() {
            val params = texture.layoutParams as FrameLayout.LayoutParams
            val edge = if (bufferEdge > 0) bufferEdge else FrameLayout.LayoutParams.MATCH_PARENT
            if (params.width != edge || params.height != edge) {
                texture.layoutParams = FrameLayout.LayoutParams(edge, edge)
            }
            texture.surfaceTexture?.setDefaultBufferSize(
                if (bufferEdge > 0) bufferEdge else canvasWidth,
                if (bufferEdge > 0) bufferEdge else canvasHeight,
            )
        }

        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
            if (st === activeSurface) {
                load?.let { loads.cancel(it, SystemClock.uptimeMillis()) }
                activeSurface = null
                postClearFullscreenPreview()
                android.util.Log.i("WorkbenchScene", "SURFACE_DESTROY $name")
                cancelTouch()
                ready = false
                frames = 0
                cover.showStatus("正在接续")
            }
            return true
        }

        fun renewRenderTarget() {
            // Some OEMs leave an off-screen consumer with a stale queue after canvas resize.
            // Replace only its render target, keeping the app task and display alive.
            cancelTouch()
            ready = false
            frames = 0
            activeSurface = null
            cover.showStatus("正在接续")
            removeView(texture)
            texture = TextureView(this@StageActivity)
            texture.isOpaque = true
            texture.surfaceTextureListener = this
            addView(
                texture, 0,
                FrameLayout.LayoutParams(
                    if (bufferEdge > 0) bufferEdge else -1,
                    if (bufferEdge > 0) bufferEdge else -1,
                ),
            )
        }

        fun cancelTouch() {
            val touch = lastTouch
            if (touching && touch != null) {
                val cancel = MotionEvent.obtain(touch)
                cancel.action = MotionEvent.ACTION_CANCEL
                forward(this, cancel)
                cancel.recycle()
            }
            finishTouch()
        }

        fun finishTouch() {
            touching = false
            lastTouch?.recycle()
            lastTouch = null
        }
    }

    internal inner class LoadRequest(@JvmField val window: AppWindow, @JvmField val texture: SurfaceTexture) {
        @JvmField var metadataGeneration = 0
        @JvmField var reusedTask = false

        fun start() {
            val w = window
            if (ending || w.removed || w.activeSurface !== texture) {
                loads.failed(this, SystemClock.uptimeMillis())
                return
            }
            metadataGeneration = w.metadataGeneration
            if (!w.available) {
                w.failed = true
                w.cover.showStatus("应用暂不可用 · 配置已保留")
                failParallelSelection(w)
                loads.failed(this, SystemClock.uptimeMillis())
                return
            }
            val rebind = w.requested
            w.failed = false
            if (!rebind && w.display < 0 && !w.qualityChosen) {
                resizeSurface(w, false, presentation.workspaceFullscreen())
            }
            w.requested = true
            w.cover.showStatus("正在接续")
            val surface = Surface(texture)
            val remote = service
            if (remote == null) {
                surface.release()
                loads.failed(this, SystemClock.uptimeMillis())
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
                            w.windowId, w.component, surface, width, height, dpi, taskId, bufferEdge, session,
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
                    reusedTask = result.getBoolean("reusedTask")
                    if (result.getBoolean("success")) {
                        loads.opened(this, now, reusedTask)
                        if (w.activeSurface === texture && w.frames > 0) loads.frame(this, now)
                    } else {
                        loads.failed(this, now)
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
                        if (!w.available || metadataGeneration != w.metadataGeneration) {
                            w.failed = true
                            w.ready = false
                            if (w.available) retryWindow(w)
                            scheduleLoads()
                            return@post
                        }
                        if (w.activeSurface === texture) {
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
                        if (w.activeSurface === texture) {
                            w.ready = false
                            w.cover.showStatus(result.getString("userMessage") ?: "暂时无法打开 · 点按重试")
                        }
                    }
                    getSharedPreferences("workspace", MODE_PRIVATE).edit()
                        .putString("last_stage_report", result.getString("detail")).apply()
                    changed()
                    scheduleLoads()
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        backGesture.systemBack()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            loads.interaction(SystemClock.uptimeMillis())
            if (!parallelMode()) dockVisibility.interact()
        }
        if (action == MotionEvent.ACTION_DOWN && presentation.parallelControlsVisible() &&
            activeDialog == null && !dockPopover.isShowing()
        ) {
            val x = event.rawX
            val y = event.rawY
            if (!hitsControl(dock, x, y) && !hitsControl(parallelTools, x, y) &&
                !parallelWindowControls.hitsAction(x, y)
            ) {
                setParallelControlsVisible(false)
            }
        }
        return parallelEdgeGesture.dispatch(event, parallelEdgeAvailable(), dispatchStageTouchPredicate)
    }

    override fun onPause() {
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
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        paused = false
        stopped = false
        if (stageSurfacesParked && service != null) {
            restoreStageSurfaces(null, 0)
        } else {
            resumeStageUi()
            if (stageReclaimPending && service != null) reconcileStageTasks(null, 0)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (stopped && level >= TRIM_MEMORY_COMPLETE && !ending) leave()
    }

    override fun onStop() {
        super.onStop()
        stopped = true
        main.removeCallbacks(memoryTick)
        if (!ending && !externalPicker && !isChangingConfigurations) {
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

    override fun onDestroy() {
        imeLayer?.close()
        backGesture.close()
        if (active.get() === this) active.clear()
        BridgeState.remove(bridgeListener)
        if (!ending) release()
        ending = true
        worker.shutdown()
        sampler.shutdown()
        icons.shutdownNow()
        background.close()
        dockRecents.close()
        dockVisibility.close()
        dockCatalog.close()
        packageEvents?.close()
        super.onDestroy()
    }

    override fun onConfigurationChanged(config: Configuration) {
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
        super.onConfigurationChanged(config)
        backGesture.cancel()
        configureFullscreenWindow()
        layoutDirty = true
        scene.requestLayout()
    }

    internal inner class CanvasUpdate(
        @JvmField val window: AppWindow,
        parallelTransition: Boolean,
        fullscreenToggle: Boolean,
    ) {
        @JvmField val display = window.display
        @JvmField val frames = window.frames
        @JvmField val size = window.requestedCanvas
            ?: CanvasSize.nativeDisplay(window.canvasWidth, window.canvasHeight, window.canvasDensity)
        @JvmField val revision = window.canvasRevision
        @JvmField val splitResize = window.bufferEdge > 0 && splitCommitting && previewing(window)
        @JvmField val fullscreenFrame =
            fullscreenToggle && window.ready && window.requestedCanvas != null && window.activeSurface != null
        @JvmField val legacyFullscreen =
            fullscreenFrame && window.bufferEdge == 0 && Build.VERSION.SDK_INT == Build.VERSION_CODES.R
        // A second legacy reattach can still be drawing the interrupted system transition.
        @JvmField val previewSettleMs =
            if (window.fullscreenPreview != null) LEGACY_FULLSCREEN_REVERSE_SETTLE_MS else LEGACY_FULLSCREEN_SETTLE_MS
        @JvmField val deferInteraction = fullscreenFrame || splitResize ||
            window.bufferEdge > 0 && (parallelMode() || parallelTransition)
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
