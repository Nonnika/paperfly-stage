package cn.paperfly.workbench.stage

import android.content.Context
import android.graphics.Insets
import android.view.WindowInsets
import android.widget.FrameLayout

/** One edge-to-edge background; only the live scene is inset around visible system controls. */
internal class InsetBackdropHost(context: Context) : FrameLayout(context) {
    @JvmField
    val scene = StageScene(context)
    private var fullscreen = false
    private var avoidIme = false

    init {
        addView(scene, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        setOnApplyWindowInsetsListener { _, insets ->
            positionScene(insets)
            insets
        }
    }

    fun avoidIme() {
        avoidIme = true
        requestApplyInsets()
    }

    fun fullscreen(value: Boolean) {
        fullscreen = value
        rootWindowInsets?.let { positionScene(it) }
        requestApplyInsets()
    }

    private fun positionScene(insets: WindowInsets) {
        var safe = if (fullscreen) {
            Insets.NONE
        } else {
            insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
        }
        if (avoidIme) safe = Insets.max(safe, insets.getInsets(WindowInsets.Type.ime()))
        val layout = scene.layoutParams as LayoutParams
        if (layout.leftMargin == safe.left && layout.topMargin == safe.top &&
            layout.rightMargin == safe.right && layout.bottomMargin == safe.bottom
        ) {
            return
        }
        layout.setMargins(safe.left, safe.top, safe.right, safe.bottom)
        scene.layoutParams = layout
    }
}
