package cn.paperfly.workbench.activation

import org.junit.Assert.*
import org.junit.Test

class AdbEndpointCatalogTest {
    private val catalog = AdbEndpointCatalog()
    private val connect = AdbEndpointCatalog.key("_adb-tls-connect._tcp.", "adb-device")
    private val pairing = AdbEndpointCatalog.key("_adb-tls-pairing._tcp.", "adb-device")

    @Test
    fun renamedConnectionServiceSurvivesWirelessRestartAndOriginalServiceLoss() {
        val old = catalog.found(connect)
        catalog.update(connect, old, 35863, true)
        val renamed = AdbEndpointCatalog.key("_adb-tls-connect._tcp.", "adb-device (2)")
        catalog.update(renamed, catalog.found(renamed), 38661, true)
        catalog.lost(connect)
        catalog.update(connect, old, 35863, true)
        assertEquals(38661, AdbEndpointCatalog.nextPort(catalog.connections(), "ADB-DEVICE", emptySet()))
        assertEquals(0, AdbEndpointCatalog.nextPort(catalog.connections(), "adb-device", setOf(38661)))
    }

    @Test
    fun conflictSuffixCannotMatchAnotherDeviceOrArbitraryPrefix() {
        for (name in arrayOf(
            "adb-device2",
            "adb-device-other (2)",
            "adb-device (other)",
            "adb-device (0)",
            "adb-device (2) trailing",
            "adb-device (2) (3)",
            "other-device (2)",
        )) {
            assertFalse(name, AdbEndpointCatalog.Endpoint(name, 38661).matches("adb-device"))
        }
        assertTrue(AdbEndpointCatalog.Endpoint("adb-device (1)", 38661).matches("adb-device"))
        assertTrue(AdbEndpointCatalog.Endpoint("adb-device (12)", 38661).matches("adb-device"))
    }

    @Test
    fun postPairConnectionWaitsForAuthenticatedDeviceInsteadOfFirstLocalAddress() {
        val other = AdbEndpointCatalog.key("_adb-tls-connect._tcp.", "adb-HA2HEFTM-qKwfb0")
        catalog.update(other, catalog.found(other), 40123, true)
        assertEquals(0, AdbEndpointCatalog.nextPort(catalog.connections(), "adb-device", emptySet()))
        val accepted = AdbEndpointIdentity.local(true, "device", 36, "device", "36.1")
        catalog.update(connect, catalog.found(connect), 35863, accepted)
        assertEquals(35863, AdbEndpointCatalog.nextPort(catalog.connections(), "ADB-DEVICE", emptySet()))
        assertEquals(0, AdbEndpointCatalog.nextPort(catalog.connections(), "adb-device", setOf(35863)))
        assertEquals(40123, AdbEndpointCatalog.nextPort(catalog.connections(), null, emptySet()))
    }

    @Test
    fun pairingServiceCannotSupplyConnectionAndRejectedIdentityClearsPort() {
        catalog.update(pairing, catalog.found(pairing), 40123, true)
        assertEquals(0, AdbEndpointCatalog.nextPort(catalog.connections(), "adb-device", emptySet()))
        val token = catalog.found(connect)
        catalog.update(connect, token, 40123, true)
        catalog.update(connect, token, 40123, AdbEndpointIdentity.local(true, "HES-W00", 37, "TB323FU", "36"))
        assertEquals(0, AdbEndpointCatalog.nextPort(catalog.connections(), null, emptySet()))
    }

    @Test
    fun discoveryAndResolutionSuffixesIdentifyTheSameService() {
        assertEquals(connect, AdbEndpointCatalog.key("_ADB-TLS-CONNECT._TCP.local.", "ADB-DEVICE"))
        assertNotEquals(connect, pairing)
    }

    @Test
    fun updatedPortIsPreferredAndConflictRemainsAvailableForRetry() {
        val token = catalog.found(connect)
        catalog.update(connect, token, 34201, true)
        catalog.update(connect, token, 33551, true)
        assertArrayEquals(intArrayOf(33551, 34201), catalog.ports(false))
        catalog.update(connect, token, 34201, true)
        assertArrayEquals(intArrayOf(34201, 33551), catalog.ports(false))
    }

    @Test
    fun lostServiceWithDifferentSuffixClearsAllPorts() {
        val token = catalog.found(connect)
        catalog.update(connect, token, 33551, true)
        catalog.lost(AdbEndpointCatalog.key("_adb-tls-connect._tcp.local.", "adb-device"))
        catalog.update(connect, token, 34201, true)
        assertArrayEquals(IntArray(0), catalog.ports(false))
    }

    @Test
    fun lateCallbackCannotResurrectLostAndRediscoveredService() {
        val old = catalog.found(connect)
        catalog.lost(connect)
        val current = catalog.found(connect)
        catalog.update(connect, current, 33551, true)
        catalog.update(connect, old, 34201, true)
        assertArrayEquals(intArrayOf(33551), catalog.ports(false))
    }

    @Test
    fun stopAndRestartRejectPreviousCallbacks() {
        val old = catalog.found(connect)
        catalog.clear()
        catalog.found(connect)
        catalog.update(connect, old, 34201, true)
        assertArrayEquals(IntArray(0), catalog.ports(false))
    }

    @Test
    fun remoteAddressUpdateRemovesPreviouslyLocalCandidates() {
        val token = catalog.found(connect)
        catalog.update(connect, token, 33551, true)
        catalog.update(connect, token, 38931, false)
        assertArrayEquals(IntArray(0), catalog.ports(false))
    }

    @Test
    fun pairingOnlyUsesLatestPortAndIsSeparateFromConnection() {
        val token = catalog.found(pairing)
        catalog.update(pairing, token, 35191, true)
        catalog.update(pairing, token, 37651, true)
        assertArrayEquals(intArrayOf(37651), catalog.ports(true))
        assertArrayEquals(IntArray(0), catalog.ports(false))
    }

    @Test
    fun candidatesAreBoundedDeduplicatedAndValidated() {
        val token = catalog.found(connect)
        for (port in intArrayOf(30001, 30002, 30003, 30004, 30004)) {
            catalog.update(connect, token, port, true)
        }
        assertArrayEquals(intArrayOf(30004, 30003, 30002), catalog.ports(false))
        catalog.update(connect, token, 65536, true)
        assertArrayEquals(IntArray(0), catalog.ports(false))
        catalog.update(connect, token, 0, true)
        assertArrayEquals(IntArray(0), catalog.ports(false))
    }
}
