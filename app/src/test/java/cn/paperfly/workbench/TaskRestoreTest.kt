package cn.paperfly.workbench

import cn.paperfly.workbench.live.TaskRestore
import org.junit.Test

import org.junit.Assert.*

class TaskRestoreTest {
    private class Backend : TaskRestore.Backend {
        val calls = ArrayList<String>()
        val rejected = Exception("rejected")
        var fail = ""
        var revealFailures = 0

        @Throws(Exception::class)
        override fun hide() {
            calls.add("hide")
            if (fail == "hide") throw rejected
        }

        @Throws(Exception::class)
        override fun move() {
            calls.add("move")
            if (fail == "move") throw rejected
            if (fail == "linkage") throw LinkageError()
        }

        @Throws(Exception::class)
        override fun show() {
            calls.add("show")
            if (revealFailures-- > 0) throw Exception("reveal failed")
        }
    }

    @Test
    @Throws(Exception::class)
    fun successfulMigrationRevealsAfterMove() {
        val b = Backend()
        TaskRestore.run(b)
        assertEquals(listOf("hide", "move", "show"), b.calls)
    }

    @Test
    fun partiallyAppliedHideIsAlwaysReverted() {
        val b = Backend()
        b.fail = "hide"
        try {
            TaskRestore.run(b)
            fail()
        } catch (e: Exception) {
            assertSame(b.rejected, e)
        }
        assertEquals(listOf("hide", "show"), b.calls)
    }

    @Test
    fun failedMoveRevealsAndReportsOriginalError() {
        val b = Backend()
        b.fail = "move"
        b.revealFailures = 1
        try {
            TaskRestore.run(b)
            fail()
        } catch (e: Exception) {
            assertSame(b.rejected, e)
        }
        assertEquals(listOf("hide", "move", "show", "show"), b.calls)
    }

    @Test
    @Throws(Exception::class)
    fun failedRevealRetriesWithoutRepeatingMigration() {
        val b = Backend()
        b.revealFailures = 1
        TaskRestore.run(b)
        assertEquals(listOf("hide", "move", "show", "show"), b.calls)
    }

    @Test
    fun unrecoverableVisibilityFailureIsReported() {
        val b = Backend()
        b.revealFailures = 2
        try {
            TaskRestore.run(b)
            fail()
        } catch (e: Exception) {
            assertEquals("reveal failed", e.message)
            assertEquals(1, e.suppressed.size)
        }
    }

    @Test
    fun cleanupDoesNotMaskMoveFailure() {
        val b = Backend()
        b.fail = "move"
        b.revealFailures = 2
        try {
            TaskRestore.run(b)
            fail()
        } catch (e: Exception) {
            assertSame(b.rejected, e)
            assertEquals(1, e.suppressed.size)
        }
    }

    @Test
    @Throws(Exception::class)
    fun platformLinkageFailureStillRestoresVisibility() {
        val b = Backend()
        b.fail = "linkage"
        try {
            TaskRestore.run(b)
            fail()
        } catch (_: LinkageError) {
            assertEquals(listOf("hide", "move", "show"), b.calls)
        }
    }
}
