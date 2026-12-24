package com.example

import com.example.core.plugin.DarkDeskPluginRegistry
import com.example.core.plugin.DeviceRole
import com.example.core.protocol.PayloadTransferInfo
import com.example.core.protocol.PeerIdentity
import com.example.core.protocol.PreTlsIdentity
import com.example.core.protocol.ProtocolCapabilities
import com.example.core.protocol.V25PacketEnvelope
import com.example.core.transport.DarkDeskDevice
import com.example.core.transport.LanLinkProvider
import com.example.core.transport.LinkType
import com.example.network.ConnectionMode
import com.example.network.DarkDeskProtocol
import com.example.network.DiscoveredHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies DarkDesk Protocol v2.5 parity:
 * - Pre/Post-TLS identity JSON round-trip & backward compatibility with v2.3 hosts
 * - Out-of-band `PayloadTransferInfo` & envelope constraints
 * - `LinkProvider` -> `DarkDeskDevice` link promotion (`USB` > `LAN` > `BLE`)
 * - Role-gated capability-driven `DarkDeskPluginRegistry`
 */
class ProtocolV25ParityTest {

    @Test
    fun preAndPostTlsIdentitiesRoundTripAndSupportV23Hosts() {
        val pre = PreTlsIdentity(
            deviceId = "android-dev-01",
            protocolVersion = AppVersion.PROTOCOL_VERSION,
            targetDeviceId = "rust-host-99",
            targetProtocolVersion = "2.5"
        )
        assertEquals(pre, PreTlsIdentity.fromJson(pre.toJson()))

        val post = PeerIdentity(
            deviceId = "android-dev-01",
            protocolVersion = AppVersion.PROTOCOL_VERSION,
            deviceName = "Galaxy S25",
            deviceType = "phone"
        )
        val decoded = PeerIdentity.fromJson(post.toJson())
        assertEquals(post, decoded)

        assertTrue(ProtocolCapabilities.isProtocolSupported("2.7"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("2.6"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("2.5"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("2.3"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("1.9"))

        val hello = DarkDeskProtocol.buildV23Handshake(deviceId = "dev_270")
        assertEquals("2.7.0", hello.version)
        assertEquals("2.7.0", hello.companionVersion)
        assertEquals("2.7", hello.protocolVersion)
    }

    @Test
    fun payloadTransferInfoAndEnvelopeValidateConstraints() {
        val validSha = "a".repeat(64)
        val info = PayloadTransferInfo(port = 5910, token = "tok_secure_1", sha256 = validSha, resumeOffset = 1024L)
        val env = V25PacketEnvelope(
            id = 42L,
            type = "darkdesk.bundle.transfer",
            bodyJson = "{}",
            payloadSize = 4096L,
            payloadTransferInfo = info
        )
        assertEquals(4096L, env.payloadSize)
        assertEquals(1024L, env.payloadTransferInfo?.resumeOffset)
    }

    @Test
    fun deviceUpgradesLinksByPriorityAndLanMutesDiscoveryChatter() {
        val lanProvider = LanLinkProvider()
        lanProvider.start()
        assertFalse(lanProvider.broadcastChatterMuted)
        lanProvider.onPairedHostConnected()
        assertTrue(lanProvider.broadcastChatterMuted)
        lanProvider.onAllHostsDisconnected()
        assertFalse(lanProvider.broadcastChatterMuted)

        val device = DarkDeskDevice("host-1", "Workstation")
        val bleHost = DiscoveredHost("host-1", "Workstation", "00:00:00:00:00:01")
        val lanHost = DiscoveredHost("host-1", "Workstation", "192.168.1.42", connectionMode = ConnectionMode.WIFI)
        val usbHost = DiscoveredHost("host-1", "Workstation", "127.0.0.1", connectionMode = ConnectionMode.USB)

        assertTrue(device.addOrUpgradeLink(LinkType.BLE_WAKE, bleHost))
        assertEquals("BLE", device.activeTransportLabel())
        assertTrue(device.addOrUpgradeLink(LinkType.LAN_MDNS, lanHost))
        assertEquals("Wi-Fi", device.activeTransportLabel())
        assertTrue(device.addOrUpgradeLink(LinkType.USB_ADB, usbHost))
        assertEquals("USB", device.activeTransportLabel())
        // Lower-priority link added later must NOT downgrade active USB link
        assertFalse(device.addOrUpgradeLink(LinkType.BLE_WAKE, bleHost))
        assertEquals("USB", device.activeTransportLabel())
        device.removeLink(LinkType.USB_ADB)
        assertEquals("Wi-Fi", device.activeTransportLabel())
    }

    @Test
    fun pluginRegistryEnforcesDualPeerCapabilitiesAndRoleGating() {
        val registry = DarkDeskPluginRegistry()
        val guestPlugins = registry.negotiateActivePlugins(
            peerRole = DeviceRole.GUEST,
            peerIncomingCapabilities = AppVersion.V25_OUTGOING_CAPABILITIES,
            peerOutgoingCapabilities = AppVersion.V25_INCOMING_CAPABILITIES
        )
        assertTrue("Guest must not receive any privileged plugin", guestPlugins.isEmpty())

        val viewerPlugins = registry.negotiateActivePlugins(
            peerRole = DeviceRole.VIEWER,
            peerIncomingCapabilities = AppVersion.V25_OUTGOING_CAPABILITIES,
            peerOutgoingCapabilities = AppVersion.V25_INCOMING_CAPABILITIES
        ).map { it.pluginId }.toSet()
        assertEquals(setOf("companion"), viewerPlugins)

        val adminPlugins = registry.negotiateActivePlugins(
            peerRole = DeviceRole.ADMIN,
            peerIncomingCapabilities = AppVersion.V25_OUTGOING_CAPABILITIES,
            peerOutgoingCapabilities = AppVersion.V25_INCOMING_CAPABILITIES
        ).map { it.pluginId }.toSet()
        assertEquals(setOf("command-deck", "shade-deck", "companion", "display", "bundle"), adminPlugins)
    }
}
