package cn.paperfly.workbench

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Insets
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import android.os.SystemClock
import android.view.Choreographer
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import cn.paperfly.workbench.ParallelLayout.Axis
import cn.paperfly.workbench.data.WorkspacePersistence
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.DockEntry
import cn.paperfly.workbench.model.WindowPlacement
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.model.WorkspaceLibrary.PortraitChoice
import cn.paperfly.workbench.model.WorkspaceOptions
import cn.paperfly.workbench.model.WorkspaceStyle
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.concurrent.Executors
import java.util.function.Consumer
import java.util.function.Predicate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

/** Persistent live surfaces share one scene. A swap never restores an OEM freeform task. */
class StageActivity : Activity() {
    private val session: IBinder = Binder()
    private val worker = Executors.newSingleThreadExecutor()
    private val sampler = Executors.newSingleThreadExecutor()
    private val icons = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val stageSurfaceFailures = HashSet<Int>()
    private var stageSurfaceGeneration = 0
    private var stageSurfacesParked = false
    private var stageSurfaceResumePending = false
    private var stageReclaimPending = false
    private var stageReclaimRunning = false
    private var deferredStageSelection: AppWindow? = null
    private var deferredStageSelectionAfter: Runnable? = null
    private val slots = CardSession()
    private val windows = ArrayList<AppWindow>()
    private val loads = WindowLoadQueue<LoadRequest>()
    private val loadTick = Runnable { advanceLoads() }
    private var restoring = false
    private val bridgeListener = Runnable { connect() }
    private var service: IWorkbenchService? = null
    private lateinit var scene: FrameLayout
    private lateinit var backdropHost: InsetBackdropHost
    private lateinit var addCard: FrameLayout
    private lateinit var splitDivider: SplitDivider
    private val parallelTiles = ParallelSession()
    private lateinit var parallelDividers: ParallelDividers
    private var parallelResizePreview = 0f
    private var parallelResizePending = 0f
    private var parallelResizeAxis: Axis? = null
    private var parallelResizeCommitted: ParallelLayout? = null
    private val parallelFractionsScratch = FloatArray(Axis.entries.size)
    private var parallelResizeFramePending = false
    private val parallelResizeFrame = Choreographer.FrameCallback {
        parallelResizeFramePending = false
        parallelResizeAxis?.let {
            parallelResizePreview = parallelResizePending
            applyParallelResizePreview()
        }
    }
    private var parallelResizeReturn: ValueAnimator? = null
    private var splitPreview: WorkspaceCard? = null
    private var splitCommitting = false
    // Retain the displayed rectangle across a close and its asynchronous canvas commit.
    private var liveReflow = false
    private val addCardPose = StageCardPose()
    private lateinit var restoreButton: Button
    private lateinit var parallelTools: ParallelDockHandle
    private lateinit var parallelWindowControls: ParallelWindowControls
    private val controlLocation = IntArray(2)
    private val finishedWindows = ArrayList<AppWindow>()
    private val groupBoundsScratch = FloatArray(4)
    private val addCardClipRect = Rect()
    private var addCardHasClip = false
    private var appPanel: AppPanel? = null
    private var activeDialog: Dialog? = null
    private var memoryDialog: Dialog? = null
    private var stageMenuDialog: Dialog? = null
    private var memoryRows: LinearLayout? = null
    private lateinit var toolbar: StageControls
    private lateinit var dock: StageDock
    private lateinit var dockDragOverlay: DockDragOverlay
    private var activeDockDragItem: StageDock.Item? = null
    private lateinit var dockPopover: DockPopover
    private lateinit var portraitHint: PortraitLayoutHint
    private var portraitChoices: Map<String, PortraitChoice> = emptyMap()
    private val savingPortraitChoices = HashSet<String>()
    private var portraitProbePending = false
    private val portraitTick = Runnable { checkPortraitCompatibility() }
    private lateinit var dockFolders: DockFolderEditor
    private lateinit var dockCatalog: DockCatalog
    private var packageEvents: PackageEvents? = null
    private var touchGestures: StageTouchGestures? = null
    private var touchGesturesEnabled = true
    private val dockRecents = RecentEntry()
    private val recentDockApps = ArrayList<String>()
    private val dockVisibility = DockAutoHide { dockVisibilityChanged(it) }
    private lateinit var dockReveal: View

    private var dockShown = true
    private var railDragArmed = false
    private var railDragDirect = false
    private var dockDragging = false
    private val armRailDrag = Runnable {
        if (trackingRail && touchedSide != null && railGesture!!.tap()) {
            beginRailDrag(false)
            notice("拖到主区域加入当前组")
        }
    }
    private var movingWindow: AppWindow? = null
    private var dragOriginal: WindowPlacement? = null
    private var dragX = 0f
    private var dragY = 0f

    private var resizing = false
    private val railActivity = RailActivityPolicy()
    private var railActivityCalls = 0
    private val presentation = StagePresentation()
    private val fullscreenMotion = StageFullscreenMotion()
    private val fullscreenLayout = android.view.ViewTreeObserver.OnPreDrawListener { layoutFullscreenFrame() }
    private var fullscreenInsets: Insets = Insets.NONE
    private var applyingFullscreenLayout = false
    private var fullscreenContentCard: String? = null
    private val keyboard = StageKeyboard()
    private var parallelFocus: AppWindow? = null
    private var parallelSelection: ParallelSelection? = null
    private class ParallelSelection(
        @JvmField val window: AppWindow,
        @JvmField val targetCardId: String?,
        @JvmField val drop: Boolean,
        @JvmField val addedForDrop: Boolean,
    )
    private var parallelDropTarget: String? = null
    private var parallelDropSourceId: String? = null
    private var parallelDropLabel: String? = null
    private var parallelDropDebug = ""
    private var parallelDragWindow: AppWindow? = null
    private var parallelDragCardId: String? = null
    private var parallelDragStartX = 0f
    private var parallelDragStartY = 0f
    private var parallelDragOrigin: StageLayout.Bounds? = null
    private var parallelInsertPreviewSlot = -1
    private var parallelLayoutChanged = false
    private var canvasGeneration = 0
    private var memoryReport: Bundle? = null
    private var sampling = false
    private var memoryGeneration = 0
    private val memorySampling = MemorySamplingPolicy()
    private val memoryTick = Runnable { sampleMemory() }
    private var railGesture: RailGesture? = null
    private var touchedSide: AppWindow? = null
    private var trackingRail = false
    private var touchedAddCard = false
    private var railOffset = 0f
    private var gestureOffset = 0f
    private var gestureWidth = 0f
    private var gestureWindowLeft = 0f
    private var gestureWindowRight = 0f
    private var animating = false
    private var lastFrameNanos = 0L
    private var animationFrames = 0
    private val animation = Choreographer.FrameCallback { animateFrame(it) }
    private var logicalWidth = 0
    private var logicalHeight = 0
    private var density = 0
    private var nextId = 0
    private var pendingSelection = -1
    private var ending = false
    private var started = false
    private var stopped = false
    private var initial: Array<AppTarget>? = null
    private lateinit var persistence: WorkspacePersistence
    private val canvasBudget = CanvasBudget()
    private var draft: WorkspaceDraft? = null
    private var lastQueuedDraft: WorkspaceDefinition? = null
    private var style: WorkspaceStyle = WorkspaceStyle.DEFAULT
    private var geometry: StageLayout? = null
    private var canvasGeometry: StageLayout? = null
    private var namingDefinition: WorkspaceDefinition? = null
    private var namingCount = -1
    private val cardNames = HashMap<String, String>()
    private var saveErrorShown = false
    private var externalPicker = false
    private var layoutDirty = false
    private var imagePicking = false
    private var paused = false
    private val background = WorkspaceBackground()
    private lateinit var backGesture: StageBackGesture
    private lateinit var parallelEdgeGesture: ParallelEdgeGesture
    private var parallelEdgeProgress = 0f
    private var imeLayer: HostImeLayer? = null
    private var backRequests = 0
    private var railActivityFailed = false
    private val dispatchStageTouchPredicate = Predicate<MotionEvent> { dispatchStageTouch(it) }
    private val dispatchBackTouchPredicate = Predicate<MotionEvent> { dispatchBackTouch(it) }
    private val superDispatchTouchPredicate = Predicate<MotionEvent> { super.dispatchTouchEvent(it) }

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
        addCard = FrameLayout(this)
        val addBackground = GradientDrawable()
        addBackground.setColor(0x9616181d.toInt())
        addBackground.cornerRadius = dp(18f).toFloat()
        addBackground.setStroke(max(1, dp(1f)), 0x44ffffff, dp(6f).toFloat(), dp(4f).toFloat())
        addCard.background = addBackground
        val addBadge = FrameLayout(this)
        addBadge.background = WorkbenchUi.shape(this, 0x24ffffff, 20f)
        addBadge.addView(
            WorkbenchUi.icon(this, WorkbenchIcon.Kind.PLUS, WorkbenchUi.ACCENT),
            FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER),
        )
        addCard.addView(addBadge, FrameLayout.LayoutParams(dp(38f), dp(38f), Gravity.CENTER))
        addCard.contentDescription = "添加应用卡片"
        addCard.setOnClickListener { pickApp() }
        addCard.setOnTouchListener { _, e ->
            handleRailTouch(null, e, true)
            true
        }
        scene.addView(addCard, FrameLayout.LayoutParams(dp(140f), dp(100f)))
        addCard.translationZ = dp(4f).toFloat()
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
        restoreButton.background = WorkbenchUi.glass(this, 22f)
        restoreButton.setPadding(0, 0, 0, 0)
        restoreButton.stateListAnimator = null
        restoreButton.elevation = dp(40f).toFloat()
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

    private fun connect() {
        if (ending) return
        val connected = BridgeState.service()
        if (connected == null || (started && service!!.asBinder() != connected.asBinder())) {
            notice("服务已断开 · 返回 App 后重新激活")
            if (started) {
                Toast.makeText(this, "连接已断开，应用已交还系统，请重新激活", Toast.LENGTH_LONG).show()
                leave()
            }
            return
        }
        service = connected
        val currentDraft = draft ?: return
        if (!started && scene.width == 0) {
            scene.post { connect() }
            return
        }
        if (!started) {
            started = true
            restoring = true
            try {
                initial?.forEach { addTarget(it) }
            } finally {
                restoring = false
            }
            loadDockRecents()
            arrange(false)
            changed()
            scene.post { if (started && !ending) AppCatalog.get(this).prewarm() }
            if (windows.isEmpty()) pickApp()
        }
    }

    private fun addApp(component: String) = addApp(component, null)

    private fun addApp(component: String, targetCardId: String?) {
        if (AppTarget(component).packageName == packageName) return
        for (w in windows) {
            if (AppTarget(w.component).packageName == AppTarget(component).packageName) {
                selectFromPicker(w, targetCardId)
                return
            }
        }
        if (parallelMode() && targetCardId == null && parallelTiles.needsReplacementTarget(component)) {
            showParallelSlotPicker(null, component)
            return
        }
        val added = addTarget(AppTarget(component))
        if (added != null) {
            if (!parallelMode()) slots.select(added.id)
            selectFromPicker(added, targetCardId)
        }
    }

    private fun selectFromPicker(w: AppWindow, targetCardId: String?) {
        if (parallelMode()) {
            val card = slots.card(w.id)
            if (targetCardId == null && card != null && parallelTiles.needsReplacementTarget(card.id)) {
                showParallelSlotPicker(w, null)
                return
            }
            requestParallelSelection(w, targetCardId)
        } else {
            select(w)
        }
    }

    private fun showParallelSlotPicker(existing: AppWindow?, component: String?) {
        val incoming = if (existing != null) cardName(existing) else dockAppLabel(component!!)
        setParallelControlsVisible(false)
        parallelWindowControls.startSlotPick(incoming, { target ->
            previewParallelEdge(0f)
            if (existing != null) selectFromPicker(existing, target) else addApp(component!!, target)
        }, { previewParallelEdge(0f) })
        previewParallelEdge(0f)
    }

    private fun parallelWindowForCard(cardId: String): AppWindow? {
        for (w in windows) {
            val c = slots.card(w.id)
            if (c != null && c.id == cardId) return w
        }
        return null
    }

    private fun showParallelTileMenu(cardId: String, anchor: View) {
        val w = parallelWindowForCard(cardId) ?: return
        val title = cardName(w)
        val dialog = WorkbenchDialog(this, title, "格位操作", 300).anchoredTo(anchor).panelSurface()
        dialog.row(WorkbenchIcon.Kind.FULLSCREEN, "放大查看", "切回工作台并聚焦此应用", false, false) {
            slots.select(w.id)
            applyAppearance(style, false)
        }
        dialog.row(WorkbenchIcon.Kind.SWITCH_MODE, "替换此格应用", "选择新应用放入当前格位", false, false) {
            pickApp(cardId)
        }
        if (parallelTiles.size() >= 2) {
            dialog.row(WorkbenchIcon.Kind.LAYOUT_GRID, "切换布局", "选择 2 / 3 / 4 窗排列方式", true, false) {
                showParallelLayoutPicker(anchor)
            }
        }
        dialog.row(WorkbenchIcon.Kind.CLOSE, "关闭此窗口", "移出该应用，保留其他格位", false, true) {
            closeParallelCard(cardId)
        }
        showWorkbenchDialog(dialog)
    }

    private fun beginParallelTileDrag(cardId: String, rawX: Float, rawY: Float) {
        val w = parallelWindowForCard(cardId)
        if (w == null || !parallelMode() || resizing || scene.width == 0) return
        for (item in windows) item.cancelTouch()
        val geometry = parallelLayout(false)
        val origin = windowTarget(w, geometry) ?: return
        parallelDragWindow = w
        parallelDragCardId = cardId
        parallelDragStartX = rawX
        parallelDragStartY = rawY
        parallelDragOrigin = origin
        parallelDropSourceId = cardId
        dockDragging = true
        setParallelControlsVisible(false)
        w.translationZ = dp(52f).toFloat()
        w.alpha = .94f
        moveParallelTileDrag(rawX, rawY)
    }

    private fun moveParallelTileDrag(rawX: Float, rawY: Float) {
        val w = parallelDragWindow ?: return
        val origin = parallelDragOrigin ?: return
        val scale = .92f
        val scaledW = origin.width() * scale
        val scaledH = origin.height() * scale
        val insetX = (origin.width() - scaledW) / 2f
        val insetY = (origin.height() - scaledH) / 2f
        val dx = rawX - parallelDragStartX
        val dy = rawY - parallelDragStartY
        w.x.snap((origin.left + insetX + dx).toDouble())
        w.y.snap((origin.top + insetY + dy).toDouble())
        w.width.snap(scaledW.toDouble())
        w.height.snap(scaledH.toDouble())
        applyParallelWindowPose(w)
        scene.getLocationOnScreen(controlLocation)
        val sx = rawX - controlLocation[0]
        val sy = rawY - controlLocation[1]
        var target = parallelDropCardAt(sx, sy)
        if (target != null && target == parallelDragCardId) target = null
        setParallelDropTarget(target)
    }

    private fun endParallelTileDrag(rawX: Float, rawY: Float, commit: Boolean) {
        val w = parallelDragWindow
        val sourceCardId = parallelDragCardId
        val destination = parallelDropTarget
        parallelDragWindow = null
        parallelDragCardId = null
        parallelDragOrigin = null
        parallelDropSourceId = null
        dockDragging = false
        activeDockDragItem = null
        dock.setDragHidden(false)
        dockDragOverlay.clearImmediate()
        setParallelDropTarget(null)
        w?.alpha = 1f
        if (commit && sourceCardId != null && destination != null && destination != sourceCardId &&
            parallelTiles.place(sourceCardId, destination)
        ) {
            liveReflow = true
            layoutDirty = true
            relayout(true)
            return
        }
        arrange(true)
    }

    private fun parallelSlotNames(): List<String> {
        val names = ArrayList<String>()
        for (cardId in parallelTiles.visibleCardIds()) {
            var title = cardId
            for (w in windows) {
                if (slots.card(w.id)?.id == cardId) {
                    title = cardName(w)
                    break
                }
            }
            names.add(title)
        }
        return names
    }

    private fun addTarget(target: AppTarget): AppWindow? {
        val component = target.component
        val name = ComponentName.unflattenFromString(component)
        if (name == null || name.packageName == packageName) return null
        for (w in windows) {
            if (w.windowId == target.id) {
                select(w)
                return null
            }
        }
        val packages = packageManager
        val info = AppLaunchEntries.find(packages, name)
        val label = if (info == null) name.packageName + " · 暂不可用" else AppLaunchEntries.label(packages, info)
        val w = AppWindow(nextId++, target, label)
        windows.add(w)
        draft?.addInstance(target)
        slots.add(w.id, target.id)
        if (parallelMode()) {
            syncParallelTiles()
            layoutDirty = true
        }
        resizeSurface(w, false, presentation.workspaceFullscreen())
        w.available = info != null
        scene.addView(w, FrameLayout.LayoutParams(w.canvasWidth, w.canvasHeight))
        scene.addView(w.badge, FrameLayout.LayoutParams(dp(30f), dp(30f)))
        scene.addView(w.chrome, FrameLayout.LayoutParams(1, 1))
        if (info != null) {
            val generation = w.metadataGeneration
            icons.execute {
                val icon = loadAppIcon(info)
                main.post {
                    if (!ending && !w.removed && generation == w.metadataGeneration && icon != null) {
                        w.badge.icon.setImageDrawable(icon)
                        w.cover.icon(icon)
                        refreshDock()
                    }
                }
            }
        }
        if (!restoring) {
            arrange(true)
            changed()
        }
        return w
    }

    private inner class AppWindow(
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

        fun syncOutline(radiusPx: Float) {
            val effectiveRadius = radiusPx / max(.1f, scaleX)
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

    private inner class LoadRequest(@JvmField val window: AppWindow, @JvmField val texture: SurfaceTexture) {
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

    private fun scheduleLoads() {
        main.removeCallbacks(loadTick)
        if (!ending && !stopped && !stageSurfaceResumePending && loads.busy()) main.postDelayed(loadTick, 100)
    }

    private fun advanceLoads() {
        if (ending || stopped || stageSurfaceResumePending) return
        val now = SystemClock.uptimeMillis()
        loads.expire(now)?.let { expired ->
            if (!expired.window.removed && expired.window.frames == 0) {
                expired.window.cover.showStatus("正在等待画面 · 点按查看")
                android.util.Log.w("WorkbenchLoad", "FRAME_TIMEOUT ${expired.window.component}")
                recoverFirstFrame(expired)
            }
        }
        if (!paused && !resizing && !externalPicker && activeDialog?.isShowing != true) {
            loads.next(now)?.start()
        }
        scheduleLoads()
    }

    private fun recoverFirstFrame(request: LoadRequest) {
        val window = request.window
        if (!request.reusedTask || window.activeSurface !== request.texture || !window.ready ||
            window.closing || window.display <= 0 || window.bufferEdge != 0 || paused || externalPicker ||
            activeDialog?.isShowing == true ||
            !LiveCanvasPolicy.needsTaskRevealTransition(Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT)
        ) {
            return
        }
        val remote = service ?: return
        val display = window.display
        worker.execute {
            try {
                if (remote.recoverLiveWindowFrame(display, session)) main.post { focusCurrent() }
            } catch (failure: RemoteException) {
                android.util.Log.w("WorkbenchLoad", "Unable to recover the first frame", failure)
            } catch (failure: RuntimeException) {
                android.util.Log.w("WorkbenchLoad", "Unable to recover the first frame", failure)
            }
        }
    }

    private fun handleTouch(w: AppWindow, event: MotionEvent): Boolean {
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
        if (parallel && (parallelTile(w) < 0 || parallelResizeAxis != null)) return false
        // Keep the rest of the stage interactive while another window changes its canvas.
        if (w.inputResize != null || w.fullscreenPreview != null) return true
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
                if (parallelFocus !== w) {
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

    private fun forward(w: AppWindow, event: MotionEvent) {
        if (railNeedsResume(w)) return
        try {
            service?.let { if (w.display >= 0) it.liveTouch(w.display, event, session) }
        } catch (error: Exception) {
            notice("输入连接中断")
        }
    }

    private fun railCard(w: AppWindow?): RailActivityPolicy.Card? {
        val card = w?.let { slots.card(it.id) } ?: return null
        val members = cardMembers(w)
        val displays = IntArray(members.size)
        var count = 0
        var ready = true
        var pauseReady = true
        for (member in members) {
            ready = ready && member.ready && !member.removed && !member.closing && member.display > 0
            pauseReady = pauseReady && member.requestedCanvas == null && !member.railPreviewUnavailable &&
                member.pauseFrameGate.pauseReady(member.frames)
            if (member.display > 0) displays[count++] = member.display
        }
        val cardReady = ready && count == members.size
        return RailActivityPolicy.Card(
            card.id, slots.primaryCard(w.id), cardReady, cardReady && pauseReady,
            displays.copyOf(count),
        )
    }

    private fun railNeedsResume(w: AppWindow?): Boolean {
        val card = w?.let { slots.card(it.id) } ?: return false
        for (member in windows) {
            if (slots.card(member.id) === card && railActivity.inactive(member.display)) return true
        }
        return false
    }

    private fun railCards(): List<RailActivityPolicy.Card> {
        val result = ArrayList<RailActivityPolicy.Card>()
        for (i in 0 until slots.size()) {
            for (w in windows) {
                if (slots.slotOf(w.id) == i && slots.representative(w.id) == w.id) {
                    railCard(w)?.let { result.add(it) }
                }
            }
        }
        return result
    }

    private fun railActivitySettled(): Boolean {
        return started && !ending && !paused && !stopped && !externalPicker && !restoring && !animating &&
            lastFrameNanos == 0L && !resizing && !canvasSettling() && !layoutDirty && !railDragArmed &&
            !trackingRail && !dockDragging && pendingSelection == -1 &&
            (splitPreview == null || splitCommitting && !splitDivider.dragging()) &&
            activeDialog?.isShowing != true
    }

    private fun syncRailActivity() {
        if (railActivityFailed || railActivityCalls != 0 || ending || stageSurfaceResumePending ||
            service == null || draft == null
        ) {
            return
        }
        if (parallelMode() && (!started || paused || stopped || externalPicker)) return
        for (w in windows) {
            if (w.railPreviewHeldForResize && !railActivity.inactive(w.display) &&
                (railActivity.effectiveKeepActive() || slots.primaryCard(w.id))
            ) {
                w.awaitRailFrame(w.railPreviewAfter)
            }
        }
        val request = railActivity.sync(railCards(), railActivitySettled())
        if (request != null) {
            enqueueRailActivity(request, if (request.active()) ({ focusCurrent() }) else null, null)
        }
    }

    private fun onParallelModeChanged() {
        parallelSelection = null
        parallelDropTarget = null
        parallelDropSourceId = null
        parallelInsertPreviewSlot = -1
        parallelFocus = null
        parallelTiles.clear()
        if (parallelMode()) {
            syncParallelTiles()
            notice("轻点悬浮球打开 Dock，可拖动贴边")
        }
        keyboard.release(service, session)
        cancelPresentationTouches()
        railActivityFailed = false
        railActivity.setInteractive(parallelMode())
        focusCurrent()
        syncRailActivity()
    }

    private fun updateRailPausedVisuals() {
        for (w in windows) w.activityPaused = railActivity.isPaused(w.display)
        applyFrame()
    }

    private fun enqueueRailActivity(
        request: RailActivityPolicy.Request,
        resumed: Runnable?,
        cancelled: Runnable?,
    ) {
        val remote = service
        if (remote == null) {
            val current = railActivity.complete(request, false)
            if (current) {
                railActivityFailed = true
                notice("恢复侧栏失败，请重试")
                cancelled?.run()
            }
            return
        }
        val displays = request.displays()
        val members = ArrayList<AppWindow>()
        for (display in displays) {
            for (w in windows) {
                if (w.display == display) {
                    members.add(w)
                    break
                }
            }
        }
        if (!request.active() && !retainRailFrames(members)) {
            railActivity.cancelUndispatchedPause(request)
            main.post { syncRailActivity() }
            return
        }
        railActivityCalls++
        worker.execute {
            val requestedAt = System.nanoTime()
            var result: Bundle
            try {
                result = remote.setLiveWindowsActive(displays, request.active(), session) ?: Bundle()
            } catch (error: Exception) {
                result = Bundle().apply { putString("detail", error.toString()) }
            }
            val response = result
            main.post {
                val success = response.getBoolean("success")
                val completion = railActivity.finish(request, success)
                val current = completion.current()
                railActivityCalls--
                if (ending) return@post
                // A successful resume or a rolled-back pause can start producing real frames again.
                val mayBeLive = if (request.active()) success else !success
                if (mayBeLive) {
                    for (w in members) if (!w.removed) w.awaitRailFrame(requestedAt)
                }
                if (completion.refreshVisuals()) updateRailPausedVisuals()
                if (current && success) {
                    resumed?.run()
                } else if (current) {
                    railActivityFailed = true
                    notice(if (request.active()) "恢复侧栏失败，请重试" else "暂停侧栏失败，已保留当前画面")
                    cancelled?.run()
                } else {
                    cancelled?.run()
                }
                if (railActivityCalls == 0) syncRailActivity()
            }
        }
    }

    private fun retainRailFrames(members: List<AppWindow>): Boolean {
        val captured = ArrayList<AppWindow>()
        for (w in members) {
            if (w.activityPaused) continue
            if (!w.retainRailFrame()) {
                for (member in captured) member.clearRailFrame()
                return false
            }
            captured.add(w)
        }
        return true
    }

    private fun resumeRailCard(w: AppWindow, resumed: Runnable?, cancelled: Runnable?) {
        railActivityFailed = false
        val request = railActivity.resume(railCard(w)!!)
        if (request == null) resumed?.run() else enqueueRailActivity(request, resumed, cancelled)
    }

    private fun select(w: AppWindow) = select(w, null)

    private fun select(w: AppWindow, after: Runnable?) {
        if (ending || w.removed || w.closing) return
        if (stageSurfaceBlocksInput(w)) {
            if (stageSurfaceResumePending) {
                deferredStageSelection = w
                deferredStageSelectionAfter = after
            } else {
                retryStageWindow(w)
            }
            return
        }
        if (parallelMode()) {
            requestParallelSelection(w, focusedParallelCardId())
            return
        }
        resumeRailCard(w, { if (!parallelMode()) selectNow(w, after) }, null)
    }

    private fun selectNow(w: AppWindow, after: Runnable?) {
        if (ending || w.removed || w.closing) return
        keyboard.release(service, session)
        draft?.options(draft!!.snapshot().options.remember(w.component))
        if (!w.ready) {
            saveState()
            arrange(true)
            refreshDock()
            pendingSelection = w.id
            if (w.failed) {
                retryWindow(w)
                return
            }
            w.load?.let { loads.prioritize(it) }
            scheduleLoads()
            notice("正在打开 " + w.name)
            syncRailActivity()
            return
        }
        pendingSelection = -1
        for (other in windows) other.cancelTouch()
        val wasPrimary = slots.primaryCard(w.id)
        val selected = slots.select(w.id)
        if (selected) {
            presentation.deferPrimaryCanvas(wasPrimary)
            arrange(true)
            if (!wasPrimary) finishSplitPreview()
            android.util.Log.i(
                "WorkbenchScene", "SELECT id=${w.id} display=${w.display} at=${SystemClock.uptimeMillis()}",
            )
        }
        focusCurrent()
        updateTitle()
        refreshDock()
        saveState()
        appPanel?.refresh()
        after?.run()
        syncRailActivity()
    }

    private fun focusedParallelCardId(): String? {
        val focus = parallelFocus
        val card = slots.card(if (focus == null) slots.primary() else focus.id)
        return parallelTiles.replacementTarget(card?.id)
    }

    private fun focusedParallelTile(): Int = parallelTiles.indexOf(focusedParallelCardId() ?: "")

    private fun requestParallelSelection(w: AppWindow, targetCardId: String?) =
        requestParallelSelection(w, targetCardId, false, false)

    private fun requestParallelSelection(w: AppWindow, targetCardId: String?, drop: Boolean, addedForDrop: Boolean) {
        if (ending || w.removed || w.closing) return
        val selected = ParallelSelection(w, targetCardId, drop, addedForDrop)
        parallelSelection = selected
        resumeRailCard(w, {
            if (parallelSelection !== selected) return@resumeRailCard
            if (w.ready) {
                commitParallelSelection(selected)
                return@resumeRailCard
            }
            if (!drop && parallelTile(w) >= 0) {
                focusParallelWindow(w)
                applyParallelFrame()
                focusCurrent()
            }
            if (w.failed) {
                retryWindow(w)
                return@resumeRailCard
            }
            w.load?.let { loads.prioritize(it) }
            scheduleLoads()
            notice("正在打开 " + w.name)
        }, { if (parallelSelection === selected) parallelSelection = null })
    }

    private fun failParallelSelection(w: AppWindow) {
        if (parallelSelection?.window !== w) return
        parallelSelection = null
        parallelInsertPreviewSlot = -1
        applyParallelResizePreview()
        notice("暂时无法打开 " + w.name)
    }

    private fun commitParallelSelection(selected: ParallelSelection) {
        if (parallelSelection !== selected || !parallelMode()) return
        parallelSelection = null
        val w = selected.window
        if (w.removed || w.closing || !w.ready) return
        syncParallelTiles()
        val card = slots.card(w.id) ?: return
        if (selected.addedForDrop && ParallelSession.ADD_NEW != selected.targetCardId) {
            parallelTiles.conceal(card.id)
        }
        val revealed: Boolean
        if (selected.drop) {
            revealed = parallelTiles.drop(card.id, selected.targetCardId)
            parallelInsertPreviewSlot = -1
            if (!revealed) {
                applyParallelResizePreview()
                return
            }
        } else {
            revealed = parallelTiles.reveal(card.id, selected.targetCardId)
        }
        if (parallelTile(w) < 0) return
        focusParallelWindow(w)
        if (revealed) setParallelControlsVisible(false)
        if (revealed || layoutDirty) {
            liveReflow = true
            layoutDirty = true
            relayout(true)
        } else {
            applyParallelFrame()
        }
        focusCurrent()
        refreshDock()
        saveState()
        appPanel?.refresh()
        syncRailActivity()
    }

    private fun focusParallelWindow(w: AppWindow) {
        if (parallelFocus === w) return
        val previous = if (parallelFocus == null) inputTarget() else parallelFocus
        keyboard.release(service, session)
        if (previous != null && previous !== w) previous.cancelTouch()
        parallelFocus = w
        refreshDock()
    }

    private fun notice(message: String) {
        if (!ending) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun updateTitle() {
        for (w in windows) if (w.id == slots.primary()) toolbar.appName(cardName(w))
    }

    private fun parallelMode(): Boolean = presentation.parallelMode()

    private fun iconRail(): Boolean = style.cardMode == WorkspaceStyle.CARDS_ICONS

    private fun sideTilt(): Float =
        if (iconRail()) 0f else if (style.railRight) -StageLayout.SIDE_YAW else StageLayout.SIDE_YAW

    private fun syncParallelTiles() {
        parallelTiles.sync(slots.activeCardIds())
    }

    private fun parallelTile(w: AppWindow): Int {
        val card = slots.card(w.id)
        val actual = if (card == null) -1 else parallelTiles.indexOf(card.id)
        val count = min(
            ParallelSession.MAX_VISIBLE,
            parallelTiles.size() + (if (parallelInsertPreviewSlot >= 0) 1 else 0),
        )
        return ParallelSession.displayedSlot(actual, parallelInsertPreviewSlot, count)
    }

    private fun layout(): StageLayout {
        val uiDensity = resources.displayMetrics.density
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

    private fun canvasLayout(): StageLayout = canvasLayout(false)

    private fun canvasLayout(fullscreen: Boolean): StageLayout {
        // Workspace fullscreen fills the scene edge to edge, so the primary canvas follows the
        // same scene geometry and keeps the pane proportional. Every other presentation change
        // keeps the ordinary safe-area canvas untouched.
        val width: Int
        val height: Int
        if (fullscreen) {
            width = max(1, scene.width)
            height = max(1, scene.height)
        } else {
            val metrics = windowManager.currentWindowMetrics
            val bounds = metrics.bounds
            val safe = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            width = max(1, bounds.width() - safe.left - safe.right)
            height = max(1, bounds.height() - safe.top - safe.bottom)
        }
        val uiDensity = resources.displayMetrics.density
        var current = canvasGeometry
        if (current == null || !current.matches(width, height, uiDensity, fullscreen, slots.size(), style)) {
            current = StageLayout(width, height, uiDensity, fullscreen, slots.size(), style)
            canvasGeometry = current
        }
        current.dockInset = if (fullscreen) 0f else dp(StageLayout.DOCK_INSET_DP).toFloat()
        return current
    }

    private fun railTop(): Float = layout().railTop()

    private fun sceneGap(): Int = layout().gap()

    private fun railBottom(): Float = layout().railBottom()

    private fun railWidth(): Float = layout().railWidth()

    private fun railEntries(): Int = layout().railEntries()

    private fun clampRail() {
        railOffset = layout().clampOffset(railOffset)
    }

    private fun target(slot: Int): StageLayout.Bounds = layout().target(slot, railOffset)

    private fun canResizeParallel(): Boolean {
        return parallelMode() && scene.width > 0 && !ending && !paused && !stopped && !externalPicker &&
            parallelResizeAxis == null && !animating && !trackingRail && !dockDragging &&
            activeDialog?.isShowing != true && !splitDivider.dragging()
    }

    private fun beginParallelResize(axis: Axis): Boolean {
        if (!canResizeParallel()) return false
        for (i in windows.indices) windows[i].cancelTouch()
        parallelResizeAxis = axis
        parallelResizeCommitted = parallelLayout(false)
        parallelResizePending = presentation.parallelFraction(axis)
        parallelResizePreview = parallelResizePending
        return true
    }

    private fun displayedFraction(axis: Axis): Float =
        if (parallelResizeAxis == axis) parallelResizePreview else presentation.parallelFraction(axis)

    private fun displayedFractions(preview: Boolean, out: FloatArray = FloatArray(Axis.entries.size)): FloatArray {
        for (axis in Axis.entries) {
            out[axis.ordinal] =
                if (preview) displayedFraction(axis) else presentation.parallelFraction(axis)
        }
        return out
    }

    private fun parallelLayout(preview: Boolean): ParallelLayout {
        val count = min(
            ParallelSession.MAX_VISIBLE,
            parallelTiles.size() + (if (parallelInsertPreviewSlot >= 0) 1 else 0),
        )
        return ParallelLayout(
            scene.width, scene.height, resources.displayMetrics.density, count,
            displayedFractions(preview, parallelFractionsScratch),
            presentation.parallelPairAxis(), presentation.parallelPreset(count),
        )
    }

    private fun previewParallelResize(axis: Axis, coordinate: Float) {
        val committed = parallelResizeCommitted ?: parallelLayout(false).also { parallelResizeCommitted = it }
        val next = committed.constrainedFraction(axis, committed.fractionFor(axis, coordinate))
        if (next == parallelResizePending) return
        parallelResizePending = next
        if (parallelResizeFramePending) return
        parallelResizeFramePending = true
        Choreographer.getInstance().postFrameCallback(parallelResizeFrame)
    }

    private fun applyParallelResizePreview() {
        val geometry = parallelLayout(true)
        for (i in windows.indices) {
            val w = windows[i]
            if (w === parallelDragWindow || parallelTile(w) < 0) continue
            val pane = windowTarget(w, geometry) ?: continue
            if (w.x.value == pane.left.toDouble() && w.y.value == pane.top.toDouble() &&
                w.width.value == pane.width().toDouble() && w.height.value == pane.height().toDouble()
            ) {
                continue
            }
            w.x.snap(pane.left.toDouble())
            w.y.snap(pane.top.toDouble())
            w.width.snap(pane.width().toDouble())
            w.height.snap(pane.height().toDouble())
            applyParallelWindowPose(w)
        }
        updateParallelDividers(geometry)
    }

    private fun stopParallelResizeFrame() {
        if (!parallelResizeFramePending) return
        Choreographer.getInstance().removeFrameCallback(parallelResizeFrame)
        parallelResizeFramePending = false
    }

    private fun finishParallelResize(commit: Boolean) {
        stopParallelResizeFrame()
        parallelResizeCommitted = null
        val axis = parallelResizeAxis ?: return
        val saved = presentation.parallelFraction(axis)
        if (commit) {
            parallelResizeAxis = null
            if (!applyParallelFraction(axis, parallelResizePending, false) && parallelResizePreview != saved) {
                applyParallelResizePreview()
            }
        } else if (parallelResizePreview == saved) {
            parallelResizeAxis = null
        } else {
            val animator = ValueAnimator.ofFloat(parallelResizePreview, saved)
            animator.duration = 160
            animator.interpolator = android.view.animation.DecelerateInterpolator()
            animator.addUpdateListener {
                parallelResizePreview = it.animatedValue as Float
                applyParallelResizePreview()
            }
            animator.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    parallelResizeReturn = null
                    parallelResizeAxis = null
                }
            })
            parallelResizeReturn = animator
            animator.start()
        }
    }

    private fun cancelParallelResize() {
        parallelDividers.cancel()
        parallelResizeCommitted = null
        val animator = parallelResizeReturn ?: return
        animator.cancel()
        applyParallelResizePreview()
    }

    private fun applyParallelFraction(axis: Axis, fraction: Float, animate: Boolean): Boolean {
        if (!presentation.setParallelFraction(axis, fraction)) return false
        liveReflow = true
        layoutDirty = true
        relayout(animate)
        return true
    }

    private fun arrange(animate: Boolean) {
        if (scene.width == 0) return
        var animateValue = animate
        val parallel = parallelMode()
        if (parallel) {
            syncParallelTiles()
            if (parallelResizeAxis != null) animateValue = false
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
            w.badge.translationZ = dp(20f).toFloat()
            if (!parallelMode()) w.badge.describe(cardName(w), card.apps.size)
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

    private fun startAnimation() {
        if (animating || ending) return
        portraitHint.hide()
        if (lastFrameNanos == 0L) animationFrames = 0
        animating = true
        Choreographer.getInstance().postFrameCallback(animation)
    }

    private fun animateFrame(time: Long) {
        if (!animating || ending) return
        animating = false
        // A commit that stalls the first frame must not advance the spring by the whole stall:
        // the first frame after startAnimation only presents the current pose.
        val dt = if (lastFrameNanos == 0L) 0.0 else (time - lastFrameNanos) / 1e9
        lastFrameNanos = time
        val clampedDt = StageMotion.clampDt(dt)
        val decay = StageMotion.decayFor(clampedDt)
        var moving = false
        animationFrames++
        finishedWindows.clear()
        for (i in windows.indices) {
            val w = windows[i]
            var windowMoving = w.x.stepWithDecay(clampedDt, decay)
            windowMoving = w.y.stepWithDecay(clampedDt, decay) or windowMoving
            windowMoving = w.width.stepWithDecay(clampedDt, decay) or windowMoving
            windowMoving = w.height.stepWithDecay(clampedDt, decay) or windowMoving
            windowMoving = w.tilt.stepWithDecay(clampedDt, decay) or windowMoving
            val swiping = w.sweep.stepWithDecay(clampedDt, decay)
            windowMoving = swiping or windowMoving
            windowMoving = w.sweepY.stepWithDecay(clampedDt, decay) or windowMoving
            moving = moving or windowMoving
            if (w.railDragging && !windowMoving) w.railDragging = false
            if (w.closing && !swiping) finishedWindows.add(w)
        }
        moving = stepFullscreenChrome(dt) or moving
        if (!moving) finishFullscreenContent()
        applyFrame()
        if (finishedWindows.isNotEmpty()) {
            for (i in finishedWindows.indices) remove(finishedWindows[i])
            finishedWindows.clear()
        }
        if (moving) {
            startAnimation()
        } else if (!animating) {
            lastFrameNanos = 0
            if (!resizing && !canvasSettling()) liveReflow = false
            adaptFullscreenPrimary()
            if (parallelMode()) applyParallelFrame() else updateSplitDivider()
            saveState()
            syncRailActivity()
        }
    }

    private fun stopAnimation() {
        animating = false
        lastFrameNanos = 0
        finishFullscreenChrome()
        Choreographer.getInstance().removeFrameCallback(animation)
    }

    private fun applyFrame() {
        if (splitPreview != null || trackingRail || movingWindow != null || parallelMode()) portraitHint.hide()
        if (parallelMode()) {
            applyParallelFrame()
            return
        }
        val frameLayout = layout()
        val railTop = presentedRailTop()
        val railBottom = presentedRailBottom()
        val horizon = (railTop + railBottom) / 2f
        val iconMode = iconRail()
        val immersive = presentation.immersive()
        val primaryId = slots.primary()
        val iconBadgeSize = if (iconMode) frameLayout.railBadgeSize().roundToInt() else dp(30f)
        val primaryRadiusPx = if (immersive) 0f else dp(18f).toFloat()
        val sideRadiusPx = dp(14f).toFloat()
        val badgeOffsetPx = dp(2f)
        val dp1 = dp(1f)
        val dp4 = dp(4f).toFloat()
        val dp12 = dp(12f).toFloat()
        val dp24 = dp(24f).toFloat()
        val dp40 = dp(40f).toFloat()
        val dp44 = dp(44f).toFloat()
        val dp50 = dp(50f).toFloat()
        for (i in windows.indices) {
            val w = windows[i]
            w.parallelHidden = false
            val card = slots.card(w.id) ?: continue
            val primaryCard = slots.primaryCard(w.id)
            val side = !primaryCard
            val iconCard = side && iconMode
            val sharedSplit = side && card.apps.size > 1 && !card.effectiveFreeform() && !iconCard
            val hasGroupBounds = card.apps.size > 1 && sharedSplit
            if (hasGroupBounds) computeCardBounds(card, groupBoundsScratch)
            val visible = true
            // INVISIBLE/GONE detaches a TextureView's SurfaceTexture. Icon-only rail cards keep
            // their live target attached and transparent while the badge remains interactive.
            var baseZ = if (primaryCard) {
                dp12 + dp24 * (card.placements[w.windowId]?.order ?: 0) / max(1, card.apps.size)
            } else {
                dp4
            }
            if (primaryId == w.id) baseZ = dp40
            if (w.railDragging) baseZ = dp44
            if (w.translationZ != baseZ) w.translationZ = baseZ
            val chromeVisible = primaryCard && card.effectiveFreeform()
            val nextChromeVisibility = if (chromeVisible) View.VISIBLE else View.GONE
            if (w.chrome.visibility != nextChromeVisibility) w.chrome.visibility = nextChromeVisibility
            if (chromeVisible) {
                w.chrome.position(
                    (w.x.value + w.sweep.value).toFloat(),
                    (w.y.value + w.sweepY.value).toFloat(),
                    w.width.value.toFloat(), w.height.value.toFloat(),
                    baseZ + dp1,
                )
            }
            val nextA11y = if (!iconCard && !(side && w.activityPaused)) {
                View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            } else {
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            if (w.importantForAccessibility != nextA11y) w.importantForAccessibility = nextA11y
            var width = w.width.value.toFloat()
            var height = w.height.value.toFloat()
            if (width <= 0 || height <= 0) continue
            var x = (w.x.value + w.sweep.value).toFloat()
            var y = (w.y.value + w.sweepY.value).toFloat()
            if (card.id == fullscreenContentCard && !previewing(w)) {
                // The pane follows the layout spring. Its live image still has the aspect ratio
                // of the last committed buffer until the new one is presented.
                val contentScale = min(width / w.canvasWidth, height / w.canvasHeight)
                val fittedW = w.canvasWidth * contentScale
                val fittedH = w.canvasHeight * contentScale
                x += (width - fittedW) / 2f
                y += (height - fittedH) / 2f
                width = fittedW
                height = fittedH
            }
            if (previewing(w)) {
                w.pose.applyBounds(w, x, y, width, height, w.canvasWidth, w.canvasHeight)
            } else if (sharedSplit && hasGroupBounds) {
                val gw = groupBoundsScratch[2] - groupBoundsScratch[0]
                val pivotX = if (style.railRight) groupBoundsScratch[2] else groupBoundsScratch[0]
                w.pose.applyWindow(
                    w, x, y, width, height, w.canvasWidth, w.canvasHeight, w.tilt.value.toFloat(),
                    horizon, gw, pivotX,
                )
            } else {
                w.pose.applyWindow(
                    w, x, y, width, height, w.canvasWidth, w.canvasHeight,
                    w.tilt.value.toFloat(), horizon,
                )
            }
            w.syncOutline(if (side) sideRadiusPx else primaryRadiusPx)
            val settledSide = side && !w.railDragging && abs(w.width.value - w.width.target) < 1
            if (settledSide) {
                val scaleY = height / w.canvasHeight
                val top = max(0, min(w.canvasWidth, ceil((railTop - y) / scaleY).toInt()))
                val bottom = max(top, min(w.canvasHeight, floor((railBottom - y) / scaleY).toInt()))
                w.setClipRect(0, top, w.canvasWidth, bottom)
            } else {
                w.clearClipRect()
            }
            val alpha = if (w.railDragging) {
                1f
            } else {
                1f - min(.96f, abs(w.sweep.value).toFloat() / max(dp40, w.width.value.toFloat() + dp50))
            }
            val nextAlpha = StagePresentation.previewAlpha(alpha, visible, iconCard, side && w.activityPaused)
            if (w.alpha != nextAlpha) w.alpha = nextAlpha
            w.badge.setPausedDescription(StagePresentation.describesRailPause(visible, side, iconCard, w.activityPaused))
            val nextBadgeAlpha = if (iconCard) alpha else (alpha * min(1f, abs(w.tilt.value).toFloat() / StageLayout.SIDE_YAW))
            if (w.badge.alpha != nextBadgeAlpha) w.badge.alpha = nextBadgeAlpha
            val representative = slots.representative(w.id) == w.id
            val split = card.apps.size > 1
            val badgeLayout = w.badge.layoutParams as FrameLayout.LayoutParams
            if (badgeLayout.width != iconBadgeSize || badgeLayout.height != iconBadgeSize) {
                badgeLayout.width = iconBadgeSize
                badgeLayout.height = iconBadgeSize
                w.badge.layoutParams = badgeLayout
            }
            var badgeX: Float
            var badgeY: Float
            if (iconCard && split) {
                val badgeBounds = frameLayout.target(slots.slotOf(w.id), railOffset)
                badgeX = badgeBounds.left + (badgeBounds.width() - iconBadgeSize) / 2
                badgeY = badgeBounds.top + (badgeBounds.height() - iconBadgeSize) / 2
            } else {
                if (split && hasGroupBounds) {
                    val scale = width / w.canvasWidth
                    val scaleY = height / w.canvasHeight
                    w.badgeAnchor[0] = (groupBoundsScratch[0] - x) / scale
                    w.badgeAnchor[1] = (groupBoundsScratch[3] - y) / scaleY
                    if (w.badge.alpha != alpha) w.badge.alpha = alpha
                } else {
                    w.badgeAnchor[0] = if (iconCard) w.canvasWidth / 2f else 0f
                    w.badgeAnchor[1] = if (iconCard) w.canvasHeight / 2f else w.canvasHeight.toFloat()
                }
                w.matrix.mapPoints(w.badgeAnchor)
                badgeX = w.left + w.badgeAnchor[0] + badgeOffsetPx
                badgeY = w.top + w.badgeAnchor[1] - iconBadgeSize
                if (iconCard) {
                    badgeX = w.left + w.badgeAnchor[0] - iconBadgeSize / 2f
                    badgeY = w.top + w.badgeAnchor[1] - iconBadgeSize / 2f
                }
            }
            val nextBadgeVisibility =
                if (representative && side && badgeY >= railTop && badgeY + iconBadgeSize <= railBottom) {
                    View.VISIBLE
                } else {
                    View.INVISIBLE
                }
            if (w.badge.visibility != nextBadgeVisibility) w.badge.visibility = nextBadgeVisibility
            if (w.badge.translationX != badgeX) w.badge.translationX = badgeX
            if (w.badge.translationY != badgeY) w.badge.translationY = badgeY
        }
        val card = frameLayout.target(max(1, slots.size()), railOffset)
        val layout = addCard.layoutParams as FrameLayout.LayoutParams
        val width = max(1, card.width().roundToInt())
        val height = max(1, card.height().roundToInt())
        if (layout.width != width || layout.height != height) {
            layout.width = width
            layout.height = height
            addCard.layoutParams = layout
        }
        addCardPose.apply(addCard, card.left, card.top, 1f, width, sideTilt(), horizon)
        val top = max(0, min(height, ceil(railTop - card.top).toInt()))
        val bottom = max(top, min(height, floor(railBottom - card.top).toInt()))
        if (!addCardHasClip || addCardClipRect.left != 0 || addCardClipRect.top != top ||
            addCardClipRect.right != width || addCardClipRect.bottom != bottom
        ) {
            addCardHasClip = true
            addCardClipRect.set(0, top, width, bottom)
            addCard.clipBounds = addCardClipRect
        }
        val nextAddVisibility = if (bottom > top) View.VISIBLE else View.INVISIBLE
        if (addCard.visibility != nextAddVisibility) addCard.visibility = nextAddVisibility
        parallelDividers.showDropTarget(null, null)
        parallelDividers.showAddTarget(null)
        parallelDividers.update(null, .5f, .5f, .5f)
        parallelWindowControls.update(null, emptyList(), emptyList(), false, -1)
        updateSplitDivider()
    }

    private fun applyParallelFrame() {
        val parallelZ = dp(4f).toFloat()
        for (i in windows.indices) {
            val w = windows[i]
            if (w.badge.visibility != View.INVISIBLE) w.badge.visibility = View.INVISIBLE
            if (w.chrome.visibility != View.GONE) w.chrome.visibility = View.GONE
            w.parallelHidden = parallelTile(w) < 0
            val nextA11y = if (w.parallelHidden) {
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            } else {
                View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            }
            if (w.importantForAccessibility != nextA11y) w.importantForAccessibility = nextA11y
            if (w === parallelDragWindow) {
                applyParallelWindowPose(w)
                continue
            }
            val hoverDim = dockDragging && parallelDropTarget != null &&
                !ParallelSession.isInsertionTarget(parallelDropTarget) &&
                ParallelSession.ADD_NEW != parallelDropTarget &&
                slots.card(w.id)?.id == parallelDropTarget
            val nextAlpha = if (w.parallelHidden) 0f else if (hoverDim) .82f else 1f
            if (w.alpha != nextAlpha) w.alpha = nextAlpha
            if (w.parallelHidden) {
                // TextureView keeps its attached buffer while another card occupies the tile.
                val parkedX = (-scene.width - w.canvasWidth).toFloat()
                if (w.translationX != parkedX) w.translationX = parkedX
                continue
            }
            if (w.translationZ != parallelZ) w.translationZ = parallelZ
            w.clearClipRect()
            applyParallelWindowPose(w)
        }
        if (addCard.visibility != View.INVISIBLE) addCard.visibility = View.INVISIBLE
        updateParallelDividers(if (lastFrameNanos == 0L) parallelLayout(true) else null)
        updateSplitDivider()
    }

    private fun applyParallelWindowPose(w: AppWindow) {
        if (w.width.value > 0 && w.height.value > 0) {
            w.pose.applyBounds(
                w, w.x.value.toFloat(), w.y.value.toFloat(),
                w.width.value.toFloat(), w.height.value.toFloat(), w.canvasWidth, w.canvasHeight,
            )
        }
        w.syncOutline(dp(10f).toFloat())
    }

    private fun updateParallelDividers(geometry: ParallelLayout?) {
        updateParallelDropHighlight(geometry)
        parallelDividers.update(geometry, displayedFractions(true, parallelFractionsScratch))
    }

    private fun updateParallelDropHighlight(geometry: ParallelLayout?) {
        val insertion = ParallelSession.insertionSlot(parallelDropTarget ?: "")
        val drop = if (insertion >= 0) insertion else parallelTiles.indexOf(parallelDropTarget ?: "")
        val dropBounds = when {
            ParallelSession.ADD_NEW == parallelDropTarget -> parallelDropAddBounds()
            geometry == null || drop < 0 -> null
            else -> geometry.tile(drop)
        }
        val addBounds = if (parallelDropSourceId == null || insertion >= 0) null else parallelDropAddBounds()
        if (dockDragOverlay.isActive()) {
            parallelDividers.showDropTarget(null, null)
            parallelDividers.showAddTarget(null)
            dockDragOverlay.setDropTarget(dropBounds, parallelDropLabel)
            dockDragOverlay.setAddTarget(if (ParallelSession.ADD_NEW == parallelDropTarget) null else addBounds)
        } else {
            parallelDividers.showDropTarget(if (geometry == null || drop < 0) null else geometry.tile(drop), parallelDropLabel)
            parallelDividers.showAddTarget(addBounds)
        }
        parallelWindowControls.update(
            if (insertion >= 0) null else geometry,
            parallelTiles.visibleCardIds(), parallelSlotNames(),
            parallelMode() && presentation.parallelControlsVisible(), focusedParallelTile(),
        )
    }

    private fun updateSplitDivider() {
        val w = primary()
        val card = w?.let { slots.card(it.id) }
        val visible = !parallelMode() && card != null && card.apps.size > 1 &&
            !card.effectiveFreeform() && !resizing && !canvasSettling() && lastFrameNanos == 0L
        if (!visible) {
            splitDivider.visibility = View.GONE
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
        splitDivider.configure(card, area, horizontal, dp(4f) * scale)
        splitDivider.visibility = View.VISIBLE
    }

    private fun beginRailDrag(direct: Boolean) {
        val side = touchedSide ?: return
        if (!trackingRail || railDragArmed) return
        railDragArmed = true
        railDragDirect = direct
        main.removeCallbacks(armRailDrag)
        for (member in cardMembers(side)) member.railDragging = true
        side.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    }

    private fun handleRailTouch(window: AppWindow?, event: MotionEvent): Boolean =
        handleRailTouch(window, event, false)

    private fun handleRailTouch(window: AppWindow?, event: MotionEvent, adding: Boolean): Boolean {
        if (ending || resizing) return false
        var action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            if (window != null && (window.closing || slots.primaryCard(window.id))) return false
            scene.getLocationOnScreen(controlLocation)
            val localY = event.rawY - controlLocation[1]
            if (localY < railTop() || localY > railBottom()) return false
            touchedSide = window
            touchedAddCard = adding
            trackingRail = true
            gestureOffset = railOffset
            gestureWidth = if (window == null) 0f else target(slots.slotOf(window.id)).width()
            val decor = this@StageActivity.window.decorView
            decor.getLocationOnScreen(controlLocation)
            gestureWindowLeft = controlLocation[0].toFloat()
            gestureWindowRight = gestureWindowLeft + decor.width
            railGesture!!.begin(event.rawX, event.rawY)
            railDragArmed = false
            railDragDirect = false
            main.removeCallbacks(armRailDrag)
            if (window != null) main.postDelayed(armRailDrag, 450)
            return true
        }
        if (!trackingRail) return true
        if (action == MotionEvent.ACTION_POINTER_DOWN) action = MotionEvent.ACTION_CANCEL
        railGesture!!.move(event.rawX, event.rawY)
        if (action == MotionEvent.ACTION_MOVE && !railDragArmed && touchedSide != null &&
            railGesture!!.towardMain(style.railRight)
        ) {
            beginRailDrag(true)
        }
        if (action == MotionEvent.ACTION_MOVE) {
            val side = touchedSide
            if (railDragArmed && side != null) {
                val progress = railGesture!!.mergeProgress(railWidth(), style.railRight)
                val sideCard = slots.card(side.id)
                if (sideCard != null) {
                    val flatGroup = sideCard.effectiveFreeform()
                    val tilt = if (flatGroup) 0f else sideTilt()
                    val targetTilt = (tilt * (1 - progress)).toDouble()
                    val dx = railGesture!!.dx.toDouble()
                    val dy = railGesture!!.dy.toDouble()
                    for (i in windows.indices) {
                        val member = windows[i]
                        if (slots.card(member.id) !== sideCard) continue
                        member.sweep.snap(dx)
                        member.sweepY.snap(dy)
                        member.tilt.snap(targetTilt)
                    }
                }
                applyFrame()
                return true
            }
            if (!railGesture!!.tap()) main.removeCallbacks(armRailDrag)
            if (railGesture!!.axis == RailGesture.VERTICAL) {
                railOffset = gestureOffset - railGesture!!.dy
                arrange(false)
            } else if (railGesture!!.axis == RailGesture.HORIZONTAL && side != null) {
                val sideCard = slots.card(side.id)
                if (sideCard != null) {
                    val dx = railGesture!!.dx.toDouble()
                    val dragZ = dp(22f).toFloat()
                    for (i in windows.indices) {
                        val member = windows[i]
                        if (slots.card(member.id) !== sideCard) continue
                        member.sweep.snap(dx)
                        member.translationZ = dragZ
                    }
                }
                applyFrame()
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            main.removeCallbacks(armRailDrag)
            if (railDragArmed) {
                val dragged = touchedSide
                val direct = railDragDirect
                railDragArmed = false
                railDragDirect = false
                trackingRail = false
                touchedSide = null
                touchedAddCard = false
                if (dragged != null) {
                    val members = cardMembers(dragged)
                    scene.getLocationOnScreen(controlLocation)
                    val x = event.rawX - controlLocation[0]
                    val drop = action == MotionEvent.ACTION_UP &&
                        (if (style.railRight) x < scene.width - railWidth() else x > railWidth())
                    if (drop) {
                        resumeRailCard(dragged, {
                            for (member in members) {
                                member.sweep.target(0.0)
                                member.sweepY.target(0.0)
                            }
                            liveReflow = true
                            slots.mergeIntoPrimary(dragged.id)
                            groupChanged()
                        }, {
                            for (member in members) {
                                member.sweep.target(0.0)
                                member.sweepY.target(0.0)
                            }
                            arrange(true)
                        })
                    } else if (action == MotionEvent.ACTION_UP && direct &&
                        railGesture!!.dismiss(gestureWidth, dp(54f).toFloat(), gestureWindowLeft, gestureWindowRight)
                    ) {
                        for (member in members) {
                            member.railDragging = false
                            member.closing = true
                            member.sweep.target((sign(railGesture!!.dx) * (gestureWidth + dp(100f))).toDouble())
                            member.sweepY.target(0.0)
                        }
                        startAnimation()
                    } else {
                        for (member in members) {
                            member.sweep.target(0.0)
                            member.sweepY.target(0.0)
                        }
                        arrange(true)
                    }
                }
                return true
            }
            val chosen = touchedSide
            val addChosen = touchedAddCard
            trackingRail = false
            touchedSide = null
            touchedAddCard = false
            if (chosen != null) {
                if (action == MotionEvent.ACTION_UP &&
                    railGesture!!.dismiss(gestureWidth, dp(54f).toFloat(), gestureWindowLeft, gestureWindowRight)
                ) {
                    for (member in cardMembers(chosen)) {
                        member.closing = true
                        member.sweep.target((sign(railGesture!!.dx) * (gestureWidth + dp(100f))).toDouble())
                    }
                    startAnimation()
                } else if (action == MotionEvent.ACTION_UP && railGesture!!.tap()) {
                    chosen.performClick()
                } else {
                    for (member in cardMembers(chosen)) member.sweep.target(0.0)
                    startAnimation()
                }
            } else if (addChosen && action == MotionEvent.ACTION_UP && railGesture!!.tap()) {
                addCard.performClick()
            }
            if (railGesture!!.axis == RailGesture.VERTICAL) saveState()
            adaptFullscreenPrimary()
        }
        return true
    }

    private fun primary(): AppWindow? {
        for (w in windows) if (w.id == slots.primary()) return w
        return null
    }

    private fun inputTarget(): AppWindow? {
        val current = primary()
        if (!parallelMode()) return current
        val focus = parallelFocus
        if (focus != null && parallelTile(focus) >= 0) return if (parallelInputReady(focus)) focus else null
        if (parallelInputReady(current)) return current
        for (w in windows) if (parallelInputReady(w)) return w
        return null
    }

    private fun parallelInputReady(w: AppWindow?): Boolean {
        return w != null && !w.removed && !w.closing && w.ready && w.display > 0 &&
            parallelTile(w) >= 0 && !railNeedsResume(w)
    }

    private fun focusInputTarget() {
        val w = inputTarget()
        try {
            val remote = service ?: return
            if (w != null && w.ready && !stageSurfaceBlocksInput(w) && !railNeedsResume(w)) {
                remote.focusLiveWindow(w.display, session)
            } else {
                remote.focusLiveWindow(0, session)
            }
        } catch (error: Exception) {
            notice("输入连接中断")
        }
    }

    private fun focusPicker() {
        try {
            service?.focusLiveWindow(0, session)
        } catch (ignored: Exception) {
        }
    }

    private fun sendBack() = sendBack(inputTarget())

    private fun sendBack(w: AppWindow?) {
        if (w == null || w.removed || w.closing || !w.ready || stageSurfaceBlocksInput(w) ||
            railNeedsResume(w) || service == null
        ) {
            return
        }
        w.cancelTouch()
        getSharedPreferences("workspace", MODE_PRIVATE).edit()
            .putInt("back_requests", ++backRequests).putInt("back_display", w.display).apply()
        val remote = service!!
        val display = w.display
        worker.execute {
            try {
                val result = remote.backLiveWindow(display, session)
                main.post {
                    if (!ending) {
                        focusCurrent()
                        if (!result.getBoolean("success")) {
                            Toast.makeText(this, "返回未完成，请重试", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } catch (error: Exception) {
                main.post { if (!ending) notice("返回连接中断") }
            }
        }
    }

    private fun backFromGesture() {
        if (parallelWindowControls.cancelSlotPick(true)) return
        if (dockPopover.dismiss()) return
        val dialog = activeDialog
        if (dialog != null && dialog.isShowing) {
            getSharedPreferences("workspace", MODE_PRIVATE).edit()
                .putString("last_back_event", "DIALOG_BACK").apply()
            dialog.onBackPressed()
        } else {
            setParallelControlsVisible(false)
            sendBack()
        }
    }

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

    private fun dispatchStageTouch(event: MotionEvent): Boolean {
        val gestures = touchGestures ?: return dispatchBackTouch(event)
        return gestures.dispatch(event, dispatchBackTouchPredicate)
    }

    private fun hitsControl(control: View?, x: Float, y: Float): Boolean {
        if (control == null || !control.isShown) return false
        control.getLocationOnScreen(controlLocation)
        return x >= controlLocation[0] && x < controlLocation[0] + control.width &&
            y >= controlLocation[1] && y < controlLocation[1] + control.height
    }

    private fun dispatchBackTouch(event: MotionEvent): Boolean =
        backGesture.dispatch(event, superDispatchTouchPredicate)

    private fun windowMenu() {
        val w = inputTarget()
        val multiMember = w != null && (slots.card(w.id)?.apps?.size ?: 0) > 1
        val currentCardId = w?.let { slots.card(it.id)?.id }
        val showPairAxis = parallelMode() && parallelTiles.size() >= 2
        val dialog = StageMenu.create(
            this,
            if (parallelMode()) dock.parallelMenuAnchor()
            else if (presentation.immersive()) restoreButton else toolbar.menuAnchor(),
            w?.name,
            StageMenuPresentation.memorySummary(memoryTotal(), memoryReport != null),
            presentation.workspaceFullscreen(),
            multiMember,
            railActivity.effectiveKeepActive(),
            !parallelMode(),
            !parallelMode(),
            parallelMode(),
            showPairAxis,
            object : StageMenu.Actions {
                override fun multitask() = applyAppearance(style, !parallelMode())
                override fun freeform() = arrangementPanel()
                override fun railActivity() {
                    railActivityFailed = false
                    for (window in windows) window.railPreviewUnavailable = false
                    railActivity.setKeepActive(!railActivity.keepActive())
                    syncRailActivity()
                }
                override fun pairAxis() = showParallelPairLayout()
                override fun focusWorkbench() {
                    if (w != null) {
                        slots.select(w.id)
                        applyAppearance(style, false)
                    }
                }
                override fun replaceTile() {
                    if (currentCardId != null) pickApp(currentCardId) else pickApp()
                }
                override fun dock() = dockSettings()
                override fun shortcuts() = showShortcuts()
                override fun back() {
                    if (w != null) sendBack(w)
                }
                override fun fullscreen() = setFullscreen(!presentation.workspaceFullscreen())
                override fun combinations() = manageWorkspaces()
                override fun appearance() = editStyle()
                override fun split() = editGroup()
                override fun newWindow() {
                    if (w != null) newInstance(w)
                }
                override fun memory() = showMemory()
                override fun remove() {
                    if (w != null) this@StageActivity.remove(w)
                }
                override fun exit() = returnHome()
            },
            if (presentation.parallelControlsVisible()) ({ setParallelControlsVisible(false) }) else null,
            "轻点悬浮球打开",
        )
        stageMenuDialog = dialog
        showWorkbenchDialog(dialog)
        renderMemory()
        scheduleMemory(MemorySamplingPolicy.Trigger.OPEN, false)
    }

    private fun setParallelControlsVisible(visible: Boolean) {
        if (!presentation.setParallelControlsVisible(visible)) return
        refreshDock()
        updateParallelDropHighlight(if (lastFrameNanos == 0L) parallelLayout(true) else null)
        getSharedPreferences("workspace", MODE_PRIVATE).edit()
            .putBoolean("live_parallel_controls_collapsed", !visible).apply()
    }

    private fun toggleParallelEdge() {
        if (!parallelMode()) return
        presentation.toggleParallelEdge()
        if (presentation.parallelEdgeHidden()) {
            setParallelControlsVisible(false)
            notice("已隐藏触动条，从左侧中段向右滑唤出")
        } else {
            notice("已恢复左侧触动条")
        }
        previewParallelEdge(0f)
        syncParallelEdgeGesture()
        getSharedPreferences("workspace", MODE_PRIVATE).edit()
            .putBoolean("live_parallel_edge_hidden", presentation.parallelEdgeHidden()).apply()
    }

    private fun parallelEdgeAvailable(): Boolean = false

    private fun syncParallelEdgeGesture() {
        parallelEdgeGesture.cancel()
        parallelEdgeGesture.updateExclusion(false)
    }

    private fun previewParallelEdge(progress: Float) {
        parallelEdgeProgress = 0f
        val shown = parallelMode() && !presentation.parallelControlsVisible() &&
            parallelDragWindow == null && !parallelWindowControls.isPickingSlot()
        parallelTools.visibility = if (shown) View.VISIBLE else View.GONE
        parallelTools.alpha = .92f
    }

    private fun setParallelPairAxis(axis: Int) {
        if (!parallelMode() || !presentation.setParallelPairAxis(axis)) return
        setParallelControlsVisible(false)
        cancelPresentationTouches()
        liveReflow = true
        layoutDirty = true
        relayout(true)
    }

    private fun setFullscreen(value: Boolean) {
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

    private fun cancelPresentationTouches() {
        dismissDockInteraction()
        if (parallelDragWindow != null) endParallelTileDrag(0f, 0f, false)
        parallelWindowControls.cancelSlotPick(false)
        cancelParallelResize()
        parallelEdgeGesture.cancel()
        backGesture.cancel()
        trackingRail = false
        touchedSide = null
        touchedAddCard = false
        railDragArmed = false
        railDragDirect = false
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

    private fun updatePresentation(scheduleLayout: Boolean) {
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

    private fun layoutFullscreenFrame(): Boolean {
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

    private fun finishFullscreenContent() {
        if (fullscreenContentCard == null || fullscreenMotion.waitingForLayout()) return
        for (w in windows) {
            val card = slots.card(w.id)
            if (w.requestedCanvas != null && card != null && fullscreenContentCard == card.id) return
        }
        fullscreenContentCard = null
    }

    private fun presentedRailTop(): Float = fullscreenMotion.railTop(railTop())

    private fun presentedRailBottom(): Float = fullscreenMotion.railBottom(railBottom())

    private fun presentedPerspectiveHorizon(): Float = (presentedRailTop() + presentedRailBottom()) / 2f

    private fun stepFullscreenChrome(dt: Double): Boolean {
        if (!fullscreenMotion.active()) return false
        val moving = fullscreenMotion.step(dt)
        renderFullscreenChrome()
        return moving
    }

    private fun finishFullscreenChrome() {
        if (!fullscreenMotion.active()) return
        fullscreenMotion.finish()
        renderFullscreenChrome()
    }

    private fun renderFullscreenChrome() {
        val fullscreen = presentation.immersive()
        val transitioning = fullscreenMotion.active()
        val full = fullscreenMotion.progress()
        val normal = 1 - full
        val interactive = !fullscreen
        val toolbarInset = if (transitioning && fullscreen) fullscreenInsets.top.toFloat() else 0f
        val dockInset = if (transitioning && fullscreen) fullscreenInsets.bottom.toFloat() else 0f
        val restoreInset = if (transitioning && !fullscreen) fullscreenInsets.bottom.toFloat() else 0f
        val distance = dp(10f).toFloat()
        renderChrome(toolbar, interactive || transitioning, normal, toolbarInset - full * distance)
        toolbar.setChromeInteractive(interactive)
        if (scene.width > 0) {
            var toolbarX = if (style.railRight) scene.width - toolbar.layoutParams.width else 0
            if (transitioning && fullscreen) {
                toolbarX += if (style.railRight) -fullscreenInsets.right else fullscreenInsets.left
            }
            toolbar.translationX = toolbarX.toFloat()
        }
        val showDock = interactive && dockShown
        val showReveal = interactive && dockVisibility.revealAvailable()
        renderChrome(dock, showDock || transitioning && dockShown, normal, full * distance - dockInset)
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

    private fun renderChrome(view: View?, visible: Boolean, alpha: Float, translationY: Float) {
        if (view == null) return
        view.alpha = alpha
        view.translationY = translationY
        view.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun setChromeButtonInteractive(button: View?, interactive: Boolean) {
        if (button == null || button.isClickable == interactive) return
        button.isClickable = interactive
        button.isFocusable = interactive
        button.importantForAccessibility =
            if (interactive) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun configureFullscreenWindow() {
        window.setDecorFitsSystemWindows(false)
        val attributes = window.attributes
        // Keep cutout policy constant so fullscreen does not change the host configuration.
        attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        window.attributes = attributes
        val controller = window.insetsController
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

    private fun positionRestore(insets: WindowInsets) {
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

    private fun remove(w: AppWindow) {
        if (w.removed) return
        if (parallelSelection?.window === w) parallelSelection = null
        if (parallelFocus === w) {
            keyboard.release(service, session)
            parallelFocus = null
        }
        val previousPrimary = slots.primary()
        stageSurfaceFailures.remove(w.display)
        if (deferredStageSelection === w) {
            deferredStageSelection = null
            deferredStageSelectionAfter = null
        }
        railActivity.invalidate()
        railActivity.forget(w.display)
        railActivityFailed = false
        liveReflow = true
        w.clearRailFrame()
        w.removed = true
        w.load?.let { loads.cancel(it, SystemClock.uptimeMillis()) }
        w.cancelTouch()
        canvasBudget.release(w.id)
        windows.remove(w)
        slots.remove(w.id)
        layoutDirty = true
        scene.removeView(w)
        scene.removeView(w.badge)
        scene.removeView(w.chrome)
        if (pendingSelection == w.id) pendingSelection = -1
        if (touchedSide === w) {
            touchedSide = null
            trackingRail = false
        }
        val remote = service
        if (remote != null && w.display >= 0) {
            worker.execute {
                try {
                    remote.closeLiveWindow(w.display, session)
                } catch (ignored: Exception) {
                } finally {
                    main.post { focusCurrent() }
                }
            }
        }
        val promoted = primary()
        arrange(true)
        if (promoted != null && promoted.id != previousPrimary && railNeedsResume(promoted)) {
            resumeRailCard(promoted, { focusCurrent() }, null)
        } else {
            focusCurrent()
        }
        changed()
    }

    private fun byId(id: Int): AppWindow? {
        for (w in windows) if (w.id == id) return w
        return null
    }

    private fun pickApp() = pickApp(null)

    private fun pickApp(targetCardId: String?) {
        if (ending) return
        if (appPanel?.isShowing == true) return
        dismissDockInteraction()
        setParallelControlsVisible(false)
        parallelSelection = null
        val panel = AppPanel(this, object : AppPanel.Host {
            override fun selected(): List<AppPanel.Item> {
                val result = ArrayList<AppPanel.Item>()
                for (i in 0 until slots.size()) {
                    for (w in windows) {
                        if (slots.slotOf(w.id) != i) continue
                        val card = slots.card(w.id)
                        result.add(
                            AppPanel.Item(
                                w.id, w.component,
                                w.name + if ((card?.apps?.size ?: 0) > 1) " · 组合" else "",
                                if (parallelMode()) w === inputTarget() else i == 0,
                                w.ready, w.failed, i, slots.size(),
                            ),
                        )
                    }
                }
                return result
            }

            override fun add(component: String) = addApp(component, targetCardId)

            override fun remove(id: Int) {
                byId(id)?.let { this@StageActivity.remove(it) }
            }

            override fun move(id: Int, delta: Int) {
                if (slots.moveSide(id, delta)) {
                    arrange(true)
                    changed()
                }
            }

            override fun select(id: Int) {
                byId(id)?.let { selectFromPicker(it, targetCardId) }
            }
        }).forWorkbench { recentAppsForPicker() }
        if (targetCardId != null) {
            for (w in windows) {
                if (slots.card(w.id)?.id == targetCardId) {
                    panel.replacing(cardName(w))
                    break
                }
            }
        } else if (parallelMode() && parallelTiles.size() == ParallelSession.MAX_VISIBLE) {
            panel.replacingAny()
        }
        appPanel = panel
        activeDialog = panel
        syncParallelEdgeGesture()
        panel.setOnDismissListener {
            if (activeDialog === panel) activeDialog = null
            if (appPanel === panel) appPanel = null
            recoverAfterDialog()
        }
        panel.show()
        backGesture.watchDialog(panel)
        focusPicker()
        updateDockHold()
    }

    private fun closeParallelCard(cardId: String) {
        for (w in ArrayList(windows)) if (slots.card(w.id)?.id == cardId) remove(w)
    }

    private fun focusCurrent() {
        if (ending || externalPicker || paused || stopped || stageSurfaceResumePending) return
        if (activeDialog?.isShowing == true) focusPicker() else focusInputTarget()
    }

    private fun recoverAfterDialog() {
        updateDockHold()
        syncParallelEdgeGesture()
        focusCurrent()
        syncRailActivity()
    }

    private fun changed() {
        refreshDock()
        memoryGeneration++
        saveState()
        appPanel?.refresh()
        renderMemory()
        if (presentation.immersive() || layoutDirty) main.post { relayout() }
        scheduleMemory(MemorySamplingPolicy.Trigger.CHANGED, false)
        syncRailActivity()
    }

    private fun memoryPolicy(): MemorySamplingPolicy {
        val summary = stageMenuDialog?.isShowing == true
        val detail = memoryDialog?.isShowing == true
        memorySampling.update(summary, detail, stopped, ending)
        return memorySampling
    }

    private fun scheduleMemory(trigger: MemorySamplingPolicy.Trigger, changed: Boolean) {
        main.removeCallbacks(memoryTick)
        val delay = memoryPolicy().delay(trigger, changed)
        if (delay >= 0) main.postDelayed(memoryTick, delay)
    }

    private fun sampleMemory() {
        if (!memoryPolicy().active() || sampling) return
        val remote = service ?: return
        if (loads.busy()) {
            scheduleMemory(MemorySamplingPolicy.Trigger.LOAD_BUSY, false)
            return
        }
        sampling = true
        val generation = memoryGeneration
        sampler.execute {
            var result = Bundle()
            try {
                result = remote.liveMemory(session) ?: Bundle()
            } catch (error: Exception) {
                result = Bundle()
            }
            val received = result
            main.post {
                sampling = false
                memoryReport = received
                renderMemory()
                scheduleMemory(MemorySamplingPolicy.Trigger.COMPLETE, generation != memoryGeneration)
            }
        }
    }

    private fun memoryUsage(): Bundle? = memoryReport?.getBundle("usage")

    private fun memoryTotal(): Long {
        val values = memoryUsage() ?: return -1
        var sum = 0L
        var any = false
        val keys = ArrayList<String>()
        keys.add(MemorySampler.HOST)
        keys.add(MemorySampler.HELPER)
        for (w in windows) ComponentName.unflattenFromString(w.component)?.let { keys.add(it.packageName) }
        for (key in keys) {
            val value = values.getLong(key, -1)
            if (value >= 0) {
                sum += value
                any = true
            }
        }
        return if (any) sum else -1
    }

    private fun memoryComplete(): Boolean {
        val values = memoryUsage() ?: return false
        if (values.getLong(MemorySampler.HOST, -1) < 0 ||
            values.getLong(MemorySampler.HELPER, -1) < 0
        ) {
            return false
        }
        for (w in windows) {
            val pkg = ComponentName.unflattenFromString(w.component)?.packageName ?: continue
            if (values.getLong(pkg, -1) < 0) return false
        }
        return memoryReport?.getBoolean("complete") == true
    }

    private fun renderMemory() {
        if (!memoryPolicy().active()) return
        val total = memoryTotal()
        val menu = stageMenuDialog
        if (menu is WorkbenchDialog && menu.isShowing) {
            StageMenu.updateMemorySummary(
                menu, StageMenuPresentation.memorySummary(total, memoryReport != null),
            )
        }
        val rows = memoryRows
        if (rows != null) {
            rows.removeAllViews()
            addMemoryRow("工作台与已加入应用", if (total < 0) "暂不可用" else "约 " + StageMenuPresentation.memorySize(total))
            memoryReport?.let {
                addMemoryRow(
                    "系统可用 / 总内存",
                    StageMenuPresentation.memorySize(it.getLong("availableKb", -1)) + " / " +
                        StageMenuPresentation.memorySize(it.getLong("deviceKb", -1)),
                )
            }
            val usage = memoryUsage()
            addMemoryRow(
                "开放工作台",
                if (usage == null) "暂不可用" else StageMenuPresentation.memorySize(usage.getLong(MemorySampler.HOST, -1)),
            )
            addMemoryRow(
                "内置服务",
                if (usage == null) "暂不可用" else StageMenuPresentation.memorySize(usage.getLong(MemorySampler.HELPER, -1)),
            )
            for (i in 0 until slots.size()) {
                for (w in windows) {
                    if (slots.slotOf(w.id) != i) continue
                    val pkg = ComponentName.unflattenFromString(w.component)?.packageName
                    addMemoryRow(
                        w.name + if (i == 0) " · 主窗" else "",
                        if (usage == null || pkg == null) "暂不可用"
                        else StageMenuPresentation.memorySize(usage.getLong(pkg, -1)),
                    )
                }
            }
        }
        memoryReport?.let { report ->
            val json = org.json.JSONObject()
            try {
                json.put("totalKb", total).put("complete", memoryComplete())
                    .put("durationMs", report.getLong("durationMs"))
                    .put("cached", report.getBoolean("cached"))
                memoryUsage()?.let { usage ->
                    for (key in usage.keySet()) json.put(key, usage.getLong(key))
                }
            } catch (ignored: Exception) {
            }
            getSharedPreferences("workspace", MODE_PRIVATE).edit()
                .putString("memory_report", json.toString()).apply()
        }
    }

    private fun addMemoryRow(name: String, value: String) {
        val rows = memoryRows ?: return
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(12f), dp(14f), dp(12f), dp(14f))
        val label = WorkbenchUi.text(this, name, 14, WorkbenchUi.INK)
        label.isSingleLine = true
        label.ellipsize = android.text.TextUtils.TruncateAt.END
        row.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
        val amount = WorkbenchUi.text(this, value, 14, WorkbenchUi.ACCENT)
        amount.setPadding(dp(12f), 0, 0, 0)
        row.addView(amount)
        rows.addView(row)
    }

    private fun showMemory() {
        if (ending) return
        val dialog = WorkbenchDialog(this, "内存占用", "后台采样 · 约每 15 秒更新", 480)
        val rows = WorkbenchUi.column(dialog.context)
        memoryRows = rows
        dialog.body.addView(rows)
        dialog.divider()
        val note = WorkbenchUi.text(
            dialog.context,
            "按进程估计占用，包含应用原有内存。共享内存按比例计入（PSS），不等于加入工作台后新增的开销。" +
                "系统可能缓存读数；部分图形和系统进程开销未包含。",
            12, WorkbenchUi.MUTED,
        )
        note.setPadding(dp(12f), 0, dp(12f), dp(8f))
        dialog.body.addView(note)
        dialog.action("完成", false) { dialog.dismiss() }
        memoryDialog = dialog
        showWorkbenchDialog(dialog)
        renderMemory()
        scheduleMemory(MemorySamplingPolicy.Trigger.OPEN, false)
    }

    private fun leave() {
        if (ending) return
        ending = true
        release()
        finish()
    }

    private fun returnHome() {
        if (ending) return
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SHOW_HOME, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        leave()
    }

    private fun release() {
        dismissDockInteraction()
        main.removeCallbacks(portraitTick)
        portraitHint.hide()
        railActivity.invalidate()
        keyboard.release(service, session)
        stopAnimation()
        main.removeCallbacks(armRailDrag)
        loads.clear(SystemClock.uptimeMillis())
        main.removeCallbacks(loadTick)
        main.removeCallbacks(memoryTick)
        saveState()
        activeDialog?.let { if (it.isShowing) it.dismiss() }
        for (w in windows) w.cancelTouch()
        val remote = service
        if (remote != null && !worker.isShutdown) {
            worker.execute {
                try {
                    remote.closeLiveStage(session)
                } catch (ignored: Exception) {
                }
            }
        }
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

    private fun resumeStageUi() {
        if (paused || ending) return
        main.removeCallbacks(portraitTick)
        main.postDelayed(portraitTick, PORTRAIT_PROBE_INTERVAL_MS)
        updateDockHold()
        if (!imagePicking) externalPicker = false
        parallelEdgeGesture.updateExclusion(parallelEdgeAvailable())
        if (started) {
            if (!animating) {
                liveReflow = false
                arrange(false)
            }
            main.post { focusCurrent() }
            scheduleLoads()
            scheduleMemory(MemorySamplingPolicy.Trigger.OPEN, false)
            loadDockRecents()
            syncRailActivity()
        }
    }

    private fun stageSurfaceBlocksInput(window: AppWindow): Boolean =
        stageSurfaceResumePending || stageSurfaceFailures.contains(window.display)

    private fun retryStageWindow(target: AppWindow) {
        if (stageSurfaceResumePending || stageReclaimRunning) return
        if (StagePresentation.parkBackgroundSurfaces(
                Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT,
            )
        ) {
            restoreStageSurfaces(target, 0)
        } else {
            reconcileStageTasks(target, 0)
        }
    }

    private fun finishStageRetryTarget(retryTarget: AppWindow?) {
        if (retryTarget == null || retryTarget.removed || retryTarget.closing) return
        if (stageSurfaceFailures.contains(retryTarget.display)) {
            stageSurfaceFailures.remove(retryTarget.display)
            railActivity.forget(retryTarget.display)
            retryTarget.activityPaused = false
            retryTarget.clearRailFrame()
            retryTarget.failed = true
            retryTarget.ready = false
            if (!parallelMode() && !slots.primaryCard(retryTarget.id)) select(retryTarget) else retryWindow(retryTarget)
        } else if (!parallelMode() && !slots.primaryCard(retryTarget.id)) {
            select(retryTarget)
        } else {
            focusCurrent()
        }
    }

    private fun parkStageSurfaces() {
        stageReclaimPending = false
        stageReclaimRunning = false
        deferredStageSelection = null
        deferredStageSelectionAfter = null
        if (!StagePresentation.reclaimTasksAfterStop(ending, started, isChangingConfigurations) ||
            service == null ||
            !StagePresentation.parkBackgroundSurfaces(Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT)
        ) {
            return
        }
        stageSurfacesParked = true
        ++stageSurfaceGeneration
        val remote = service!!
        worker.execute {
            try {
                val result = remote.setLiveStagePresented(false, session)
                if (!result.getBoolean("success")) {
                    android.util.Log.w("WorkbenchScene", "Unable to park workspace surfaces")
                }
            } catch (error: Exception) {
                android.util.Log.w("WorkbenchScene", "Workspace surface park failed", error)
            }
        }
    }

    private fun snapshotStageTasks() {
        stageReclaimRunning = false
        if (!StagePresentation.reclaimTasksAfterStop(ending, started, isChangingConfigurations) ||
            service == null
        ) {
            return
        }
        stageReclaimPending = true
        ++stageSurfaceGeneration
        val remote = service!!
        worker.execute {
            try {
                remote.reconcileLiveStage(true, session)
            } catch (error: Exception) {
                android.util.Log.w("WorkbenchScene", "Workspace task snapshot failed", error)
            } catch (error: LinkageError) {
                android.util.Log.w("WorkbenchScene", "Workspace task snapshot failed", error)
            }
        }
    }

    private fun restoreStageSurfaces(retryTarget: AppWindow?, attempt: Int) {
        if (ending || stopped || service == null) return
        stageSurfacesParked = false
        stageSurfaceResumePending = true
        val generation = ++stageSurfaceGeneration
        val remote = service!!
        worker.execute {
            var result: Bundle
            try {
                result = remote.setLiveStagePresented(true, session)
            } catch (error: Exception) {
                android.util.Log.w("WorkbenchScene", "Workspace surface resume failed", error)
                result = Bundle()
            }
            val reply = result
            main.post {
                if (ending || stopped || generation != stageSurfaceGeneration || remote != service) return@post
                if (reply.getBoolean("hostPending") && attempt < 3) {
                    main.postDelayed({
                        if (!ending && !stopped && generation == stageSurfaceGeneration) {
                            restoreStageSurfaces(retryTarget, attempt + 1)
                        }
                    }, 120)
                    return@post
                }
                stageSurfaceResumePending = false
                stageSurfaceFailures.clear()
                if (!reply.getBoolean("success")) {
                    val displays = reply.getIntArray("failedDisplays")
                    if (displays != null && displays.isNotEmpty()) {
                        for (display in displays) stageSurfaceFailures.add(display)
                    } else {
                        for (window in windows) if (window.display > 0) stageSurfaceFailures.add(window.display)
                    }
                }
                for (window in windows) {
                    if (stageSurfaceFailures.contains(window.display)) {
                        window.cover.showStatus("画面未接续 · 点按重试")
                    } else {
                        window.showFrame()
                    }
                }
                resumeStageUi()
                val deferred = deferredStageSelection
                val deferredAfter = deferredStageSelectionAfter
                deferredStageSelection = null
                deferredStageSelectionAfter = null
                if (deferred != null && !deferred.removed && !deferred.closing) select(deferred, deferredAfter)
                finishStageRetryTarget(retryTarget)
            }
        }
    }

    private fun reconcileStageTasks(retryTarget: AppWindow?, attempt: Int) {
        if (ending || stopped || service == null) return
        stageReclaimPending = false
        stageReclaimRunning = true
        val generation = ++stageSurfaceGeneration
        val remote = service!!
        worker.execute {
            var result: Bundle
            try {
                result = remote.reconcileLiveStage(false, session)
            } catch (error: Exception) {
                android.util.Log.w("WorkbenchScene", "Workspace task reconcile failed", error)
                result = Bundle()
            } catch (error: LinkageError) {
                android.util.Log.w("WorkbenchScene", "Workspace task reconcile failed", error)
                result = Bundle()
            }
            val reply = result
            main.post {
                if (ending || stopped || generation != stageSurfaceGeneration || remote != service) return@post
                stageReclaimRunning = false
                if (reply.getBoolean("hostPending") && attempt < 3) {
                    main.postDelayed({
                        if (!ending && !stopped && generation == stageSurfaceGeneration) {
                            reconcileStageTasks(retryTarget, attempt + 1)
                        }
                    }, 120)
                    return@post
                }
                stageSurfaceFailures.clear()
                reply.getIntArray("failedDisplays")?.let { failed ->
                    for (display in failed) stageSurfaceFailures.add(display)
                }
                for (window in windows) {
                    if (stageSurfaceFailures.contains(window.display)) {
                        window.cover.showStatus("画面未接续 · 点按重试")
                    } else {
                        window.showFrame()
                    }
                }
                val reclaimed = reply.getIntArray("reclaimedDisplays")
                if (reclaimed != null && reclaimed.isNotEmpty()) {
                    focusCurrent()
                    syncRailActivity()
                }
                finishStageRetryTarget(retryTarget)
            }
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

    private fun relayout() {
        relayout(liveReflow)
    }

    private fun relayout(animate: Boolean) {
        portraitHint.hide()
        if (ending || fullscreenMotion.waitingForLayout() || scene.width == 0 || scene.height == 0) return
        if (parallelMode()) syncParallelTiles()
        updateStageControls()
        val bounds = windowManager.currentWindowMetrics.bounds
        val size = CanvasSize.from(bounds.width(), bounds.height(), resources.displayMetrics.densityDpi)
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

    private fun updateStageControls() {
        val parallel = parallelMode()
        val controlsVisible = presentation.parallelControlsVisible()
        val cornerMenu = !parallel && presentation.immersive()
        toolbar.visibility = if (parallel || presentation.immersive()) View.GONE else View.VISIBLE
        restoreButton.visibility = if (cornerMenu) View.VISIBLE else View.GONE
        previewParallelEdge(parallelEdgeProgress)
        syncParallelEdgeGesture()
        parallelTools.isSelected = controlsVisible
        scene.rootWindowInsets?.let { positionRestore(it) }
        if (parallel || cornerMenu) return
        val bar = toolbar.layoutParams as FrameLayout.LayoutParams
        val barWidth = railWidth().roundToInt()
        if (bar.width != barWidth) {
            bar.width = barWidth
            toolbar.layoutParams = bar
            toolbar.fit(barWidth)
        }
        toolbar.translationX = if (style.railRight) (scene.width - barWidth).toFloat() else 0f
    }

    private fun adaptFullscreenPrimary() {
        if (parallelMode() || ending || paused || stopped || resizing || animating || layoutDirty || trackingRail) {
            return
        }
        for (w in windows) if (w.touching && slots.primaryCard(w.id)) return
        if (!presentation.takePrimaryCanvasRequest()) return
        resizeCanvas(CanvasSize.nativeDisplay(logicalWidth, logicalHeight, density), true, true, true)
    }

    private fun resizeCanvas(
        size: CanvasSize,
        animate: Boolean,
        fullscreenCanvas: Boolean,
        primaryOnly: Boolean,
        selectedWindows: List<AppWindow>? = null,
    ) {
        val liveSplit = splitPreview != null
        val keepLive = liveSplit || liveReflow || animate || parallelMode()
        val wholeScene = !primaryOnly && selectedWindows == null
        val fullscreenToggle = applyingFullscreenLayout
        val alignFullscreenCanvas = primaryOnly || fullscreenToggle || selectedWindows != null
        val parallelTransition = parallelLayoutChanged
        if (wholeScene) {
            parallelLayoutChanged = false
            for (w in ArrayList(windows)) if (w.closing) remove(w)
        }
        val oldWidth = logicalWidth
        val oldHeight = logicalHeight
        val oldDensity = density
        logicalWidth = size.width
        logicalHeight = size.height
        density = size.density
        if (wholeScene) {
            trackingRail = false
            touchedSide = null
            if (!liveReflow && !animate) stopAnimation()
        }
        val changedWindows = ArrayList<AppWindow>()
        for (w in windows) {
            if (primaryOnly && (!slots.primaryCard(w.id) || w.closing)) continue
            if (selectedWindows != null && !selectedWindows.contains(w)) continue
            if (!animate || !w.railDragging) {
                w.sweep.snap(0.0)
                w.sweepY.snap(0.0)
                w.railDragging = false
            }
            if (resizeSurface(w, liveReflow, fullscreenCanvas, alignFullscreenCanvas)) {
                w.cancelTouch()
                changedWindows.add(w)
            }
        }
        val remote = service
        if (remote == null || windows.isEmpty()) {
            splitPreview = null
            return
        }
        // Card removal and rail reflow need new positions, but usually leave every app canvas
        // unchanged. Keep their live frames visible and avoid even a no-op resize request.
        val updates = ArrayList<CanvasUpdate>()
        for (w in changedWindows) {
            if (w.display < 0) continue
            val update = CanvasUpdate(w, parallelTransition, fullscreenToggle)
            if (update.legacyFullscreen) w.retainFullscreenFrame(update) else w.clearFullscreenPreview()
            if (update.fullscreenFrame && w.bufferEdge == 0) {
                // Let the display's resize traversal see the new buffer size while the View
                // still represents the last consumed frame.
                w.activeSurface?.setDefaultBufferSize(update.size.width, update.size.height)
            }
            w.inputResize = update
            updates.add(update)
        }
        if (updates.isEmpty()) {
            if (!splitCommitting) splitPreview = null
            return
        }
        resizing = true
        val generation = ++canvasGeneration
        for (w in changedWindows) {
            if (w.ready && !keepLive && !fullscreenToggle) w.cover.showStatus("正在调整窗口")
        }
        worker.execute {
            var success = true
            for (update in updates) {
                var resized: Bundle
                try {
                    resized = resizeLiveCanvas(remote, update)
                } catch (error: Exception) {
                    resized = Bundle.EMPTY
                }
                success = resized.getBoolean("success") && success
                val response = resized
                main.post { canvasResized(update, response, alignFullscreenCanvas) }
            }
            val allSucceeded = success
            main.post {
                if (ending || generation != canvasGeneration) return@post
                resizing = false
                if (!allSucceeded) {
                    if (!fullscreenToggle) {
                        logicalWidth = oldWidth
                        logicalHeight = oldHeight
                        density = oldDensity
                        for (update in updates) {
                            if (update.window.requestedCanvas === update.size) update.window.requestedCanvas = null
                        }
                        if (wholeScene) for (w in windows) if (w.bufferEdge == 0) resizeSurface(w, false, false)
                    }
                    Toast.makeText(
                        this,
                        if (fullscreenToggle) "部分应用未能调整窗口尺寸" else "应用方向调整失败，请退出后重新进入",
                        Toast.LENGTH_LONG,
                    ).show()
                }
                for (w in windows) w.showFrame()
                arrange((liveReflow || animate) && (!fullscreenToggle || !paused && !stopped))
                saveState()
                focusCurrent()
                finishSplitPreview()
                syncRailActivity()
            }
        }
    }

    private fun resizeLiveCanvas(remote: IWorkbenchService, update: CanvasUpdate): Bundle {
        val size = update.size
        if (update.legacyFullscreen) {
            try {
                return remote.resizeLiveWindowForFullscreen(update.display, size.width, size.height, size.density, session)
            } catch (ignored: RemoteException) {
                // A helper retained from a previous build can still handle an ordinary resize.
            }
        }
        return remote.resizeLiveWindow(update.display, size.width, size.height, size.density, session)
    }

    private fun canvasResized(update: CanvasUpdate, resized: Bundle, alignFullscreenCanvas: Boolean) {
        val w = update.window
        if (!ending && !w.removed && w.display == update.display) {
            if (resized.getBoolean("resumed")) {
                w.resumeRailFrameForResize(resized.getLong("frameAfterNanos", System.nanoTime()))
                w.pauseFrameGate.resizeResumed(update.frames, w.frames)
                railActivity.resumed(update.display)
                w.activityPaused = false
                railActivityFailed = false
                applyFrame()
                main.post { syncRailActivity() }
            }
            if (update.revision == w.canvasRevision) {
                val success = resized.getBoolean("success")
                if (success && (w.bufferEdge > 0 || update.fullscreenFrame)) {
                    val frameAfter = resized.getLong("frameAfterNanos")
                    w.canvasCommits.add(update.size, frameAfter)
                    w.commitCanvasFrame()
                    if (w.fullscreenPreviewUpdate === update) {
                        w.fullscreenPreviewAfter =
                            (if (frameAfter > 0) frameAfter else System.nanoTime()) + update.previewSettleMs * 1_000_000L
                        w.revealFullscreenFrame()
                        main.postDelayed({
                            if (w.fullscreenPreviewUpdate === update) w.clearFullscreenPreview()
                        }, update.previewSettleMs + LEGACY_FULLSCREEN_PREVIEW_GRACE_MS)
                    }
                    if (update.deferInteraction && w.requestedCanvas === update.size) {
                        main.postDelayed({ deferCanvasInteraction(update) }, INTERACTION_FRAME_GRACE_MS)
                    }
                } else if (w.requestedCanvas === update.size) {
                    if (success && w.bufferEdge == 0 && !update.fullscreenFrame) {
                        if (alignFullscreenCanvas) {
                            w.layoutCanvas(update.size)
                            applyFrame()
                        } else {
                            w.applyCanvasSize(update.size)
                        }
                        if (parallelMode() && parallelTile(w) >= 0) {
                            w.layout(w.left, w.top, w.left + w.canvasWidth, w.top + w.canvasHeight)
                            applyParallelWindowPose(w)
                        }
                    }
                    if (update.fullscreenFrame) {
                        w.fullscreenCanvasFailed = true
                        w.sizeRenderTarget()
                    }
                    w.requestedCanvas = null
                    if (w.fullscreenPreviewUpdate === update) w.clearFullscreenPreview()
                }
            }
        }
        if (w.inputResize === update && (!update.fullscreenFrame || w.requestedCanvas !== update.size)) {
            w.inputResize = null
        }
    }

    private inner class CanvasUpdate(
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

    private fun deferCanvasInteraction(update: CanvasUpdate) {
        val w = update.window
        if (ending || w.removed || w.display != update.display || w.canvasRevision != update.revision ||
            w.requestedCanvas !== update.size
        ) {
            return
        }
        if (w.canvasCommits.deferInteraction()) {
            if (w.inputResize === update) w.inputResize = null
            val transition = when {
                update.fullscreenFrame -> "FULLSCREEN"
                update.splitResize -> "SPLIT"
                else -> "PARALLEL"
            }
            android.util.Log.i(
                "WorkbenchScene", "${transition}_FRAME_DEFERRED display=${update.display} revision=${update.revision}",
            )
            updateSplitDivider()
            syncRailActivity()
        }
    }

    private fun resizeSurface(w: AppWindow, preserveDensity: Boolean, fullscreenCanvas: Boolean): Boolean =
        resizeSurface(w, preserveDensity, fullscreenCanvas, false)

    private fun resizeSurface(
        w: AppWindow,
        preserveDensity: Boolean,
        fullscreenCanvas: Boolean,
        deferFallback: Boolean,
    ): Boolean {
        // Only the primary card fills the scene in workspace fullscreen and adapts its canvas;
        // side cards keep their existing canvas and only letterbox inside the rail slot.
        val card = slots.card(w.id) ?: return false
        val tile = if (parallelMode()) parallelTiles.indexOf(card.id) else -1
        // A new open may need a canvas before a hidden parallel card can be shown.
        if (parallelMode() && tile < 0 && (w.qualityChosen || w.failed)) return false
        val canvas = if (tile >= 0) layout() else canvasLayout(fullscreenCanvas && slots.primaryCard(w.id))
        val cardCanvas = if (tile >= 0) parallelLayout(false).tile(tile) else canvas.canvasTarget(0, 0f)
        if (!w.failed || w.display >= 0) ensureCanvasQuality(w, cardCanvas)
        val pane = if (tile >= 0) {
            ParallelLayout.member(
                cardCanvas, memberIndex(w, card), card, dp(ParallelLayout.MEMBER_GUTTER_DP.toFloat()).toFloat(),
            )
        } else {
            memberInCard(w, card, canvas, cardCanvas)
        }
        val nativePixels = nativePixelCanvas(w)
        val paneWidth = max(1, if (nativePixels) floor(pane.width()).toInt() else pane.width().roundToInt())
        val paneHeight = max(1, if (nativePixels) floor(pane.height()).toInt() else pane.height().roundToInt())
        val cardWidth = max(1, if (nativePixels) floor(cardCanvas.width()).toInt() else cardCanvas.width().roundToInt())
        val cardHeight = max(1, if (nativePixels) floor(cardCanvas.height()).toInt() else cardCanvas.height().roundToInt())
        val displayDensity = resources.displayMetrics.densityDpi
        val portraitSize = if (!parallelMode() && w.portraitChoice == PortraitChoice.PORTRAIT) {
            w.portraitLayout.canvas(pane, displayDensity, nativePixels)
        } else {
            null
        }
        var size = portraitSize ?: if (nativePixels) {
            CanvasSize.nativePaneWithin(paneWidth, paneHeight, displayDensity, cardWidth, cardHeight)
        } else {
            CanvasSize.paneWithin(paneWidth, paneHeight, displayDensity, cardWidth, cardHeight)
        }
        val nativeBounds = windowManager.maximumWindowMetrics.bounds
        size = WindowCanvasPolicy.resolve(
            Build.MANUFACTURER, w.component, size,
            nativeBounds.width(), nativeBounds.height(), resources.displayMetrics.densityDpi,
        )
        val prior = w.requestedCanvas
        val previousWidth = if (prior == null) w.canvasWidth else prior.width
        val previousHeight = if (prior == null) w.canvasHeight else prior.height
        val previousDensity = if (prior == null) w.canvasDensity else prior.density
        val previousPortrait = if (prior == null) w.portraitCanvas else prior.portraitCompatibility
        if (preserveDensity && w.ready && w.bufferEdge > 0 && previousPortrait == size.portraitCompatibility) {
            size = size.preservingDensityOnExpansion(previousWidth, previousHeight, previousDensity)
        }
        val changed = !size.matches(previousWidth, previousHeight, previousDensity, previousPortrait)
        if (!changed && w.layoutParams != null) return false
        if (w.display < 0) {
            if (w.requested) {
                w.reflowAfterOpen = true
                return false
            }
            w.requestedCanvas = null
            w.applyCanvasSize(size)
        } else if (w.ready && (w.bufferEdge > 0 || deferFallback || prior != null ||
                tile >= 0 && preserveDensity || size.portraitCompatibility != previousPortrait)
        ) {
            w.canvasRevision++
            w.canvasCommits.clear()
            w.requestedCanvas = size
        } else if (preserveDensity) {
            w.requestedCanvas = size
        } else {
            w.applyCanvasSize(size)
        }
        return changed
    }

    private fun memberInCard(
        w: AppWindow,
        card: WorkspaceCard,
        geometry: StageLayout,
        bounds: StageLayout.Bounds,
    ): StageLayout.Bounds {
        val placement = card.placements[w.windowId]
        return if (card.effectiveFreeform() && placement != null) {
            geometry.freeMember(bounds, placement)
        } else {
            geometry.member(bounds, memberIndex(w, card), card.weights, card.axis)
        }
    }

    private fun memberBounds(w: AppWindow, cardBounds: StageLayout.Bounds): StageLayout.Bounds {
        var card = slots.card(w.id) ?: return cardBounds
        if (previewing(w)) card = splitPreview ?: card
        val placement = card.placements[w.windowId]
        if (card.effectiveFreeform() && placement != null) return layout().freeMember(cardBounds, placement)
        if (card.apps.size > 1) {
            val canvas = canvasLayout()
            val reference = canvas.canvasTarget(0, 0f)
            val member = canvas.member(reference, memberIndex(w, card), card.weights, card.axis)
            return if (presentation.workspaceFullscreen() && slots.primaryCard(w.id)) {
                StageLayout.mapMemberFill(cardBounds, reference, member)
            } else {
                StageLayout.mapMember(cardBounds, reference, member)
            }
        }
        return layout().member(cardBounds, memberIndex(w, card), card.weights, card.axis)
    }

    private fun previewing(w: AppWindow): Boolean = slots.primaryCard(w.id) && sameSplitPreview(slots.card(w.id))

    private fun previewingMember(w: AppWindow): Boolean {
        if (!previewing(w)) return false
        if (w.requestedCanvas != null) return true
        val card = slots.card(w.id) ?: return false
        val preview = splitPreview ?: return false
        val index = memberIndex(w, card)
        if (index < 0 || index >= card.weights.size || index >= preview.weights.size) return false
        return abs(preview.weights[index] - card.weights[index]) > 1e-5f
    }

    private fun sameSplitPreview(card: WorkspaceCard?): Boolean {
        val preview = splitPreview ?: return false
        return card != null && !card.effectiveFreeform() && preview.id == card.id &&
            preview.axis == card.axis && preview.apps == card.apps
    }

    private fun memberIndex(w: AppWindow, card: WorkspaceCard): Int {
        for (i in card.apps.indices) if (card.apps[i].id == w.windowId) return i
        return 0
    }

    private fun windowTarget(w: AppWindow): StageLayout.Bounds? = windowTarget(w, null)

    private fun ensureCanvasQuality(w: AppWindow, cardCanvas: StageLayout.Bounds) {
        if (w.qualityChosen) return
        val displayDensity = resources.displayMetrics.densityDpi
        val cardWidth = max(1, floor(cardCanvas.width()).toInt())
        val cardHeight = max(1, floor(cardCanvas.height()).toInt())
        val nativeFull = CanvasSize.nativePaneWithin(cardWidth, cardHeight, displayDensity, cardWidth, cardHeight)
        val legacyFull = CanvasSize.paneWithin(cardWidth, cardHeight, displayDensity, cardWidth, cardHeight)
        val bounds = windowManager.maximumWindowMetrics.bounds
        val stable = LiveCanvasPolicy.stableCanvasAllowed(
            Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT, w.packageName,
        )
        val edge = CanvasSize.stableBufferEdge(
            bounds.width(), bounds.height(), resources.displayMetrics.density, slots.size(), style,
        )
        var nativeCost = if (stable) (edge * edge).toLong() else (nativeFull.width * nativeFull.height).toLong()
        var legacyCost = if (stable) {
            (LiveCanvasArea.BUFFER_EDGE * LiveCanvasArea.BUFFER_EDGE).toLong()
        } else {
            (legacyFull.width * legacyFull.height).toLong()
        }
        if (WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, w.component)) {
            nativeCost = (bounds.width() * bounds.height()).toLong()
            legacyCost = nativeCost
        }
        w.nativePixels = canvasBudget.reserve(w.id, nativeCost, legacyCost)
        w.plannedBufferEdge = if (stable) {
            if (w.nativePixels) edge else LiveCanvasArea.BUFFER_EDGE
        } else {
            0
        }
        w.qualityChosen = true
    }

    private fun nativePixelCanvas(w: AppWindow): Boolean = w.qualityChosen && w.nativePixels

    private fun presentCanvas(pane: StageLayout.Bounds, w: AppWindow, fill: Boolean): StageLayout.Bounds {
        if (w.portraitCanvas) {
            return StageLayout.fitPortraitCanvas(pane, w.canvasWidth, w.canvasHeight, nativePixelCanvas(w))
        }
        if (nativePixelCanvas(w) && StageLayout.fitsAtNativeScale(pane, w.canvasWidth, w.canvasHeight)) {
            return StageLayout.fitCanvasAtNativeScale(pane, w.canvasWidth, w.canvasHeight)
        }
        return if (fill) pane else StageLayout.fitCanvas(pane, w.canvasWidth, w.canvasHeight)
    }

    private fun windowTarget(w: AppWindow, tiles: ParallelLayout?): StageLayout.Bounds? {
        if (tiles != null) {
            val index = parallelTile(w)
            if (index >= 0) {
                val card = slots.card(w.id) ?: return null
                val pane = ParallelLayout.member(
                    tiles.tile(index), memberIndex(w, card), card,
                    dp(ParallelLayout.MEMBER_GUTTER_DP.toFloat()).toFloat(),
                )
                return if (WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, w.component)) {
                    StageLayout.fitCanvas(pane, w.canvasWidth, w.canvasHeight)
                } else {
                    presentCanvas(pane, w, true)
                }
            }
        }
        val pane = memberBounds(w, target(slots.slotOf(w.id)))
        if (previewingMember(w)) {
            return if (w.portraitCanvas) {
                StageLayout.fitPortraitCanvas(pane, w.canvasWidth, w.canvasHeight, nativePixelCanvas(w))
            } else {
                pane
            }
        }
        val card = slots.card(w.id) ?: return pane
        val fill = slots.primaryCard(w.id) && !card.effectiveFreeform() &&
            !WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, w.component) &&
            (presentation.workspaceFullscreen() && !w.fullscreenCanvasFailed ||
                w.requestedCanvas != null && card.id == fullscreenContentCard)
        return presentCanvas(pane, w, fill)
    }

    private fun canvasSettling(): Boolean {
        for (w in windows) {
            if ((!parallelMode() || parallelTile(w) >= 0) &&
                (w.fullscreenPreview != null ||
                    w.requestedCanvas != null && !w.canvasCommits.interactionDeferred())
            ) {
                return true
            }
        }
        return false
    }

    private fun portraitSceneSettled(): Boolean {
        val insets = scene.rootWindowInsets
        return started && !ending && !paused && !stopped && !externalPicker && !restoring && !animating &&
            lastFrameNanos == 0L && !resizing && !layoutDirty && !canvasSettling() && !trackingRail &&
            !dockDragging && movingWindow == null && splitPreview == null && !parallelMode() &&
            (insets == null || !insets.isVisible(WindowInsets.Type.ime())) &&
            activeDialog?.isShowing != true && !dockPopover.isShowing()
    }

    private fun canInspectPortrait(w: AppWindow?): Boolean {
        return w != null && w.ready && w.frames > 0 && w.display > 0 && !w.removed && !w.closing &&
            !w.touching && !w.activityPaused &&
            !WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, w.component)
    }

    private fun checkPortraitCompatibility() {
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

    private fun probePortraitLayout(w: AppWindow) {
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

    private fun updatePortraitHint(w: AppWindow?) {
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
                PortraitCompatibility.needsMoreHeight(w.canvasWidth, resources.displayMetrics.densityDpi)
            ) {
                portraitHint.show(
                    memberBounds(w, target(0)), windowTarget(w), true,
                    { if (primary() === w && portraitSceneSettled()) setFullscreen(true) },
                    {
                        w.portraitFullscreenHintDismissed = true
                        portraitHint.hide()
                    },
                )
                return
            }
        } else if (!portraitChoices.containsKey(w.packageName) &&
            w.portraitLayout.isNarrowLetterbox(w.canvasWidth, w.canvasHeight, w.canvasDensity) &&
            w.portraitLayout.canAdapt(w.canvasWidth.toFloat(), w.canvasHeight.toFloat(), w.canvasDensity)
        ) {
            val pane = windowTarget(w) ?: return
            portraitHint.show(
                pane, w.portraitLayout.content(pane, w.canvasWidth, w.canvasHeight), false,
                { choosePortraitFromHint(w, PortraitChoice.PORTRAIT) },
                { choosePortraitFromHint(w, PortraitChoice.FOLLOW) },
            )
            return
        }
        portraitHint.hide()
    }

    private fun choosePortraitFromHint(w: AppWindow, choice: PortraitChoice) {
        if (primary() === w && portraitSceneSettled() && canInspectPortrait(w) && w.portraitSourceValid) {
            savePortraitChoice(w.packageName, w, choice)
        }
    }

    private fun savePortraitChoice(packageName: String, window: AppWindow?, choice: PortraitChoice?) {
        if (!savingPortraitChoices.add(packageName)) return
        portraitHint.hide()
        persistence.setPortraitChoice(packageName, choice, { library ->
            savingPortraitChoices.remove(packageName)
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
            savingPortraitChoices.remove(packageName)
            if (!ending) Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        })
    }

    private fun finishSplitPreview() {
        if (!splitCommitting || resizing || splitDivider.dragging()) return
        for (w in windows) if (w.requestedCanvas != null && previewing(w)) return
        splitCommitting = false
        if (splitPreview != null) {
            splitPreview = null
            arrange(true)
        }
    }

    private fun computeCardBounds(card: WorkspaceCard, out: FloatArray) {
        var left = Float.POSITIVE_INFINITY
        var top = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        var bottom = Float.NEGATIVE_INFINITY
        for (i in windows.indices) {
            val member = windows[i]
            if (slots.card(member.id) !== card) continue
            val x = (member.x.value + member.sweep.value).toFloat()
            val y = (member.y.value + member.sweepY.value).toFloat()
            left = min(left, x)
            top = min(top, y)
            right = max(right, (x + member.width.value).toFloat())
            bottom = max(bottom, (y + member.height.value).toFloat())
        }
        out[0] = left
        out[1] = top
        out[2] = right
        out[3] = bottom
    }

    private fun currentCardBounds(w: AppWindow): StageLayout.Bounds {
        val card = slots.card(w.id)
            ?: return StageLayout.Bounds(
                Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY,
            )
        computeCardBounds(card, groupBoundsScratch)
        return StageLayout.Bounds(groupBoundsScratch[0], groupBoundsScratch[1], groupBoundsScratch[2], groupBoundsScratch[3])
    }

    private fun cardMembers(w: AppWindow): List<AppWindow> {
        val result = ArrayList<AppWindow>()
        val card = slots.card(w.id) ?: return result
        for (member in windows) if (slots.card(member.id) === card) result.add(member)
        return result
    }

    private fun cardName(w: AppWindow): String {
        val card = slots.card(w.id) ?: return w.name
        val snapshot = draft?.snapshot()
        if (namingDefinition !== snapshot || namingCount != windows.size) {
            namingDefinition = snapshot
            namingCount = windows.size
            cardNames.clear()
            snapshot?.cards?.forEach { item ->
                val names = ArrayList<String>()
                for (app in item.apps) {
                    for (member in windows) if (member.windowId == app.id) names.add(member.name)
                }
                cardNames[item.id] = android.text.TextUtils.join(" + ", names)
            }
        }
        return cardNames[card.id] ?: w.name
    }

    private fun saveState() {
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
        getSharedPreferences("workspace", MODE_PRIVATE).edit()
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
        val card = org.json.JSONObject()
        try {
            val b = target(max(1, slots.size()))
            card.put("x", b.left).put("y", b.top)
                .put("width", addCard.layoutParams.width).put("height", addCard.layoutParams.height)
                .put("visible", addCard.visibility == View.VISIBLE)
                .put("corners", projectedCorners(addCard, addCard.layoutParams.width, addCard.layoutParams.height))
        } catch (ignored: Exception) {
        }
        getSharedPreferences("workspace", MODE_PRIVATE).edit().putString("rail_add", card.toString()).apply()
    }

    private fun queueWorkspaceSave() {
        val currentDraft = draft ?: return
        if (!started) return
        val snapshot = currentDraft.snapshot()
        if (snapshot != lastQueuedDraft) {
            lastQueuedDraft = snapshot
            persistence.saveCurrent(snapshot) { saveFailed(it) }
        }
    }

    private fun projectedCorners(view: View, width: Int, height: Int): org.json.JSONArray {
        val points = floatArrayOf(0f, 0f, width.toFloat(), 0f, width.toFloat(), height.toFloat(), 0f, height.toFloat())
        view.matrix.mapPoints(points)
        val result = org.json.JSONArray()
        for (i in points.indices) result.put(points[i] + if (i % 2 == 0) view.left else view.top)
        return result
    }

    private fun showWorkbenchDialog(dialog: Dialog) {
        portraitHint.hide()
        dismissDockInteraction()
        (dialog as? WorkbenchDialog)?.preferHostSurface()
        activeDialog = dialog
        syncParallelEdgeGesture()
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

    private fun manageWorkspaces() {
        val currentDraft = draft ?: return
        saveState()
        WorkspaceManager(this, currentDraft.snapshot(), { showWorkbenchDialog(it) }, { applyDefinition(it) }).display()
    }

    private fun editStyle() {
        if (draft != null) {
            WorkspaceStylePanel.show(this, style, parallelMode(), { showWorkbenchDialog(it) }, { value, parallel ->
                applyAppearance(value, parallel)
            }, { chooseBackground() })
        }
    }

    private fun applyAppearance(value: WorkspaceStyle, parallel: Boolean) {
        val modeChanged = presentation.setParallelMode(parallel)
        if (modeChanged) {
            parallelLayoutChanged = true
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

    private fun applyStyle(value: WorkspaceStyle) {
        style = value
        draft?.style(value)
        background.apply(this, backdropHost, style)
        layoutDirty = true
        relayout(true)
        saveState()
    }

    private fun chooseBackground() {
        externalPicker = true
        imagePicking = true
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        try {
            startActivityForResult(intent, 501)
        } catch (error: Exception) {
            externalPicker = false
            imagePicking = false
            Toast.makeText(this, "无法打开图片选择器", Toast.LENGTH_LONG).show()
        }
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

    private fun applyDefinition(definition: WorkspaceDefinition) {
        if (ending) return
        presentation.clearPrimaryCanvasRequest()
        railActivity.invalidate()
        railActivityFailed = false
        stopAnimation()
        loads.clear(SystemClock.uptimeMillis())
        main.removeCallbacks(loadTick)
        pendingSelection = -1
        trackingRail = false
        railOffset = 0f
        dismissDockInteraction()
        parallelSelection = null
        if (parallelFocus != null) {
            keyboard.release(service, session)
            parallelFocus = null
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
        background.apply(this, backdropHost, style)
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

    private fun editGroup() {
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
            SplitCardPanel.create(
                this, card, cardName(current), choices,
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

    private fun groupChanged() {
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

    private fun splitWindowActions(card: WorkspaceCard, boundary: Int, horizontal: Boolean, anchor: View) {
        val current = primary()
        if (ending || resizing || current == null || slots.card(current.id)?.id != card.id ||
            boundary < 0 || boundary + 1 >= card.apps.size
        ) {
            return
        }
        val items = ArrayList<SplitWindowMenu.Item>()
        for (i in boundary..boundary + 1) {
            val windowId = card.apps[i].id
            for (w in windows) {
                if (w.windowId == windowId && !w.removed && !w.closing) {
                    val position = if (horizontal) {
                        if (i == boundary) "左侧窗口" else "右侧窗口"
                    } else {
                        if (i == boundary) "上方窗口" else "下方窗口"
                    }
                    items.add(
                        SplitWindowMenu.Item(w.name, position, w.badge.icon.drawable) {
                            if (!ending && !w.removed) remove(w)
                        },
                    )
                    break
                }
            }
        }
        if (items.size == 2) showWorkbenchDialog(SplitWindowMenu.create(this, anchor, items) { editGroup() })
    }

    private fun refreshDock() {
        if (draft == null) return
        val options = draft!!.snapshot().options
        val parallel = parallelMode()
        if (parallel) {
            dockShown = options.dockVisible
        } else {
            dockVisibility.configure(options.dockVisible, options.dockAutoHide)
            dockShown = dockVisibility.visible()
        }
        val dockAvailable = if (parallel) presentation.parallelControlsVisible() else presentation.showsDock()
        val showDock = dockAvailable && (parallel || dockShown)
        if (!showDock) dismissDockInteraction()
        updateDockHold()
        dock.showParallelExit(parallel, parallelTiles.size() >= 2)
        if (parallel) {
            dock.setRevealed(showDock)
            dock.setChromeInteractive(showDock)
            dockReveal.visibility = View.GONE
        } else {
            renderFullscreenChrome()
        }
        updateStageControls()
        val items = ArrayList<StageDock.Item>()
        if (!parallel || options.dockVisible) {
            val running = ArrayList<DockModel.Window>()
            for (w in windows) running.add(DockModel.Window(w.id, w.component))
            val recent = recentAppsForPicker()
            recent.removeAll { dockCatalog.get(it) { refreshDock() }.unavailable }
            for (entry in DockModel.entries(options, running, recent)) {
                if (entry.fixed?.isFolder() == true) {
                    val children = ArrayList<StageDock.Item>()
                    for (member in entry.children) children.add(dockAppItem(member))
                    items.add(StageDock.Item(entry.fixed.id, entry.fixed.name!!, children))
                } else {
                    items.add(dockAppItem(entry))
                }
            }
            if (parallel) {
                items.sortWith { a, b ->
                    if ((a.slot > 0) != (b.slot > 0)) (if (a.slot > 0) -1 else 1)
                    else if (a.slot > 0 && b.slot > 0) a.slot.compareTo(b.slot) else 0
                }
            }
        }
        dock.render(
            items,
            { item, anchor ->
                val w = byId(item.id)
                if (parallelMode() && !item.isFolder() && (w == null || parallelTile(w) < 0)) {
                    setParallelControlsVisible(false)
                }
                selectDockItem(item, anchor)
            },
            { item, anchor -> showDockActions(item, anchor) },
            { pickApp() },
        )
        if (dockPopover.isShowing()) {
            for (item in items) if (item.isFolder()) dockPopover.refreshFolder(item)
        }
    }

    private fun dockAppItem(entry: DockModel.Entry): StageDock.Item {
        val w = byId(entry.id)
        val asset = if (w == null) dockCatalog.get(entry.component!!) { refreshDock() } else null
        val focus = if (parallelMode()) inputTarget() else null
        val tile = if (w == null) -1 else parallelTile(w)
        val members = if (tile < 0) 0 else slots.card(w!!.id)?.apps?.size ?: 0
        val selected = if (parallelMode()) w != null && w === focus else w != null && slots.primary() == w.id
        return StageDock.Item(
            entry.key, entry.id, entry.component,
            if (w == null) asset!!.name else w.name,
            if (w == null) asset!!.icon else w.badge.icon.drawable,
            selected, entry.section,
            if (w == null) !asset!!.unavailable else w.available,
            tile + 1, members,
        )
    }

    private fun dockAppLabel(component: String): String = dockCatalog.get(component) { refreshDock() }.name

    private fun recentAppsForPicker(): MutableList<String> {
        val recent = ArrayList<String>()
        draft?.snapshot()?.options?.recentApps?.let { recent.addAll(it) }
        recent.addAll(recentDockApps)
        return recent
    }

    private fun updateDockHold() {
        dockVisibility.hold(
            paused || dockDragging || dock.pressing() || dockPopover.isShowing() ||
                splitDivider.dragging() || activeDialog?.isShowing == true,
        )
    }

    private fun dismissDockInteraction() {
        dock.cancelPress()
        dockPopover.dismiss()
        dockDragging = false
        activeDockDragItem = null
        dock.setDragHidden(false)
        dockDragOverlay.clearImmediate()
        updateDockHold()
    }

    private fun pinApp(component: String, pinned: Boolean) {
        try {
            updateOptions(draft!!.snapshot().options.pin(component, pinned))
        } catch (error: IllegalArgumentException) {
            notice("最多固定 " + WorkspaceOptions.MAX_DOCK_APPS + " 个应用")
        }
    }

    private fun pinnedInDock(component: String): Boolean {
        val entry = draft!!.snapshot().options.dockLocation(component)
        return entry != null && !entry.isFolder()
    }

    private fun launcherActions(component: String) {
        val dialog = WorkbenchDialog(this, dockCatalog.get(component) {}.name, "Dock 应用", 320)
        dialog.row(WorkbenchIcon.Kind.APPS, "打开应用", null, false, false) { addApp(component) }
        val pinned = pinnedInDock(component)
        dialog.row(WorkbenchIcon.Kind.COLLECTION, if (pinned) "取消固定" else "固定到 Dock", null, false, false) {
            pinApp(component, !pinned)
        }
        showWorkbenchDialog(dialog)
    }

    private fun dockVisibilityChanged(visible: Boolean) {
        dockShown = visible
        refreshDock()
        arrange(true)
    }

    private fun loadDockRecents() {
        if (ending || service == null) return
        dockRecents.load({ apps ->
            if (ending) return@load
            recentDockApps.clear()
            for (app in apps) {
                if (AppTarget(app).packageName != packageName) recentDockApps.add(app)
            }
            refreshDock()
            (activeDialog as? AppPanel)?.refreshRecents()
        }, { })
    }

    private fun updateOptions(options: WorkspaceOptions) {
        val currentDraft = draft ?: return
        if (ending || options == currentDraft.snapshot().options) return
        currentDraft.options(options)
        refreshDock()
        queueWorkspaceSave()
    }

    private fun dockSettings() {
        DockPreferencesPanel(
            this, { draft!!.snapshot().options }, { updateOptions(it) },
            { showWorkbenchDialog(it) }, { dockAppLabel(it) }, dockFolders, parallelMode(),
        ).display()
    }

    private fun canShowDockPopover(anchor: View?): Boolean {
        val dockVisible = if (parallelMode()) presentation.parallelControlsVisible() else dockShown && presentation.showsDock()
        return !ending && !paused && draft != null && dockVisible && anchor != null &&
            anchor.isAttachedToWindow && activeDialog?.isShowing != true
    }

    private fun selectDockItem(item: StageDock.Item, anchor: View) {
        if (!item.isFolder()) {
            activateDockApp(item)
            return
        }
        if (!canShowDockPopover(anchor)) return
        if (!dockPopover.isShowing()) keyboard.release(service, session)
        dockPopover.showFolder(anchor, item, { member ->
            dockPopover.dismiss()
            activateDockApp(member)
        }, { member, _ -> showDockActions(member, anchor) })
        updateDockHold()
    }

    private fun activateDockApp(item: StageDock.Item) {
        if (ending || !item.available) return
        if (item.id >= 0) {
            val w = byId(item.id)
            val card = dockCard(w)
            if (card != null && w!!.available) {
                if (parallelMode() && parallelTiles.needsReplacementTarget(card.id)) {
                    showParallelSlotPicker(w, null)
                } else {
                    select(w) { arrange(true) }
                }
            }
        } else {
            item.component?.let { addApp(it) }
        }
        dockVisibility.reveal()
    }

    private fun showDockMenu(
        anchor: View,
        name: String,
        icon: Drawable?,
        actions: List<DockPopover.Action>,
    ) {
        if (!canShowDockPopover(anchor)) return
        portraitHint.hide()
        if (!dockPopover.isShowing()) keyboard.release(service, session)
        dockPopover.showMenu(anchor, name, icon, actions)
        updateDockHold()
    }

    private fun showDockActions(item: StageDock.Item, anchor: View) {
        if (!canShowDockPopover(anchor)) return
        val actions = ArrayList<DockPopover.Action>()
        if (item.isFolder()) {
            actions.add(DockPopover.Action(WorkbenchIcon.Kind.APPS, "编辑文件夹应用", false) {
                dockFolders.edit(item.folderId!!) {}
            })
            actions.add(DockPopover.Action(WorkbenchIcon.Kind.RENAME, "重命名", false) {
                dockFolders.rename(item.folderId!!) {}
            })
            actions.add(DockPopover.Action(WorkbenchIcon.Kind.REMOVE, "解散文件夹", false) {
                updateOptions(draft!!.snapshot().options.dissolveDockFolder(item.folderId!!))
            })
        } else {
            val card = dockCard(byId(item.id))
            if (item.running && card == null) return
            val location = draft!!.snapshot().options.dockLocation(item.component!!)
            val inFolder = location?.isFolder() == true
            actions.add(
                DockPopover.Action(
                    WorkbenchIcon.Kind.FOLDER, if (inFolder) "移入其他文件夹" else "移入文件夹", false, false,
                ) { chooseDockFolder(item, anchor) },
            )
            val fixed = when {
                location == null -> "固定到 Dock"
                inFolder -> "移回 Dock 固定区"
                else -> "取消固定"
            }
            actions.add(DockPopover.Action(WorkbenchIcon.Kind.CHECK, fixed, false) { editDockPin(item.component!!) })
            if (!WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, item.component)) {
                actions.add(
                    DockPopover.Action(
                        WorkbenchIcon.Kind.APPEARANCE, getString(R.string.portrait_menu_title), false, false,
                    ) { showDockPortraitChoices(item, anchor) },
                )
            }
            if (card != null) {
                actions.add(DockPopover.Action(WorkbenchIcon.Kind.PLUS, "新建此应用窗口", false) {
                    withDockWindow(item.id) { newInstance(it) }
                })
                if (card.apps.size > 1) {
                    actions.add(DockPopover.Action(WorkbenchIcon.Kind.SPLIT, "移出分屏组", false) {
                        withDockWindow(item.id) { window ->
                            if (slots.detach(window.id)) groupChanged()
                        }
                    })
                }
                actions.add(DockPopover.Action(WorkbenchIcon.Kind.CLOSE, "关闭此窗口", true) {
                    withDockWindow(item.id) { remove(it) }
                })
            }
        }
        val icon = if (item.isFolder()) WorkbenchIcon(WorkbenchIcon.Kind.FOLDER, WorkbenchUi.MUTED) else item.icon
        showDockMenu(anchor, item.name, icon, actions)
    }

    private fun showDockPortraitChoices(item: StageDock.Item, anchor: View) {
        val packageName = ComponentName.unflattenFromString(item.component!!)!!.packageName
        val window = byId(item.id)
        val portrait = (if (window == null) portraitChoices[packageName] else window.portraitChoice) ==
            PortraitChoice.PORTRAIT
        showDockMenu(
            anchor, getString(R.string.portrait_menu_title), item.icon,
            listOf(
                DockPopover.Action(
                    if (portrait) WorkbenchIcon.Kind.APPEARANCE else WorkbenchIcon.Kind.CHECK,
                    getString(R.string.portrait_follow_workbench), false,
                ) { savePortraitChoice(packageName, window, PortraitChoice.FOLLOW) },
                DockPopover.Action(
                    if (portrait) WorkbenchIcon.Kind.CHECK else WorkbenchIcon.Kind.APPEARANCE,
                    getString(R.string.portrait_prefer_window), false,
                ) { savePortraitChoice(packageName, window, PortraitChoice.PORTRAIT) },
            ),
        )
    }

    private fun dockCard(window: AppWindow?): WorkspaceCard? =
        if (window == null || window.closing || window.removed) null else slots.card(window.id)

    private fun withDockWindow(id: Int, action: Consumer<AppWindow>) {
        val w = byId(id)
        if (!ending && dockCard(w) != null) action.accept(w!!)
    }

    private fun chooseDockFolder(item: StageDock.Item, anchor: View) {
        val options = draft!!.snapshot().options
        val location = options.dockLocation(item.component!!)
        val actions = ArrayList<DockPopover.Action>()
        for (entry in options.dockEntries) {
            if (entry.isFolder() && entry != location) {
                actions.add(DockPopover.Action(WorkbenchIcon.Kind.FOLDER, entry.name!!, false) {
                    try {
                        updateOptions(draft!!.snapshot().options.moveToDockFolder(entry.id, item.component!!))
                    } catch (error: IllegalArgumentException) {
                        dockPinLimit()
                    }
                })
            }
        }
        actions.add(DockPopover.Action(WorkbenchIcon.Kind.PLUS, "新建文件夹", false) {
            dockFolders.create(item.component) {}
        })
        showDockMenu(anchor, "移入文件夹", WorkbenchIcon(WorkbenchIcon.Kind.FOLDER, WorkbenchUi.MUTED), actions)
    }

    private fun editDockPin(component: String) {
        val options = draft!!.snapshot().options
        val location = options.dockLocation(component)
        try {
            updateOptions(
                if (location != null && location.isFolder()) {
                    options.removeFromDockFolder(location.id, component)
                } else {
                    options.pin(component, location == null)
                },
            )
        } catch (error: IllegalArgumentException) {
            dockPinLimit()
        }
    }

    private fun dockPinLimit() {
        notice("最多固定 " + WorkspaceOptions.MAX_DOCK_APPS + " 个应用")
    }

    private fun beginDockDrag(item: StageDock.Item, anchor: View, rawX: Float, rawY: Float): Boolean {
        if (ending || paused || item.isFolder() || !item.available || scene.width == 0) return false
        if (!parallelMode() && (!dockShown || !presentation.showsDock())) return false
        for (w in windows) w.cancelTouch()
        dockDragging = true
        activeDockDragItem = item
        updateDockHold()
        scene.getLocationOnScreen(controlLocation)
        val sceneX = rawX - controlLocation[0]
        val sceneY = rawY - controlLocation[1]
        val anchorLoc = IntArray(2)
        anchor.getLocationOnScreen(anchorLoc)
        val anchorX = (anchorLoc[0] - controlLocation[0] + anchor.width / 2).toFloat()
        val anchorY = (anchorLoc[1] - controlLocation[1] + anchor.height / 2).toFloat()
        if (parallelMode()) {
            val source = byId(item.id)
            parallelDropSourceId = if (source == null) item.component else slots.card(source.id)?.id
        }
        dockDragOverlay.begin(item.icon, anchorX, anchorY, sceneX, sceneY, if (parallelMode()) 10f else 16f)
        moveDockDrag(rawX, rawY)
        return true
    }

    private fun moveDockDrag(rawX: Float, rawY: Float) {
        val item = activeDockDragItem ?: return
        if (!dockDragging) return
        scene.getLocationOnScreen(controlLocation)
        val sx = rawX - controlLocation[0]
        val sy = rawY - controlLocation[1]
        dockDragOverlay.move(sx, sy)
        if (parallelMode()) {
            if (!hitsControl(dock, rawX, rawY)) dock.setDragHidden(true)
            setParallelDropTarget(parallelDropCardAt(sx, sy))
            return
        }
        if (sy > scene.height - dp(72f)) {
            dockDragOverlay.setDropTarget(null, null)
            return
        }
        val dragged = byId(item.id)
        val inRail = if (style.railRight) sx > scene.width - railWidth() else sx < railWidth()
        if (inRail) {
            var candidateHit: AppWindow? = null
            var hitBounds: StageLayout.Bounds? = null
            for (candidate in windows) {
                if (candidate !== dragged && !candidate.closing && !slots.primaryCard(candidate.id)) {
                    val b = target(slots.slotOf(candidate.id))
                    if (sy >= b.top && sy <= b.bottom) {
                        candidateHit = candidate
                        hitBounds = b
                        break
                    }
                }
            }
            val hit = candidateHit
            if (hit != null) {
                dockDragOverlay.setDropTarget(hitBounds, "加入 " + cardName(hit) + " 分组")
            } else if (dragged != null && slots.primaryCard(dragged.id) &&
                (slots.card(dragged.id)?.apps?.size ?: 0) > 1
            ) {
                val rl = if (style.railRight) scene.width - railWidth() + dp(8f) else dp(8f).toFloat()
                dockDragOverlay.setDropTarget(
                    StageLayout.Bounds(rl, railTop(), rl + railWidth() - dp(16f), railBottom()), "移至侧栏",
                )
            } else {
                dockDragOverlay.setDropTarget(null, null)
            }
            return
        }
        val mainWindow = primary()
        if (mainWindow != null && (dragged == null || !slots.primaryCard(dragged.id))) {
            val label = if (slots.card(mainWindow.id)?.apps?.size == 1) {
                "与 " + cardName(mainWindow) + " 分屏"
            } else {
                "加入主分屏"
            }
            dockDragOverlay.setDropTarget(target(0), label)
        } else {
            dockDragOverlay.setDropTarget(null, null)
        }
    }

    private fun endDockDrag(rawX: Float, rawY: Float, commit: Boolean) {
        if (!dockDragging) return
        val item = activeDockDragItem
        activeDockDragItem = null
        scene.getLocationOnScreen(controlLocation)
        val sx = rawX - controlLocation[0]
        val sy = rawY - controlLocation[1]
        if (parallelMode()) {
            val destination = if (commit && item != null) parallelDropCardAt(sx, sy) else null
            dock.setDragHidden(false)
            val geometry = parallelLayout(true)
            val insertion = ParallelSession.insertionSlot(destination ?: "")
            val drop = if (insertion >= 0) insertion else parallelTiles.indexOf(destination ?: "")
            val commitBounds = when {
                ParallelSession.ADD_NEW == destination -> parallelDropAddBounds()
                geometry == null || drop < 0 -> null
                else -> geometry.tile(drop)
            }
            dockDragging = false
            parallelDropSourceId = null
            setParallelDropTarget(null)
            syncParallelEdgeGesture()
            updateDockHold()
            if (destination == null || item == null) {
                dockDragOverlay.cancelBack()
                return
            }
            var source = byId(item.id)
            val added = source == null
            if (added) {
                if (dockCatalog.get(item.component!!) { refreshDock() }.unavailable) {
                    dockDragOverlay.cancelBack()
                    return
                }
                source = addTarget(AppTarget(item.component))
            }
            if (source == null) {
                dockDragOverlay.cancelBack()
                return
            }
            val card = slots.card(source.id)
            if (card == null || card.id == destination) {
                dockDragOverlay.cancelBack()
                return
            }
            dockDragOverlay.commitTo(commitBounds)
            setParallelControlsVisible(false)
            requestParallelSelection(source, destination, true, added)
            return
        }
        dock.setDragHidden(false)
        dockDragging = false
        updateDockHold()
        if (!commit || item == null || sy > scene.height - dp(72f)) {
            dockDragOverlay.cancelBack()
            return
        }
        var window = byId(item.id)
        if (item.id >= 0 && (dockCard(window) == null || !window!!.available)) {
            dockDragOverlay.cancelBack()
            return
        }
        val inRail = if (style.railRight) sx > scene.width - railWidth() else sx < railWidth()
        var destination = if (inRail) null else primary()
        var commitBounds = if (inRail) null else target(0)
        if (inRail) {
            for (candidate in windows) {
                if (candidate !== window && !candidate.closing && !slots.primaryCard(candidate.id)) {
                    val bounds = target(slots.slotOf(candidate.id))
                    if (sy >= bounds.top && sy <= bounds.bottom) {
                        destination = candidate
                        commitBounds = bounds
                        break
                    }
                }
            }
        }
        val valid = if (inRail) {
            destination != null ||
                (window != null && slots.primaryCard(window.id) && (slots.card(window.id)?.apps?.size ?: 0) > 1)
        } else {
            destination != null && (window == null || !slots.primaryCard(window.id))
        }
        if (!valid) {
            dockDragOverlay.cancelBack()
            return
        }
        val added = window == null
        if (added) {
            if (dockCatalog.get(item.component!!) { refreshDock() }.unavailable) {
                dockDragOverlay.cancelBack()
                return
            }
            window = addTarget(AppTarget(item.component))
            if (window == null) {
                dockDragOverlay.cancelBack()
                return
            }
        }
        dockDragOverlay.commitTo(commitBounds)
        val dragged = window
        val targetWindow = destination
        val apply = Runnable {
            if (ending || paused || dragged.removed || dragged.closing ||
                targetWindow != null && (targetWindow.removed || targetWindow.closing)
            ) {
                return@Runnable
            }
            if (inRail) {
                if (targetWindow == null) slots.detach(dragged.id) else slots.moveMember(dragged.id, targetWindow.id)
            } else if (targetWindow != null && slots.primaryCard(targetWindow.id) &&
                !slots.primaryCard(dragged.id)
            ) {
                slots.moveMember(dragged.id, targetWindow.id)
            }
            if (added) pendingSelection = dragged.id
            groupChanged()
        }
        resumeRailCard(dragged, {
            if (targetWindow != null && slots.card(targetWindow.id) !== slots.card(dragged.id)) {
                resumeRailCard(targetWindow, apply, null)
            } else {
                apply.run()
            }
        }, null)
    }

    private fun handleDockDrag(event: android.view.DragEvent): Boolean {
        val local = event.localState
        if (local !is StageDock.Drag || ending) return false
        val window = byId(local.id)
        if (parallelMode()) return handleParallelDockDrag(event, local, window)
        val action = event.action
        if (action == android.view.DragEvent.ACTION_DRAG_ENDED) {
            dockDragging = false
            updateDockHold()
            return true
        }
        if (paused || !dockShown || !presentation.showsDock()) return false
        if (action == android.view.DragEvent.ACTION_DRAG_STARTED) {
            dockDragging = true
            updateDockHold()
            return true
        }
        if (!dockDragging) return false
        if (action != android.view.DragEvent.ACTION_DROP) return true
        if (event.y > scene.height - dp(72f)) return false
        var window2 = window
        if (local.id >= 0 && (dockCard(window2) == null || !window2!!.available)) return false
        val added = window2 == null
        if (added) {
            if (dockCatalog.get(local.component!!) { refreshDock() }.unavailable) return false
            window2 = addTarget(AppTarget(local.component))
            if (window2 == null) return false
        }
        val dragged = window2
        val inRail = if (style.railRight) event.x > scene.width - railWidth() else event.x < railWidth()
        var destination = if (inRail) null else primary()
        if (inRail) {
            for (candidate in windows) {
                if (candidate !== dragged && !candidate.closing && !slots.primaryCard(candidate.id)) {
                    val bounds = target(slots.slotOf(candidate.id))
                    if (event.y >= bounds.top && event.y <= bounds.bottom) {
                        destination = candidate
                        break
                    }
                }
            }
        }
        val targetWindow = destination
        val apply = Runnable {
            if (ending || paused || dragged.removed || dragged.closing ||
                targetWindow != null && (targetWindow.removed || targetWindow.closing)
            ) {
                return@Runnable
            }
            if (inRail) {
                if (targetWindow == null) slots.detach(dragged.id) else slots.moveMember(dragged.id, targetWindow.id)
            } else if (targetWindow != null && slots.primaryCard(targetWindow.id) &&
                !slots.primaryCard(dragged.id)
            ) {
                slots.moveMember(dragged.id, targetWindow.id)
            }
            if (added) pendingSelection = dragged.id
            groupChanged()
        }
        resumeRailCard(dragged, {
            if (targetWindow != null && slots.card(targetWindow.id) !== slots.card(dragged.id)) {
                resumeRailCard(targetWindow, apply, null)
            } else {
                apply.run()
            }
        }, null)
        return true
    }

    private fun handleParallelDockDrag(
        event: android.view.DragEvent,
        drag: StageDock.Drag,
        sourceWindow: AppWindow?,
    ): Boolean {
        var source = sourceWindow
        when (event.action) {
            android.view.DragEvent.ACTION_DRAG_STARTED -> {
                dockDragging = true
                parallelDropSourceId = if (source == null) drag.component else slots.card(source.id)?.id
                parallelDropDebug = "START source=$parallelDropSourceId size=${parallelTiles.size()}"
                getSharedPreferences("workspace", MODE_PRIVATE).edit()
                    .putString("parallel_drop_debug", parallelDropDebug).apply()
                return true
            }
            android.view.DragEvent.ACTION_DRAG_LOCATION -> {
                markParallelDragTravel(event, drag)
                val locationTarget = parallelDropCardAt(event.x, event.y)
                parallelDropDebug = "LOC x=${event.x} y=${event.y} source=$parallelDropSourceId " +
                    "size=${parallelTiles.size()} target=$locationTarget"
                setParallelDropTarget(locationTarget)
                return true
            }
            android.view.DragEvent.ACTION_DRAG_EXITED -> {
                drag.moved = true
                parallelDropDebug = "EXIT source=$parallelDropSourceId"
                setParallelDropTarget(null)
                return true
            }
            android.view.DragEvent.ACTION_DROP -> {
                markParallelDragTravel(event, drag)
                val destination = parallelDropCardAt(event.x, event.y)
                parallelDropDebug = "DROP x=${event.x} y=${event.y} source=$parallelDropSourceId " +
                    "size=${parallelTiles.size()} target=$destination"
                if (destination == null) return false
                val added = source == null
                if (added) source = addTarget(AppTarget(drag.component!!))
                val current = source ?: return false
                val card = slots.card(current.id) ?: return false
                if (card.id == destination) return false
                setParallelControlsVisible(false)
                requestParallelSelection(current, destination, true, added)
                return true
            }
            android.view.DragEvent.ACTION_DRAG_ENDED -> {
                dockDragging = false
                activeDockDragItem = null
                dock.setDragHidden(false)
                dockDragOverlay.clearImmediate()
                getSharedPreferences("workspace", MODE_PRIVATE).edit()
                    .putString("parallel_drop_debug", "$parallelDropDebug END result=${event.result}").apply()
                syncParallelEdgeGesture()
                parallelDropSourceId = null
                setParallelDropTarget(null)
                if (!drag.moved && !event.result) {
                    setParallelControlsVisible(false)
                    if (source != null) windowActions(source) else localLauncherActions(drag.component)
                }
                return true
            }
        }
        return true
    }

    private fun localLauncherActions(component: String?) {
        if (component != null) launcherActions(component)
    }

    private fun markParallelDragTravel(event: android.view.DragEvent, drag: StageDock.Drag) {
        if (drag.moved) return
        scene.getLocationOnScreen(controlLocation)
        val screenX = controlLocation[0] + event.x
        val screenY = controlLocation[1] + event.y
        if (!hitsControl(dock, screenX, screenY)) drag.moved = true
    }

    private fun parallelDropCardAt(x: Float, y: Float): String? {
        if (lastFrameNanos != 0L || resizing) return null
        scene.getLocationOnScreen(controlLocation)
        val screenX = controlLocation[0] + x
        val screenY = controlLocation[1] + y
        if ((!dock.isDragHidden() && hitsControl(dock, screenX, screenY)) ||
            hitsControl(parallelTools, screenX, screenY)
        ) {
            return null
        }
        val source = parallelDropSourceId
        if (source != null && parallelTiles.indexOf(source) < 0 &&
            parallelTiles.size() < ParallelSession.MAX_VISIBLE
        ) {
            val edge = ParallelEdgeDrop.at(x, y, scene.width, scene.height, resources.displayMetrics.density)
            if (edge != null) {
                return ParallelSession.insertionTarget(
                    ParallelEdgeDrop.slot(
                        edge, x, y, scene.width, scene.height,
                        parallelTiles.size() + 1, presentation.parallelPairAxis(),
                    ),
                )
            }
        }
        val add = parallelDropAddBounds()
        if (add != null && x >= add.left && x < add.right && y >= add.top && y < add.bottom) {
            return ParallelSession.ADD_NEW
        }
        val geometry = parallelLayout(false)
        for (w in windows) {
            val card = slots.card(w.id) ?: continue
            val index = parallelTiles.indexOf(card.id)
            if (index < 0 || w.closing) continue
            val tile = geometry.tile(index)
            if (x >= tile.left && x < tile.right && y >= tile.top && y < tile.bottom) return card.id
        }
        return null
    }

    private fun parallelDropAddBounds(): StageLayout.Bounds? {
        if (parallelDropSourceId == null || parallelTiles.size() >= ParallelSession.MAX_VISIBLE ||
            scene.width == 0
        ) {
            return null
        }
        val width = dp(150f).toFloat()
        val height = dp(44f).toFloat()
        val bottom = max(height, (scene.height - dock.height - dp(12f)).toFloat())
        val center = scene.width / 2f
        return StageLayout.Bounds(center - width / 2, bottom - height, center + width / 2, bottom)
    }

    private fun parallelDropLabelFor(cardId: String?): String? {
        if (cardId == null || cardId == parallelDropSourceId) return null
        if (ParallelSession.isInsertionTarget(cardId)) return "边缘分屏"
        if (ParallelSession.ADD_NEW == cardId) return "添加新格"
        if (parallelTiles.indexOf(parallelDropSourceId ?: "") >= 0) return "交换位置"
        for (w in windows) if (slots.card(w.id)?.id == cardId) return "替换 " + cardName(w)
        return "替换"
    }

    private fun setParallelDropTarget(cardId: String?) {
        parallelDropTarget = cardId
        parallelDropLabel = parallelDropLabelFor(cardId)
        parallelInsertPreviewSlot = when {
            ParallelSession.isInsertionTarget(cardId) -> ParallelSession.insertionSlot(cardId)
            parallelSelection?.drop == true -> parallelInsertPreviewSlot
            else -> -1
        }
        applyParallelResizePreview()
    }

    private fun windowActions(w: AppWindow) {
        val dialog = WorkbenchDialog(this, w.name, "窗口操作", 320)
        dialog.row(WorkbenchIcon.Kind.APPS, "切换到窗口", null, false, false) { select(w) }
        dialog.row(WorkbenchIcon.Kind.PLUS, "新建此应用窗口", null, false, false) { newInstance(w) }
        val pinned = pinnedInDock(w.component)
        dialog.row(
            WorkbenchIcon.Kind.COLLECTION, if (pinned) "取消 Dock 固定" else "固定到 Dock", null, false, false,
        ) { pinApp(w.component, !pinned) }
        if ((slots.card(w.id)?.apps?.size ?: 0) > 1) {
            dialog.row(WorkbenchIcon.Kind.SPLIT, "移出分组，保留窗口", null, false, false) {
                slots.detach(w.id)
                groupChanged()
            }
        }
        if (parallelMode() && parallelTiles.size() == 2 && parallelTile(w) >= 0) {
            dialog.row(WorkbenchIcon.Kind.SPLIT, "双窗排列", null, true, false) { showParallelPairLayout() }
        }
        dialog.row(WorkbenchIcon.Kind.CLOSE, "关闭此窗口", "仅移出这个应用，其他窗口保留", false, true) {
            remove(w)
        }
        showWorkbenchDialog(dialog)
    }

    private fun loadParallelLayoutPrefs() {
        val prefs = getSharedPreferences("parallel_layout_prefs", MODE_PRIVATE)
        for (count in 2..4) {
            val saved = ParallelLayout.Preset.byName(prefs.getString("layout_$count", null), count)
            if (saved != null) presentation.restoreParallelPreset(count, saved)
        }
    }

    private fun showParallelPairLayout() {
        showParallelLayoutPicker(if (parallelMode() && dock.isShown) dock.parallelLayoutAnchor() else null)
    }

    private fun showParallelLayoutPicker(anchor: View?) {
        val count = parallelTiles.size()
        if (!parallelMode() || count < 2 || count > 4) return
        val current = parallelLayout(false).preset()
        ParallelLayoutPicker.show(this, anchor, count, current, { showWorkbenchDialog(it) }, { preset ->
            if (!parallelMode() || parallelTiles.size() != count) return@show
            getSharedPreferences("parallel_layout_prefs", MODE_PRIVATE).edit()
                .putString("layout_$count", preset.name).apply()
            if (count == 2) {
                presentation.setParallelPairAxis(
                    if (preset == ParallelLayout.Preset.PAIR_TOP_BOTTOM) {
                        ParallelLayout.PAIR_STACKED
                    } else {
                        ParallelLayout.PAIR_SIDE_BY_SIDE
                    },
                )
            }
            if (!presentation.setParallelPreset(count, preset)) return@show
            setParallelControlsVisible(false)
            liveReflow = true
            layoutDirty = true
            relayout(true)
        })
    }

    private fun newInstance(w: AppWindow) {
        try {
            val info = AppLaunchEntries.find(packageManager, ComponentName.unflattenFromString(w.component))
            if (info == null) {
                notice("暂时无法新建窗口")
                return
            }
            if (!InstancePolicy.supports(info.launchMode)) {
                notice("此应用限制单一任务，无法新建独立窗口")
                return
            }
            addTarget(AppTarget(java.util.UUID.randomUUID().toString(), w.component))
        } catch (error: Exception) {
            notice("暂时无法新建窗口")
        }
    }

    private fun toggleFreeform() {
        val w = primary() ?: return
        val card = slots.card(w.id) ?: return
        if (card.apps.size < 2) return
        slots.freeform(w.id, !card.effectiveFreeform())
        groupChanged()
    }

    private fun arrangementPanel() {
        val current = primary() ?: return
        val card = slots.card(current.id) ?: return
        if (card.apps.size < 2) return
        showWorkbenchDialog(
            WindowArrangementPanel.create(this, card.effectiveFreeform(), object : WindowArrangementPanel.Actions {
                override fun split() = editGroup()
                override fun freeform() = toggleFreeform()
                override fun tile() = arrangeGroup(false)
                override fun cascade() = arrangeGroup(true)
            }),
        )
    }

    private fun arrangeGroup(cascade: Boolean) {
        val current = primary() ?: return
        val members = cardMembers(current)
        if (members.size < 2) return
        if (members.size > 36 && !cascade) {
            notice("请先将此组拆分后平铺")
            return
        }
        slots.freeform(current.id, true)
        for (i in members.indices) {
            slots.place(
                members[i].id,
                if (cascade) {
                    WindowPlacement.initial(i, members.size)
                } else {
                    cn.paperfly.workbench.model.WindowArrangements.tile(
                        i, members.size, scene.width > scene.height,
                    )
                },
            )
        }
        groupChanged()
    }

    private fun loadAppIcon(info: ActivityInfo): Drawable? = try {
        info.loadIcon(packageManager)
    } catch (unavailable: RuntimeException) {
        null
    }

    private fun packageChanged(packageName: String) {
        if (ending) return
        dockCatalog.invalidate()
        loadDockRecents()
        refreshDock()
        val packages = packageManager
        for (w in ArrayList(windows)) {
            if (w.packageName != packageName) continue
            val generation = ++w.metadataGeneration
            icons.execute {
                val info = AppLaunchEntries.find(packages, ComponentName.unflattenFromString(w.component))
                val readyToRetry = info != null
                val label = if (readyToRetry) {
                    AppLaunchEntries.label(packages, info!!)
                } else {
                    packageName + " · 暂不可用"
                }
                val title = label + if (w.additionalInstance) " · 新窗口" else ""
                val loadedIcon = if (readyToRetry) loadAppIcon(info!!) else null
                main.post {
                    if (ending || w.removed || generation != w.metadataGeneration) return@post
                    w.available = readyToRetry
                    w.name = title
                    w.chrome.name(title)
                    w.cover.name(title)
                    w.contentDescription = "应用窗口：$title"
                    namingDefinition = null
                    if (loadedIcon != null) {
                        w.badge.icon.setImageDrawable(loadedIcon)
                        w.cover.icon(loadedIcon)
                    }
                    if (!readyToRetry) {
                        w.cancelTouch()
                        w.load?.let { loads.cancel(it, SystemClock.uptimeMillis()) }
                        w.failed = true
                        w.ready = false
                        w.cover.showStatus("应用暂不可用 · 配置已保留")
                    } else if (w.failed) {
                        retryWindow(w)
                    }
                    updateTitle()
                    refreshDock()
                    arrange(false)
                }
            }
        }
    }

    private fun retryWindow(w: AppWindow) {
        if (ending || w.removed || w.activeSurface == null || w.retrying || !w.available) return
        val remote = service
        if (w.failed && w.display >= 0 && remote != null) {
            w.retrying = true
            val display = w.display
            worker.execute {
                var closed = false
                try {
                    closed = "会话已结束" != remote.closeLiveWindow(display, session)
                } catch (ignored: Exception) {
                }
                val completed = closed
                main.post {
                    w.retrying = false
                    if (ending || w.removed) return@post
                    if (!completed) {
                        w.cover.showStatus("连接中断 · 点按重试")
                        return@post
                    }
                    w.display = -1
                    w.requested = false
                    w.frames = 0
                    if (w.canvasCommits.interactionDeferred()) {
                        // This is a fresh producer. Open it at the current layout instead of
                        // applying a frame condition that belonged to the released display.
                        w.canvasRevision++
                        w.canvasCommits.clear()
                        w.requestedCanvas = null
                        w.cover.showStatus("正在接续")
                        resizeSurface(w, false, presentation.workspaceFullscreen())
                        finishSplitPreview()
                    }
                    enqueueRetry(w)
                }
            }
        } else {
            enqueueRetry(w)
        }
    }

    private fun enqueueRetry(w: AppWindow) {
        if (w.activeSurface == null || ending || w.removed || !w.available) return
        w.load?.let { loads.cancel(it, SystemClock.uptimeMillis()) }
        w.failed = false
        val request = LoadRequest(w, w.activeSurface!!)
        w.load = request
        loads.add(request)
        loads.prioritize(request)
        scheduleLoads()
    }

    private fun dragWindow(w: AppWindow, e: MotionEvent, resize: Boolean) {
        val action = e.actionMasked
        if (ending || resizing || !slots.primaryCard(w.id)) return
        val card = slots.card(w.id) ?: return
        if (action == MotionEvent.ACTION_DOWN) {
            if (!card.effectiveFreeform()) return
            select(w)
            w.cancelTouch()
            movingWindow = w
            dragOriginal = card.placements[w.windowId]
            dragX = e.rawX
            dragY = e.rawY
            return
        }
        if (movingWindow !== w) return
        val original = dragOriginal ?: return
        if (action == MotionEvent.ACTION_MOVE) {
            val area = target(0)
            val dx = (e.rawX - dragX) / area.width()
            val dy = (e.rawY - dragY) / area.height()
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
            movingWindow = null
            dragOriginal = null
            if (resize || layoutDirty) {
                layoutDirty = true
                relayout(true)
            }
            arrange(true)
            changed()
            focusCurrent()
        }
    }

    private fun cycleWindow(reverse: Boolean) {
        if (windows.isEmpty()) return
        val index = max(0, windows.indexOf(inputTarget()))
        val next = (index + (if (reverse) -1 else 1) + windows.size) % windows.size
        select(windows[next]) { arrange(true) }
    }

    private fun showShortcuts() {
        ShortcutsPanel.show(this, touchGesturesEnabled, { touchGesturesEnabled = !touchGesturesEnabled }, {
            showWorkbenchDialog(it)
        })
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

    private fun genericMotion(w: AppWindow, e: MotionEvent): Boolean {
        if (ending || !w.ready || w.removed || w.closing || w.inputResize != null ||
            w.fullscreenPreview != null || stageSurfaceBlocksInput(w) || railNeedsResume(w)
        ) {
            return false
        }
        val remote = service ?: return false
        if (if (parallelMode()) parallelTile(w) < 0 else !slots.primaryCard(w.id)) return false
        return try {
            remote.liveTouch(w.display, e, session)
            true
        } catch (error: Exception) {
            false
        }
    }

    private fun configurationFailed(message: String) {
        if (ending || isFinishing || isDestroyed) return
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        leave()
    }

    private fun saveFailed(message: String) {
        lastQueuedDraft = null
        if (ending || isFinishing || isDestroyed || saveErrorShown) return
        saveErrorShown = true
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun dp(n: Float): Int = (n * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val INTERACTION_FRAME_GRACE_MS = 1200L
        private const val PORTRAIT_PROBE_INTERVAL_MS = 1000L
        private const val LEGACY_FULLSCREEN_SETTLE_MS = 240L
        private const val LEGACY_FULLSCREEN_REVERSE_SETTLE_MS = 720L
        private const val LEGACY_FULLSCREEN_PREVIEW_GRACE_MS = 360L

        @JvmStatic
        private var active = WeakReference<StageActivity>(null)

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
