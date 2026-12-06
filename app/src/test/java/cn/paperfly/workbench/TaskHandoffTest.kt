package cn.paperfly.workbench

import cn.paperfly.workbench.live.TaskHandoff
import org.junit.Test

import org.junit.Assert.*

class TaskHandoffTest {
    private fun task(id: Int, display: Int, user: Int): TaskHandoff.Task =
        TaskHandoff.Task(id, display, user, Any())

    private class Fake(vararg tasks: TaskHandoff.Task) : TaskHandoff.Backend {
        val tasks: List<TaskHandoff.Task> = tasks.toList()
        val hidden = HashSet<Int>()
        val background = HashSet<Int>()
        val moved = ArrayList<Int>()
        var failMove = -1
        var failHide = false
        var failRestore = false

        override fun snapshot(): List<TaskHandoff.Task> = tasks

        @Throws(Exception::class)
        override fun hide(selected: List<TaskHandoff.Task>) {
            for (task in selected) hidden.add(task.id)
            if (failHide) throw Exception("partial hide")
        }

        @Throws(Exception::class)
        override fun moveToMain(task: TaskHandoff.Task) {
            assertTrue("A transferring app must not appear over Home", hidden.contains(task.id))
            if (task.id == failMove) throw Exception("move failed")
            moved.add(task.id)
        }

        @Throws(Exception::class)
        override fun restoreBehind(selected: List<TaskHandoff.Task>) {
            for (task in selected) {
                background.add(task.id)
                hidden.remove(task.id)
            }
            if (failRestore) throw Exception("restore failed")
        }
    }

    @Test
    @Throws(Exception::class)
    fun returnsOnlyOwnedDisplayAndUserWithoutTouchingHome() {
        val f = Fake(task(1, 10, 0), task(2, 11, 0), task(3, 0, 0), task(4, 12, 0), task(5, 10, 10), task(6, -1, 0))
        TaskHandoff.returnBehind(mapOf(10 to 0, 11 to 0, 0 to 0, -1 to 0), f)
        assertEquals(listOf(1, 2), f.moved)
        assertEquals(setOf(1, 2), f.background)
        assertTrue(f.hidden.isEmpty())
    }

    @Test
    @Throws(Exception::class)
    fun singleRemovalDoesNotTouchRemainingStageDisplays() {
        val f = Fake(task(1, 10, 0), task(2, 11, 0), task(3, 12, 0), task(4, 0, 0))
        TaskHandoff.returnBehind(mapOf(11 to 0), f)
        assertEquals(listOf(2), f.moved)
        assertEquals(setOf(2), f.background)
        assertTrue(f.hidden.isEmpty())
    }

    @Test
    fun partialTransferStillRestoresEverySelectedTask() {
        val f = Fake(task(1, 10, 0), task(2, 11, 0))
        f.failMove = 2
        val e = assertThrows(Exception::class.java) { TaskHandoff.returnBehind(mapOf(10 to 0, 11 to 0), f) }
        assertEquals("move failed", e.message)
        assertEquals(listOf(1), f.moved)
        assertEquals(setOf(1, 2), f.background)
        assertTrue(f.hidden.isEmpty())
    }

    @Test
    fun partialHideFailureIsUndoneBeforeCallerReleasesDisplays() {
        val f = Fake(task(1, 10, 0), task(2, 11, 0))
        f.failHide = true
        assertThrows(Exception::class.java) { TaskHandoff.returnBehind(mapOf(10 to 0, 11 to 0), f) }
        assertTrue(f.moved.isEmpty())
        assertTrue(f.hidden.isEmpty())
        assertEquals(setOf(1, 2), f.background)
    }

    @Test
    @Throws(Exception::class)
    fun missingTokensAndEndedSessionsDoNotMutateTasks() {
        val f = Fake(TaskHandoff.Task(1, 10, 0, null), task(2, 11, 0))
        TaskHandoff.returnBehind(mapOf(10 to 0), f)
        TaskHandoff.returnBehind(emptyMap(), f)
        assertTrue(f.moved.isEmpty())
        assertTrue(f.background.isEmpty())
    }

    @Test
    fun reportsCleanupFailureWithoutLosingTransferFailure() {
        val f = Fake(task(1, 10, 0))
        f.failMove = 1
        f.failRestore = true
        val e = assertThrows(Exception::class.java) { TaskHandoff.returnBehind(mapOf(10 to 0), f) }
        assertEquals("move failed", e.message)
        assertEquals("restore failed", e.suppressed[0].message)
    }

    @Test
    fun cleanupFailureIsNotReportedAsSuccessfulReturn() {
        val f = Fake(task(1, 10, 0))
        f.failRestore = true
        assertEquals(
            "restore failed",
            assertThrows(Exception::class.java) { TaskHandoff.returnBehind(mapOf(10 to 0), f) }.message,
        )
    }
}
