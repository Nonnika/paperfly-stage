package cn.paperfly.workbench

import cn.paperfly.workbench.live.LivePower
import java.util.function.IntPredicate
import org.junit.Test

import org.junit.Assert.*

class LivePowerTest {
    private class Backend : LivePower.Backend {
        val calls = ArrayList<String>()
        var fail = false

        @Throws(Exception::class)
        override fun activity(display: Int) {
            if (fail) throw Exception("power unavailable")
            calls.add("activity:$display")
        }

        @Throws(Exception::class)
        override fun wake(display: Int) {
            if (fail) throw Exception("wake unavailable")
            calls.add("wake:$display")
        }
    }

    private fun power(backend: Backend, off: IntPredicate): LivePower = LivePower(backend, off)

    @Test
    fun forwardedInputRefreshesOnlyItsOwnPowerGroup() {
        val backend = Backend()
        val power = power(backend) { false }
        power.input(7)
        power.input(9)
        assertEquals(listOf("activity:7", "activity:9"), backend.calls)
    }

    @Test
    fun focusWakesSleepingDisplayBeforeRefreshingActivity() {
        val backend = Backend()
        val power = power(backend) { id -> id == 7 }
        power.focus(7)
        assertEquals(listOf("wake:7", "activity:7"), backend.calls)
    }

    @Test
    fun focusOnAwakeDisplayDoesNotWakeItAgain() {
        val backend = Backend()
        val power = power(backend) { false }
        power.focus(7)
        assertEquals(listOf("activity:7"), backend.calls)
    }

    @Test
    fun missingDisplayKeepsTheExistingFocusPath() {
        val backend = Backend()
        val power = power(backend) { false }
        power.focus(8)
        assertEquals(listOf("activity:8"), backend.calls)
    }

    @Test
    fun powerFailureDoesNotBlockInputAndLaterInputRetries() {
        val backend = Backend()
        backend.fail = true
        val power = power(backend) { false }
        power.input(7)
        power.focus(7)
        backend.fail = false
        power.input(7)
        assertEquals(listOf("activity:7"), backend.calls)
    }
}
