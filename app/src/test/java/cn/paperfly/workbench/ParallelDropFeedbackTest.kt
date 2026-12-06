package cn.paperfly.workbench

import cn.paperfly.workbench.stage.ParallelDropFeedback
import cn.paperfly.workbench.stage.StageLayout
import org.junit.Test

import org.junit.Assert.*

class ParallelDropFeedbackTest {
    @Test
    fun replacementUsesOneCompactLine() {
        val lines = ParallelDropFeedback.lines("替换 浏览器")
        assertEquals("替换 浏览器", lines.title)
        assertTrue(lines.detail.isEmpty())
    }

    @Test
    fun swapAndAddStayCompact() {
        assertEquals("交换位置", ParallelDropFeedback.lines("交换位置").title)
        val add = ParallelDropFeedback.lines("添加新格")
        assertEquals("添加新格", add.title)
        assertTrue(add.detail.isEmpty())
    }

    @Test
    fun edgeInsertionUsesOneCompactLine() {
        val lines = ParallelDropFeedback.lines("边缘分屏")
        assertEquals("边缘分屏", lines.title)
        assertTrue(lines.detail.isEmpty())
    }

    @Test
    fun tileBadgeIsSmallAndAnchoredAwayFromThePointer() {
        val tile = StageLayout.Bounds(0f, 0f, 1200f, 900f)
        val badge = ParallelDropFeedback.badge(tile, 2f, false)
        assertEquals(24f, badge.top, 0f)
        assertEquals(60f, badge.height(), 0f)
        assertTrue(badge.left >= tile.left && badge.right <= tile.right)
        assertTrue(badge.bottom <= tile.bottom)
    }

    @Test
    fun addBadgeFloatsAboveItsDropZone() {
        val add = StageLayout.Bounds(400f, 700f, 800f, 788f)
        val badge = ParallelDropFeedback.badge(add, 2f, true)
        assertEquals(60f, badge.height(), 0f)
        assertTrue(badge.bottom <= add.top)
        assertTrue(badge.left >= add.left && badge.right <= add.right)
    }

    @Test
    fun narrowTileKeepsBadgeWithinItsBounds() {
        val tile = StageLayout.Bounds(20f, 0f, 180f, 300f)
        val badge = ParallelDropFeedback.badge(tile, 2f, false)
        assertTrue(badge.left >= tile.left && badge.right <= tile.right)
        assertTrue(badge.width() > 0 && badge.bottom <= tile.bottom)
    }
}
