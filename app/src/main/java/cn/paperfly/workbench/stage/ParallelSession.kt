package cn.paperfly.workbench.stage

/** Selects existing workspace cards for the session's tiled view. */
internal class ParallelSession {
    private var available: List<String> = emptyList()
    private val visible = ArrayList<String>(MAX_VISIBLE)

    fun sync(orderedCardIds: List<String>) {
        if (available == orderedCardIds) return
        val previouslyAvailable = available
        available = ArrayList(orderedCardIds)
        visible.retainAll(available.toSet())
        for (cardId in available) {
            if (visible.size == MAX_VISIBLE) break
            if (!previouslyAvailable.contains(cardId) && !visible.contains(cardId)) visible.add(cardId)
        }
        if (visible.isEmpty() && available.isNotEmpty()) visible.add(available[0])
    }

    fun clear() {
        available = emptyList()
        visible.clear()
    }

    fun indexOf(cardId: String): Int = visible.indexOf(cardId)

    fun size(): Int = visible.size

    fun needsReplacementTarget(cardId: String): Boolean = visible.size == MAX_VISIBLE && !visible.contains(cardId)

    fun visibleCardIds(): List<String> = java.util.Collections.unmodifiableList(ArrayList(visible))

    fun replacementTarget(preferredCardId: String?): String? =
        if (preferredCardId != null && visible.contains(preferredCardId)) preferredCardId
        else visible.firstOrNull()

    fun reveal(cardId: String, focusedCardId: String?): Boolean {
        if (!available.contains(cardId) || visible.contains(cardId)) return false
        if (visible.size < MAX_VISIBLE) {
            visible.add(cardId)
        } else {
            val focusedSlot = if (focusedCardId == null) -1 else indexOf(focusedCardId)
            if (focusedSlot < 0) return false
            visible[focusedSlot] = cardId
        }
        return true
    }

    fun drop(cardId: String, targetCardId: String?): Boolean {
        if (isInsertionTarget(targetCardId)) {
            val slot = insertionSlot(targetCardId)
            if (!available.contains(cardId) || visible.contains(cardId) || visible.size >= MAX_VISIBLE ||
                slot < 0 || slot > visible.size
            ) {
                return false
            }
            visible.add(slot, cardId)
            return true
        }
        if (ADD_NEW == targetCardId) {
            if (!available.contains(cardId)) return false
            if (visible.contains(cardId)) return true
            if (visible.size >= MAX_VISIBLE) return false
            visible.add(cardId)
            return true
        }
        return place(cardId, targetCardId)
    }

    fun conceal(cardId: String) {
        visible.remove(cardId)
    }

    fun place(cardId: String, targetCardId: String?): Boolean {
        val targetSlot = if (targetCardId == null) -1 else indexOf(targetCardId)
        if (targetSlot < 0 || !available.contains(cardId)) return false
        val sourceSlot = indexOf(cardId)
        if (sourceSlot == targetSlot) return false
        if (sourceSlot < 0) visible[targetSlot] = cardId
        else java.util.Collections.swap(visible, sourceSlot, targetSlot)
        return true
    }

    companion object {
        const val MAX_VISIBLE = 4
        const val ADD_NEW = "@add-new-slot"
        private const val INSERT_PREFIX = "@insert-slot-"

        @JvmStatic
        fun insertionTarget(slot: Int): String = INSERT_PREFIX + slot

        @JvmStatic
        fun isInsertionTarget(target: String?): Boolean = target != null && target.startsWith(INSERT_PREFIX)

        @JvmStatic
        fun insertionSlot(target: String?): Int {
            if (!isInsertionTarget(target)) return -1
            return target!!.substring(INSERT_PREFIX.length).toIntOrNull() ?: -1
        }

        @JvmStatic
        fun displayedSlot(actualSlot: Int, insertionSlot: Int, count: Int): Int {
            if (actualSlot < 0) return -1
            val displayed = if (insertionSlot >= 0 && actualSlot >= insertionSlot) actualSlot + 1 else actualSlot
            return if (displayed >= count) -1 else displayed
        }
    }
}
