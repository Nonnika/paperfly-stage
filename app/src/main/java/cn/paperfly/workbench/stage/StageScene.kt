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
    private var dockBackdrop: DockBackdrop? = null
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
        val region = dockBackdrop ?: DockBackdrop(WorkbenchUi.dp(context, DOCK_BLUR_RADIUS_DP.toFloat())).also {
            dockBackdrop = it
        }
        region.dock = dock
        invalidate()
    }

    fun clearDockBackdrop() {
        val region = dockBackdrop ?: return
        region.dock = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            region.node.discardDisplayList()
        }
        invalidate()
    }

    fun hasDockBackdrop(canvas: Canvas): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val region = dockBackdrop ?: return false
        val dock = region.dock ?: return false
        return canvas.isHardwareAccelerated &&
            dock.visibility == VISIBLE &&
            dock.width > 0 &&
            dock.height > 0 &&
            region.node.hasDisplayList()
    }

    fun drawDockBackdrop(canvas: Canvas) {
        if (hasDockBackdrop(canvas)) canvas.drawRenderNode(dockBackdrop!!.node)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (canvas.isHardwareAccelerated && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dockRegion = dockBackdrop
            val dock = dockRegion?.dock
            if (dock != null && dock.visibility == VISIBLE && dock.alpha > 0.01f &&
                dock.width > 0 && dock.height > 0
            ) {
                val dockLeft = (dock.left + dock.translationX).roundToInt()
                val dockTop = (dock.top + dock.translationY).roundToInt()
                dockRegion.updateBounds(dockLeft, dockTop, dock.width, dock.height)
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
    private class DockBackdrop(radius: Int) {
        @JvmField val node = RenderNode("StageDockBackdrop")
        @JvmField val padding: Int = 2 * radius
        @JvmField var dock: View? = null
        private var width = 0
        private var height = 0

        init {
            node.setClipToBounds(true)
            node.setRenderEffect(
                RenderEffect.createBlurEffect(radius.toFloat(), radius.toFloat(), Shader.TileMode.CLAMP),
            )
        }

        fun updateBounds(left: Int, top: Int, width: Int, height: Int) {
            if (this.width == width && this.height == height) return
            this.width = width
            this.height = height
            node.setPosition(-padding, -padding, width + padding, height + padding)
        }
    }

    private companion object {
        private const val BLUR_RADIUS_DP = 18
        private const val DOCK_BLUR_RADIUS_DP = 24
    }
}
