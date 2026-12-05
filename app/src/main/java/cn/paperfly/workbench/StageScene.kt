package cn.paperfly.workbench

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

/** Reuses the scene's display lists to frost the small region beneath an open Dock folder. */
internal class StageScene(context: Context) : FrameLayout(context) {
    private var backdrop: FolderBackdrop? = null
    private var recordingBackdrop = false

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

    override fun dispatchDraw(canvas: Canvas) {
        val region = backdrop
        if (region != null && region.overlay != null && canvas.isHardwareAccelerated) {
            recordFolderBackdrop(region)
        }
        super.dispatchDraw(canvas)
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (recordingBackdrop && child === backdrop?.overlay) return false
        return super.drawChild(canvas, child, drawingTime)
    }

    @TargetApi(Build.VERSION_CODES.S)
    private fun recordFolderBackdrop(region: FolderBackdrop) {
        val recording: RecordingCanvas = region.node.beginRecording()
        recordingBackdrop = true
        try {
            // Keep the node origin fixed relative to the folder, including at scene edges.
            recording.translate((region.padding - region.left).toFloat(), (region.padding - region.top).toFloat())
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
            recordingBackdrop = false
            region.node.endRecording()
        }
    }

    override fun onDetachedFromWindow() {
        clearFolderBackdrop()
        super.onDetachedFromWindow()
    }

    @TargetApi(Build.VERSION_CODES.S)
    private class FolderBackdrop(radius: Int) {
        @JvmField val node = RenderNode("DockFolderBackdrop")
        @JvmField val padding: Int
        @JvmField var overlay: View? = null
        @JvmField var left = 0
        @JvmField var top = 0
        @JvmField var width = 0
        @JvmField var height = 0

        init {
            padding = 2 * radius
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

    private companion object {
        private const val BLUR_RADIUS_DP = 18
    }
}
