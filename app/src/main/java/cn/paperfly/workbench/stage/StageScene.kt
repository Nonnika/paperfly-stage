package cn.paperfly.workbench.stage

import android.annotation.TargetApi
import android.content.Context
import android.graphics.Canvas
import android.graphics.RecordingCanvas
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import cn.paperfly.workbench.ui.WorkbenchUi
import kotlin.math.roundToInt

/** Reuses the scene's display lists to frost regions beneath the Dock and open Dock folders. */
internal class StageScene(context: Context) : FrameLayout(context) {
    private var backdrop: FolderBackdrop? = null
    private var dockBackdrop: BackdropRegion? = null
    private var toolbarBackdrop: BackdropRegion? = null
    private var recordingChildExclude: ((View) -> Boolean)? = null

    fun supportsFolderBackdrop(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isHardwareAccelerated

    @TargetApi(Build.VERSION_CODES.S)
    fun setFolderBackdrop(overlay: View, left: Int, top: Int, width: Int, height: Int) {
        if (!supportsFolderBackdrop() || width <= 0 || height <= 0) {
            clearFolderBackdrop()
            return
        }
        val region = backdrop ?: FolderBackdrop(WorkbenchUi.dp(context, BLUR_RADIUS_DP.toFloat())).also {
            backdrop = it
        }
        if (region.update(overlay, left, top, width, height)) invalidate()
    }

    fun clearFolderBackdrop() {
        val region = backdrop ?: return
        if (region.overlay == null) return
        region.overlay = null
        region.node.discardDisplayList()
        invalidate()
    }

    fun hasFolderBackdrop(canvas: Canvas): Boolean {
        val region = backdrop ?: return false
        return canvas.isHardwareAccelerated && region.overlay != null && region.node.hasDisplayList()
    }

    fun drawFolderBackdrop(canvas: Canvas) {
        if (hasFolderBackdrop(canvas)) canvas.drawRenderNode(backdrop!!.node)
    }

    fun setDockBackdrop(dock: View) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            clearDockBackdrop()
            return
        }
        val region = dockBackdrop ?: BackdropRegion(WorkbenchUi.dp(context, DOCK_BLUR_RADIUS_DP.toFloat())).also {
            dockBackdrop = it
        }
        region.overlay = dock
        invalidate()
    }

    fun clearDockBackdrop() {
        val region = dockBackdrop ?: return
        region.overlay = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            region.node.discardDisplayList()
        }
        invalidate()
    }

    fun hasDockBackdrop(canvas: Canvas): Boolean = hasBackdrop(canvas, dockBackdrop)

    fun drawDockBackdrop(canvas: Canvas) {
        if (hasDockBackdrop(canvas)) canvas.drawRenderNode(dockBackdrop!!.node)
    }

    /**
     * Registers the rail navigation pill as a Liquid Glass consumer.
     *
     * The pill lives in the chrome `ComposeView`, which is a sibling of the scene rather than a
     * child, so its rectangle cannot be derived from the scene tree. Compose reports the pill's
     * bounds in scene coordinates instead, and the scene re-records that crop without the chrome.
     */
    fun setToolbarBackdrop(overlay: View, left: Int, top: Int, width: Int, height: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || width <= 0 || height <= 0) {
            clearToolbarBackdrop()
            return
        }
        val region = toolbarBackdrop ?: BackdropRegion(WorkbenchUi.dp(context, DOCK_BLUR_RADIUS_DP.toFloat())).also {
            toolbarBackdrop = it
        }
        if (region.update(overlay, left, top, width, height)) invalidate()
    }

    fun clearToolbarBackdrop() {
        val region = toolbarBackdrop ?: return
        if (region.overlay == null) return
        region.overlay = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            region.node.discardDisplayList()
        }
        invalidate()
    }

    fun hasToolbarBackdrop(canvas: Canvas): Boolean = hasBackdrop(canvas, toolbarBackdrop)

    fun drawToolbarBackdrop(canvas: Canvas) {
        if (hasToolbarBackdrop(canvas)) canvas.drawRenderNode(toolbarBackdrop!!.node)
    }

    private fun isRegionVisible(region: BackdropRegion?): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val overlay = region?.overlay ?: return false
        return overlay.visibility == VISIBLE && overlay.width > 0 && overlay.height > 0
    }

    private fun hasBackdrop(canvas: Canvas, region: BackdropRegion?): Boolean =
        canvas.isHardwareAccelerated && isRegionVisible(region) && region!!.node.hasDisplayList()

    override fun dispatchDraw(canvas: Canvas) {
        if (canvas.isHardwareAccelerated && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dockRegion = dockBackdrop
            val dock = dockRegion?.overlay
            if (dock != null && dock.visibility == VISIBLE && dock.alpha > 0.01f &&
                dock.width > 0 && dock.height > 0
            ) {
                val dockLeft = (dock.left + dock.translationX).roundToInt()
                val dockTop = (dock.top + dock.translationY).roundToInt()
                dockRegion.update(dock, dockLeft, dockTop, dock.width, dock.height)
                recordBackdrop(
                    node = dockRegion.node,
                    padding = dockRegion.padding,
                    regionLeft = dockLeft,
                    regionTop = dockTop,
                ) { child ->
                    child === dock ||
                        child === backdrop?.overlay ||
                        child.translationZ >= dock.translationZ
                }
            }
            // The pill's crop skips the Dock and the folder overlay: both draw above the cards
            // and would otherwise be sampled into the glass along with them.
            val toolbarRegion = toolbarBackdrop
            if (isRegionVisible(toolbarRegion)) {
                val dockZ = dock?.translationZ ?: Float.POSITIVE_INFINITY
                recordBackdrop(
                    node = toolbarRegion!!.node,
                    padding = toolbarRegion.padding,
                    regionLeft = toolbarRegion.left,
                    regionTop = toolbarRegion.top,
                ) { child ->
                    child === dock ||
                        child === backdrop?.overlay ||
                        child.translationZ >= dockZ
                }
            }
            val folderRegion = backdrop
            val overlay = folderRegion?.overlay
            if (folderRegion != null && overlay != null) {
                recordBackdrop(
                    node = folderRegion.node,
                    padding = folderRegion.padding,
                    regionLeft = folderRegion.left,
                    regionTop = folderRegion.top,
                ) { child -> child === overlay }
            }
        }
        super.dispatchDraw(canvas)
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        val exclude = recordingChildExclude
        if (exclude != null && exclude(child)) return false
        return super.drawChild(canvas, child, drawingTime)
    }

    @TargetApi(Build.VERSION_CODES.S)
    private fun recordBackdrop(
        node: RenderNode,
        padding: Int,
        regionLeft: Int,
        regionTop: Int,
        exclude: (View) -> Boolean,
    ) {
        val recording: RecordingCanvas = node.beginRecording()
        recordingChildExclude = exclude
        try {
            recording.translate((padding - regionLeft).toFloat(), (padding - regionTop).toFloat())
            val host = parent
            if (host is InsetBackdropHost) {
                val background: Drawable? = host.background
                if (background != null) {
                    val restore = recording.save()
                    recording.translate(-left.toFloat(), -top.toFloat())
                    background.draw(recording)
                    recording.restoreToCount(restore)
                }
            }
            super.dispatchDraw(recording)
        } finally {
            recordingChildExclude = null
            node.endRecording()
        }
    }

    override fun onDetachedFromWindow() {
        clearFolderBackdrop()
        clearDockBackdrop()
        clearToolbarBackdrop()
        super.onDetachedFromWindow()
    }

    @TargetApi(Build.VERSION_CODES.S)
    private class FolderBackdrop(radius: Int) {
        @JvmField val node = RenderNode("DockFolderBackdrop")
        @JvmField val padding: Int = 2 * radius
        @JvmField var overlay: View? = null
        @JvmField var left = 0
        @JvmField var top = 0
        @JvmField var width = 0
        @JvmField var height = 0

        init {
            node.setClipToBounds(true)
            node.setRenderEffect(
                RenderEffect.createBlurEffect(radius.toFloat(), radius.toFloat(), Shader.TileMode.CLAMP),
            )
        }

        fun update(overlay: View, left: Int, top: Int, width: Int, height: Int): Boolean {
            if (this.overlay === overlay && this.left == left && this.top == top &&
                this.width == width && this.height == height
            ) {
                return false
            }
            this.overlay = overlay
            this.left = left
            this.top = top
            this.width = width
            this.height = height
            node.setPosition(-padding, -padding, width + padding, height + padding)
            return true
        }
    }

    @TargetApi(Build.VERSION_CODES.S)
    private class BackdropRegion(radius: Int) {
        @JvmField val node = RenderNode("StageBackdropRegion")
        @JvmField val padding: Int = 2 * radius
        @JvmField var overlay: View? = null
        @JvmField var left = 0
        @JvmField var top = 0
        @JvmField var width = 0
        @JvmField var height = 0

        init {
            // Keep the recorded scene crisp so Compose Liquid Glass performs blur and refraction.
            node.setClipToBounds(true)
        }

        fun update(overlay: View, left: Int, top: Int, width: Int, height: Int): Boolean {
            if (this.overlay === overlay && this.left == left && this.top == top &&
                this.width == width && this.height == height
            ) {
                return false
            }
            this.overlay = overlay
            this.left = left
            this.top = top
            this.width = width
            this.height = height
            node.setPosition(-padding, -padding, width + padding, height + padding)
            return true
        }
    }

    private companion object {
        private const val BLUR_RADIUS_DP = 18
        private const val DOCK_BLUR_RADIUS_DP = 32
    }
}
