package com.example

import com.example.core.protocol.DualWireFrame
import com.example.core.protocol.DualWireFrameCodec
import com.example.core.protocol.PayloadTransferInfo
import com.example.core.protocol.WireMode
import com.example.core.transport.LanUdpIdentityPacket
import com.example.core.transport.LanUdpTcpLinkProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.IOException
import java.net.Inet4Address
import java.nio.charset.StandardCharsets

/**
 * Verifies byte-exact parity of the v2.6.2 dual-wire frame codec and stateless UDP 5901 beacon.
 */
class DualWireFrameTest {

    @Test
    fun binaryFrameRoundTripAutoDetectsBinaryWireMode() {
        val payload = """{"cmd":"ping"}""".toByteArray(StandardCharsets.UTF_8)
        val encoded = DualWireFrameCodec.encodeBinary(0x50.toByte(), payload)
        assertEquals(0x50.toByte(), encoded[0])
        assertEquals(0.toByte(), encoded[1])
        assertEquals(payload.size.toByte(), encoded[2])

        val decoded = DualWireFrameCodec.readFrame(ByteArrayInputStream(encoded))
        assertTrue(decoded is DualWireFrame.Binary)
        val bin = decoded as DualWireFrame.Binary
        assertEquals(WireMode.BINARY, bin.wireMode)
        assertEquals(0x50.toByte(), bin.opcode)
        assertArrayEquals(payload, bin.payload)
    }

    @Test
    fun jsonNetworkPacketAutoDetectsOpenBraceWireMode() {
        val original = DualWireFrame.JsonNetworkPacket(
            id = 1735000000123L,
            type = "darkdesk.ping",
            bodyJson = """{"nested":{"flag":true},"label":"hi {world}"}"""
        )
        val encoded = DualWireFrameCodec.encodeJsonNetworkPacket(original)
        assertEquals(DualWireFrameCodec.JSON_OPEN_BRACE, encoded[0])
        assertEquals('\n'.code.toByte(), encoded.last())

        val decoded = DualWireFrameCodec.readFrame(ByteArrayInputStream(encoded))
        assertTrue(decoded is DualWireFrame.JsonNetworkPacket)
        val packet = decoded as DualWireFrame.JsonNetworkPacket
        assertEquals(WireMode.JSON_NETWORK_PACKET, packet.wireMode)
        assertEquals(original.id, packet.id)
        assertEquals(original.type, packet.type)
        assertEquals(original.bodyJson, packet.bodyJson)
        assertFalse(packet.hasOutOfBandPayload())
    }

    @Test
    fun jsonNetworkPacketParsesOutOfBandPayloadDescriptor() {
        val validSha = "a".repeat(64)
        val transfer = PayloadTransferInfo(
            port = 5904,
            token = "tok_secret_262",
            sha256 = validSha,
            resumeOffset = 4096L
        )
        val packet = DualWireFrame.JsonNetworkPacket(
            id = 42L,
            type = "darkdesk.bundle.transfer",
            bodyJson = """{"name":"setup.darkdesk"}""",
            payloadSize = 1_048_576L,
            payloadTransferInfo = transfer
        )
        val encoded = DualWireFrameCodec.encodeJsonNetworkPacket(packet)
        val decoded = DualWireFrameCodec.readFrame(ByteArrayInputStream(encoded)) as DualWireFrame.JsonNetworkPacket

        assertTrue(decoded.hasOutOfBandPayload())
        assertEquals(1_048_576L, decoded.payloadSize)
        assertEquals(5904, decoded.payloadTransferInfo?.port)
        assertEquals("tok_secret_262", decoded.payloadTransferInfo?.token)
        assertEquals(validSha, decoded.payloadTransferInfo?.sha256)
        assertEquals(4096L, decoded.payloadTransferInfo?.resumeOffset)
    }

    @Test
    fun cleanEofReturnsNullWhileTruncatedFramesThrow() {
        assertNull(DualWireFrameCodec.readFrame(ByteArrayInputStream(ByteArray(0))))

        val truncatedHeader = byteArrayOf(0x50.toByte(), 0x00.toByte())
        var headerThrew = false
        try {
            DualWireFrameCodec.readFrame(ByteArrayInputStream(truncatedHeader))
        } catch (_: EOFException) {
            headerThrew = true
        }
        assertTrue(headerThrew)

        val unterminatedJson = """{"id":1,"type":"darkdesk.ping","body":{}}""".toByteArray(StandardCharsets.UTF_8)
        var jsonThrew = false
        try {
            DualWireFrameCodec.readFrame(ByteArrayInputStream(unterminatedJson))
        } catch (_: EOFException) {
            jsonThrew = true
        }
        assertTrue(jsonThrew)
    }

    @Test
    fun oversizedJsonNetworkPacketHits64KbLineGuard() {
        val hugeLine = ("{" + "a".repeat(DualWireFrameCodec.MAX_JSON_LINE_BYTES + 128) + "\n")
            .toByteArray(StandardCharsets.UTF_8)
        var threw = false
        try {
            DualWireFrameCodec.readFrame(ByteArrayInputStream(hugeLine))
        } catch (_: IOException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun udpIdentityPacketRoundTripAndBroadcastComputation() {
        val identity = LanUdpIdentityPacket(
            id = 590101L,
            deviceId = "phone-pixel-9",
            deviceName = "Pixel 9 Pro",
            protocolVersion = AppVersion.PROTOCOL_VERSION,
            tcpPort = AppVersion.CONTROL_PORT
        )
        val decoded = LanUdpIdentityPacket.fromBytes(identity.toBytes())
        assertNotNull(decoded)
        assertEquals("phone-pixel-9", decoded?.deviceId)
        assertEquals("Pixel 9 Pro", decoded?.deviceName)
        assertEquals("phone", decoded?.deviceType)
        assertEquals(AppVersion.PROTOCOL_VERSION, decoded?.protocolVersion)
        assertEquals(AppVersion.CONTROL_PORT, decoded?.tcpPort)
        assertTrue(decoded?.incomingCapabilities?.isNotEmpty() == true)
        assertTrue(decoded?.outgoingCapabilities?.isNotEmpty() == true)

        val ip = Inet4Address.getByName("192.168.10.42") as Inet4Address
        val bcast24 = LanUdpTcpLinkProvider.computeIpv4Broadcast(ip, 24)
        assertEquals("192.168.10.255", bcast24?.hostAddress)
        val bcast16 = LanUdpTcpLinkProvider.computeIpv4Broadcast(ip, 16)
        assertEquals("192.168.255.255", bcast16?.hostAddress)
        assertNull(LanUdpTcpLinkProvider.computeIpv4Broadcast(ip, 32))
    }

    @Test
    fun udp5901LoopbackSelfTestSucceeds() {
        assertTrue(LanUdpTcpLinkProvider.runLoopbackSelfTest())
    }
}
