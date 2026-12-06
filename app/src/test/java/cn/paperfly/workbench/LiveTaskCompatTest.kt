package cn.paperfly.workbench

import android.content.ComponentName
import cn.paperfly.workbench.live.LiveTaskCompat
import org.junit.Test

import org.junit.Assert.*

class LiveTaskCompatTest {
    @Test
    @Throws(Exception::class)
    fun readsAndMovesAndroid11StackUsingItsLeafOwner() {
        val stack = StackInfo()
        val manager = LegacyManager(stack)
        val compat = LiveTaskCompat(manager, 30)

        val root = compat.roots(true)[0]
        assertEquals(7, root.id)
        assertEquals(3, root.displayId)
        assertEquals(10, root.userId)
        assertTrue(root.visible)
        assertTrue(root.focused)
        assertSame(stack.stackToken, root.token)
        assertArrayEquals(intArrayOf(7), root.children())
        assertEquals(1, root.activityType())
        assertEquals(1, root.windowingMode())

        stack.taskIds[0] = 11
        assertArrayEquals(intArrayOf(7), root.children())
        assertEquals(1, compat.rootsOnDisplay(3).size)
        assertTrue(compat.rootsOnDisplay(0).isEmpty())
        compat.moveRootToDisplay(root, 0)
        assertEquals(7, manager.moved)
        assertEquals(0, manager.destination)
    }

    @Test
    @Throws(Exception::class)
    fun doesNotAssignMixedUserStackToForegroundUser() {
        val stack = StackInfo()
        stack.taskIds = intArrayOf(7, 8)
        stack.taskUserIds = intArrayOf(0, 10)
        assertEquals(-1, LiveTaskCompat(LegacyManager(stack), 30).roots()[0].userId)
        stack.taskUserIds = intArrayOf(0)
        assertEquals(-1, LiveTaskCompat(LegacyManager(stack), 30).roots()[0].userId)
    }

    @Test
    @Throws(Exception::class)
    fun focusedStackMustMatchTheLiveToken() {
        val stack = StackInfo()
        val manager = LegacyManager(stack)
        manager.focused = StackInfo()
        val compat = LiveTaskCompat(manager, 30)
        assertFalse(compat.roots(true)[0].focused)
        manager.focused.stackToken = stack.stackToken
        assertTrue(compat.roots(true)[0].focused)
    }

    @Test
    @Throws(Exception::class)
    fun olderFocusSkipsDisplaysWithoutAnEligibleTask() {
        val manager = LegacyManager(StackInfo())
        LiveTaskCompat(manager, 30).focusDisplay(0, 23, 10)
        assertEquals(-1, manager.requestedFocus)
    }

    @Test
    @Throws(Exception::class)
    fun usesModernRootTaskAndDisplayFocusMethods() {
        val manager = ModernManager()
        val compat = LiveTaskCompat(manager, 34)
        val root = compat.roots(true)[0]
        assertEquals(19, root.id)
        assertEquals(12, root.userId)
        assertTrue(root.focused)
        assertSame(manager.root.token, compat.focusedRoot()!!.token)
        compat.moveRootToDisplay(root, 0)
        assertEquals(19, manager.moved)
        assertEquals(0, manager.destination)
        assertEquals(1, compat.rootsOnDisplay(5).size)
        assertTrue(compat.rootsOnDisplay(0).isEmpty())
        compat.focusDisplay(5, -1, 12)
        assertEquals(5, manager.requestedDisplay)
    }

    class LegacyManager(private val stack: StackInfo) {
        var focused: StackInfo = stack
        var moved = 0
        var destination = 0
        var requestedFocus = -1

        fun getAllStackInfos(): List<StackInfo> = listOf(stack)
        fun getFocusedStackInfo(): StackInfo = focused
        fun moveStackToDisplay(stackId: Int, displayId: Int) {
            moved = stackId
            destination = displayId
        }
        fun setFocusedStack(stackId: Int) {
            requestedFocus = stackId
        }
    }

    class StackInfo {
        @JvmField var stackId = 7
        @JvmField var displayId = 3
        @JvmField var userId = 0
        @JvmField var taskIds = intArrayOf(7)
        @JvmField var taskUserIds = intArrayOf(10)
        @JvmField var taskNames: Array<String?>? = null
        @JvmField var visible = true
        @JvmField var stackToken: Any = Any()
        @JvmField var topActivity: ComponentName? = null
        @JvmField val configuration = FakeConfiguration()
    }

    class ModernManager {
        val root = RootTaskInfo()
        var moved = 0
        var destination = 0
        var requestedDisplay = -1

        fun getAllRootTaskInfos(): List<RootTaskInfo> = listOf(root)
        fun getAllRootTaskInfosOnDisplay(displayId: Int): List<RootTaskInfo> =
            if (root.displayId == displayId) listOf(root) else emptyList()
        fun getFocusedRootTaskInfo(): RootTaskInfo = root
        fun moveRootTaskToDisplay(taskId: Int, displayId: Int) {
            moved = taskId
            destination = displayId
        }
        fun focusTopTask(displayId: Int) {
            requestedDisplay = displayId
        }
    }

    class RootTaskInfo {
        @JvmField var taskId = 19
        @JvmField var displayId = 5
        @JvmField var userId = 12
        @JvmField var childTaskIds = intArrayOf(19)
        @JvmField var visible = true
        @JvmField var isFocused = true
        @JvmField val token: Any = Any()
        @JvmField var topActivity: ComponentName? = null
        @JvmField var baseActivity: ComponentName? = null
        @JvmField val configuration = FakeConfiguration()
    }

    class FakeConfiguration {
        @JvmField val windowConfiguration = FakeWindowConfiguration()
    }

    class FakeWindowConfiguration {
        fun getActivityType(): Int = 1
        fun getWindowingMode(): Int = 1
    }
}
