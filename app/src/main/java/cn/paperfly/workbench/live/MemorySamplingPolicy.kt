package cn.paperfly.workbench.live

internal class MemorySamplingPolicy {
    enum class Trigger { OPEN, CHANGED, COMPLETE, LOAD_BUSY }

    private var showing = false
    private var stopped = false
    private var ending = false

    fun update(showing: Boolean, stopped: Boolean, ending: Boolean) {
        this.showing = showing
        this.stopped = stopped
        this.ending = ending
    }

    fun update(summaryShowing: Boolean, detailShowing: Boolean, stopped: Boolean, ending: Boolean) {
        update(summaryShowing || detailShowing, stopped, ending)
    }

    fun active(): Boolean = showing && !stopped && !ending

    fun delay(trigger: Trigger, changed: Boolean): Long {
        if (!active()) return NONE
        return when (trigger) {
            Trigger.OPEN -> 0
            Trigger.CHANGED -> 1200
            Trigger.COMPLETE -> if (changed) 1200 else 15000
            Trigger.LOAD_BUSY -> 1500
        }
    }

    companion object {
        const val NONE = -1L
    }
}
