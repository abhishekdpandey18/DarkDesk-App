package com.example

import com.example.core.error.DarkDeskError
import com.example.core.error.DarkDeskResult
import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import com.example.network.UnifiedAutoConnector
import com.example.security.SecretBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import javax.net.ssl.SSLHandshakeException

/**
 * Production parity and reliability verification suite for DarkDesk App v2.4.0:
 * - Byte-exact Protocol v2.3 handshake & Rust host v2.4.0 interoperability
 * - `16 MB` frame ceiling rejection and explicit mid-frame `EOFException`
 * - IEEE 754 `NaN` / `±Infinity` coordinate sanitization
 * - Typed `DarkDeskError` & `DarkDeskResult` hierarchy
 * - Deterministic `SecretBuffer` zeroization
 * - Exponential reconnect backoff with bounded jitter
 */
class ProtocolV24ParityTest {

    @Test
    fun rustHostV24HandshakeParityAndVersionComparison() {
        val androidHello = DarkDeskProtocol.buildV23Handshake(
            platform = "android",
            sessionMode = DarkDeskProtocol.SESSION_MODE_CONTROL_FIRST,
            deviceId = "dev_v24",
            deviceName = "Galaxy S25 Ultra"
        )
        assertEquals("2.4.0", androidHello.version)
        assertEquals("2.4.0", androidHello.companionVersion)
        assertEquals("2.3", androidHello.protocolVersion)

        val wireFrame = DarkDeskProtocol.encodeControlPacket(androidHello)
        val decoded = DarkDeskProtocol.decodeControlFrame(wireFrame) as ControlPacket.CanonicalHandshake
        assertEquals(androidHello, decoded)

        val json = DarkDeskProtocol.encodeCanonicalHandshakeJson(androidHello)
        assertTrue(json.contains(""""version":"2.4.0""""))
        assertTrue(json.contains(""""companion_version":"2.4.0""""))
        assertTrue(json.contains(""""protocol_version":"2.3""""))

        // Host version parity against DarkDesk Rust Host v2.4.0
        assertFalse(DarkDeskProtocol.isHostOutdated("2.4.0", AppVersion.SEMVER))
        assertFalse(DarkDeskProtocol.isHostOutdated("v2.4.1", AppVersion.SEMVER))
        assertTrue(DarkDeskProtocol.isHostOutdated("2.3.2", AppVersion.SEMVER))
        assertTrue(DarkDeskProtocol.isHostOutdated("v1.9.0", AppVersion.SEMVER))
    }

    @Test
    fun frameCapRejectsOversizedFramesAndDetectsTruncatedEof() {
        assertEquals(16 * 1024 * 1024, DarkDeskProtocol.MAX_FRAME_CAP_BYTES)

        val oversizedBytes = ByteArrayOutputStream().apply {
            DataOutputStream(this).writeInt(DarkDeskProtocol.MAX_FRAME_CAP_BYTES + 1)
        }.toByteArray()
        var rejectedOversized = false
        try {
            DarkDeskProtocol.readLengthPrefixedFrame(
                DataInputStream(ByteArrayInputStream(oversizedBytes)),
                DarkDeskProtocol.MAX_FRAME_CAP_BYTES
            )
        } catch (_: java.io.IOException) {
            rejectedOversized = true
        }
        assertTrue("Expected oversized frame (>16MB) to be rejected", rejectedOversized)

        val truncatedBytes = ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeInt(16)
                write(byteArrayOf(1, 2, 3))
            }
        }.toByteArray()
        var sawEof = false
        try {
            DarkDeskProtocol.readLengthPrefixedFrame(
                DataInputStream(ByteArrayInputStream(truncatedBytes)),
                DarkDeskProtocol.MAX_FRAME_CAP_BYTES
            )
        } catch (_: EOFException) {
            sawEof = true
        }
        assertTrue("Expected mid-frame EOF to throw EOFException", sawEof)
    }

    @Test
    fun nonFiniteCoordinatesAreSanitizedBeforeEncoding() {
        val pointer = ControlPacket.Pointer(
            xNorm = Float.NaN,
            yNorm = Float.POSITIVE_INFINITY,
            action = DarkDeskProtocol.ACTION_MOVE,
            pointerId = 0
        )
        val decodedPointer = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(pointer)
        ) as ControlPacket.Pointer
        assertTrue(decodedPointer.xNorm.isFinite())
        assertTrue(decodedPointer.yNorm.isFinite())
        assertTrue(decodedPointer.xNorm in 0f..1f)
        assertTrue(decodedPointer.yNorm in 0f..1f)
    }

    @Test
    fun typedErrorsAndResultWrapperMapFailuresWithoutThrowing() {
        val ok = DarkDeskResult.catching { 21 * 2 }.map { it.toString() }
        assertTrue(ok.isOk)
        assertEquals("42", ok.getOrNull())

        val sslErr = DarkDeskResult.catching<Int> {
            throw SSLHandshakeException("SPKI pin mismatch")
        }
        assertTrue(sslErr.isErr)
        val typedSsl = sslErr.errorOrNull() as DarkDeskError.Security
        assertTrue(typedSsl.pinMismatch)
        assertFalse(typedSsl.recoverable)

        val eofErr = DarkDeskError.fromThrowable(EOFException("short read"))
        assertTrue(eofErr is DarkDeskError.Protocol)

        val folded = sslErr.fold(onOk = { "ok" }, onErr = { it.userLabel })
        assertEquals("TLS Error", folded)
    }

    @Test
    fun secretBufferWipesBytesAndCharsInFinally() {
        val secretBytes = "pair-token-240".toByteArray()
        val observed = SecretBuffer.useBytes(secretBytes) { it.size }
        assertEquals(14, observed)
        assertArrayEquals(ByteArray(secretBytes.size), secretBytes)

        val secretChars = "987654".toCharArray()
        var threw = false
        try {
            SecretBuffer.useChars(secretChars) { throw IllegalStateException("boom") }
        } catch (_: IllegalStateException) {
            threw = true
        }
        assertTrue(threw)
        assertArrayEquals(CharArray(secretChars.size) { '\u0000' }, secretChars)
    }

    @Test
    fun autoConnectorBackoffGrowsExponentiallyAndRespectsBounds() {
        assertEquals(250L, UnifiedAutoConnector.computeBackoffDelayMs(attempt = 0, jitterFraction = 0.0))
        assertEquals(500L, UnifiedAutoConnector.computeBackoffDelayMs(attempt = 1, jitterFraction = 0.0))
        assertEquals(1000L, UnifiedAutoConnector.computeBackoffDelayMs(attempt = 2, jitterFraction = 0.0))
        assertEquals(15_000L, UnifiedAutoConnector.computeBackoffDelayMs(attempt = 12, jitterFraction = 0.0))
        val jitteredLow = UnifiedAutoConnector.computeBackoffDelayMs(attempt = 2, jitterFraction = -0.25)
        val jitteredHigh = UnifiedAutoConnector.computeBackoffDelayMs(attempt = 2, jitterFraction = 0.25)
        assertEquals(750L, jitteredLow)
        assertEquals(1250L, jitteredHigh)
    }
}
