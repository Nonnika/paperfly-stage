package cn.paperfly.workbench.stage

internal class CanvasBudget @JvmOverloads constructor(
    private val limit: Long = SESSION_PIXEL_BUDGET,
) {
    private var used = 0L
    private val reservations = HashMap<Int, Reservation>()

    fun reserve(windowId: Int, nativePixels: Long, legacyPixels: Long): Boolean {
        reservations[windowId]?.let { return it.nativePixels }
        val nativePixelsAllowed = reservations.isEmpty() || used + nativePixels <= limit
        val reservation = Reservation(nativePixelsAllowed, if (nativePixelsAllowed) nativePixels else legacyPixels)
        used += reservation.pixels
        reservations[windowId] = reservation
        return nativePixelsAllowed
    }

    fun release(windowId: Int) {
        reservations.remove(windowId)?.let { used -= it.pixels }
    }

    private class Reservation(@JvmField val nativePixels: Boolean, @JvmField val pixels: Long)

    companion object {
        private const val SESSION_PIXEL_BUDGET = 40_000_000L
    }
}
