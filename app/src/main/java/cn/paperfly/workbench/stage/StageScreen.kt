package cn.paperfly.workbench.stage

import android.app.Dialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
    // region Platform & threading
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
    // endregion

    // region Cards & sessions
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
    val splitDivider = SplitDividerState()
    lateinit var splitDividerCallbacks: SplitDividerCallbacks
    // endregion

    // region Parallel layout
    /** Slot bindings of the parallel grid; the scene draws from it, this class does not mutate it. */
    val parallelTiles = ParallelSession()
    lateinit var parallelDividers: ParallelDividers

    /** Grid interactions (focus, pending selection, divider drag, Dock drop) in one place. */
    val parallelUi = ParallelUiState()
    val parallelFractionsScratch = FloatArray(ParallelLayout.Axis.entries.size)
    val parallelResizeFrame = Choreographer.FrameCallback {
        parallelUi.resizeFramePending = false
        parallelUi.resizeAxis?.let {
            parallelUi.resizePreview = parallelUi.resizePending
            applyParallelResizePreview()
        }
    }
    var splitPreview: WorkspaceCard? = null
    var splitCommitting = false
    // Retain the displayed rectangle across a close and its asynchronous canvas commit.
    var liveReflow = false
    /** Safe-area margins for the restore button, published to Compose. */
    var chromeRestoreInsets: Pair<Int, Int> = 8 to 8
    lateinit var parallelTools: ParallelDockHandle
    lateinit var parallelWindowControls: ParallelWindowControls
    val controlLocation = IntArray(2)
    val finishedWindows = ArrayList<AppWindow>()
    val groupBoundsScratch = FloatArray(4)
    var appPanel: AppPanel? = null
    var activeDialog: Dialog? = null
    var memoryDialog: Dialog? = null
    var stageMenuDialog: Dialog? = null
    /** Memory rows for the open memory dialog, as (name, value) pairs. */
    var memoryRowsState by mutableStateOf<List<Pair<String, String>>>(emptyList())
    var memoryRows: LinearLayout? = null
    // endregion

    // region Chrome & dialogs
    /** Chrome presentation the Compose layer renders from. */
    val chrome = StageChromeState()
    lateinit var dock: StageDock
    lateinit var dockDragOverlay: DockDragOverlay
    var activeDockDragItem: StageDock.Item? = null
    lateinit var dockPopover: DockPopover
    val portraitHint = PortraitLayoutHintState()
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

    var dockShown = true
    var dockHasItems = false
    var dockRailDragArmed = false
    var dockRailDragDirect = false
    var dockDragging = false
    val armRailDrag = Runnable {
        if (railGesture.tracking && railGesture.cardId != null && railGesture.detector?.tap() == true) {
            beginRailDrag(false)
            notice("拖到主区域加入当前组")
        }
    }
    /** The freeform window drag or resize in progress on the primary card. */
    val windowDrag = WindowDragState()

    // endregion

    // region Animation frames
    var resizing = false
    // endregion

    // region Presentation (fullscreen, rail, keyboard)
    val railActivity = RailActivityPolicy()
    var railActivityCalls = 0
    val presentation = StagePresentation()
    val fullscreenMotion = StageFullscreenMotion()
    val fullscreenLayout = android.view.ViewTreeObserver.OnPreDrawListener { layoutFullscreenFrame() }
    var fullscreenInsets: Insets = Insets.NONE
    var applyingFullscreenLayout = false
    var fullscreenContentCard: String? = null
    val keyboard = StageKeyboard()
    // endregion

    // region Gestures & drag state
    var parallelSelection: ParallelSelection? = null
    class ParallelSelection(
        @JvmField val window: AppWindow,
        @JvmField val targetCardId: String?,
        @JvmField val drop: Boolean,
        @JvmField val addedForDrop: Boolean,
    )

    var canvasGeneration = 0
    var memoryReport: Bundle? = null
    var sampling = false
    var memoryGeneration = 0
    val memorySampling = MemorySamplingPolicy()
    val memoryTick = Runnable { sampleMemory() }
    /** The rail swipe in progress: which card, how far it has travelled, and its gesture window. */
    val railGesture = RailGestureState()
    var animating = false
    var lastFrameNanos = 0L
    var animationFrames = 0
    val animation = Choreographer.FrameCallback { animateFrame(it) }
    var logicalWidth = 0
    var logicalHeight = 0
    var density = 0
    var nextId = 0
    var pendingSelection = -1
    // endregion

    // region Host lifecycle flags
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
    // endregion

    // region Workspace persistence
    var saveErrorShown = false
    var externalPicker = false
    var layoutDirty = false
    var imagePicking = false
    var paused = false
    val background = WorkspaceBackground()
    // endregion

    // region Input filters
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


    // endregion

    // region Host lifecycle

    /** True while this scene still renders live windows; a finished scene must be rebuilt. */
    val isAlive: Boolean get() = !ending && !released

    /** Builds the scene. Call once, from the Activity's onCreate. */
    fun attach(state: Bundle?) {
        buildScene()
    }

    // endregion

    // region Scene setup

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
            railGesture.tracking = false
            railGesture.cardId = null
            railGesture.dragArmed = false
            railGesture.dragDirect = false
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


    // region State the Compose chrome reads

    /** True when the multi-task grid owns the screen. */
    fun isParallelMode(): Boolean = presentation.parallelMode()

    // endregion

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

    // region Keyboard & picker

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
