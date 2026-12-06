package cn.paperfly.workbench.stage

import android.os.Handler
import android.os.Looper
import java.util.function.Consumer

/** Auto-hide affects only host views. It never schedules app canvas changes. */
internal class DockAutoHide(private val changed: Consumer<Boolean>) : AutoCloseable {
    private val main = Handler(Looper.getMainLooper())
    private var enabled = true
    private var automatic = false
    private var visible = true
    private var held = false

    private val hide = Runnable { if (enabled && automatic && !held) set(false) }

    fun configure(enabled: Boolean, automatic: Boolean) {
        if (this.enabled == enabled && this.automatic == automatic) return
        this.enabled = enabled
        this.automatic = automatic
        main.removeCallbacks(hide)
        set(enabled)
        if (enabled && automatic) later()
    }

    fun visible(): Boolean = visible

    fun revealAvailable(): Boolean = enabled && automatic && !visible

    fun reveal() {
        if (!enabled) return
        set(true)
        later()
    }

    fun interact() {
        if (enabled && automatic) later()
    }

    fun hold(value: Boolean) {
        if (held == value) return
        held = value
        main.removeCallbacks(hide)
        if (!value) later()
    }

    private fun later() {
        main.removeCallbacks(hide)
        if (enabled && automatic && !held) main.postDelayed(hide, 2500)
    }

    private fun set(value: Boolean) {
        if (visible == value) return
        visible = value
        changed.accept(value)
    }

    override fun close() {
        main.removeCallbacksAndMessages(null)
    }
}
