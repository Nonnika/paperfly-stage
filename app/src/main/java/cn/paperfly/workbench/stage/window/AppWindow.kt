package cn.paperfly.workbench.stage.window

import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import cn.paperfly.workbench.R
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceLibrary.PortraitChoice
import cn.paperfly.workbench.stage.CanvasCommitQueue
import cn.paperfly.workbench.stage.CanvasSize
import cn.paperfly.workbench.stage.ParallelLayout
import cn.paperfly.workbench.stage.PortraitCompatibility
import cn.paperfly.workbench.stage.RailActivityPolicy
import cn.paperfly.workbench.stage.RailAppBadge
import cn.paperfly.workbench.stage.RailFramePreview
import cn.paperfly.workbench.stage.StageCardPose
import cn.paperfly.workbench.stage.StageLoadingView
import cn.paperfly.workbench.stage.StageMotion
import cn.paperfly.workbench.stage.WindowChrome
import cn.paperfly.workbench.ui.SpecularRimDrawable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One live application window drawn inside the stage scene.
 *
 * A card owns the [TextureView] the helper process renders into, the loading cover, the corner
 * badge and the window chrome. Everything the stage decides (where the card goes, which one is
 * focused, whether it is paused) is pushed in through [AppWindowHost]; the card itself only
 * forwards raw input back to the host. Keeping that contract explicit is why this class has a
 * host instead of reaching into the Activity.
 */
internal class AppWindow(
    private val host: AppWindowHost,
    @JvmField val id: Int,
    target: AppTarget,
    windowName: String,
) : FrameLayout(host.context), TextureView.SurfaceTextureListener {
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

    /** Logical canvas size the helper renders at; may differ from the on-screen card size. */
    @JvmField var canvasWidth = host.logicalWidth()
    @JvmField var canvasHeight = host.logicalHeight()
    @JvmField var canvasDensity = host.density()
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

    /** Animated pose (in canvas pixels) of this card inside the scene. */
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

    private var outlineWidth = -1
    private var outlineHeight = -1
    private var outlineRadius = Float.NaN
    private val clipRect = Rect()
    private var hasClipBounds = false
    @JvmField val specularRim = SpecularRimDrawable(host.densityPx().toFloat(), host.dp(18f).toFloat())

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
        portraitChoice = host.portraitChoice(packageName)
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
                    val radius = host.defaultCornerRadiusDp(id)
                    radius / max(.1f, scaleX)
                }
                o.setRoundRect(0, 0, canvasWidth, canvasHeight, corner)
                o.alpha = 0f
            }
        }
        texture = TextureView(context)
        texture.isOpaque = true
        texture.surfaceTextureListener = this
        addView(texture, FrameLayout.LayoutParams(-1, -1))
        cover = StageLoadingView(context, name)
        addView(cover, FrameLayout.LayoutParams(-1, -1))
        badge = RailAppBadge(context)
        badge.describe(name, 1)
        badge.setOnClickListener { host.onCardSelected(this) }
        badge.setOnTouchListener { _, e -> host.onBadgeTouch(this, e) }
        chrome = WindowChrome(context, name, object : WindowChrome.Actions {
            override fun focus() = host.onCardSelected(this@AppWindow)
            override fun close() = host.onCardCloseRequested(this@AppWindow)
            override fun drag(event: MotionEvent, resize: Boolean) = host.onWindowDrag(this@AppWindow, event, resize)
        })
        chrome.visibility = View.GONE
        setOnGenericMotionListener { _, e -> host.onGenericMotion(this, e) }
        setOnHoverListener { _, e -> host.onGenericMotion(this, e) }
        contentDescription = context.getString(R.string.stage_app_window, name)
        setOnClickListener { host.onCardSelected(this) }
        setOnTouchListener { _, event -> host.onCardTouch(this, event) }
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        host.onSurfaceReady(this, st)
    }

    fun showFrame() {
        if (ready && frames > 0 && !host.isCanvasResizing() && requestedCanvas == null && !host.isSurfaceFailed(display)) {
            cover.reveal()
        }
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
        if (st !== activeSurface) return
        host.onSurfaceFrame(this, st)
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
        if (!host.railStaysActive(id) && !host.isPrimaryCard(id)) {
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
        if (after <= 0 || railPreviewHeldForResize || requestedCanvas != null || surface.timestamp < after) return
        post {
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
                val preview = ImageView(context)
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
        if (requestedCanvas != update.size && fullscreenPreviewAfter > 0 && surface.timestamp >= fullscreenPreviewAfter) {
            postClearFullscreenPreview()
        }
    }

    fun postClearFullscreenPreview() {
        val update = fullscreenPreviewUpdate ?: return
        fullscreenPreviewAfter = 0
        // TextureView delivers its frame callback while its parent is drawing its children.
        post { if (fullscreenPreviewUpdate === update) clearFullscreenPreview() }
    }

    fun clearFullscreenPreview() {
        val preview = fullscreenPreview ?: return
        removeView(preview)
        preview.setImageDrawable(null)
        fullscreenPreview = null
        fullscreenPreviewUpdate = null
        if (!host.isEnding() && !removed) host.onFullscreenPreviewCleared()
    }

    fun commitCanvasFrame() {
        val surface = activeSurface ?: return
        if (frames == 0 || removed || host.isEnding() || host.isWaitingForFullscreenLayout()) return
        val size = canvasCommits.ready(surface.timestamp) ?: return
        cancelTouch()
        layoutCanvas(size)
        if (requestedCanvas === size) requestedCanvas = null
        if (inputResize?.fullscreenFrame == true && inputResize!!.size === size) inputResize = null
        // Retarget from the current pane as matching pixels and canvas dimensions arrive.
        val dragging = host.isDividerDragging()
        host.arrange(!dragging && !host.isPausedOrStopped())
        if (!dragging) host.applyFrame()
        showFrame()
        host.onSplitPreviewFinished()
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
            load?.let { host.cancelLoad(it) }
            activeSurface = null
            postClearFullscreenPreview()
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
        texture = TextureView(context)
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
            host.forwardTouch(this, cancel)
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

/** The stage decisions [AppWindow] needs. Implemented by the stage screen; never by the card. */
internal interface AppWindowHost {
    val context: android.content.Context
    fun logicalWidth(): Int
    fun logicalHeight(): Int
    fun density(): Int
    fun densityPx(): Float
    fun dp(value: Float): Int
    fun portraitChoice(packageName: String): PortraitChoice?
    fun defaultCornerRadiusDp(windowId: Int): Float
    fun isPrimaryCard(windowId: Int): Boolean
    fun railStaysActive(windowId: Int): Boolean
    fun isCanvasResizing(): Boolean
    fun isSurfaceFailed(display: Int): Boolean
    fun isEnding(): Boolean
    fun isPausedOrStopped(): Boolean
    fun isWaitingForFullscreenLayout(): Boolean
    fun isDividerDragging(): Boolean
    fun onCardSelected(window: AppWindow)
    fun onCardCloseRequested(window: AppWindow)
    fun onBadgeTouch(window: AppWindow, event: MotionEvent): Boolean
    fun onCardTouch(window: AppWindow, event: MotionEvent): Boolean
    fun onWindowDrag(window: AppWindow, event: MotionEvent, resize: Boolean)
    fun onGenericMotion(window: AppWindow, event: MotionEvent): Boolean
    fun onSurfaceReady(window: AppWindow, surface: SurfaceTexture)
    fun onSurfaceFrame(window: AppWindow, surface: SurfaceTexture)
    fun cancelLoad(request: LoadRequest)
    fun forwardTouch(window: AppWindow, event: MotionEvent)
    fun arrange(animate: Boolean)
    fun applyFrame()
    fun onSplitPreviewFinished()
    fun onFullscreenPreviewCleared()
}
