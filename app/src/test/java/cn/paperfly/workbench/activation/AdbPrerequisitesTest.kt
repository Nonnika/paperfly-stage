package cn.paperfly.workbench.activation

import org.junit.Assert.*
import org.junit.Test

class AdbPrerequisitesTest {
    @Test
    fun honorDisabledAdbNeedsChargingSettingGuidance() {
        assertTrue(AdbPrerequisites.connectionHint("HONOR", 0, 1, -1).contains("仅充电"))
        assertTrue(AdbPrerequisites.connectionHint("HONOR", 1, 1, 0).contains("仅充电"))
    }

    @Test
    fun missingVendorKeyDoesNotClaimItIsDisabled() {
        assertFalse(AdbPrerequisites.connectionHint("HONOR", 1, 1, -1).contains("仅充电"))
    }

    @Test
    fun otherDevicesDoNotRequireUsbDebuggingForWirelessConnection() {
        assertFalse(AdbPrerequisites.connectionHint("Google", 0, 1, 0).contains("仅充电"))
        assertFalse(AdbPrerequisites.needsChargingGuide("vivo"))
    }

    @Test
    fun wirelessOffIsReportedBeforeDiscoveryFailure() {
        assertTrue(AdbPrerequisites.connectionHint("HONOR", 1, 0, 1).contains("无线调试已关闭"))
    }
}
