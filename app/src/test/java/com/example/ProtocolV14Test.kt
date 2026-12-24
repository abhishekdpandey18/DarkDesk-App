package com.example

import com.example.network.BatteryPayload
import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import com.example.network.MediaStatePayload
import com.example.network.SystemStatsPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ProtocolV14Test {

    @Test
    fun `0x08 SystemStats round trips with GPU values and null GPU`() {
        val withGpu = ControlPacket.SystemStats(
            SystemStatsPayload(
                cpu = 42.5f,
                cpuTemp = 64.0f,
                cpuCores = listOf(35.0f, 50.0f, 41.5f, 43.5f),
                loadAvg = "1.42",
                ramUsed = 9.25f,
                ramTotal = 32.0f,
                swapUsed = 0.5f,
                gpuUtil = 55.0f,
                gpuTemp = 61.0f,
                vramUsed = 2.4f,
                vramTotal = 8.0f,
                diskUsed = 62.5f,
                netUpMbps = 3.2f,
                netDownMbps = 48.7f,
                uptimeSeconds = 172_800L
            )
        )
        val decodedGpu = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(withGpu)
        ) as ControlPacket.SystemStats
        assertEquals(withGpu.stats.cpu, decodedGpu.stats.cpu, 0.05f)
        assertEquals(withGpu.stats.cpuCores.size, decodedGpu.stats.cpuCores.size)
        assertEquals(55.0f, decodedGpu.stats.gpuUtil!!, 0.05f)
        assertEquals(8.0f, decodedGpu.stats.vramTotal!!, 0.05f)
        assertEquals(172_800L, decodedGpu.stats.uptimeSeconds)

        val noGpu = ControlPacket.SystemStats(
            SystemStatsPayload(
                cpu = 12.0f,
                cpuTemp = null,
                cpuCores = emptyList(),
                ramUsed = 4.0f,
                ramTotal = 16.0f,
                swapUsed = 0.0f,
                gpuUtil = null,
                gpuTemp = null,
                vramUsed = null,
                vramTotal = null,
                diskUsed = 33.0f,
                netUpMbps = 0.1f,
                netDownMbps = 0.4f,
                uptimeSeconds = 3_600L
            )
        )
        val decodedNoGpu = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(noGpu)
        ) as ControlPacket.SystemStats
        assertNull(decodedNoGpu.stats.gpuUtil)
        assertNull(decodedNoGpu.stats.gpuTemp)
        assertNull(decodedNoGpu.stats.vramUsed)
        assertNull(decodedNoGpu.stats.vramTotal)
    }

    @Test
    fun `0x09 Battery round trips accurately`() {
        val pkt = ControlPacket.Battery(BatteryPayload(74, false, 7_200L, "power-saver"))
        val decoded = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(pkt)
        ) as ControlPacket.Battery
        assertEquals(pkt.state, decoded.state)
    }

    @Test
    fun `0x0A MediaState round trips with and without album art`() {
        val pktWithArt = ControlPacket.MediaState(
            MediaStatePayload(
                title = "Night Drive",
                artist = "Synthwave",
                album = "AMOLED",
                artBase64Jpeg = "/9j/4AAQSkZJRg==",
                positionMs = 45_000L,
                durationMs = 210_000L,
                playing = true,
                volume = 0.72f,
                muted = false
            )
        )
        val decoded = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(pktWithArt)
        ) as ControlPacket.MediaState
        assertEquals(pktWithArt.state, decoded.state)

        val pktNoArt = ControlPacket.MediaState(
            MediaStatePayload("Track", "Artist", "", null, 0L, 100_000L, false, 0.3f, true)
        )
        val decodedNoArt = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(pktNoArt)
        ) as ControlPacket.MediaState
        assertNull(decodedNoArt.state.artBase64Jpeg)
        assertTrue(decodedNoArt.state.muted)
    }

    @Test
    fun `0x0B MediaCommand encodes optional float32 volume big endian`() {
        val playPause = ControlPacket.MediaCommand(DarkDeskProtocol.MEDIA_CMD_PLAY_PAUSE, null)
        val playFrame = DarkDeskProtocol.encodeControlPacket(playPause)
        assertEquals(4, playFrame.size) // 1 type + 2 len + 1 cmd_id
        assertEquals(playPause, DarkDeskProtocol.decodeControlFrame(playFrame))

        val vol = ControlPacket.MediaCommand(DarkDeskProtocol.MEDIA_CMD_VOLUME_SET, 0.6f)
        val volFrame = DarkDeskProtocol.encodeControlPacket(vol)
        assertEquals(8, volFrame.size) // 1 type + 2 len + 1 cmd_id + 4 float32
        val decodedVol = DarkDeskProtocol.decodeControlFrame(volFrame) as ControlPacket.MediaCommand
        assertEquals(DarkDeskProtocol.MEDIA_CMD_VOLUME_SET, decodedVol.cmdId)
        assertEquals(0.6f, decodedVol.volume!!, 0.0001f)
    }

    @Test
    fun `0x0C ActionTrigger and 0x0D ActionResult round trip accurately`() {
        val trigger = ControlPacket.ActionTrigger("SLEEP", confirmed = true)
        val decodedTrigger = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(trigger)
        ) as ControlPacket.ActionTrigger
        assertEquals("SLEEP", decodedTrigger.actionId)
        assertTrue(decodedTrigger.confirmed)

        val resultOk = ControlPacket.ActionResult(true, "LOCK_SCREEN", "Session locked")
        val decodedOk = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(resultOk)
        ) as ControlPacket.ActionResult
        assertEquals(resultOk, decodedOk)

        val resultErr = ControlPacket.ActionResult(false, "SLEEP", "Rate limited")
        val decodedErr = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(resultErr)
        ) as ControlPacket.ActionResult
        assertEquals(resultErr, decodedErr)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `0x0C rejects raw shell strings`() {
        DarkDeskProtocol.encodeControlPacket(
            ControlPacket.ActionTrigger("rm -rf /", confirmed = true)
        )
    }

    @Test
    fun `0x0E Heartbeat round trips int64 big endian timestamp`() {
        val ts = 1_766_469_123_456L
        val frame = DarkDeskProtocol.encodeControlPacket(ControlPacket.Heartbeat(ts))
        assertEquals(11, frame.size) // 1 type + 2 len + 8 int64
        val rawTs = ByteBuffer.wrap(frame, 3, 8).order(ByteOrder.BIG_ENDIAN).long
        assertEquals(ts, rawTs)
        val decoded = DarkDeskProtocol.decodeControlFrame(frame) as ControlPacket.Heartbeat
        assertEquals(ts, decoded.timestampMs)
    }

    @Test
    fun `0x0F PowerProfileSet round trips confirmed flag and name`() {
        val pkt = ControlPacket.PowerProfileSet("performance", confirmed = true)
        val decoded = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(pkt)
        ) as ControlPacket.PowerProfileSet
        assertEquals("performance", decoded.profileName)
        assertTrue(decoded.confirmed)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `0x0F rejects unconfirmed power profile changes`() {
        DarkDeskProtocol.encodeControlPacket(
            ControlPacket.PowerProfileSet("performance", confirmed = false)
        )
    }

    @Test
    fun `handshake negotiation gates v13 and enables v14 Companion Mode`() {
        val reqJson = DarkDeskProtocol.buildHandshakeRequestJson()
        assertTrue(reqJson.contains(""""client_version":"2.3.1""""))
        assertTrue(reqJson.contains(""""protocol_version":"2.3""""))

        val v14Resp = DarkDeskProtocol.buildHandshakeResponseJson(
            hostVersion = "1.4",
            protocolVersion = "1.4",
            capabilities = listOf("stats", "battery", "media", "actions")
        )
        val v14Info = DarkDeskProtocol.parseHandshakeResponse(v14Resp)
        assertNotNull(v14Info)
        assertTrue(v14Info!!.supportsCompanion)
        assertEquals(4, v14Info.capabilities.size)

        val v13Resp = """{"host_version":"1.3","protocol_version":"1.3","capabilities":[]}"""
        val v13Info = DarkDeskProtocol.parseHandshakeResponse(v13Resp)
        assertNotNull(v13Info)
        assertFalse(v13Info!!.supportsCompanion)
    }

    @Test
    fun `protocol v21 self test verifies all 85 packet types`() {
        val selfTest = DarkDeskProtocol.runSelfTest()
        assertTrue(selfTest.detail, selfTest.passed)
        assertEquals(85, selfTest.packetCount)
    }
}
