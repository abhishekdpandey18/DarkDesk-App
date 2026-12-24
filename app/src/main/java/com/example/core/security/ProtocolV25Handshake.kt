package com.example.core.security

import com.example.AppVersion
import com.example.core.error.DarkDeskError
import com.example.core.error.DarkDeskResult
import com.example.core.protocol.PeerIdentity
import com.example.core.protocol.PreTlsIdentity
import com.example.core.protocol.ProtocolCapabilities
import com.example.security.SecretBuffer
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Pillar 2 (Security): 3-Phase Protocol v2.5 Mutual TLS correlation and
 * time-dependent pairing verification.
 *
 * Defenses implemented:
 * - **CVE-2025-66270**: Pre-TLS vs Post-TLS `device_id` and `protocol_version` strict correlation.
 * - **CVE-2025-32898**: Pairing timestamps expire after 30 minutes and rotate the 6-digit
 *   verification code via `SHA-256(pubKeyA || pubKeyB || timestamp)`.
 * - **SPKI Pinning**: Constant-time SHA-256 pin verification with zero silent fallback.
 */
object ProtocolV25Handshake {

    /**
     * Phase 1 (Pre-TLS): Validates that the peer's advertised protocol is supported (2.5 or 2.3)
     * and that any targeted `device_id` / `protocol_version` matches our local device.
     */
    fun validatePreTlsTarget(
        localDeviceId: String,
        localProtocolVersion: String = AppVersion.PROTOCOL_VERSION,
        remotePreTls: PreTlsIdentity
    ): DarkDeskResult<PreTlsIdentity> {
        if (remotePreTls.deviceId.isBlank()) {
            return DarkDeskResult.Err(
                DarkDeskError.Security(
                    userLabel = "Invalid Identity",
                    detail = "Pre-TLS device_id is missing",
                    recoverable = false
                )
            )
        }
        if (!ProtocolCapabilities.isProtocolSupported(remotePreTls.protocolVersion)) {
            return DarkDeskResult.Err(
                DarkDeskError.Security(
                    userLabel = "Protocol Mismatch",
                    detail = "Unsupported peer protocol v${remotePreTls.protocolVersion}",
                    recoverable = false
                )
            )
        }
        if (remotePreTls.targetDeviceId.isNotBlank() && remotePreTls.targetDeviceId != localDeviceId) {
            return DarkDeskResult.Err(
                DarkDeskError.Security(
                    userLabel = "Target Mismatch",
                    detail = "Pre-TLS target_device_id does not match local device",
                    recoverable = false
                )
            )
        }
        if (remotePreTls.targetProtocolVersion.isNotBlank() &&
            remotePreTls.targetProtocolVersion != localProtocolVersion &&
            !ProtocolCapabilities.isProtocolSupported(remotePreTls.targetProtocolVersion)
        ) {
            return DarkDeskResult.Err(
                DarkDeskError.Security(
                    userLabel = "Version Mismatch",
                    detail = "Pre-TLS target_protocol_version incompatible",
                    recoverable = false
                )
            )
        }
        return DarkDeskResult.Ok(remotePreTls)
    }

    /**
     * Phase 2 (TLS Pin Check): Constant-time SPKI SHA-256 pin verification for already-paired hosts.
     * Trust-On-First-Use is permitted ONLY when [expectedPinHex] is null/blank (unpaired host).
     */
    fun verifySpkiPin(
        presentedCertSpkiSha256Hex: String,
        expectedPinHex: String?,
        isPaired: Boolean
    ): DarkDeskResult<Unit> {
        val presented = normalizeHex(presentedCertSpkiSha256Hex)
        if (presented.length != 64) {
            return DarkDeskResult.Err(
                DarkDeskError.Security(
                    userLabel = "TLS Error",
                    detail = "Invalid SPKI SHA-256 digest length",
                    pinMismatch = true,
                    recoverable = false
                )
            )
        }
        if (!isPaired && expectedPinHex.isNullOrBlank()) {
            return DarkDeskResult.Ok(Unit)
        }
        val expected = normalizeHex(expectedPinHex.orEmpty())
        if (expected.length != 64 || !constantTimeEquals(presented, expected)) {
            return DarkDeskResult.Err(
                DarkDeskError.Security(
                    userLabel = "TLS Pin Mismatch",
                    detail = "Peer certificate SPKI pin does not match paired host",
                    pinMismatch = true,
                    recoverable = false
                )
            )
        }
        return DarkDeskResult.Ok(Unit)
    }

    /**
     * Phase 3 (Post-TLS Encrypted Identity Correlation — CVE-2025-66270 Defense):
     * Aborts immediately if encrypted `device_id` or `protocol_version` differs from Phase 1.
     */
    fun correlatePostTlsIdentity(
        preTls: PreTlsIdentity,
        postTls: PeerIdentity
    ): DarkDeskResult<PeerIdentity> {
        if (postTls.deviceId != preTls.deviceId) {
            return DarkDeskResult.Err(
                DarkDeskError.Security(
                    userLabel = "Identity Abort",
                    detail = "Post-TLS device_id differs from Pre-TLS identity (CVE-2025-66270)",
                    recoverable = false
                )
            )
        }
        if (postTls.protocolVersion != preTls.protocolVersion) {
            return DarkDeskResult.Err(
                DarkDeskError.Security(
                    userLabel = "Protocol Abort",
                    detail = "Post-TLS protocol_version differs from Pre-TLS identity (CVE-2025-66270)",
                    recoverable = false
                )
            )
        }
        return DarkDeskResult.Ok(postTls)
    }

    /**
     * Validates pairing request timestamp freshness (CVE-2025-32898 Defense).
     * Rejects timestamps drifting more than [maxDriftSeconds] (default: 30 minutes).
     */
    fun validatePairingTimestamp(
        requestTimestampSeconds: Long,
        nowSeconds: Long = System.currentTimeMillis() / 1_000L,
        maxDriftSeconds: Long = AppVersion.PAIRING_MAX_DRIFT_SECONDS
    ): DarkDeskResult<Unit> {
        if (requestTimestampSeconds <= 0L) {
            return DarkDeskResult.Err(
                DarkDeskError.Security(
                    userLabel = "Pairing Expired",
                    detail = "Pairing timestamp missing or invalid",
                    recoverable = true
                )
            )
        }
        val drift = abs(nowSeconds - requestTimestampSeconds)
        if (drift > maxDriftSeconds) {
            return DarkDeskResult.Err(
                DarkDeskError.Security(
                    userLabel = "Pairing Expired",
                    detail = "Pairing request timestamp drift (${drift}s) exceeds ${maxDriftSeconds}s window",
                    recoverable = true
                )
            )
        }
        return DarkDeskResult.Ok(Unit)
    }

    /**
     * Computes a rotating 6-digit pairing verification code bound to both public keys
     * and the pairing timestamp: `SHA-256(pubKeyA || pubKeyB || timestamp)`.
     * Keys are sorted lexicographically so both peers derive the exact same code.
     */
    fun computeTimeBoundPairingCode(
        pubKeyA: ByteArray,
        pubKeyB: ByteArray,
        timestampSeconds: Long
    ): String {
        val (first, second) = if (compareUnsignedLex(pubKeyA, pubKeyB) <= 0) {
            pubKeyA to pubKeyB
        } else {
            pubKeyB to pubKeyA
        }
        val tsBytes = ByteBuffer.allocate(Long.SIZE_BYTES).putLong(timestampSeconds).array()
        return SecretBuffer.useBytes(tsBytes) { ts ->
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(first)
            digest.update(second)
            digest.update(ts)
            val hash = digest.digest()
            SecretBuffer.useBytes(hash) { h ->
                val num = ((h[0].toInt() and 0x7F) shl 24) or
                    ((h[1].toInt() and 0xFF) shl 16) or
                    ((h[2].toInt() and 0xFF) shl 8) or
                    (h[3].toInt() and 0xFF)
                (num % 1_000_000).toString().padStart(6, '0')
            }
        }
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }

    private fun normalizeHex(raw: String): String =
        raw.trim().replace(":", "").lowercase()

    private fun compareUnsignedLex(a: ByteArray, b: ByteArray): Int {
        val minLen = minOf(a.size, b.size)
        for (i in 0 until minLen) {
            val diff = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (diff != 0) return diff
        }
        return a.size - b.size
    }
}
