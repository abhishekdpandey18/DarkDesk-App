package com.example.core.protocol

import com.example.AppVersion
import com.example.network.DarkDeskProtocol

/**
 * Pillar 1 (Packet / Identity / Capabilities) for DarkDesk Protocol v2.5.
 *
 * Pure Kotlin types aligned with `crates/darkdesk-protocol` for pre-TLS target checks,
 * post-TLS encrypted identity correlation (CVE-2025-66270 defense), capability negotiation,
 * and out-of-band payload descriptors.
 */
data class PreTlsIdentity(
    val deviceId: String,
    val protocolVersion: String = AppVersion.PROTOCOL_VERSION,
    val targetDeviceId: String = "",
    val targetProtocolVersion: String = ""
) {
    fun toJson(): String = buildString {
        append("""{"device_id":"${DarkDeskProtocol.escapeJson(deviceId)}"""")
        append(""","protocol_version":"${DarkDeskProtocol.escapeJson(protocolVersion)}"""")
        if (targetDeviceId.isNotBlank()) {
            append(""","target_device_id":"${DarkDeskProtocol.escapeJson(targetDeviceId)}"""")
        }
        if (targetProtocolVersion.isNotBlank()) {
            append(""","target_protocol_version":"${DarkDeskProtocol.escapeJson(targetProtocolVersion)}"""")
        }
        append('}')
    }

    companion object {
        fun fromJson(raw: String): PreTlsIdentity? {
            val map = DarkDeskProtocol.parseJsonObject(raw.trim()) ?: return null
            val deviceId = map["device_id"]?.toString()?.trim().orEmpty()
            val protocolVersion = map["protocol_version"]?.toString()?.trim().orEmpty()
            if (deviceId.isEmpty() || protocolVersion.isEmpty()) return null
            return PreTlsIdentity(
                deviceId = deviceId,
                protocolVersion = protocolVersion,
                targetDeviceId = map["target_device_id"]?.toString()?.trim().orEmpty(),
                targetProtocolVersion = map["target_protocol_version"]?.toString()?.trim().orEmpty()
            )
        }
    }
}

data class PeerIdentity(
    val deviceId: String,
    val protocolVersion: String = AppVersion.PROTOCOL_VERSION,
    val deviceName: String,
    val deviceType: String = "phone",
    val incomingCapabilities: List<String> = AppVersion.V25_INCOMING_CAPABILITIES,
    val outgoingCapabilities: List<String> = AppVersion.V25_OUTGOING_CAPABILITIES,
    val appVersion: String = AppVersion.SEMVER
) {
    fun toJson(): String {
        val inc = incomingCapabilities.joinToString(",") { "\"${DarkDeskProtocol.escapeJson(it)}\"" }
        val out = outgoingCapabilities.joinToString(",") { "\"${DarkDeskProtocol.escapeJson(it)}\"" }
        return buildString {
            append("""{"device_id":"${DarkDeskProtocol.escapeJson(deviceId)}"""")
            append(""","protocol_version":"${DarkDeskProtocol.escapeJson(protocolVersion)}"""")
            append(""","device_name":"${DarkDeskProtocol.escapeJson(deviceName)}"""")
            append(""","device_type":"${DarkDeskProtocol.escapeJson(deviceType)}"""")
            append(""","app_version":"${DarkDeskProtocol.escapeJson(appVersion)}"""")
            append(""","incoming_capabilities":[$inc]""")
            append(""","outgoing_capabilities":[$out]}""")
        }
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun fromJson(raw: String): PeerIdentity? {
            val map = DarkDeskProtocol.parseJsonObject(raw.trim()) ?: return null
            val deviceId = map["device_id"]?.toString()?.trim().orEmpty()
            val protocolVersion = map["protocol_version"]?.toString()?.trim().orEmpty()
            val deviceName = map["device_name"]?.toString()?.trim().orEmpty()
            if (deviceId.isEmpty() || protocolVersion.isEmpty() || deviceName.isEmpty()) return null
            val inc = (map["incoming_capabilities"] as? List<Any?>)
                ?.mapNotNull { it?.toString()?.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            val out = (map["outgoing_capabilities"] as? List<Any?>)
                ?.mapNotNull { it?.toString()?.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            return PeerIdentity(
                deviceId = deviceId,
                protocolVersion = protocolVersion,
                deviceName = deviceName,
                deviceType = map["device_type"]?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: "desktop",
                incomingCapabilities = inc,
                outgoingCapabilities = out,
                appVersion = map["app_version"]?.toString()?.trim().orEmpty()
            )
        }
    }
}

/**
 * Out-of-band TLS payload descriptor keeping Port 5901 control frames instantaneous.
 */
data class PayloadTransferInfo(
    val port: Int,
    val token: String,
    val sha256: String,
    val resumeOffset: Long = 0L
) {
    init {
        require(port in 1..65535) { "Invalid payload port: $port" }
        require(token.isNotBlank()) { "Payload token must not be blank" }
        require(sha256.length == 64 && sha256.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
            "Payload SHA-256 must be 64 hex characters"
        }
        require(resumeOffset >= 0L) { "Resume offset must be non-negative" }
    }
}

data class V25PacketEnvelope(
    val id: Long,
    val type: String,
    val bodyJson: String,
    val payloadSize: Long = 0L,
    val payloadTransferInfo: PayloadTransferInfo? = null
) {
    init {
        require(payloadSize >= 0L) { "payloadSize must be non-negative" }
        if (payloadSize > 0L) {
            requireNotNull(payloadTransferInfo) { "payloadTransferInfo is required when payloadSize > 0" }
        }
    }
}

object ProtocolCapabilities {
    /**
     * Strict DarkDesk Protocol v2.7 host compatibility check.
     */
    fun isProtocolSupported(peerProtocolVersion: String): Boolean =
        com.darkdesk.protocol.AppVersion.isProtocolSupported(peerProtocolVersion)

    /**
     * Negotiates the active capability set permitted between both peers.
     */
    fun intersect(localCaps: Collection<String>, remoteCaps: Collection<String>): Set<String> {
        val remoteSet = remoteCaps.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        return localCaps.map { it.trim() }.filter { it in remoteSet }.toSet()
    }
}
