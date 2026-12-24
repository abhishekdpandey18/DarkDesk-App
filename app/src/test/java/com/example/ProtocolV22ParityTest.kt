package com.example

import com.example.data.MacroSyncRepository
import com.example.data.UnifiedMacro
import com.example.network.ControlPacket
import com.example.network.ControlStreamDecoder
import com.example.network.DarkDeskProtocol
import com.example.network.MediaStatePayload
import com.example.network.SyncAckTracker
import com.example.network.SyncLoopGuard
import com.example.network.SyncRevisionDecision
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Batch 1 v2.2 Round-1 Hardening & Protocol Parity Verification Suite:
 * - Single-source v2.2 / Protocol v2.1 branding consistency
 * - 16 MB max-frame bounds & exact readFully / sticky-packet / truncated-EOF handling
 * - UTF-8 multi-byte boundary safety & FileChunk header preservation
 * - NaN / Infinity float sanitization on wire encode and decode
 * - 0x59 SyncAck echo-loop prevention & monotonic updated_at_ms conflict resolution
 */
class ProtocolV22ParityTest {

    @Test
    fun `v22 single source of truth branding matches release mandate`() {
        assertEquals("DarkDesk", AppVersion.APP_NAME)
        assertEquals("v2.3.1", AppVersion.APP_VERSION)
        assertEquals("DarkDesk v2.3.1", AppVersion.APP_FULL_TITLE)
        assertEquals("DarkDesk v2.3.1 (Android App)", AppVersion.APP_ABOUT_TITLE)
        assertEquals("2.3.1", AppVersion.CLIENT_VERSION_NUMBER)
        assertEquals("2.3", AppVersion.PROTOCOL_VERSION)
        assertEquals("Protocol v2.3", AppVersion.PROTOCOL_LABEL)
    }

    @Test
    fun `length prefixed framing enforces 16MB cap handles partial reads and rejects mid frame EOF`() {
        assertEquals(16 * 1024 * 1024, DarkDeskProtocol.MAX_VIDEO_FRAME_BYTES)

        val payload = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x65, 0x11, 0x22, 0x33)
        val wireOut = ByteArrayOutputStream()
        DarkDeskProtocol.writeVideoFrame(wireOut, payload)
        val wireBytes = wireOut.toByteArray()

        // Simulate slow 1-byte-at-a-time TCP stream to confirm readFully loops completely
        val trickleStream = object : InputStream() {
            var idx = 0
            override fun read(): Int = if (idx < wireBytes.size) wireBytes[idx++].toInt() and 0xFF else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (idx >= wireBytes.size) return -1
                b[off] = wireBytes[idx++]
                return 1
            }
        }
        val dis = DataInputStream(trickleStream)
        assertArrayEquals(payload, DarkDeskProtocol.readVideoFrame(dis))
        assertNull(DarkDeskProtocol.readVideoFrame(dis))

        // Mid-frame truncation throws EOFException rather than returning partial garbage
        val truncatedHeaderAndBody = wireBytes.copyOf(wireBytes.size - 2)
        assertThrows(EOFException::class.java) {
            DarkDeskProtocol.readVideoFrame(DataInputStream(ByteArrayInputStream(truncatedHeaderAndBody)))
        }

        // Reject zero, negative, and > 16 MB frames
        for (badLen in listOf(0, -1, DarkDeskProtocol.MAX_VIDEO_FRAME_BYTES + 1)) {
            val badHdr = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(badLen).array()
            assertThrows(IOException::class.java) {
                DarkDeskProtocol.readVideoFrame(DataInputStream(ByteArrayInputStream(badHdr)))
            }
        }
    }

    @Test
    fun `control stream decoder handles sticky packets tiny slices and overflow caps`() {
        val decoder = ControlStreamDecoder()
        val p1 = DarkDeskProtocol.buildV21Handshake(platform = "android")
        val p2 = ControlPacket.DisplaySessionControl(DarkDeskProtocol.DISPLAY_ACTION_START_EXTEND, 2560, 1440, 120, "")
        val p3 = DarkDeskProtocol.encodeControlPacket(ControlPacket.SyncAck(0x50, "abc123", "ok", "synced"))
        val stream = DarkDeskProtocol.encodeControlPacket(p1) +
            DarkDeskProtocol.encodeControlPacket(p2) +
            p3

        val decoded = mutableListOf<ControlPacket>()
        var offset = 0
        while (offset < stream.size) {
            val end = (offset + 5).coerceAtMost(stream.size)
            decoded += decoder.feed(stream.copyOfRange(offset, end))
            offset = end
        }
        assertEquals(listOf(p1, p2, ControlPacket.SyncAck(0x50, "abc123", "ok", "synced")), decoded)

        // Feeding beyond MAX_STREAM_DECODER_BUFFER_BYTES throws IOException and resets cleanly
        val smallIncompleteHeader = byteArrayOf(DarkDeskProtocol.TYPE_CLIPBOARD, 0x7F.toByte(), 0xFF.toByte())
        decoder.feed(smallIncompleteHeader)
        assertThrows(IOException::class.java) {
            decoder.feed(ByteArray(DarkDeskProtocol.MAX_STREAM_DECODER_BUFFER_BYTES))
        }
        // Decoder remains usable after reset
        val postReset = decoder.feed(p3)
        assertEquals(1, postReset.size)
    }

    @Test
    fun `utf8 multi byte truncation never splits emojis or CJK code points`() {
        // 4-byte emoji + 3-byte CJK + ASCII
        val raw = "🚀日本語レポート_final.log"
        for (limit in 1..40) {
            val truncated = DarkDeskProtocol.truncateUtf8Bytes(raw, limit)
            val utf8 = truncated.toByteArray(StandardCharsets.UTF_8)
            assertTrue("Exceeded byte limit $limit: ${utf8.size}", utf8.size <= limit)
            // Must contain zero unpaired UTF-16 surrogates
            for (ch in truncated) {
                assertFalse("High/low surrogate orphan at $limit", Character.isSurrogate(ch) && !raw.contains(ch))
            }
            assertEquals(truncated, String(utf8, StandardCharsets.UTF_8))
        }

        val longUnicodeName = "🚀".repeat(80) + "会議メモ_release.txt"
        val safeName = DarkDeskProtocol.sanitizeFilename(longUnicodeName)
        assertTrue(safeName.toByteArray(StandardCharsets.UTF_8).size <= 240)
        val chunk = ControlPacket.FileChunk(safeName, 0, 1, byteArrayOf(1, 2, 3))
        val roundTrip = DarkDeskProtocol.decodeControlFrame(DarkDeskProtocol.encodeControlPacket(chunk)) as ControlPacket.FileChunk
        assertEquals(safeName, roundTrip.filename)

        // Isolated invalid UTF-8 bytes decode cleanly to replacement chars without crashing
        val malformedUtf8 = byteArrayOf(0x41, 0xC3.toByte(), 0x28, 0xF0.toByte(), 0x42)
        val safeText = DarkDeskProtocol.decodeUtf8Safe(malformedUtf8)
        assertTrue(safeText.startsWith("A"))
        assertTrue(safeText.contains('\uFFFD'))
    }

    @Test
    fun `nan and infinity floats are sanitized on encode and decode`() {
        val dirtyPtr = ControlPacket.Pointer(Float.NaN, Float.POSITIVE_INFINITY, DarkDeskProtocol.ACTION_MOVE, 2)
        val decodedPtr = DarkDeskProtocol.decodeControlFrame(DarkDeskProtocol.encodeControlPacket(dirtyPtr)) as ControlPacket.Pointer
        assertTrue(decodedPtr.xNorm.isFinite() && decodedPtr.yNorm.isFinite())
        assertEquals(0f, decodedPtr.xNorm, 0.0001f)
        assertEquals(0f, decodedPtr.yNorm, 0.0001f)

        // Direct hostile wire bytes carrying IEEE NaN / -Infinity
        val hostileWirePtr = ByteBuffer.allocate(3 + DarkDeskProtocol.POINTER_PAYLOAD_SIZE)
            .order(ByteOrder.BIG_ENDIAN)
            .put(DarkDeskProtocol.TYPE_POINTER)
            .putShort(DarkDeskProtocol.POINTER_PAYLOAD_SIZE.toShort())
            .putFloat(Float.NaN)
            .putFloat(Float.NEGATIVE_INFINITY)
            .put(DarkDeskProtocol.ACTION_MOVE)
            .put(0.toByte())
            .array()
        val parsedPtr = DarkDeskProtocol.decodeControlFrame(hostileWirePtr) as ControlPacket.Pointer
        assertEquals(0f, parsedPtr.xNorm, 0.0001f)
        assertEquals(0f, parsedPtr.yNorm, 0.0001f)

        val dirtyStylus = ControlPacket.Stylus(Float.NaN, 1.9f, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, DarkDeskProtocol.ACTION_DOWN)
        val decodedStylus = DarkDeskProtocol.decodeControlFrame(DarkDeskProtocol.encodeControlPacket(dirtyStylus)) as ControlPacket.Stylus
        assertTrue(decodedStylus.xNorm in 0f..1f)
        assertTrue(decodedStylus.yNorm in 0f..1f)
        assertTrue(decodedStylus.pressure in 0f..1f)
        assertTrue(decodedStylus.tilt in -1.5708f..1.5708f)

        val dirtyVol = ControlPacket.MediaCommand(DarkDeskProtocol.MEDIA_CMD_VOLUME_SET, volume = Float.NaN)
        val decodedVol = DarkDeskProtocol.decodeControlFrame(DarkDeskProtocol.encodeControlPacket(dirtyVol)) as ControlPacket.MediaCommand
        assertEquals(0f, decodedVol.volume ?: -1f, 0.0001f)

        val mediaJson = DarkDeskProtocol.encodeMediaStateJson(MediaStatePayload(title = "Track", volume = Float.NaN))
        val parsedMedia = DarkDeskProtocol.decodeMediaStateJson(mediaJson)
        assertNotNull(parsedMedia)
        assertEquals(0f, parsedMedia!!.volume, 0.0001f)
    }

    @Test
    fun `sync ack and monotonic revision guard prevent macro and shade echo loops`() {
        val tracker = SyncAckTracker()
        val payloadA = """[{"id":"m1","updated_at_ms":1000}]"""
        val revA = SyncLoopGuard.computeRevisionHash(payloadA)

        // Local side sends revA at ts=1000
        assertTrue(tracker.shouldSend(DarkDeskProtocol.TYPE_MACRO_CATALOG_SYNC, revA, nowMs = 1_000L))
        tracker.markSent(DarkDeskProtocol.TYPE_MACRO_CATALOG_SYNC, revA, updatedAtMs = 1_000L, nowMs = 1_000L)

        // Cooldown suppresses immediate duplicate emit
        assertFalse(tracker.shouldSend(DarkDeskProtocol.TYPE_MACRO_CATALOG_SYNC, revA, nowMs = 1_050L))

        // Peer acknowledges with 0x59 SyncAck
        val ackPkt = SyncLoopGuard.buildSyncAck(DarkDeskProtocol.TYPE_MACRO_CATALOG_SYNC, revA, ok = true)
        assertEquals(0x50, ackPkt.packetType)
        assertTrue(tracker.onReceiveAck(ackPkt))
        assertEquals(revA, tracker.lastAckedRevision(DarkDeskProtocol.TYPE_MACRO_CATALOG_SYNC))

        // Even long after cooldown, already-acked revision must not re-send or re-apply on echo
        assertFalse(tracker.shouldSend(DarkDeskProtocol.TYPE_MACRO_CATALOG_SYNC, revA, nowMs = 10_000L))
        assertEquals(
            SyncRevisionDecision.SKIP_ECHO_SAME_REVISION,
            tracker.evaluateIncoming(
                DarkDeskProtocol.TYPE_MACRO_CATALOG_SYNC,
                localRevisionHash = revA,
                localUpdatedAtMs = 1_000L,
                remoteRevisionHash = revA,
                remoteUpdatedAtMs = 1_000L
            )
        )

        // Stale remote catalog with older timestamp is rejected
        val revOld = SyncLoopGuard.computeRevisionHash("""[{"id":"m1","updated_at_ms":900}]""")
        assertEquals(
            SyncRevisionDecision.SKIP_STALE_TIMESTAMP,
            tracker.evaluateIncoming(
                DarkDeskProtocol.TYPE_MACRO_CATALOG_SYNC,
                localRevisionHash = revA,
                localUpdatedAtMs = 1_000L,
                remoteRevisionHash = revOld,
                remoteUpdatedAtMs = 900L
            )
        )

        // Equal-timestamp tie-breaking is deterministic across both peers (no flip-flop)
        val highHash = "ffffffffffffffff"
        val lowHash = "0000000000000001"
        assertEquals(
            SyncRevisionDecision.SKIP_TIE_BREAK_LOCAL,
            SyncLoopGuard.evaluateRemoteSync(
                localRevisionHash = highHash,
                localUpdatedAtMs = 2_000L,
                remoteRevisionHash = lowHash,
                remoteUpdatedAtMs = 2_000L
            )
        )
        assertEquals(
            SyncRevisionDecision.APPLY,
            SyncLoopGuard.evaluateRemoteSync(
                localRevisionHash = lowHash,
                localUpdatedAtMs = 2_000L,
                remoteRevisionHash = highHash,
                remoteUpdatedAtMs = 2_000L
            )
        )

        // Newer remote revision on 0x55 Shade Deck applies cleanly
        val shadeRev = SyncLoopGuard.computeRevisionHash("""{"enabled":true,"updated_at_ms":3000}""")
        assertEquals(
            SyncRevisionDecision.APPLY,
            tracker.evaluateIncoming(
                DarkDeskProtocol.TYPE_NOTIFICATION_DECK_CONFIG_SYNC,
                localRevisionHash = "",
                localUpdatedAtMs = 1_500L,
                remoteRevisionHash = shadeRev,
                remoteUpdatedAtMs = 3_000L
            )
        )
        // Re-sending remote-applied revision back to peer is suppressed
        assertFalse(tracker.shouldSend(DarkDeskProtocol.TYPE_NOTIFICATION_DECK_CONFIG_SYNC, shadeRev, nowMs = 5_000L))

        // LWW equal-timestamp macro catalog merge is commutative and idempotent
        val a1 = listOf(UnifiedMacro(id = "m1", label = "Alpha", updatedAtMs = 777L))
        val b1 = listOf(UnifiedMacro(id = "m1", label = "Beta", updatedAtMs = 777L))
        assertEquals(
            MacroSyncRepository.mergeCatalogsLww(a1, b1),
            MacroSyncRepository.mergeCatalogsLww(b1, a1)
        )
    }
}
