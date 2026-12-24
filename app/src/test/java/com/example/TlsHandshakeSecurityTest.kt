package com.example

import com.example.core.error.DarkDeskError
import com.example.core.protocol.PeerIdentity
import com.example.core.protocol.PreTlsIdentity
import com.example.core.security.ProtocolV25Handshake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Security verification suite for DarkDesk Protocol v2.5:
 * - **CVE-2025-66270**: Pre-TLS vs Post-TLS `device_id` and `protocol_version` strict correlation abort.
 * - **CVE-2025-32898**: Pairing timestamp freshness (30-min window) & rotating verification codes.
 * - **SPKI Pinning**: Constant-time SHA-256 verification and strict mismatch rejection.
 */
class TlsHandshakeSecurityTest {

    @Test
    fun cve202566270PreAndPostTlsMismatchAbortsImmediately() {
        val pre = PreTlsIdentity(deviceId = "host-alpha", protocolVersion = "2.7")
        val matchingPost = PeerIdentity(
            deviceId = "host-alpha",
            protocolVersion = "2.7",
            deviceName = "Workstation"
        )
        assertTrue(ProtocolV25Handshake.correlatePostTlsIdentity(pre, matchingPost).isOk)

        val spoofedIdPost = matchingPost.copy(deviceId = "host-evil")
        val idMismatch = ProtocolV25Handshake.correlatePostTlsIdentity(pre, spoofedIdPost)
        assertTrue(idMismatch.isErr)
        assertTrue((idMismatch.errorOrNull() as DarkDeskError.Security).detail.contains("CVE-2025-66270"))

        val spoofedVersionPost = matchingPost.copy(protocolVersion = "2.6")
        val verMismatch = ProtocolV25Handshake.correlatePostTlsIdentity(pre, spoofedVersionPost)
        assertTrue(verMismatch.isErr)
        assertTrue((verMismatch.errorOrNull() as DarkDeskError.Security).detail.contains("CVE-2025-66270"))
    }

    @Test
    fun preTlsTargetMismatchAndUnsupportedProtocolAbort() {
        val wrongTarget = PreTlsIdentity(
            deviceId = "host-1",
            protocolVersion = "2.7",
            targetDeviceId = "other-phone"
        )
        assertTrue(
            ProtocolV25Handshake.validatePreTlsTarget("my-phone", "2.7", wrongTarget).isErr
        )
        for (legacy in listOf("1.4", "2.3", "2.5", "2.6")) {
            val oldProtocol = PreTlsIdentity(deviceId = "host-1", protocolVersion = legacy)
            assertTrue(
                "Expected legacy protocol $legacy to be rejected under strict v2.7",
                ProtocolV25Handshake.validatePreTlsTarget("my-phone", "2.7", oldProtocol).isErr
            )
        }
        val matchV27 = PreTlsIdentity(deviceId = "host-1", protocolVersion = "2.7", targetDeviceId = "my-phone")
        assertTrue(
            ProtocolV25Handshake.validatePreTlsTarget("my-phone", "2.7", matchV27).isOk
        )
    }

    @Test
    fun cve202532898PairingTimestampWindowAndCodeRotation() {
        val now = 1_800_000_000L
        assertTrue(ProtocolV25Handshake.validatePairingTimestamp(now - 60L, now).isOk)
        assertTrue(ProtocolV25Handshake.validatePairingTimestamp(now + 1_800L, now).isOk)
        assertTrue(ProtocolV25Handshake.validatePairingTimestamp(now - 1_801L, now).isErr)
        assertTrue(ProtocolV25Handshake.validatePairingTimestamp(now + 1_801L, now).isErr)
        assertTrue(ProtocolV25Handshake.validatePairingTimestamp(0L, now).isErr)

        val keyA = byteArrayOf(1, 2, 3, 4, 5)
        val keyB = byteArrayOf(9, 8, 7, 6, 5)
        val codeAB = ProtocolV25Handshake.computeTimeBoundPairingCode(keyA, keyB, now)
        val codeBA = ProtocolV25Handshake.computeTimeBoundPairingCode(keyB, keyA, now)
        val codeLater = ProtocolV25Handshake.computeTimeBoundPairingCode(keyA, keyB, now + 1L)
        assertEquals(6, codeAB.length)
        assertEquals(codeAB, codeBA)
        assertNotEquals("Pairing code must rotate when timestamp changes", codeAB, codeLater)
    }

    @Test
    fun spkiPinVerificationAllowsTofuOnlyWhenUnpaired() {
        val pinA = "a".repeat(64)
        val pinB = "b".repeat(64)
        assertTrue(ProtocolV25Handshake.verifySpkiPin(pinA, null, isPaired = false).isOk)
        assertTrue(ProtocolV25Handshake.verifySpkiPin(pinA, pinA, isPaired = true).isOk)
        assertTrue(ProtocolV25Handshake.verifySpkiPin(pinA, null, isPaired = true).isErr)
        val mismatch = ProtocolV25Handshake.verifySpkiPin(pinA, pinB, isPaired = true)
        assertTrue(mismatch.isErr)
        assertTrue((mismatch.errorOrNull() as DarkDeskError.Security).pinMismatch)
    }
}
