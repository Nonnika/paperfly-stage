package cn.paperfly.workbench.activation

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException

class ShellV2ResultTest {
    @Throws(IOException::class)
    private fun packet(id: Int, payload: ByteArray): ByteArray {
        val b = ByteArrayOutputStream()
        b.write(id)
        for (i in 0 until 4) b.write(payload.size shr (8 * i))
        b.write(payload)
        return b.toByteArray()
    }

    @Test
    @Throws(Exception::class)
    fun stdoutAndStderrAreFramedUntilExit() {
        val b = ByteArrayOutputStream()
        b.write(packet(1, "started".toByteArray(Charsets.UTF_8)))
        b.write(packet(2, "note".toByteArray(Charsets.UTF_8)))
        b.write(packet(3, byteArrayOf(0)))
        assertEquals("startednote", ShellV2Result.read(ByteArrayInputStream(b.toByteArray())))
    }

    @Test
    @Throws(Exception::class)
    fun truncatedOutputCannotLookLikeSuccess() {
        try {
            ShellV2Result.read(ByteArrayInputStream(packet(1, "started".toByteArray(Charsets.UTF_8))))
            fail()
        } catch (_: EOFException) {
        }
    }

    @Test
    @Throws(Exception::class)
    fun failureExitIsRejected() {
        try {
            ShellV2Result.read(ByteArrayInputStream(packet(3, byteArrayOf(1))))
            fail()
        } catch (_: IOException) {
        }
    }

    @Test
    @Throws(Exception::class)
    fun unboundedAndUnknownFramesAreRejected() {
        for (data in arrayOf(byteArrayOf(1, -1, -1, -1, 127), byteArrayOf(9, 0, 0, 0, 0))) {
            try {
                ShellV2Result.read(ByteArrayInputStream(data))
                fail()
            } catch (_: IOException) {
            }
        }
    }
}
