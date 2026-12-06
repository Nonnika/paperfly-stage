package cn.paperfly.workbench

import cn.paperfly.workbench.live.LiveWindowActivity
import org.junit.Test

import org.junit.Assert.*

class LiveWindowActivityTest {
    private class Window @JvmOverloads constructor(
        val display: Int,
        val user: Int,
        @JvmField var active: Boolean = true,
    ) : LiveWindowActivity.Window {
        val tokens: MutableSet<Any> = LinkedHashSet()

        override fun displayId(): Int = display
        override fun userId(): Int = user
        override fun isActive(): Boolean = active
        override fun setActive(value: Boolean) {
            active = value
        }
        override fun inputTokens(): MutableSet<Any> = tokens
    }

    private fun task(id: Int, display: Int, user: Int, focused: Boolean = false): LiveWindowActivity.Task =
        LiveWindowActivity.Task(id, display, user, Any(), focused)

    private class Call(
        tasks: List<LiveWindowActivity.Task>,
        val active: Boolean,
        tokens: Set<Any>,
    ) {
        val tasks: List<LiveWindowActivity.Task> = ArrayList(tasks)
        val tokens: Set<Any> = LinkedHashSet(tokens)

        fun ids(): List<Int> = tasks.map { it.id }
    }

    private class Fake(vararg tasks: LiveWindowActivity.Task) : LiveWindowActivity.Backend {
        val tasks: List<LiveWindowActivity.Task> = tasks.toList()
        val calls = ArrayList<Call>()
        var failures = 0
        var snapshots = 0
        var snapshotFailure = false

        @Throws(Exception::class)
        override fun snapshot(): List<LiveWindowActivity.Task> {
            snapshots++
            if (snapshotFailure) throw Exception("snapshot failed")
            return tasks
        }

        @Throws(Exception::class)
        override fun apply(selected: List<LiveWindowActivity.Task>, active: Boolean, tokens: Set<Any>) {
            calls.add(Call(selected, active, tokens))
            if (failures-- > 0) throw Exception("partial transaction")
        }
    }

    private class StatefulFake(
        windows: List<Window>,
        vararg tasks: LiveWindowActivity.Task,
    ) : LiveWindowActivity.Backend {
        val tasks: List<LiveWindowActivity.Task> = tasks.toList()
        val calls = ArrayList<Call>()
        val states = HashMap<Int, Boolean>()
        var failuresAfterPartialWrite = 0

        init {
            for (window in windows) states[window.display] = window.active
        }

        override fun snapshot(): List<LiveWindowActivity.Task> = tasks

        @Throws(Exception::class)
        override fun apply(selected: List<LiveWindowActivity.Task>, active: Boolean, tokens: Set<Any>) {
            calls.add(Call(selected, active, tokens))
            if (failuresAfterPartialWrite > 0) {
                failuresAfterPartialWrite--
                val partiallyWritten = selected[0]
                states[partiallyWritten.display] = active
                throw Exception("partial transaction")
            }
            for (task in selected) states[task.display] = active
        }
    }

    private fun change(
        windows: List<LiveWindowActivity.Window>,
        displays: IntArray?,
        active: Boolean,
        backend: LiveWindowActivity.Backend,
    ): LiveWindowActivity.Result {
        val result = LiveWindowActivity.setActive(windows, displays, active, backend)
        assertNotNull(result.detail)
        return result
    }

    @Test
    fun nullDisplayListIsRejectedWithoutReadingTasks() {
        val fake = Fake(task(1, 10, 0))
        val window = Window(10, 0)
        val result = change(listOf(window), null, false, fake)
        assertFalse(result.success)
        assertEquals(0, fake.snapshots)
        assertTrue(fake.calls.isEmpty())
        assertTrue(window.active)
    }

    @Test
    fun emptyDisplayListIsRejectedWithoutReadingTasks() {
        val fake = Fake(task(1, 10, 0))
        assertFalse(change(listOf(Window(10, 0)), IntArray(0), false, fake).success)
        assertEquals(0, fake.snapshots)
        assertTrue(fake.calls.isEmpty())
    }

    @Test
    fun duplicateDisplayIsRejectedBeforeReadingTasks() {
        val fake = Fake(task(1, 10, 0))
        assertFalse(change(listOf(Window(10, 0)), intArrayOf(10, 10), false, fake).success)
        assertEquals(0, fake.snapshots)
        assertTrue(fake.calls.isEmpty())
    }

    @Test
    fun unknownOrPhysicalDisplayIsRejected() {
        for (display in intArrayOf(0, 99)) {
            val fake = Fake(task(1, 10, 0))
            assertFalse(change(listOf(Window(10, 0)), intArrayOf(display), false, fake).success)
            assertEquals(0, fake.snapshots)
            assertTrue(fake.calls.isEmpty())
        }
    }

    @Test
    fun pauseFormerPrimaryAllowsFocusedRootsOnBothOwnedDisplays() {
        val former = Window(10, 0)
        val current = Window(11, 0)
        val formerTask = task(1, 10, 0, true)
        val currentTask = task(2, 11, 0, true)
        val fake = Fake(formerTask, currentTask)
        val result = change(listOf(former, current), intArrayOf(10), false, fake)
        assertTrue(result.detail, result.success)
        assertEquals(1, fake.calls.size)
        val call = fake.calls[0]
        assertFalse(call.active)
        assertEquals(listOf(formerTask.id), call.ids())
        assertEquals(setOf(formerTask.token!!), call.tokens)
        assertEquals(setOf(formerTask.token!!), former.tokens)
        assertFalse(former.active)
        assertTrue(current.active)
        assertTrue(current.tokens.isEmpty())
    }

    @Test
    fun resumeFocusedPausedTaskRestoresConfirmedInput() {
        val window = Window(10, 0, false)
        val focused = task(1, 10, 0, true)
        val fake = Fake(focused)
        val result = change(listOf(window), intArrayOf(10), true, fake)
        assertTrue(result.detail, result.success)
        assertEquals(1, fake.calls.size)
        assertTrue(fake.calls[0].active)
        assertEquals(setOf(focused.token!!), fake.calls[0].tokens)
        assertEquals(setOf(focused.token!!), window.tokens)
        assertTrue(window.active)
    }

    @Test
    fun focusedPauseDoubleFailureRetainsInputProtectionForExplicitResume() {
        val window = Window(10, 0)
        val focused = task(1, 10, 0, true)
        val fake = Fake(focused)
        fake.failures = 2
        val result = change(listOf(window), intArrayOf(10), false, fake)
        assertFalse(result.success)
        assertEquals(2, fake.calls.size)
        assertFalse(window.active)
        assertFalse(fake.calls[0].active)
        assertTrue(fake.calls[1].active)
        for (call in fake.calls) assertEquals(setOf(focused.token!!), call.tokens)
        assertEquals(setOf(focused.token!!), window.tokens)
        val resumed = change(listOf(window), intArrayOf(10), true, fake)
        assertTrue(resumed.detail, resumed.success)
        assertEquals(3, fake.calls.size)
        assertTrue(fake.calls[2].active)
        assertEquals(setOf(focused.token!!), fake.calls[2].tokens)
        assertTrue(window.active)
    }

    @Test
    fun everySelectedTaskMustMatchItsWindowUser() {
        val first = Window(10, 0)
        val second = Window(11, 0)
        val fake = Fake(task(1, 10, 0), task(2, 11, 10))
        val result = change(listOf(first, second), intArrayOf(10, 11), false, fake)
        assertFalse(result.success)
        assertTrue(fake.calls.isEmpty())
        assertTrue(first.active)
        assertTrue(second.active)
    }

    @Test
    fun everyRequestedDisplayMustHaveCurrentRootTask() {
        val first = Window(10, 0)
        val second = Window(11, 0)
        val fake = Fake(task(1, 10, 0))
        val result = change(listOf(first, second), intArrayOf(10, 11), false, fake)
        assertFalse(result.success)
        assertTrue(fake.calls.isEmpty())
        assertTrue(first.active)
        assertTrue(second.active)
    }

    @Test
    fun taskWithoutStableTokenIsRejected() {
        val window = Window(10, 0)
        val fake = Fake(LiveWindowActivity.Task(1, 10, 0, null, false))
        assertFalse(change(listOf(window), intArrayOf(10), false, fake).success)
        assertTrue(fake.calls.isEmpty())
        assertTrue(window.active)
    }

    @Test
    fun pauseUsesOneTransactionForTheWholeDisplayGroup() {
        val first = Window(10, 0)
        val second = Window(11, 0)
        val untouched = Window(12, 0)
        val firstInput = Any()
        val secondInput = Any()
        first.tokens.add(firstInput)
        second.tokens.add(secondInput)
        val fake = Fake(task(1, 10, 0), task(2, 11, 0), task(3, 10, 0), task(4, 0, 0), task(5, 12, 0))
        val result = change(listOf(first, second, untouched), intArrayOf(10, 11), false, fake)
        assertTrue(result.detail, result.success)
        assertEquals(1, fake.calls.size)
        val call = fake.calls[0]
        assertFalse(call.active)
        assertEquals(setOf(1, 2, 3), LinkedHashSet(call.ids()))
        assertEquals(setOf(firstInput, secondInput), call.tokens)
        assertFalse(first.active)
        assertFalse(second.active)
        assertTrue(untouched.active)
    }

    @Test
    fun mixedCurrentStatesStillChangeAsOneGroup() {
        val first = Window(10, 0)
        val second = Window(11, 0, false)
        val fake = Fake(task(1, 10, 0), task(2, 11, 0))
        assertTrue(change(listOf(first, second), intArrayOf(10, 11), false, fake).success)
        assertEquals(1, fake.calls.size)
        assertEquals(listOf(1, 2), fake.calls[0].ids())
        assertFalse(first.active)
        assertFalse(second.active)
    }

    @Test
    fun resumeRestoresVisibilityAndConfirmedInputWithoutFocusingTask() {
        val window = Window(10, 0, false)
        val focused = task(1, 10, 0, true)
        val input = focused.token!!
        window.tokens.add(input)
        val fake = Fake(focused)
        val result = change(listOf(window), intArrayOf(10), true, fake)
        assertTrue(result.detail, result.success)
        assertTrue(window.active)
        assertEquals(1, fake.calls.size)
        assertTrue(fake.calls[0].active)
        assertEquals(setOf(input), fake.calls[0].tokens)
    }

    @Test
    fun repeatedRequestIsIdempotent() {
        val window = Window(10, 0)
        val fake = Fake(task(1, 10, 0))
        assertTrue(change(listOf(window), intArrayOf(10), false, fake).success)
        val repeated = change(listOf(window), intArrayOf(10), false, fake)
        assertTrue(repeated.success)
        assertEquals(1, fake.calls.size)
        assertFalse(window.active)
    }

    @Test
    fun pauseFailureRestoresVisibleAndFocusableState() {
        val window = Window(10, 0)
        window.tokens.add(Any())
        val fake = Fake(task(1, 10, 0))
        fake.failures = 1
        val result = change(listOf(window), intArrayOf(10), false, fake)
        assertFalse(result.success)
        assertEquals(2, fake.calls.size)
        assertFalse(fake.calls[0].active)
        assertTrue(fake.calls[1].active)
        assertTrue(window.active)
        assertTrue(result.detail.contains("已恢复可见和输入"))
    }

    @Test
    fun failedRollbackIsReportedAndMarksWindowForRecovery() {
        val window = Window(10, 0)
        val fake = Fake(task(1, 10, 0))
        fake.failures = 2
        val result = change(listOf(window), intArrayOf(10), false, fake)
        assertFalse(result.success)
        assertEquals(2, fake.calls.size)
        assertFalse(window.active)
        assertTrue(result.detail.contains("恢复可见和输入失败"))
    }

    @Test
    fun explicitResumeAfterPartialPauseAndRollbackFailuresCommitsTransaction() {
        val first = Window(10, 0)
        val second = Window(11, 0)
        val windows = listOf(first, second)
        val fake = StatefulFake(windows, task(1, 10, 0), task(2, 11, 0))
        fake.failuresAfterPartialWrite = 2
        assertFalse(change(windows, intArrayOf(10, 11), false, fake).success)
        assertEquals(2, fake.calls.size)
        val cacheMarkedForRecovery = !first.active && !second.active
        val resumed = change(windows, intArrayOf(10, 11), true, fake)
        assertTrue(resumed.detail, resumed.success)
        assertEquals(3, fake.calls.size)
        assertTrue(cacheMarkedForRecovery)
        assertTrue(fake.calls[2].active)
        assertTrue(first.active)
        assertTrue(second.active)
        assertTrue(fake.states[10]!!)
        assertTrue(fake.states[11]!!)
    }

    @Test
    fun resizeAfterPartialPauseAndRollbackFailuresResumesBeforeOperation() {
        val first = Window(10, 0)
        val second = Window(11, 0)
        val windows = listOf(first, second)
        val fake = StatefulFake(windows, task(1, 10, 0), task(2, 11, 0))
        fake.failuresAfterPartialWrite = 2
        assertFalse(change(windows, intArrayOf(10, 11), false, fake).success)
        val cacheMarkedForRecovery = !first.active && !second.active
        val operations = intArrayOf(0)
        val backendActiveDuringOperation = booleanArrayOf(false)
        val resized = LiveWindowActivity.runResumed(
            windows,
            intArrayOf(10, 11),
            { fake },
            {
                backendActiveDuringOperation[0] = fake.states[10]!! && fake.states[11]!!
                operations[0]++
            },
        )
        assertTrue(resized.detail, resized.success)
        assertEquals(3, fake.calls.size)
        assertTrue(cacheMarkedForRecovery)
        assertTrue(backendActiveDuringOperation[0])
        assertEquals(1, operations[0])
        assertArrayEquals(intArrayOf(10, 11), resized.resumedDisplays())
        assertTrue(first.active)
        assertTrue(second.active)
    }

    @Test
    fun resumeFailureAlsoAttemptsToLeaveWindowVisible() {
        val window = Window(10, 0, false)
        val fake = Fake(task(1, 10, 0))
        fake.failures = 1
        val result = change(listOf(window), intArrayOf(10), true, fake)
        assertFalse(result.success)
        assertEquals(2, fake.calls.size)
        assertTrue(fake.calls[0].active)
        assertTrue(fake.calls[1].active)
        assertTrue(window.active)
    }

    @Test
    fun snapshotFailureDoesNotChangeWindowState() {
        val window = Window(10, 0)
        val fake = Fake(task(1, 10, 0))
        fake.snapshotFailure = true
        val result = change(listOf(window), intArrayOf(10), false, fake)
        assertFalse(result.success)
        assertTrue(fake.calls.isEmpty())
        assertTrue(window.active)
        assertTrue(result.detail.contains("snapshot failed"))
    }

    @Test
    fun activeResizeDoesNotCreateVisibilityBackendOrReportResume() {
        val window = Window(10, 0)
        val fake = Fake(task(1, 10, 0))
        val factories = intArrayOf(0)
        val operations = intArrayOf(0)
        val result = LiveWindowActivity.runResumed(
            listOf(window),
            intArrayOf(10),
            {
                factories[0]++
                fake
            },
            { operations[0]++ },
        )
        assertTrue(result.detail, result.success)
        assertEquals(1, operations[0])
        assertEquals(0, factories[0])
        assertEquals(0, fake.snapshots)
        assertTrue(fake.calls.isEmpty())
        assertArrayEquals(IntArray(0), result.resumedDisplays())
    }

    @Test
    fun pausedGroupIsFullyVisibleAndFocusableBeforeResize() {
        val first = Window(10, 0, false)
        val active = Window(11, 0)
        val second = Window(12, 0, false)
        val firstInput = Any()
        val secondInput = Any()
        first.tokens.add(firstInput)
        second.tokens.add(secondInput)
        val fake = Fake(task(1, 10, 0), task(2, 11, 0), task(3, 12, 0))
        val operations = intArrayOf(0)
        val result = LiveWindowActivity.runResumed(
            listOf(first, active, second),
            intArrayOf(10, 11, 12),
            { fake },
            {
                assertTrue(first.active)
                assertTrue(active.active)
                assertTrue(second.active)
                assertEquals(1, fake.calls.size)
                assertTrue(fake.calls[0].active)
                operations[0]++
            },
        )
        assertTrue(result.detail, result.success)
        assertEquals(1, operations[0])
        assertEquals(setOf(1, 3), LinkedHashSet(fake.calls[0].ids()))
        assertEquals(setOf(firstInput, secondInput), fake.calls[0].tokens)
        assertArrayEquals(intArrayOf(10, 12), result.resumedDisplays())
    }

    @Test
    fun failedResumeAndFailedRollbackBlockResize() {
        val window = Window(10, 0, false)
        val fake = Fake(task(1, 10, 0))
        fake.failures = 2
        val operations = intArrayOf(0)
        val result = LiveWindowActivity.runResumed(listOf(window), intArrayOf(10), { fake }, { operations[0]++ })
        assertFalse(result.success)
        assertEquals(0, operations[0])
        assertEquals(2, fake.calls.size)
        assertFalse(window.active)
        assertArrayEquals(IntArray(0), result.resumedDisplays())
        assertTrue(result.detail.contains("恢复可见和输入失败"))
    }

    @Test
    fun resizeFailureRetainsSuccessfulResumeDiagnostic() {
        val window = Window(10, 0, false)
        val fake = Fake(task(1, 10, 0))
        val result = LiveWindowActivity.runResumed(
            listOf(window),
            intArrayOf(10),
            { fake },
            {
                assertTrue(window.active)
                throw Exception("resize failed")
            },
        )
        assertFalse(result.success)
        assertTrue(result.detail.contains("resize failed"))
        assertArrayEquals(intArrayOf(10), result.resumedDisplays())
        assertTrue(window.active)
    }

    @Test
    fun unavailableVisibilityBackendBlocksResize() {
        val window = Window(10, 0, false)
        val operations = intArrayOf(0)
        val result = LiveWindowActivity.runResumed(
            listOf(window),
            intArrayOf(10),
            { throw Exception("backend unavailable") },
            { operations[0]++ },
        )
        assertFalse(result.success)
        assertEquals(0, operations[0])
        assertTrue(result.detail.contains("backend unavailable"))
        assertArrayEquals(IntArray(0), result.resumedDisplays())
    }

    @Test
    fun duplicateResizeDisplayIsRejectedBeforeResumeOrResize() {
        val window = Window(10, 0, false)
        val fake = Fake(task(1, 10, 0))
        val operations = intArrayOf(0)
        val result = LiveWindowActivity.runResumed(
            listOf(window),
            intArrayOf(10, 10),
            { fake },
            { operations[0]++ },
        )
        assertFalse(result.success)
        assertEquals(0, operations[0])
        assertEquals(0, fake.snapshots)
        assertTrue(result.detail.contains("重复"))
        assertArrayEquals(IntArray(0), result.resumedDisplays())
    }

    @Test
    @Throws(Exception::class)
    fun removedWindowDoesNotRunInputOperation() {
        val windows = HashMap<Int, Window>()
        val removed = Window(10, 0)
        windows[10] = removed
        windows.remove(10)
        val injections = intArrayOf(0)
        assertFalse(LiveWindowActivity.runInputIfActive(windows, 10) { injections[0]++ })
        assertEquals(0, injections[0])
    }

    @Test
    @Throws(Exception::class)
    fun pausedWindowDoesNotRunInputOperation() {
        val windows = HashMap<Int, Window>()
        windows[10] = Window(10, 0, false)
        val injections = intArrayOf(0)
        assertFalse(LiveWindowActivity.runInputIfActive(windows, 10) { injections[0]++ })
        assertEquals(0, injections[0])
    }

    @Test
    @Throws(Exception::class)
    fun activeWindowRunsInputAfterOneWindowLookup() {
        class CountingMap : HashMap<Int, Window>() {
            var reads = 0

            override fun get(key: Int): Window? {
                reads++
                return super.get(key)
            }

            override fun containsKey(key: Int): Boolean {
                throw AssertionError("containsKey/get race")
            }
        }
        val windows = CountingMap()
        windows[10] = Window(10, 0)
        val injections = intArrayOf(0)
        assertTrue(LiveWindowActivity.runInputIfActive(windows, 10) { injections[0]++ })
        assertEquals(1, windows.reads)
        assertEquals(1, injections[0])
    }

    @Test
    fun emptyBulkResizeKeepsSuccessfulNoOpSemantics() {
        val factories = intArrayOf(0)
        val operations = intArrayOf(0)
        val result = LiveWindowActivity.runResumed(
            emptyList(),
            IntArray(0),
            {
                factories[0]++
                Fake()
            },
            { operations[0]++ },
        )
        assertTrue(result.detail, result.success)
        assertEquals(1, operations[0])
        assertEquals(0, factories[0])
        assertArrayEquals(IntArray(0), result.resumedDisplays())
    }
}
