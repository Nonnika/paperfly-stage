package cn.paperfly.workbench

import cn.paperfly.workbench.live.LiveDisplay
import org.junit.Test

import org.junit.Assert.*

class LiveDisplayFlagsTest {
    @Suppress("unused")
    class Api34DisplayManager {
        companion object {
            const val VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH = 1 shl 6
            const val VIRTUAL_DISPLAY_FLAG_TRUSTED = 1 shl 10
            const val VIRTUAL_DISPLAY_FLAG_OWN_DISPLAY_GROUP = 1 shl 11
            const val VIRTUAL_DISPLAY_FLAG_OWN_FOCUS = 1 shl 14
        }
    }

    @Suppress("unused")
    class Api33DisplayManager {
        companion object {
            const val VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH = 1 shl 6
            const val VIRTUAL_DISPLAY_FLAG_TRUSTED = 1 shl 10
            const val VIRTUAL_DISPLAY_FLAG_OWN_DISPLAY_GROUP = 1 shl 11
        }
    }

    @Suppress("unused")
    class Api31DisplayManager {
        companion object {
            const val VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH = 1 shl 6
            const val VIRTUAL_DISPLAY_FLAG_TRUSTED = 1 shl 10
        }
    }

    @Test
    fun api34StripsOwnFocusAndKeepsDisplayGroup() {
        val expected = BASE or
            Api34DisplayManager.VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH or
            Api34DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED or
            Api34DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_DISPLAY_GROUP
        val actual = LiveDisplay.virtualDisplayFlags(
            Api34DisplayManager::class.java,
            BASE or Api34DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_FOCUS,
        )
        assertEquals(expected, actual)
    }

    @Test
    fun api33ToleratesMissingOwnFocusFlag() {
        val expected = BASE or
            Api33DisplayManager.VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH or
            Api33DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED or
            Api33DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_DISPLAY_GROUP
        assertEquals(expected, LiveDisplay.virtualDisplayFlags(Api33DisplayManager::class.java, BASE))
    }

    @Test
    fun api31ToleratesMissingOwnDisplayGroupAndOwnFocusFlags() {
        val expected = BASE or
            Api31DisplayManager.VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH or
            Api31DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
        assertEquals(expected, LiveDisplay.virtualDisplayFlags(Api31DisplayManager::class.java, BASE))
    }

    companion object {
        private const val BASE = 1 shl 0
    }
}
