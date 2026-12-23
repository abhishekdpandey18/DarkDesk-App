package com.example

import com.example.data.LinuxKeyCodes
import com.example.data.PressureCurve
import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream

class ExampleUnitTest {

    @Test
    fun `protocol v19 self test passes all 79 packet types`() {
        val result = DarkDeskProtocol.runSelfTest()
        assertTrue(result.detail, result.passed)
        assertEquals(79, result.packetCount)
    }

    @Test
    fun `video frame length prefix round trips accurately`() {
        val payload = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1F)
        val out = ByteArrayOutputStream()
        DarkDeskProtocol.writeVideoFrame(out, payload)
        val decoded = DarkDeskProtocol.readVideoFrame(DataInputStream(ByteArrayInputStream(out.toByteArray())))
        assertArrayEquals(payload, decoded)
    }

    @Test
    fun `qr pairing payload parses v13 fields`() {
        val json = """{"ip":"192.168.1.42","video_port":5900,"ctrl_port":5901,"audio_port":5902,"pin":"4821","host_name":"ArchBox","version":"v1.3"}"""
        val parsed = DarkDeskProtocol.parseQrPairingPayload(json)
        assertNotNull(parsed)
        assertEquals("192.168.1.42", parsed?.ip)
        assertEquals(5902, parsed?.audioPort)
        assertEquals("4821", parsed?.pin)
        assertEquals("ArchBox", parsed?.hostName)
    }

    @Test
    fun `filename sanitizer strips traversal segments`() {
        assertEquals("notes.txt", DarkDeskProtocol.sanitizeFilename("../../etc/../notes.txt"))
        assertEquals("photo_1.png", DarkDeskProtocol.sanitizeFilename("C:\\tmp\\photo:1.png"))
    }

    @Test
    fun `pressure curves clamp and transform values`() {
        assertEquals(0.5f, PressureCurve.LINEAR.mapPressure(0.5f), 0.001f)
        assertEquals(0.707f, PressureCurve.SOFT.mapPressure(0.5f), 0.01f)
        assertEquals(0.25f, PressureCurve.FIRM.mapPressure(0.5f), 0.001f)
        assertEquals(1f, PressureCurve.LINEAR.mapPressure(2f), 0.001f)
    }

    @Test
    fun `linux combo formatting produces expected display strings`() {
        assertEquals(
            "CTRL+ALT+T",
            LinuxKeyCodes.formatCombo(
                (DarkDeskProtocol.MOD_CTRL.toInt() or DarkDeskProtocol.MOD_ALT.toInt()).toByte(),
                "t"
            )
        )
    }

    @Test
    fun `file chunk 0x07 round trips accurately`() {
        val chunk = ControlPacket.FileChunk("demo.txt", 1, 3, "darkdesk".toByteArray())
        val decoded = DarkDeskProtocol.decodeControlFrame(DarkDeskProtocol.encodeControlPacket(chunk))
        assertEquals(chunk, decoded)
    }
}
