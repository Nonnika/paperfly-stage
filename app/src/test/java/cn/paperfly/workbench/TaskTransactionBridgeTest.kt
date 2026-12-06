package cn.paperfly.workbench

import cn.paperfly.workbench.live.TaskTransactionBridge
import org.junit.Test

import org.junit.Assert.*

class TaskTransactionBridgeTest {
    @Test
    fun allowsOnlyAnIsolatedStandardTask() {
        assertTrue(TaskTransactionBridge.isIsolatedTarget(42, 42, 0, 0, 0, 1, 1, intArrayOf(42)))
    }

    @Test
    fun rejectsTaskIdReuseOrChanges() {
        assertFalse(TaskTransactionBridge.isIsolatedTarget(43, 42, 0, 0, 0, 1, 1, intArrayOf(43)))
        assertFalse(TaskTransactionBridge.isIsolatedTarget(42, 42, 0, 0, 0, 1, 1, intArrayOf(43)))
    }

    @Test
    fun rejectsSharedRootsAndUnknownChildren() {
        assertFalse(TaskTransactionBridge.isIsolatedTarget(42, 42, 0, 0, 0, 1, 1, intArrayOf(42, 43)))
        assertFalse(TaskTransactionBridge.isIsolatedTarget(42, 42, 0, 0, 0, 1, 1, IntArray(0)))
        assertFalse(TaskTransactionBridge.isIsolatedTarget(42, 42, 0, 0, 0, 1, 1, null))
    }

    @Test
    fun rejectsOtherUsersAndDisplays() {
        assertFalse(TaskTransactionBridge.isIsolatedTarget(42, 42, 1, 0, 0, 1, 1, intArrayOf(42)))
        assertFalse(TaskTransactionBridge.isIsolatedTarget(42, 42, 0, 10, 0, 1, 1, intArrayOf(42)))
    }

    @Test
    fun rejectsPipSplitAndAlreadyFloatingTasks() {
        for (mode in intArrayOf(0, 2, 5, 6, 102)) {
            assertFalse(TaskTransactionBridge.isIsolatedTarget(42, 42, 0, 0, 0, 1, mode, intArrayOf(42)))
        }
    }

    @Test
    fun rejectsHomeAndNonstandardTasks() {
        for (type in intArrayOf(0, 2, 3, 4, 5)) {
            assertFalse(TaskTransactionBridge.isIsolatedTarget(42, 42, 0, 0, 0, type, 1, intArrayOf(42)))
        }
    }
}
