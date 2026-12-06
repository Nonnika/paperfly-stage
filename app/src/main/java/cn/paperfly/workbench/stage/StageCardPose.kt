package cn.paperfly.workbench.stage

import android.view.View

/** View transforms only; does not explicitly allocate bitmaps, layers, Surfaces or displays. */
internal class StageCardPose {
    private val pose = StageLayout.CardPose()
    private var appliedView: View? = null
    private var appliedCameraDistance = Float.NaN

    /** Displayed size is independent of the app buffer while a pane closes or resizes. */
    @JvmOverloads
    fun applyWindow(
        view: View,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        canvasWidth: Int,
        canvasHeight: Int,
        yaw: Float,
        horizon: Float,
        groupWidth: Float = width,
        groupPivotX: Float = if (yaw < 0) x + width else x,
    ) {
        pose.setShared(x, y, width / canvasWidth, height / canvasHeight, canvasWidth, yaw, horizon, groupWidth, groupPivotX)
        apply(view)
    }

    /** Live split preview changes both edges immediately without replacing the live texture. */
    fun applyBounds(view: View, x: Float, y: Float, width: Float, height: Float, canvasWidth: Int, canvasHeight: Int) {
        if (view.pivotX != 0f) view.pivotX = 0f
        if (view.pivotY != 0f) view.pivotY = 0f
        if (view.rotationY != 0f) view.rotationY = 0f
        if (view.translationX != x) view.translationX = x
        if (view.translationY != y) view.translationY = y
        val sx = width / canvasWidth
        val sy = height / canvasHeight
        if (view.scaleX != sx) view.scaleX = sx
        if (view.scaleY != sy) view.scaleY = sy
    }

    fun apply(view: View, x: Float, y: Float, scale: Float, canvasWidth: Int, yaw: Float, horizon: Float) {
        pose.set(x, y, scale, canvasWidth, yaw, horizon)
        apply(view)
    }

    private fun apply(view: View) {
        if (view.pivotX != pose.pivotX) view.pivotX = pose.pivotX
        if (view.pivotY != pose.pivotY) view.pivotY = pose.pivotY
        // View normalises by densityDpi; Android's 3D camera uses 72 coordinate units per inch.
        val nextCameraDistance = pose.cameraDistance * view.resources.displayMetrics.densityDpi / 72f
        if (appliedView !== view || appliedCameraDistance != nextCameraDistance) {
            appliedView = view
            appliedCameraDistance = nextCameraDistance
            view.cameraDistance = nextCameraDistance
        }
        if (view.translationX != pose.translationX) view.translationX = pose.translationX
        if (view.translationY != pose.translationY) view.translationY = pose.translationY
        if (view.scaleX != pose.scale) view.scaleX = pose.scale
        if (view.scaleY != pose.scaleY) view.scaleY = pose.scaleY
        if (view.rotationY != pose.yaw) view.rotationY = pose.yaw
    }
}
