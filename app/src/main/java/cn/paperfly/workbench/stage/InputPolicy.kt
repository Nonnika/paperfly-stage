package cn.paperfly.workbench.stage

/** Only text/navigation/modifier/stylus keys and allowed pointer sources may cross to an owned app. */
internal object InputPolicy {
    const val SOURCE_CLASS_POINTER = 0x00000002
    const val SOURCE_TOUCHSCREEN = 0x00001002
    const val SOURCE_MOUSE = 0x00002002
    const val SOURCE_STYLUS = 0x00004002
    const val SOURCE_BLUETOOTH_STYLUS = 0x0000c002
    const val SOURCE_TOUCHPAD = 0x00100002
    private const val ALLOWED_POINTER_SOURCES =
        SOURCE_TOUCHSCREEN or SOURCE_MOUSE or SOURCE_STYLUS or SOURCE_BLUETOOTH_STYLUS or SOURCE_TOUCHPAD

    @JvmStatic
    fun allowedKey(code: Int): Boolean = code in 7..23 || code in 29..77 || code == 92 || code == 93 ||
        code in 111..124 || code in 131..163 || code == 204 ||
        code in 211..218 || code in 308..311

    /**
     * Real tablet digitizers commonly combine pointer source bits (e.g. touchscreen + stylus or
     * Bluetooth stylus). Require the pointer class, at least one allowed pointer device bit, and
     * no disallowed source bits.
     */
    @JvmStatic
    fun allowedPointerSource(source: Int): Boolean = (source and SOURCE_CLASS_POINTER) != 0 &&
        (source and ALLOWED_POINTER_SOURCES.inv()) == 0 &&
        (source and SOURCE_CLASS_POINTER.inv()) != 0
}
