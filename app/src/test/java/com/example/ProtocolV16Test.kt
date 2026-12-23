package com.example

import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import com.example.network.MediaStatePayload
import com.example.network.NotificationPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ProtocolV16Test {

    @Test
    fun `0x10 through 0x1D ecosystem packets round trip cleanly`() {
        val samples = listOf(
            ControlPacket.Handshake(
                DarkDeskProtocol.buildHandshakeRequestJson(
                    sha256Pin = "123456",
                    deviceId = "android-01",
                    deviceName = "Pixel",
                    enabledPlugins = listOf("notifications", "sms", "remote_fs"),
                    tlsEnabled = true
                )
            ),
            ControlPacket.NotificationPost(
                NotificationPayload(
                    id = "notif-42",
                    appName = "Messages",
                    packageName = "com.example.msg",
                    title = "Alex",
                    text = "Meet at 6?",
                    priority = 2,
                    iconBase64 = "AAEC",
                    actions = listOf("Reply", "Mark Read"),
                    canReply = true,
                    timestampMs = 1_766_469_123_456L
                )
            ),
            ControlPacket.NotificationDismiss("notif-42"),
            ControlPacket.NotificationAction("notif-42", 0, "On my way"),
            ControlPacket.ShareContent("url", "https://example.org/darkdesk"),
            ControlPacket.ShareContent("text", "Hello from Android"),
            ControlPacket.PresenterEvent("laser", 0.25f, 0.75f),
            ControlPacket.FindPhone(true),
            ControlPacket.Ping("Ping from phone"),
            ControlPacket.SftpInfo(5904, "darkdesk", "ephemeral_tok", "/shared"),
            ControlPacket.RemoteFs("list", "/Documents/Reports", "[]"),
            ControlPacket.SmsSync("threads", "t-1", """[{"id":"t-1","address":"+15550001111"}]"""),
            ControlPacket.SmsSend("+15550001111", "Running 5m late"),
            ControlPacket.CallEvent("ringing", "+15550001111", "Alex", true),
            ControlPacket.DesktopLock("lock", biometricVerified = false),
            ControlPacket.DesktopLock("unlock", biometricVerified = true)
        )

        for (sample in samples) {
            val encoded = DarkDeskProtocol.encodeControlPacket(sample)
            val decoded = DarkDeskProtocol.decodeControlFrame(encoded)
            assertEquals("Round-trip mismatch for ${sample::class.simpleName}", sample, decoded)
        }
    }

    @Test
    fun `0x0B seek and select player encode expected binary formats`() {
        val seekPkt = ControlPacket.MediaCommand(
            cmdId = DarkDeskProtocol.MEDIA_CMD_SEEK_TO,
            positionMs = 123_456L
        )
        val seekFrame = DarkDeskProtocol.encodeControlPacket(seekPkt)
        assertEquals(12, seekFrame.size) // 1 type + 2 len + 1 cmd + 8 int64
        val rawPos = ByteBuffer.wrap(seekFrame, 4, 8).order(ByteOrder.BIG_ENDIAN).long
        assertEquals(123_456L, rawPos)
        val decodedSeek = DarkDeskProtocol.decodeControlFrame(seekFrame) as ControlPacket.MediaCommand
        assertEquals(DarkDeskProtocol.MEDIA_CMD_SEEK_TO, decodedSeek.cmdId)
        assertEquals(123_456L, decodedSeek.positionMs)

        val selectPkt = ControlPacket.MediaCommand(
            cmdId = DarkDeskProtocol.MEDIA_CMD_SELECT_PLAYER,
            playerName = "spotify"
        )
        val selectFrame = DarkDeskProtocol.encodeControlPacket(selectPkt)
        assertEquals(11, selectFrame.size) // 1 type + 2 len + 1 cmd + 7 "spotify"
        val decodedSelect = DarkDeskProtocol.decodeControlFrame(selectFrame) as ControlPacket.MediaCommand
        assertEquals(DarkDeskProtocol.MEDIA_CMD_SELECT_PLAYER, decodedSelect.cmdId)
        assertEquals("spotify", decodedSelect.playerName)
    }

    @Test
    fun `0x0A MediaState preserves multi-player list and active player`() {
        val media = ControlPacket.MediaState(
            MediaStatePayload(
                title = "Solaris",
                artist = "Test Artist",
                album = "Live",
                positionMs = 30_000L,
                durationMs = 240_000L,
                playing = true,
                volume = 0.8f,
                muted = false,
                players = listOf("spotify", "vlc", "firefox"),
                activePlayer = "vlc"
            )
        )
        val decoded = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(media)
        ) as ControlPacket.MediaState
        assertEquals(listOf("spotify", "vlc", "firefox"), decoded.state.players)
        assertEquals("vlc", decoded.state.activePlayer)
    }

    @Test
    fun `sanitizeRemotePath blocks traversal, null bytes, and normalizes slashes`() {
        assertNull(DarkDeskProtocol.sanitizeRemotePath("../etc/passwd"))
        assertNull(DarkDeskProtocol.sanitizeRemotePath("/home/user/../../etc/shadow"))
        assertNull(DarkDeskProtocol.sanitizeRemotePath("docs/file\u0000.txt"))
        assertNull(DarkDeskProtocol.sanitizeRemotePath("..\\Windows\\System32"))
        assertEquals("/Documents/file.txt", DarkDeskProtocol.sanitizeRemotePath("Documents\\file.txt"))
        assertEquals("/", DarkDeskProtocol.sanitizeRemotePath(""))
        assertEquals("/a/b", DarkDeskProtocol.sanitizeRemotePath("/a/./b/"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `0x19 RemoteFs rejects path traversal on encode`() {
        DarkDeskProtocol.encodeControlPacket(
            ControlPacket.RemoteFs("read", "../etc/passwd", "")
        )
    }

    @Test
    fun `isAllowedWebUrl permits only http and https schemes`() {
        assertTrue(DarkDeskProtocol.isAllowedWebUrl("http://example.com"))
        assertTrue(DarkDeskProtocol.isAllowedWebUrl("https://darkdesk.local/panel?v=1.6"))
        assertFalse(DarkDeskProtocol.isAllowedWebUrl("javascript:alert(1)"))
        assertFalse(DarkDeskProtocol.isAllowedWebUrl("file:///etc/passwd"))
        assertFalse(DarkDeskProtocol.isAllowedWebUrl("ftp://example.com/file"))
        assertFalse(DarkDeskProtocol.isAllowedWebUrl("intent://scan"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `0x14 ShareContent rejects non-http URLs`() {
        DarkDeskProtocol.encodeControlPacket(
            ControlPacket.ShareContent("url", "javascript:alert(1)")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `0x1D DesktopLock rejects unlock without biometric verification`() {
        DarkDeskProtocol.encodeControlPacket(
            ControlPacket.DesktopLock("unlock", biometricVerified = false)
        )
    }

    @Test
    fun `0x1D DesktopLock allows verified unlock and unverified lock`() {
        val lock = ControlPacket.DesktopLock("lock", biometricVerified = false)
        val decodedLock = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(lock)
        ) as ControlPacket.DesktopLock
        assertEquals("lock", decodedLock.action)
        assertFalse(decodedLock.biometricVerified)

        val unlock = ControlPacket.DesktopLock("unlock", biometricVerified = true)
        val decodedUnlock = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(unlock)
        ) as ControlPacket.DesktopLock
        assertEquals("unlock", decodedUnlock.action)
        assertTrue(decodedUnlock.biometricVerified)
    }

    @Test
    fun `handshake negotiation gates ecosystem support for legacy hosts`() {
        val v13 = DarkDeskProtocol.parseHandshakeResponse(
            """{"host_version":"1.3","protocol_version":"1.3","capabilities":[]}"""
        )
        assertNotNull(v13)
        assertFalse(v13!!.supportsCompanion)
        assertFalse(v13.supportsEcosystem)

        val v15 = DarkDeskProtocol.parseHandshakeResponse(
            """{"host_version":"1.5","protocol_version":"1.4","capabilities":["stats","battery","media"]}"""
        )
        assertNotNull(v15)
        assertTrue(v15!!.supportsCompanion)
        assertFalse(v15.supportsEcosystem)

        val v16 = DarkDeskProtocol.parseHandshakeResponse(
            DarkDeskProtocol.buildHandshakeResponseJson(
                hostVersion = "1.6",
                protocolVersion = "1.6",
                sha256Pin = "654321",
                deviceId = "linux-host-1",
                deviceName = "ThinkPad",
                enabledPlugins = listOf("notifications", "tls"),
                tlsEnabled = true
            )
        )
        assertNotNull(v16)
        assertTrue(v16!!.supportsCompanion)
        assertTrue(v16.supportsEcosystem)
        assertTrue(v16.tlsEnabled)
        assertEquals("654321", v16.sha256Pin)
        assertEquals("linux-host-1", v16.deviceId)
        assertEquals("ThinkPad", v16.deviceName)
    }
}
