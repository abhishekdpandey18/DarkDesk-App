package com.example

import com.example.network.ConnectionMode
import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import com.example.network.DiscoveredHost
import com.example.network.UnifiedAutoConnector
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verification suite for DarkDesk v2.3.2:
 * - `companion_version` in v2.3 canonical handshake (0x00)
 * - Exact preservation of v2.1 handshake wire format (no `companion_version`)
 * - Semver host version outdated comparison (`isHostOutdated`)
 * - `UnifiedAutoConnector` loopback detection and parallel transport race
 */
class ProtocolV232Test {

    @Test
    fun v23HandshakeIncludesCompanionVersionAndRoundTrips() {
        val hello = DarkDeskProtocol.buildV23Handshake(
            platform = "android",
            sessionMode = DarkDeskProtocol.SESSION_MODE_CONTROL_FIRST,
            deviceId = "dev_232",
            deviceName = "Galaxy S25"
        )
        assertEquals("2.4.0", hello.version)
        assertEquals("2.4.0", hello.companionVersion)
        assertEquals("2.3", hello.protocolVersion)

        val json = DarkDeskProtocol.encodeCanonicalHandshakeJson(hello)
        assertTrue(json.contains(""""version":"2.4.0""""))
        assertTrue(json.contains(""""companion_version":"2.4.0""""))
        assertTrue(json.contains(""""protocol_version":"2.3""""))

        val frame = DarkDeskProtocol.encodeControlPacket(hello)
        val decoded = DarkDeskProtocol.decodeControlFrame(frame) as ControlPacket.CanonicalHandshake
        assertEquals(hello, decoded)
        assertEquals("2.4.0", decoded.companionVersion)
    }

    @Test
    fun v21HandshakeOmitsCompanionVersionForParity() {
        val v21 = DarkDeskProtocol.buildV21Handshake(
            platform = "android",
            sessionMode = DarkDeskProtocol.SESSION_MODE_CONTROL_ONLY
        )
        assertEquals("2.1", v21.version)
        assertEquals("2.1", v21.protocolVersion)
        assertEquals("", v21.companionVersion)

        val json = DarkDeskProtocol.encodeCanonicalHandshakeJson(v21)
        assertFalse(json.contains("companion_version"))
        assertTrue(json.contains(""""version":"2.1""""))
    }

    @Test
    fun isHostOutdatedComparesSemverCorrectly() {
        assertTrue(DarkDeskProtocol.isHostOutdated("2.3.1", "2.3.2"))
        assertTrue(DarkDeskProtocol.isHostOutdated("v2.2.9", "2.3.2"))
        assertTrue(DarkDeskProtocol.isHostOutdated("1.4", "2.3.2"))
        assertFalse(DarkDeskProtocol.isHostOutdated("2.3.2", "2.3.2"))
        assertFalse(DarkDeskProtocol.isHostOutdated("v2.3.2", "2.3.2"))
        assertFalse(DarkDeskProtocol.isHostOutdated("2.4.0", "2.3.2"))
        assertFalse(DarkDeskProtocol.isHostOutdated("2.3.2-rc1", "2.3.2"))
        assertFalse(DarkDeskProtocol.isHostOutdated("", "2.3.2"))
        assertFalse(DarkDeskProtocol.isHostOutdated(null, "2.3.2"))
        assertFalse(DarkDeskProtocol.isHostOutdated("unknown", "2.3.2"))
    }

    @Test
    fun unifiedAutoConnectorDetectsLoopbackAndPicksFastestWinner() = runTest {
        assertTrue(UnifiedAutoConnector.isLoopbackHost("127.0.0.1"))
        assertTrue(UnifiedAutoConnector.isLoopbackHost("localhost"))
        assertTrue(UnifiedAutoConnector.isLoopbackHost("::1"))
        assertFalse(UnifiedAutoConnector.isLoopbackHost("192.168.1.42"))

        val slowUsb = DiscoveredHost(
            id = "usb",
            name = "USB Host",
            ipAddress = "127.0.0.1",
            controlPort = 5901,
            connectionMode = ConnectionMode.USB
        )
        val fastWifi = DiscoveredHost(
            id = "wifi",
            name = "Workstation",
            ipAddress = "192.168.1.42",
            controlPort = 5901,
            connectionMode = ConnectionMode.WIFI
        )
        val dupWifi = fastWifi.copy(id = "wifi_dup")
        val candidates = UnifiedAutoConnector.buildCandidates(
            usbHost = slowUsb,
            mdnsHosts = listOf(fastWifi),
            trustedHosts = listOf(dupWifi)
        )
        assertEquals(2, candidates.size)

        val winner = UnifiedAutoConnector.raceTransports(
            candidates = candidates,
            timeoutMs = 290L,
            probe = { host ->
                if (host.id == "usb") {
                    delay(120L)
                    120
                } else {
                    delay(10L)
                    10
                }
            }
        )
        assertNotNull(winner)
        assertEquals("wifi", winner!!.host.id)
        assertEquals("Wi-Fi", winner.transportLabel)
        assertEquals(10, winner.rttMs)
    }
}
