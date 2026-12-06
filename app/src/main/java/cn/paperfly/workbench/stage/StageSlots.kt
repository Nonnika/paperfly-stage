package cn.paperfly.workbench.stage

import kotlin.math.abs

/** Slot 0 is primary. Selection swaps identities, never sorts the other slots. */
internal class StageSlots {
    private val slots = ArrayList<Int>()

    fun add(id: Int) {
        require(!slots.contains(id)) { "Duplicate window" }
        slots.add(id)
    }

    fun select(id: Int): Boolean {
        val i = slots.indexOf(id)
        if (i <= 0) return false
        val old = slots[0]
        slots[0] = id
        slots[i] = old
        return true
    }

    fun remove(id: Int) {
        slots.remove(id)
    }

    fun primary(): Int = if (slots.isEmpty()) -1 else slots[0]

    fun slotOf(id: Int): Int = slots.indexOf(id)

    fun size(): Int = slots.size

    fun moveSide(id: Int, delta: Int): Boolean {
        val from = slots.indexOf(id)
        val to = from + delta
        if (from <= 0 || to <= 0 || to >= slots.size || abs(delta) != 1) return false
        slots.removeAt(from)
        slots.add(to, id)
        return true
    }
}
