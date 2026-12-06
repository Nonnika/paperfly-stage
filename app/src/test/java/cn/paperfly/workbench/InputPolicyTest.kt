package cn.paperfly.workbench

import cn.paperfly.workbench.stage.InputPolicy
import org.junit.Test

import org.junit.Assert.*

class InputPolicyTest {
    @Test
    fun systemActionsCannotCrossTheWindowBoundary() {
        for (code in intArrayOf(0, 3, 4, 5, 6, 24, 25, 26, 27, 79, 85, 91, 164, 187, 219, 223, 224, 10000)) {
            assertFalse("code $code", InputPolicy.allowedKey(code))
        }
    }

    @Test
    fun lettersNavigationAndModifiersRemainAvailable() {
        for (code in intArrayOf(
            7, 19, 23, 29, 54, 59, 60, 61, 62, 66, 67, 92, 93,
            111, 112, 113, 114, 115, 117, 124, 131, 163, 308, 309, 310, 311,
        )) {
            assertTrue("code $code", InputPolicy.allowedKey(code))
        }
    }

    @Test
    fun stylusAndCombinedPointerSourcesAreAllowed() {
        for (source in intArrayOf(
            InputPolicy.SOURCE_TOUCHSCREEN,
            InputPolicy.SOURCE_MOUSE,
            InputPolicy.SOURCE_STYLUS,
            InputPolicy.SOURCE_BLUETOOTH_STYLUS,
            InputPolicy.SOURCE_TOUCHPAD,
            InputPolicy.SOURCE_TOUCHSCREEN or InputPolicy.SOURCE_STYLUS,
            InputPolicy.SOURCE_TOUCHSCREEN or InputPolicy.SOURCE_BLUETOOTH_STYLUS,
            InputPolicy.SOURCE_TOUCHPAD or InputPolicy.SOURCE_STYLUS,
        )) {
            assertTrue("source 0x${Integer.toHexString(source)}", InputPolicy.allowedPointerSource(source))
        }
    }

    @Test
    fun nonPointerAndDisallowedSourcesAreRejected() {
        for (source in intArrayOf(
            0,
            InputPolicy.SOURCE_CLASS_POINTER,
            0x00000101, // SOURCE_KEYBOARD
            0x00010004, // SOURCE_TRACKBALL
            0x01000010, // SOURCE_JOYSTICK
            InputPolicy.SOURCE_TOUCHSCREEN or 0x00000101,
        )) {
            assertFalse("source 0x${Integer.toHexString(source)}", InputPolicy.allowedPointerSource(source))
        }
    }
}
