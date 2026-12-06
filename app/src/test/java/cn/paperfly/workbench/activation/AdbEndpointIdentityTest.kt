package cn.paperfly.workbench.activation

import org.junit.Assert.*
import org.junit.Test

class AdbEndpointIdentityTest {
    @Test
    fun matchingMajorAcceptsIntegerAndMinorVersions() {
        for (api in arrayOf("36", "36.0", "36.1", " 36.10 ")) {
            assertTrue(api, AdbEndpointIdentity.local(true, "device", 36, "device", api))
        }
    }

    @Test
    fun honorCurrentAnnouncementIsAccepted() {
        assertTrue(AdbEndpointIdentity.local(true, "HES-W00", 37, "HES-W00", "37.0"))
    }

    @Test
    fun lenovoAnnouncementWithIncorrectHonorAddressIsRejected() {
        assertFalse(AdbEndpointIdentity.local(true, "HES-W00", 37, "TB323FU", "36"))
        assertFalse(AdbEndpointIdentity.local(true, "HES-W00", 37, "TB323FU", null))
    }

    @Test
    fun sameModelWithRemoteAddressOrDifferentApiIsRejected() {
        assertFalse(AdbEndpointIdentity.local(false, "HES-W00", 37, "HES-W00", "37.1"))
        assertFalse(AdbEndpointIdentity.local(true, "HES-W00", 37, "HES-W00", "36.1"))
        assertFalse(AdbEndpointIdentity.local(true, "HES-W00", 37, "other-model", "37.1"))
    }

    @Test
    fun absentLegacyHintsStillRequireLocalAddress() {
        assertTrue(AdbEndpointIdentity.local(true, "HES-W00", 37, null, null))
        assertTrue(AdbEndpointIdentity.local(true, "HES-W00", 37, null, " "))
        assertFalse(AdbEndpointIdentity.local(false, "HES-W00", 37, null, null))
    }

    @Test
    fun malformedApiCannotTurnIntoMatchingVersion() {
        for (api in arrayOf(
            "invalid", "-37", "+37", "37e0", "37.", "37..1",
            "37.1.0", "37.x", "37. 1", "３７", "2147483648.1", "37.12345678901234",
        )) {
            assertFalse(api, AdbEndpointIdentity.local(true, "HES-W00", 37, "HES-W00", api))
        }
    }
}
