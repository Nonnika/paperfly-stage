package cn.paperfly.workbench

import android.view.View

/** View transforms only; does not explicitly allocate bitmaps, layers, Surfaces or displays. */
internal class StageCardPose {
    private val pose = StageLayout.CardPose()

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
        view.pivotX = 0f
        view.pivotY = 0f
        view.rotationY = 0f
        view.translationX = x
        view.translationY = y
        view.scaleX = width / canvasWidth
        view.scaleY = height / canvasHeight
    }

    fun apply(view: View, x: Float, y: Float, scale: Float, canvasWidth: Int, yaw: Float, horizon: Float) {
        pose.set(x, y, scale, canvasWidth, yaw, horizon)
        apply(view)
    }

    private fun apply(view: View) {
        view.pivotX = pose.pivotX
        view.pivotY = pose.pivotY
        // View normalises by densityDpi; Android's 3D camera uses 72 coordinate units per inch.
        view.cameraDistance = pose.cameraDistance * view.resources.displayMetrics.densityDpi / 72f
        view.translationX = pose.translationX
        view.translationY = pose.translationY
        view.scaleX = pose.scale
        view.scaleY = pose.scaleY
        view.rotationY = pose.yaw
    }
}
