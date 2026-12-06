package cn.paperfly.workbench

import cn.paperfly.workbench.live.PssParser
import org.junit.Test

import org.junit.Assert.*

class PssParserTest {
    @Test
    fun readsPssNotRssOrSwap() {
        assertEquals(
            219597L,
            PssParser.totalKb("App Summary\n TOTAL PSS:   219597    TOTAL RSS:   420148   TOTAL SWAP (KB): 372\n"),
        )
    }

    @Test
    fun missingProcessIsUnavailable() {
        assertEquals(-1L, PssParser.totalKb("No process found for: 512\n"))
        assertEquals(-1L, PssParser.totalKb("TOTAL RSS: 800\n"))
    }

    @Test
    fun malformedOversizedValueCannotWrap() {
        assertEquals(-1L, PssParser.totalKb("TOTAL PSS: 99999999999999999999999999"))
    }
}
