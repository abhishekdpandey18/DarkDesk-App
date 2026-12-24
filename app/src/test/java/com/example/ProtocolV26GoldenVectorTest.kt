package com.example

import com.example.core.protocol.DualWireFrame
import com.example.core.protocol.DualWireFrameCodec
import com.example.core.protocol.ProtocolCapabilities
import com.example.core.transport.LanUdpIdentityPacket
import com.example.core.transport.LanUdpTcpLinkProvider
import com.example.network.DarkDeskProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

/**
 * Golden-vector parity tests for DarkDesk Protocol v2.6 (`v2.3`–`v2.6` backward compatibility).
 */
class ProtocolV26GoldenVectorTest {

    @Test
    fun protocolCapabilitiesAcceptsV27StrictlyAndRejectsOlderVersions() {
        assertTrue(ProtocolCapabilities.isProtocolSupported("2.7"))
        assertTrue(ProtocolCapabilities.isProtocolSupported("2.7.0"))
        assertTrue(ProtocolCapabilities.isProtocolSupported("v2.7.1"))

        assertFalse(ProtocolCapabilities.isProtocolSupported("2.6"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("2.5"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("2.4"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("2.3"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("1.9"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("3.0"))
        assertFalse(ProtocolCapabilities.isProtocolSupported(""))
    }

    @Test
    fun v26HandshakeAndLegacyV21CompanionVersionParity() {
        val hello = DarkDeskProtocol.buildV23Handshake(deviceId = "golden-v27")
        assertEquals("2.7.0", hello.version)
        assertEquals("2.7.0", hello.companionVersion)
        assertEquals("2.7", hello.protocolVersion)

        val v27Json = DarkDeskProtocol.encodeCanonicalHandshakeJson(hello)
        assertTrue(v27Json.contains(""""version":"2.7.0""""))
        assertTrue(v27Json.contains(""""companion_version":"2.7.0""""))
        assertTrue(v27Json.contains(""""protocol_version":"2.7""""))

        val v21ReqJson = DarkDeskProtocol.buildHandshakeRequestJson()
        assertTrue(v21ReqJson.contains(""""client_version":"2.7.0""""))
        assertTrue(v21ReqJson.contains(""""protocol_version":"2.7""""))
        assertFalse(v21ReqJson.contains("companion_version"))
    }

    @Test
    fun rustHostV26GoldenIdentityPacketDecodesCleanly() {
        val rustGolden = """{"id":1735000000,"type":"darkdesk.identity","body":{"deviceId":"rust-host-01","deviceName":"Workstation","deviceType":"desktop","protocolVersion":"2.7","tcpPort":5901,"incomingCapabilities":["darkdesk.command_deck.exec"],"outgoingCapabilities":["darkdesk.companion.telemetry"]}}""" + "\n"
        val frame = DualWireFrameCodec.readFrame(ByteArrayInputStream(rustGolden.toByteArray(StandardCharsets.UTF_8)))
        assertTrue(frame is DualWireFrame.JsonNetworkPacket)
        val identity = LanUdpIdentityPacket.fromBytes(rustGolden.toByteArray(StandardCharsets.UTF_8))
        assertEquals("rust-host-01", identity?.deviceId)
        assertEquals("Workstation", identity?.deviceName)
        assertEquals("desktop", identity?.deviceType)
        assertEquals("2.7", identity?.protocolVersion)
        assertEquals(5901, identity?.tcpPort)
        assertTrue(LanUdpTcpLinkProvider.runLoopbackSelfTest())
    }
}
