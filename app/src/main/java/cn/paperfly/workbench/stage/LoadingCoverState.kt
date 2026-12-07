package cn.paperfly.workbench.stage

import androidx.compose.runtime.mutableStateOf

/**
 * Presentation of a window's loading cover: app identity, a status line, and a shimmer until the
 * live surface's first frame arrives, then a spatial fade reveals it.
 *
 * The old `StageLoadingView` drew with a Canvas and ran its own Choreographer shimmer. Compose
 * owns the shimmer and the reveal animation now; the stage only publishes state.
 */
internal class LoadingCoverState(name: String) {
    var appName = mutableStateOf(name)
        private set
    var status = mutableStateOf("")
        private set
    var iconVersion = mutableStateOf(0)
        private set
    var visible = mutableStateOf(true)
        private set

    /** Incremented to restart the shimmer from the beginning (each showStatus). */
    var generation = mutableStateOf(0)
        private set

    fun setIcon() {
        iconVersion.value++
    }

    /** The app icon drawn in the well; read by the Compose cover via the owning window. */
    var iconDrawable: android.graphics.drawable.Drawable? = null
        private set

    fun icon(drawable: android.graphics.drawable.Drawable) {
        iconDrawable = drawable
        iconVersion.value++
    }

    fun name(value: String) {
        appName.value = value
    }

    fun showStatus(value: String) {
        status.value = value
        visible.value = true
        generation.value++
    }

    fun reveal() {
        if (!visible.value) return
        visible.value = false
    }
}
