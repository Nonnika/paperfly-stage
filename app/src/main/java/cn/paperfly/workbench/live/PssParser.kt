package cn.paperfly.workbench.live

/** Parse the explicit PSS field; never confuse RSS, swap, free RAM or missing data with it. */
internal object PssParser {
    private val TOTAL = Regex("(?m)^\\s*TOTAL PSS:\\s*(\\d+)\\b")

    @JvmStatic
    fun totalKb(text: String): Long {
        val match = TOTAL.find(text) ?: return -1
        return match.groupValues[1].toLongOrNull() ?: -1
    }
}
