package com.example

import com.example.media.DecoderCandidate
import com.example.media.MediaCodecVideoDecoder
import com.example.util.DiagnosticStatus
import com.example.util.HardwareDiagnosticItem
import com.example.util.HardwareDiagnosticReport
import com.example.util.V17SystemHelpers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V18ReleaseHardeningTest {

    @Test
    fun `app version single source of truth matches v22 release and protocol v21`() {
        assertEquals("DarkDesk", AppVersion.APP_NAME)
        assertEquals("v2.2.3", AppVersion.APP_VERSION)
        assertEquals("DarkDesk v2.2.3", AppVersion.APP_FULL_TITLE)
        assertEquals("2.2.3", AppVersion.CLIENT_VERSION_NUMBER)
        assertEquals("2.1", AppVersion.PROTOCOL_VERSION)
        assertEquals("DarkDesk v2.2.3 (Android App)", AppVersion.APP_ABOUT_TITLE)
        assertEquals("Protocol v2.1", AppVersion.PROTOCOL_LABEL)
        assertEquals("abhishekdpandey18/DarkDesk-App", AppVersion.GITHUB_REPO)
    }

    @Test
    fun `compareSemVer handles v prefixes, patch levels, and equality accurately`() {
        assertTrue(V17SystemHelpers.compareSemVer("v1.8.1", "1.8.0") > 0)
        assertTrue(V17SystemHelpers.compareSemVer("v2.0", "1.8.0") > 0)
        assertEquals(0, V17SystemHelpers.compareSemVer("v1.8", "1.8.0"))
        assertEquals(0, V17SystemHelpers.compareSemVer("1.8.0-rc1", "v1.8"))
        assertTrue(V17SystemHelpers.compareSemVer("v1.7.2", "1.8.0") < 0)
        assertTrue(V17SystemHelpers.compareSemVer("1.7.9", "1.8.0") < 0)
    }

    @Test
    fun `decoder fallback order appends AVC after HEVC without duplicating AVC`() {
        assertEquals(
            listOf("video/hevc", "video/avc"),
            MediaCodecVideoDecoder.buildFallbackMimeOrder("video/hevc")
        )
        assertEquals(
            listOf("video/avc"),
            MediaCodecVideoDecoder.buildFallbackMimeOrder("video/avc")
        )
    }

    @Test
    fun `decoder ranking prefers hardware low-latency over plain hardware over software`() {
        val sw = DecoderCandidate("c2.android.avc.decoder", "video/avc", isHardwareAccelerated = false, supportsLowLatency = false)
        val hw = DecoderCandidate("OMX.qcom.video.decoder.avc", "video/avc", isHardwareAccelerated = true, supportsLowLatency = false)
        val hwLl = DecoderCandidate("c2.qti.avc.decoder.low_latency", "video/avc", isHardwareAccelerated = true, supportsLowLatency = true)

        assertEquals(hwLl, MediaCodecVideoDecoder.selectPreferredCandidate(listOf(sw, hw, hwLl)))
        assertEquals(hw, MediaCodecVideoDecoder.selectPreferredCandidate(listOf(sw, hw)))
        assertEquals(sw, MediaCodecVideoDecoder.selectPreferredCandidate(listOf(sw)))
        assertEquals("c2.qti.avc.decoder.low_latency (HW · LL)", hwLl.summaryLabel)
    }

    @Test
    fun `diagnostic report aggregates counts and produces sanitized shareable output`() {
        val report = HardwareDiagnosticReport(
            items = listOf(
                HardwareDiagnosticItem("avc", "H.264 Decoder", "c2.qti.avc (HW · LL)", DiagnosticStatus.PASS),
                HardwareDiagnosticItem("usb", "USB Tunnel", "Not attached", DiagnosticStatus.WARN),
                HardwareDiagnosticItem("net", "Network Link", "Offline", DiagnosticStatus.FAIL)
            )
        )
        assertEquals(1, report.passCount)
        assertEquals(1, report.warnCount)
        assertEquals(1, report.failCount)
        assertEquals("1 pass · 1 warn · 1 fail", report.summaryLine)

        val text = report.toShareableText()
        assertTrue(text.contains("DarkDesk v2.2.3"))
        assertTrue(text.contains("Protocol: v2.1"))
        assertTrue(text.contains("[PASS] H.264 Decoder"))
        assertTrue(text.contains("[WARN] USB Tunnel"))
        assertTrue(text.contains("[FAIL] Network Link"))
        assertFalse(text.contains("PASSWORD"))
        assertFalse(text.contains("SECRET"))
    }
}
