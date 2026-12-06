package cn.paperfly.workbench

import cn.paperfly.workbench.live.LiveCanvasPolicy
import org.junit.Test

import org.junit.Assert.*

class LiveCanvasPolicyTest {
    @Test
    fun unknownAndUnverifiedDevicesDefaultToOrdinaryVirtualDisplayForImeCompatibility() {
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("HONOR", sdk = 37))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("HONOR", "HES-W00", 37))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Xiaomi", "violin", 37))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Xiaomi", "dali", 37))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Xiaomi", "piano", 37))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Xiaomi", "uke", 37))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Xiaomi", "violin", 36))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Lenovo", "TB710FU", 35))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Lenovo", "TB710FU", 34))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Lenovo", sdk = 36))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("vivo", sdk = 37))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("OPPO", "OPD2404", 36))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Lenovo", "TB323FU", 35))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Lenovo", "TB323FU", 30))
    }

    @Test
    fun verifiedLenovoApi36TabletsKeepStableCanvasWithBilibiliException() {
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo", "TB323FU", 36))
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo", "TB323FU", 36, "tv.danmaku.bili"))
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Lenovo", "TB322FC", 36, "tv.danmaku.bili"))
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo", "TB322FC", 36, "tv.danmaku.bilibilihd"))
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo", "TB322FC", 36, "com.tencent.tmgp.pubgmhd"))
        assertTrue(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Lenovo", "TB322FC", 36, "tv.danmaku.bili"))
    }

    @Test
    fun onlyVerifiedPad8ProBuildReceivesTaskRevealTransition() {
        assertTrue(LiveCanvasPolicy.needsTaskRevealTransition("Xiaomi", "piano", 37))
        assertFalse(LiveCanvasPolicy.needsTaskRevealTransition("Xiaomi", "piano", 36))
        assertFalse(LiveCanvasPolicy.needsTaskRevealTransition("Xiaomi", "piano", 38))
        assertFalse(LiveCanvasPolicy.needsTaskRevealTransition("Xiaomi", "violin", 37))
        assertFalse(LiveCanvasPolicy.needsTaskRevealTransition("Honor", "piano", 37))
    }

    @Test
    fun bothBilibiliVariantsUseTheOptionalPerDisplaySizeOverride() {
        assertTrue(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Honor", "HES-W00", 37, "tv.danmaku.bilibilihd"))
        assertTrue(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi", "violin", 36, "tv.danmaku.bili"))
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi", "violin", 35, "tv.danmaku.bili"))
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi", "violin", 37, "com.tencent.mm"))
    }

    @Test
    fun pad7sProOverridesOnlyAppsVerifiedToFillItsPhysicalDisplay() {
        assertTrue(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi", "violin", 37, "com.quark.browser"))
        assertTrue(LiveCanvasPolicy.ignoreActivitySizeRestrictions("xiaomi", "VIOLIN", 37, "com.tencent.qqmusic"))
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi", "violin", 37, "com.aliyun.tongyi"))
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi", "violin", 37, "com.tencent.qqmusicpad"))
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi", "violin", 36, "com.quark.browser"))
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi", "piano", 37, "com.tencent.qqmusic"))
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Honor", "violin", 37, "com.quark.browser"))
    }
}
