package cn.paperfly.workbench.update

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

class UpdateIntegrityTest {
    private val payload = byteArrayOf(1, 2, 3, 4)

    @Throws(Exception::class)
    private fun digest(): String =
        UpdateIntegrity.hex(MessageDigest.getInstance("SHA-256").digest(payload))

    @Test
    @Throws(Exception::class)
    fun verifiedStreamMatchesOriginal() {
        val out = ByteArrayOutputStream()
        UpdateIntegrity.copy(ByteArrayInputStream(payload), out, 4, digest(), { false }, {})
        assertArrayEquals(payload, out.toByteArray())
    }

    @Test
    @Throws(Exception::class)
    fun truncatedOversizedAndCorruptedDownloadsFail() {
        for (expected in intArrayOf(3, 5)) {
            assertThrows(Exception::class.java) {
                UpdateIntegrity.copy(
                    ByteArrayInputStream(payload),
                    ByteArrayOutputStream(),
                    expected.toLong(),
                    digest(),
                    { false },
                    {},
                )
            }
        }
        assertThrows(Exception::class.java) {
            UpdateIntegrity.copy(
                ByteArrayInputStream(payload),
                ByteArrayOutputStream(),
                4,
                "0".repeat(64),
                { false },
                {},
            )
        }
    }

    @Test
    @Throws(Exception::class)
    fun cancellationPreventsWritingInstallableOutput() {
        val out = ByteArrayOutputStream()
        assertThrows(Exception::class.java) {
            UpdateIntegrity.copy(ByteArrayInputStream(payload), out, 4, digest(), { true }, {})
        }
        assertEquals(0, out.size())
    }

    @Test
    fun sameSignerAndForwardRotationAreAccepted() {
        assertTrue(UpdateIntegrity.compatibleSigners(false, setOf("old"), false, setOf("old"), setOf("old")))
        assertTrue(UpdateIntegrity.compatibleSigners(false, setOf("old"), false, setOf("new"), setOf("old", "new")))
        assertFalse(UpdateIntegrity.compatibleSigners(false, setOf("new"), false, setOf("old"), setOf("old")))
    }

    @Test
    fun foreignMissingAndPartialMultipleSignersAreRejected() {
        assertFalse(UpdateIntegrity.compatibleSigners(false, setOf("trusted"), false, setOf("other"), setOf("other")))
        assertFalse(UpdateIntegrity.compatibleSigners(false, emptySet(), false, setOf("other"), setOf("other")))
        assertFalse(UpdateIntegrity.compatibleSigners(true, setOf("a", "b"), true, setOf("a"), setOf("a", "b")))
        assertTrue(UpdateIntegrity.compatibleSigners(true, setOf("a", "b"), true, setOf("a", "b"), emptySet()))
    }
}
