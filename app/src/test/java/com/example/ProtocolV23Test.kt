package com.example

import com.example.data.MacroCardSpan
import com.example.data.NotificationDeckCodec
import com.example.data.NotificationDeckConfig
import com.example.data.ShadeButtonDensity
import com.example.data.ShadeGridLayout
import com.example.data.UnifiedMacro
import com.example.data.UnifiedMacroPresets
import com.example.data.UnifiedMacroSerializer
import com.example.network.ConnectionMode
import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import com.example.network.DiscoveredHost
import com.example.network.UnifiedAutoConnector
import com.example.services.NotificationShadeRenderer
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit test suite verifying DarkDesk v2.3.1 Command-First architecture:
 * - Single-source v2.3.1 / Protocol v2.3 branding & canonical handshake
 * - Backward compatibility of v2.1 handshake & 0x50-0x59 binary codecs
 * - 0x57 on-demand display toggle round-trip
 * - UnifiedAutoConnector parallel race selecting fastest responder
 * - Mega Notification Deck 3x3 / 3x4 grids (12 slots), density & unique PendingIntent codes
 * - Extended UnifiedMacro card styling (category, span, badge, emoji, borderGlow, haptic)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProtocolV23Test {

    @Test
    fun v231BrandingAndCanonicalHandshake() {
        assertEquals("v2.7", AppVersion.APP_SERIES_VERSION)
        assertEquals("v2.7.0", AppVersion.APP_VERSION)
        assertEquals("DarkDesk v2.7.0", AppVersion.APP_FULL_TITLE)
        assertEquals("DarkDesk v2.7.0 (Android App)", AppVersion.APP_ABOUT_TITLE)
        assertEquals("2.7.0", AppVersion.CLIENT_VERSION_NUMBER)
        assertEquals("2.7", AppVersion.PROTOCOL_VERSION)
        assertEquals("Protocol v2.7", AppVersion.PROTOCOL_LABEL)

        val hello = DarkDeskProtocol.buildV23Handshake(
            platform = "android",
            deviceId = "dev_231",
            deviceName = "Pixel"
        )
        assertEquals("2.7.0", hello.version)
        assertEquals("2.7.0", hello.companionVersion)
        assertEquals("2.7", hello.protocolVersion)
        assertEquals(DarkDeskProtocol.SESSION_MODE_CONTROL_FIRST, hello.sessionMode)
        assertTrue(hello.capabilities.containsAll(AppVersion.V23_CANONICAL_CAPABILITIES))

        val encoded = DarkDeskProtocol.encodeControlPacket(hello)
        val decoded = DarkDeskProtocol.decodeControlFrame(encoded) as ControlPacket.CanonicalHandshake
        assertEquals(hello, decoded)
    }

    @Test
    fun v21HandshakeAndDisplayToggleCompatibility() {
        val v21 = DarkDeskProtocol.buildV21Handshake(
            platform = "linux",
            sessionMode = DarkDeskProtocol.SESSION_MODE_CONTROL_ONLY
        )
        val v21Decoded = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(v21)
        ) as ControlPacket.CanonicalHandshake
        assertEquals(DarkDeskProtocol.SESSION_MODE_CONTROL_ONLY, v21Decoded.sessionMode)

        val startExtend = ControlPacket.DisplaySessionControl(
            action = DarkDeskProtocol.DISPLAY_ACTION_START_EXTEND,
            width = 1920,
            height = 1080,
            fps = 60
        )
        val stopDisplay = ControlPacket.DisplaySessionControl(
            action = DarkDeskProtocol.DISPLAY_ACTION_STOP
        )
        assertEquals(startExtend, DarkDeskProtocol.decodeControlFrame(DarkDeskProtocol.encodeControlPacket(startExtend)))
        assertEquals(stopDisplay, DarkDeskProtocol.decodeControlFrame(DarkDeskProtocol.encodeControlPacket(stopDisplay)))
    }

    @Test
    fun parallelAutoConnectorPicksFastestEndpoint() = runTest {
        val usb = DiscoveredHost(
            id = "usb",
            name = "USB Host",
            ipAddress = "127.0.0.1",
            connectionMode = ConnectionMode.USB
        )
        val lanSlow = DiscoveredHost(
            id = "lan_slow",
            name = "Slow PC",
            ipAddress = "192.168.1.20",
            connectionMode = ConnectionMode.WIFI
        )
        val lanFast = DiscoveredHost(
            id = "lan_fast",
            name = "Fast PC",
            ipAddress = "192.168.1.10",
            connectionMode = ConnectionMode.WIFI
        )

        val candidates = UnifiedAutoConnector.buildCandidates(
            usbHost = usb,
            mdnsHosts = listOf(lanSlow, lanFast),
            trustedHosts = listOf(lanFast) // duplicate should be deduped
        )
        assertEquals(3, candidates.size)

        val winner = UnifiedAutoConnector.raceTransports(
            candidates = candidates,
            timeoutMs = 280L
        ) { host ->
            when (host.id) {
                "usb" -> { delay(180L); 5 }
                "lan_slow" -> { delay(150L); 20 }
                "lan_fast" -> { delay(15L); 3 }
                else -> null
            }
        }
        assertNotNull(winner)
        assertEquals("lan_fast", winner?.host?.id)
        assertEquals("Wi-Fi", winner?.transportLabel)
        assertEquals(3, winner?.rttMs)
    }

    @Test
    fun megaShade12SlotsDensityAndPendingIntentUniqueness() {
        assertEquals(9, ShadeGridLayout.GRID_3X3.capacity)
        assertEquals(12, ShadeGridLayout.GRID_3X4.capacity)

        val cfg = NotificationDeckConfig(
            gridLayout = ShadeGridLayout.GRID_3X4,
            buttonDensity = ShadeButtonDensity.COMPACT
        )
        val encoded = NotificationDeckCodec.encode(cfg)
        val decoded = NotificationDeckCodec.decode(encoded)
        assertEquals(ShadeGridLayout.GRID_3X4, decoded.gridLayout)
        assertEquals(ShadeButtonDensity.COMPACT, decoded.buttonDensity)
        assertEquals(12, decoded.effectiveExpandedSlots().size)

        val reqCodes = (0 until 12).map { NotificationShadeRenderer.requestCodeForSlot(false, it) } +
            (0 until 3).map { NotificationShadeRenderer.requestCodeForSlot(true, it) } +
            listOf(
                NotificationShadeRenderer.REQ_OPEN_APP,
                NotificationShadeRenderer.REQ_TOGGLE_LOCK,
                NotificationShadeRenderer.REQ_REFRESH,
                NotificationShadeRenderer.REQ_CYCLE_HOST,
                NotificationShadeRenderer.REQ_EXTEND_SCREEN
            )
        assertEquals(reqCodes.size, reqCodes.toSet().size)
    }

    @Test
    fun unifiedMacroV231CustomFieldsRoundTrip() {
        assertEquals(12, UnifiedMacroPresets.oneUiSwatches.size)
        val original = UnifiedMacro(
            id = "mac_v231_test",
            label = "Deploy",
            category = "DevOps",
            span = MacroCardSpan.TWO_BY_TWO,
            badgeOverride = "SH",
            emoji = "🚀",
            borderGlow = true,
            hapticStrength = 2,
            command = "./deploy.sh"
        )
        val decoded = UnifiedMacroSerializer.decodeOne(UnifiedMacroSerializer.encodeOne(original))
        assertNotNull(decoded)
        assertEquals("DevOps", decoded?.category)
        assertEquals(MacroCardSpan.TWO_BY_TWO, decoded?.span)
        assertEquals("SH", decoded?.displayBadge)
        assertEquals("🚀", decoded?.emoji)
        assertEquals(true, decoded?.borderGlow)
        assertEquals(2, decoded?.hapticStrength)
    }
}
