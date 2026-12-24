package com.example.network

import androidx.compose.runtime.Immutable
import com.example.AppVersion
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Shared DarkDesk Protocol v2.1 specification (backward compatible with v1.3–v2.0).
 *
 * - Video Channel (TCP/TLS 5900): `[4-byte big-endian length][raw H.264/H.265 NAL unit]` (on-demand via `0x57`)
 * - Control Channel (TCP/TLS 5901): `[1-byte type][2-byte big-endian length][payload]`
 * - Audio Channel (TCP 5902, optional): `[4-byte big-endian length][PCM/Opus audio frame]`
 * - SAF File Bridge / Presence Beacon (5904, optional): token-authenticated phone folder access & UDP burst.
 *
 * Packet map: `0x00` canonical v2.1 handshake (`CONTROL_ONLY`/`DISPLAY_ACTIVE`), `0x01`–`0x0F` telemetry/input,
 * `0x10`–`0x1D` legacy TLS pairing & ecosystem suite, `0x20`–`0x4C` v1.7 domains, `0x50`–`0x56` macro/shade sync,
 * and `0x57`–`0x59` v2.1 decoupled display control, script bundle push, and deterministic SyncAck.
 */
object DarkDeskProtocol {
    const val PROTOCOL_VERSION: String = AppVersion.PROTOCOL_VERSION

    const val DEFAULT_VIDEO_PORT: Int = 5900
    const val DEFAULT_CONTROL_PORT: Int = 5901
    const val DEFAULT_AUDIO_PORT: Int = 5902
    const val DEFAULT_WEB_PANEL_PORT: Int = 5903
    const val DEFAULT_SFTP_PORT: Int = 5904
    const val BEACON_UDP_PORT: Int = 5904
    const val USB_LOOPBACK_HOST: String = "127.0.0.1"
    const val MDNS_SERVICE_TYPE: String = "_darkdesk._tcp."

    // Canonical v2.1 / v2.3 Handshake (0x00)
    const val TYPE_CANONICAL_HANDSHAKE: Byte = 0x00
    const val SESSION_MODE_CONTROL_ONLY: String = "CONTROL_ONLY"
    const val SESSION_MODE_CONTROL_FIRST: String = "CONTROL_FIRST"
    const val SESSION_MODE_DISPLAY_ACTIVE: String = "DISPLAY_ACTIVE"

    // Control packet types (v1.0–v1.3)
    const val TYPE_POINTER: Byte = 0x01
    const val TYPE_STYLUS: Byte = 0x02
    const val TYPE_KEY: Byte = 0x03
    const val TYPE_CLIPBOARD: Byte = 0x04
    const val TYPE_PING_PONG: Byte = 0x05
    const val TYPE_STREAM_CONFIG: Byte = 0x06
    const val TYPE_FILE_CHUNK: Byte = 0x07

    // Companion Mode control packet types (v1.4–v1.5)
    const val TYPE_SYSTEM_STATS: Byte = 0x08
    const val TYPE_BATTERY: Byte = 0x09
    const val TYPE_MEDIA_STATE: Byte = 0x0A
    const val TYPE_MEDIA_COMMAND: Byte = 0x0B
    const val TYPE_ACTION_TRIGGER: Byte = 0x0C
    const val TYPE_ACTION_RESULT: Byte = 0x0D
    const val TYPE_HEARTBEAT: Byte = 0x0E
    const val TYPE_POWER_PROFILE_SET: Byte = 0x0F

    // Full Ecosystem Suite control packet types (v1.6)
    const val TYPE_HANDSHAKE: Byte = 0x10
    const val TYPE_NOTIFICATION_POST: Byte = 0x11
    const val TYPE_NOTIFICATION_DISMISS: Byte = 0x12
    const val TYPE_NOTIFICATION_ACTION: Byte = 0x13
    const val TYPE_SHARE_CONTENT: Byte = 0x14
    const val TYPE_PRESENTER_EVENT: Byte = 0x15
    const val TYPE_FIND_PHONE: Byte = 0x16
    const val TYPE_PING: Byte = 0x17
    const val TYPE_SFTP_INFO: Byte = 0x18
    const val TYPE_REMOTE_FS: Byte = 0x19
    const val TYPE_SMS_SYNC: Byte = 0x1A
    const val TYPE_SMS_SEND: Byte = 0x1B
    const val TYPE_CALL_EVENT: Byte = 0x1C
    const val TYPE_DESKTOP_LOCK: Byte = 0x1D

    // Ultimate Suite control packet types (v1.7)
    const val TYPE_WINDOW_SELECT: Byte = 0x20
    const val TYPE_HOST_RECORD: Byte = 0x21
    const val TYPE_HOST_SCREENSHOT: Byte = 0x22
    const val TYPE_CURSOR_HIGHLIGHT: Byte = 0x23
    const val TYPE_KBD_LAYOUT: Byte = 0x24
    const val TYPE_TEXT_INJECT: Byte = 0x25
    const val TYPE_WINDOW_SNAP: Byte = 0x26
    const val TYPE_WEBCAM_CONFIG: Byte = 0x27
    const val TYPE_MIC_CONFIG: Byte = 0x28
    const val TYPE_CALL_AUDIO_ROUTE: Byte = 0x29
    const val TYPE_DOC_SCAN: Byte = 0x2A
    const val TYPE_OCR_PUSH: Byte = 0x2B
    const val TYPE_AMBIENT_LUX: Byte = 0x2C
    const val TYPE_PTY_TERMINAL: Byte = 0x2D
    const val TYPE_SSH_KEY: Byte = 0x2E
    const val TYPE_BUILD_ALERT: Byte = 0x2F
    const val TYPE_GIT_STATUS: Byte = 0x30
    const val TYPE_DOCKER_CONTROL: Byte = 0x31
    const val TYPE_SYSTEMD_CONTROL: Byte = 0x32
    const val TYPE_LOG_STREAM: Byte = 0x33
    const val TYPE_PORT_FORWARD: Byte = 0x34
    const val TYPE_PROCESS_CONTROL: Byte = 0x35
    const val TYPE_HEALTH_ALERT: Byte = 0x36
    const val TYPE_HOST_PING_GRAPH: Byte = 0x37
    const val TYPE_UPTIME_HISTORY: Byte = 0x38
    const val TYPE_WEEKLY_REPORT: Byte = 0x39
    const val TYPE_HOME_ASSISTANT: Byte = 0x3A
    const val TYPE_WOL_REQUEST: Byte = 0x3B
    const val TYPE_CALENDAR_AGENDA: Byte = 0x3C
    const val TYPE_REMINDER_PUSH: Byte = 0x3D
    const val TYPE_FOLDER_SYNC: Byte = 0x3E
    const val TYPE_PHOTO_BACKUP: Byte = 0x3F
    const val TYPE_FILE_SEARCH: Byte = 0x40
    const val TYPE_TRANSFER_RESUME: Byte = 0x41
    const val TYPE_GUEST_DROP_URL: Byte = 0x42
    const val TYPE_AUDIT_LOG: Byte = 0x43
    const val TYPE_ACCESS_PROFILE: Byte = 0x44
    const val TYPE_KEY_POLICY: Byte = 0x45
    const val TYPE_PANIC_LOCK: Byte = 0x46
    const val TYPE_POMODORO_SYNC: Byte = 0x47
    const val TYPE_FOCUS_MODE: Byte = 0x48
    const val TYPE_TASK_NOTE_SYNC: Byte = 0x49
    const val TYPE_DND_SYNC: Byte = 0x4A
    const val TYPE_APP_TIME_STATS: Byte = 0x4B
    const val TYPE_MEETING_MODE: Byte = 0x4C

    // v1.9 Two-Way Macro Studio & Quick Settings packets (0x50–0x54)
    const val TYPE_MACRO_CATALOG_SYNC: Byte = 0x50
    const val TYPE_MACRO_UPSERT: Byte = 0x51
    const val TYPE_MACRO_DELETE: Byte = 0x52
    const val TYPE_MACRO_COMMAND_EXECUTE: Byte = 0x53
    const val TYPE_MACRO_COMMAND_OUTPUT: Byte = 0x54

    // v2.0 Notification Shade Studio & Telemetry Burst (0x55–0x56)
    const val TYPE_NOTIFICATION_DECK_CONFIG_SYNC: Byte = 0x55
    const val TYPE_TELEMETRY_SNAPSHOT_REQUEST: Byte = 0x56

    // v2.1 Decoupled On-Demand Display, Bundle Transfer & Deterministic SyncAck (0x57–0x59)
    const val TYPE_DISPLAY_SESSION_CONTROL: Byte = 0x57
    const val TYPE_SCRIPT_BUNDLE_PUSH: Byte = 0x58
    const val TYPE_SYNC_ACK: Byte = 0x59
    const val TYPE_COMMAND_ABORT: Byte = com.darkdesk.protocol.ProtocolV27Opcodes.TYPE_COMMAND_ABORT

    const val DISPLAY_ACTION_START_EXTEND = "START_EXTEND"
    const val DISPLAY_ACTION_START_MIRROR = "START_MIRROR"
    const val DISPLAY_ACTION_START_WINDOW = "START_WINDOW"
    const val DISPLAY_ACTION_STOP = "STOP_DISPLAY"
    val VALID_DISPLAY_ACTIONS: Set<String> = setOf(
        DISPLAY_ACTION_START_EXTEND,
        DISPLAY_ACTION_START_MIRROR,
        DISPLAY_ACTION_START_WINDOW,
        DISPLAY_ACTION_STOP
    )

    const val POINTER_PAYLOAD_SIZE: Int = 10
    const val STYLUS_PAYLOAD_SIZE: Int = 17
    const val KEY_PAYLOAD_SIZE: Int = 6
    const val PING_PONG_PAYLOAD_SIZE: Int = 8
    const val HEARTBEAT_PAYLOAD_SIZE: Int = 8

    const val MAX_CONTROL_PAYLOAD_BYTES: Int = 65_535
    const val MAX_FRAME_CAP_BYTES: Int = 16 * 1024 * 1024
    const val MAX_VIDEO_FRAME_BYTES: Int = MAX_FRAME_CAP_BYTES
    const val MAX_AUDIO_FRAME_BYTES: Int = 256 * 1024
    const val MAX_STREAM_DECODER_BUFFER_BYTES: Int = 2 * 1024 * 1024

    // Pointer / Stylus action codes
    const val ACTION_DOWN: Byte = 0x00
    const val ACTION_MOVE: Byte = 0x01
    const val ACTION_UP: Byte = 0x02
    const val ACTION_HOVER: Byte = 0x03
    const val ACTION_SCROLL: Byte = 0x04
    const val ACTION_CANCEL: Byte = 0x05
    const val ACTION_RIGHT_CLICK: Byte = 0x06

    // Media command IDs (0x0B)
    const val MEDIA_CMD_PLAY_PAUSE: Byte = 0x00
    const val MEDIA_CMD_NEXT: Byte = 0x01
    const val MEDIA_CMD_PREV: Byte = 0x02
    const val MEDIA_CMD_VOLUME_SET: Byte = 0x03
    const val MEDIA_CMD_MUTE_TOGGLE: Byte = 0x04
    const val MEDIA_CMD_SEEK_TO: Byte = 0x05
    const val MEDIA_CMD_SELECT_PLAYER: Byte = 0x06

    // Action result status codes (0x0D)
    const val ACTION_STATUS_OK: Byte = 0x00
    const val ACTION_STATUS_ERROR: Byte = 0x01

    // Linux modifier bitmask constants
    const val MOD_NONE: Byte = 0x00
    const val MOD_CTRL: Byte = 0x01
    const val MOD_SHIFT: Byte = 0x02
    const val MOD_ALT: Byte = 0x04
    const val MOD_SUPER: Byte = 0x08

    private val ACTION_ID_REGEX = Regex("^[A-Z][A-Z0-9_]{1,47}$")
    private val ALLOWED_URL_SCHEMES = setOf("http://", "https://")
    private val DEFAULT_V16_CAPABILITIES = listOf(
        "stats", "battery", "media", "actions", "heartbeat", "power_profile",
        "tls", "notifications", "share", "presenter", "find_phone", "ping",
        "sftp", "remote_fs", "sms", "calls", "desktop_lock"
    )

    fun isValidActionId(actionId: String): Boolean = ACTION_ID_REGEX.matches(actionId.trim())

    fun sanitizeActionId(raw: String): String =
        raw.trim().uppercase().replace(Regex("[^A-Z0-9_]"), "_").take(48)

    fun isAllowedWebUrl(raw: String): Boolean {
        val trimmed = raw.trim().lowercase()
        return ALLOWED_URL_SCHEMES.any { trimmed.startsWith(it) } && trimmed.length in 10..2048
    }

    /**
     * Prevents directory traversal on remote FS requests (`0x19`).
     * Returns null if the requested path tries to escape root via `..` or null bytes.
     */
    fun sanitizeRemotePath(raw: String): String? {
        if (raw.contains('\u0000')) return null
        val normalized = raw.replace('\\', '/').trim()
        if (normalized.isEmpty()) return "/"
        val segments = normalized.split('/')
        val out = mutableListOf<String>()
        for (seg in segments) {
            when {
                seg.isEmpty() || seg == "." -> continue
                seg == ".." -> return null
                else -> out += seg
            }
        }
        return if (out.isEmpty()) "/" else "/" + out.joinToString("/")
    }

    /**
     * Clamps finite values to `[min, max]` and replaces `NaN` / `±Infinity` with [fallback].
     */
    fun sanitizeFloat(value: Float, min: Float, max: Float, fallback: Float = 0f): Float =
        if (!value.isFinite()) fallback else value.coerceIn(min, max)

    fun sanitizeUnitFloat(value: Float, fallback: Float = 0f): Float =
        sanitizeFloat(value, 0f, 1f, fallback)

    /**
     * Truncates [raw] so its UTF-8 encoding never exceeds [maxBytes] and never splits a code point
     * or UTF-16 surrogate pair across multi-byte boundaries.
     */
    fun truncateUtf8Bytes(raw: String, maxBytes: Int): String {
        if (maxBytes <= 0 || raw.isEmpty()) return ""
        val out = StringBuilder(raw.length)
        var usedBytes = 0
        var i = 0
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            val charCount = Character.charCount(cp)
            val utf8Len = when {
                cp <= 0x7F -> 1
                cp <= 0x7FF -> 2
                cp <= 0xFFFF -> 3
                else -> 4
            }
            if (usedBytes + utf8Len > maxBytes) break
            out.appendCodePoint(cp)
            usedBytes += utf8Len
            i += charCount
        }
        return out.toString()
    }

    /**
     * Decodes wire UTF-8 bytes cleanly using explicit replacement on malformed byte sequences.
     */
    fun decodeUtf8Safe(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        return decoder.decode(ByteBuffer.wrap(bytes)).toString()
    }

    fun isVersionAtLeast(version: String?, minMajor: Int = 1, minMinor: Int = 4): Boolean {
        if (version.isNullOrBlank()) return false
        val cleaned = version.trim().removePrefix("v").removePrefix("V")
        val parts = cleaned.split(".")
        val major = parts.getOrNull(0)?.toIntOrNull() ?: return false
        val minor = parts.getOrNull(1)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 0
        return major > minMajor || (major == minMajor && minor >= minMinor)
    }

    fun parseSemverTriple(version: String?): Triple<Int, Int, Int>? {
        if (version.isNullOrBlank()) return null
        val cleaned = version.trim().removePrefix("v").removePrefix("V")
            .substringBefore("-").substringBefore("+")
        val parts = cleaned.split(".")
        val major = parts.getOrNull(0)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: return null
        val minor = parts.getOrNull(1)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 0
        val patch = parts.getOrNull(2)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 0
        return Triple(major, minor, patch)
    }

    fun isHostOutdated(hostVersion: String?, targetSemver: String = AppVersion.SEMVER): Boolean {
        val host = parseSemverTriple(hostVersion) ?: return false
        val target = parseSemverTriple(targetSemver) ?: return false
        if (host.first != target.first) return host.first < target.first
        if (host.second != target.second) return host.second < target.second
        return host.third < target.third
    }

    fun buildHandshakeRequestJson(
        sha256Pin: String = "",
        deviceId: String = "",
        deviceName: String = "",
        enabledPlugins: List<String> = emptyList(),
        tlsEnabled: Boolean = false
    ): String {
        val pluginsJson = enabledPlugins.joinToString(",") { "\"${escapeJson(it)}\"" }
        return buildString {
            append("""{"client_version":"${AppVersion.CLIENT_VERSION_NUMBER}","protocol_version":"$PROTOCOL_VERSION"""")
            if (sha256Pin.isNotBlank()) append(""","sha256_pin":"${escapeJson(sha256Pin)}"""")
            if (deviceId.isNotBlank()) append(""","device_id":"${escapeJson(deviceId)}"""")
            if (deviceName.isNotBlank()) append(""","device_name":"${escapeJson(deviceName)}"""")
            if (enabledPlugins.isNotEmpty()) append(""","enabled_plugins":[$pluginsJson]""")
            if (tlsEnabled) append(""","tls_enabled":true""")
            append("}")
        }
    }

    fun buildHandshakeResponseJson(
        hostVersion: String = PROTOCOL_VERSION,
        protocolVersion: String = PROTOCOL_VERSION,
        capabilities: List<String> = DEFAULT_V16_CAPABILITIES,
        sha256Pin: String = "",
        deviceId: String = "",
        deviceName: String = "",
        enabledPlugins: List<String> = emptyList(),
        tlsEnabled: Boolean = false
    ): String {
        val capsJson = capabilities.joinToString(",") { "\"${escapeJson(it)}\"" }
        val pluginsJson = enabledPlugins.joinToString(",") { "\"${escapeJson(it)}\"" }
        return buildString {
            append("""{"host_version":"${escapeJson(hostVersion)}","protocol_version":"${escapeJson(protocolVersion)}","capabilities":[$capsJson]""")
            if (sha256Pin.isNotBlank()) append(""","sha256_pin":"${escapeJson(sha256Pin)}"""")
            if (deviceId.isNotBlank()) append(""","device_id":"${escapeJson(deviceId)}"""")
            if (deviceName.isNotBlank()) append(""","device_name":"${escapeJson(deviceName)}"""")
            if (enabledPlugins.isNotEmpty()) append(""","enabled_plugins":[$pluginsJson]""")
            if (tlsEnabled) append(""","tls_enabled":true""")
            append("}")
        }
    }

    fun parseHandshakeResponse(rawJson: String): HandshakeInfo? {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
        val fields = parseJsonObject(trimmed) ?: return null
        val hostVersion = fields["host_version"]?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: "1.3"
        val protoVersion = fields["protocol_version"]?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: hostVersion
        @Suppress("UNCHECKED_CAST")
        val caps = (fields["capabilities"] as? List<Any?>)?.mapNotNull { it?.toString()?.trim() }?.filter { it.isNotEmpty() }
            ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val plugins = (fields["enabled_plugins"] as? List<Any?>)?.mapNotNull { it?.toString()?.trim() }?.filter { it.isNotEmpty() }
            ?: emptyList()
        return HandshakeInfo(
            hostVersion = hostVersion,
            protocolVersion = protoVersion,
            capabilities = caps,
            sha256Pin = fields["sha256_pin"]?.toString()?.trim()
                ?: fields["tls_sha256"]?.toString()?.trim().orEmpty(),
            deviceId = fields["device_id"]?.toString()?.trim().orEmpty(),
            deviceName = fields["device_name"]?.toString()?.trim().orEmpty(),
            enabledPlugins = plugins,
            tlsEnabled = fields["tls_enabled"] as? Boolean ?: false,
            platform = fields["platform"]?.toString()?.trim().orEmpty(),
            sessionMode = fields["session_mode"]?.toString()?.trim().takeUnless { it.isNullOrBlank() }
                ?: SESSION_MODE_CONTROL_ONLY
        )
    }

    fun buildV23Handshake(
        platform: String = "android",
        sessionMode: String = SESSION_MODE_CONTROL_FIRST,
        capabilities: List<String> = AppVersion.V23_CANONICAL_CAPABILITIES,
        deviceId: String = "",
        deviceName: String = "",
        pin: String = ""
    ): ControlPacket.CanonicalHandshake {
        val safeMode = when (sessionMode) {
            SESSION_MODE_DISPLAY_ACTIVE -> SESSION_MODE_DISPLAY_ACTIVE
            SESSION_MODE_CONTROL_ONLY -> SESSION_MODE_CONTROL_ONLY
            else -> SESSION_MODE_CONTROL_FIRST
        }
        return ControlPacket.CanonicalHandshake(
            version = AppVersion.SEMVER,
            protocolVersion = AppVersion.PROTOCOL_VERSION,
            platform = platform,
            sessionMode = safeMode,
            capabilities = capabilities,
            deviceId = deviceId,
            deviceName = deviceName,
            pin = pin,
            companionVersion = AppVersion.SEMVER
        )
    }

    fun buildV21Handshake(
        platform: String = "android",
        sessionMode: String = SESSION_MODE_CONTROL_ONLY,
        capabilities: List<String> = AppVersion.V21_CANONICAL_CAPABILITIES,
        deviceId: String = "",
        deviceName: String = "",
        pin: String = ""
    ): ControlPacket.CanonicalHandshake {
        val safeMode = if (sessionMode == SESSION_MODE_DISPLAY_ACTIVE) {
            SESSION_MODE_DISPLAY_ACTIVE
        } else {
            SESSION_MODE_CONTROL_ONLY
        }
        return ControlPacket.CanonicalHandshake(
            version = "2.1",
            protocolVersion = "2.1",
            platform = platform,
            sessionMode = safeMode,
            capabilities = capabilities,
            deviceId = deviceId,
            deviceName = deviceName,
            pin = pin
        )
    }

    fun encodeCanonicalHandshakeJson(h: ControlPacket.CanonicalHandshake): String {
        val capsJson = h.capabilities.joinToString(",") { "\"${escapeJson(it)}\"" }
        return buildString {
            append("""{"version":"${escapeJson(h.version)}"""")
            if (h.companionVersion.isNotBlank()) {
                append(""","companion_version":"${escapeJson(h.companionVersion)}"""")
            }
            append(""","protocol_version":"${escapeJson(h.protocolVersion)}"""")
            append(""","platform":"${escapeJson(h.platform)}"""")
            append(""","session_mode":"${escapeJson(h.sessionMode)}"""")
            append(""","capabilities":[$capsJson]""")
            if (h.deviceId.isNotBlank()) append(""","device_id":"${escapeJson(h.deviceId)}"""")
            if (h.deviceName.isNotBlank()) append(""","device_name":"${escapeJson(h.deviceName)}"""")
            if (h.pin.isNotBlank()) append(""","pin":"${escapeJson(h.pin)}"""")
            append('}')
        }
    }

    fun decodeCanonicalHandshakeJson(rawJson: String): ControlPacket.CanonicalHandshake {
        val map = parseJsonObject(rawJson.trim())
            ?: throw IllegalArgumentException("Invalid CanonicalHandshake JSON")
        @Suppress("UNCHECKED_CAST")
        val caps = (map["capabilities"] as? List<Any?>)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotEmpty() }
            ?: AppVersion.V21_CANONICAL_CAPABILITIES
        val version = map["version"]?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: PROTOCOL_VERSION
        val protoVersion = map["protocol_version"]?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: version
        return ControlPacket.CanonicalHandshake(
            version = version,
            protocolVersion = protoVersion,
            platform = map["platform"]?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: "android",
            sessionMode = map["session_mode"]?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: SESSION_MODE_CONTROL_ONLY,
            capabilities = caps,
            deviceId = map["device_id"]?.toString().orEmpty(),
            deviceName = map["device_name"]?.toString().orEmpty(),
            pin = map["pin"]?.toString().orEmpty(),
            companionVersion = map["companion_version"]?.toString()?.trim().orEmpty()
        )
    }

    fun sanitizeBundleScriptName(raw: String): String {
        val trimmed = raw.trim()
        require(!trimmed.contains("..") && !trimmed.contains("/") && !trimmed.contains("\\")) {
            "Unsafe script filename: $raw"
        }
        val cleaned = trimmed.replace(Regex("[^A-Za-z0-9._-]"), "_").trimStart('.')
        require(cleaned.isNotEmpty() && (cleaned.endsWith(".sh") || cleaned.endsWith(".py"))) {
            "Invalid script filename (expected .sh or .py): $raw"
        }
        return cleaned
    }

    fun encodeControlPacket(packet: ControlPacket): ByteArray {
        val payload = when (packet) {
            is ControlPacket.Pointer -> {
                ByteBuffer.allocate(POINTER_PAYLOAD_SIZE)
                    .order(ByteOrder.BIG_ENDIAN)
                    .putFloat(sanitizeFloat(packet.xNorm, -1f, 1f))
                    .putFloat(sanitizeFloat(packet.yNorm, -1f, 1f))
                    .put(packet.action)
                    .put(packet.pointerId)
                    .array()
            }

            is ControlPacket.Stylus -> {
                ByteBuffer.allocate(STYLUS_PAYLOAD_SIZE)
                    .order(ByteOrder.BIG_ENDIAN)
                    .putFloat(sanitizeUnitFloat(packet.xNorm))
                    .putFloat(sanitizeUnitFloat(packet.yNorm))
                    .putFloat(sanitizeUnitFloat(packet.pressure))
                    .putFloat(sanitizeFloat(packet.tilt, -1.5708f, 1.5708f))
                    .put(packet.action)
                    .array()
            }

            is ControlPacket.Key -> {
                ByteBuffer.allocate(KEY_PAYLOAD_SIZE)
                    .order(ByteOrder.BIG_ENDIAN)
                    .putInt(packet.keycode)
                    .put(packet.modifiers)
                    .put(if (packet.isDown) 1.toByte() else 0.toByte())
                    .array()
            }

            is ControlPacket.Clipboard -> encodeUtf8Bounded(packet.text, "Clipboard")

            is ControlPacket.PingPong -> {
                ByteBuffer.allocate(PING_PONG_PAYLOAD_SIZE)
                    .order(ByteOrder.BIG_ENDIAN)
                    .putLong(packet.timestampNanos)
                    .array()
            }

            is ControlPacket.StreamConfigFeedback -> encodeUtf8Bounded(packet.jsonPayload, "ABR config")

            is ControlPacket.FileChunk -> {
                val safeName = sanitizeFilename(packet.filename).toByteArray(StandardCharsets.UTF_8)
                require(safeName.size <= 255) { "Filename too long" }
                val totalLen = 2 + safeName.size + 4 + 4 + packet.data.size
                require(totalLen <= MAX_CONTROL_PAYLOAD_BYTES) {
                    "File chunk exceeds max control payload ($totalLen bytes)"
                }
                ByteBuffer.allocate(totalLen)
                    .order(ByteOrder.BIG_ENDIAN)
                    .putShort(safeName.size.toShort())
                    .put(safeName)
                    .putInt(packet.chunkIndex)
                    .putInt(packet.totalChunks)
                    .put(packet.data)
                    .array()
            }

            is ControlPacket.SystemStats -> encodeUtf8Bounded(encodeSystemStatsJson(packet.stats), "SystemStats")
            is ControlPacket.Battery -> encodeUtf8Bounded(encodeBatteryJson(packet.state), "Battery")
            is ControlPacket.MediaState -> encodeUtf8Bounded(encodeMediaStateJson(packet.state), "MediaState")

            is ControlPacket.MediaCommand -> when {
                packet.cmdId == MEDIA_CMD_SEEK_TO -> {
                    ByteBuffer.allocate(9)
                        .order(ByteOrder.BIG_ENDIAN)
                        .put(packet.cmdId)
                        .putLong((packet.positionMs ?: 0L).coerceAtLeast(0L))
                        .array()
                }
                packet.cmdId == MEDIA_CMD_SELECT_PLAYER -> {
                    val safeName = truncateUtf8Bytes(packet.playerName.orEmpty().trim(), 256)
                    val nameBytes = safeName.toByteArray(StandardCharsets.UTF_8)
                    ByteBuffer.allocate(1 + nameBytes.size)
                        .order(ByteOrder.BIG_ENDIAN)
                        .put(packet.cmdId)
                        .put(nameBytes)
                        .array()
                }
                packet.volume != null -> {
                    ByteBuffer.allocate(5)
                        .order(ByteOrder.BIG_ENDIAN)
                        .put(packet.cmdId)
                        .putFloat(sanitizeUnitFloat(packet.volume))
                        .array()
                }
                else -> byteArrayOf(packet.cmdId)
            }

            is ControlPacket.ActionTrigger -> {
                val idBytes = packet.actionId.trim().toByteArray(StandardCharsets.UTF_8)
                require(idBytes.isNotEmpty() && idBytes.size <= 64) { "Invalid action_id length" }
                require(isValidActionId(packet.actionId)) {
                    "Action ID must be allowlisted UPPER_SNAKE_CASE: ${packet.actionId}"
                }
                ByteBuffer.allocate(1 + idBytes.size)
                    .order(ByteOrder.BIG_ENDIAN)
                    .put(if (packet.confirmed) 1.toByte() else 0.toByte())
                    .put(idBytes)
                    .array()
            }

            is ControlPacket.ActionResult -> {
                val idBytes = packet.actionId.toByteArray(StandardCharsets.UTF_8)
                val msgBytes = packet.message.toByteArray(StandardCharsets.UTF_8)
                require(idBytes.size <= MAX_CONTROL_PAYLOAD_BYTES - 3) { "action_id too long" }
                val totalLen = 1 + 2 + idBytes.size + msgBytes.size
                require(totalLen <= MAX_CONTROL_PAYLOAD_BYTES) { "ActionResult payload too large" }
                ByteBuffer.allocate(totalLen)
                    .order(ByteOrder.BIG_ENDIAN)
                    .put(if (packet.isOk) ACTION_STATUS_OK else ACTION_STATUS_ERROR)
                    .putShort(idBytes.size.toShort())
                    .put(idBytes)
                    .put(msgBytes)
                    .array()
            }

            is ControlPacket.Heartbeat -> {
                ByteBuffer.allocate(HEARTBEAT_PAYLOAD_SIZE)
                    .order(ByteOrder.BIG_ENDIAN)
                    .putLong(packet.timestampMs)
                    .array()
            }

            is ControlPacket.PowerProfileSet -> {
                val profileBytes = packet.profileName.trim().toByteArray(StandardCharsets.UTF_8)
                require(profileBytes.isNotEmpty() && profileBytes.size <= 64) { "Invalid profile name" }
                require(packet.confirmed) { "Power profile changes require explicit confirmation" }
                ByteBuffer.allocate(1 + profileBytes.size)
                    .order(ByteOrder.BIG_ENDIAN)
                    .put(1.toByte())
                    .put(profileBytes)
                    .array()
            }

            is ControlPacket.Handshake -> encodeUtf8Bounded(packet.jsonPayload, "Handshake")
            is ControlPacket.NotificationPost -> encodeUtf8Bounded(encodeNotificationPostJson(packet.notification), "NotificationPost")
            is ControlPacket.NotificationDismiss -> encodeUtf8Bounded(
                """{"id":"${escapeJson(packet.id)}"}""",
                "NotificationDismiss"
            )
            is ControlPacket.NotificationAction -> encodeUtf8Bounded(
                """{"id":"${escapeJson(packet.id)}","action_index":${packet.actionIndex},"reply_text":"${escapeJson(packet.replyText)}"}""",
                "NotificationAction"
            )
            is ControlPacket.ShareContent -> {
                if (packet.kind == "url") {
                    require(isAllowedWebUrl(packet.content)) { "Only http:// and https:// URLs are allowed" }
                }
                encodeUtf8Bounded(
                    """{"kind":"${escapeJson(packet.kind)}","content":"${escapeJson(packet.content)}"}""",
                    "ShareContent"
                )
            }
            is ControlPacket.PresenterEvent -> encodeUtf8Bounded(
                """{"cmd":"${escapeJson(packet.cmd)}","x_norm":${formatNum(sanitizeUnitFloat(packet.xNorm, 0.5f))},"y_norm":${formatNum(sanitizeUnitFloat(packet.yNorm, 0.5f))}}""",
                "PresenterEvent"
            )
            is ControlPacket.FindPhone -> encodeUtf8Bounded(
                """{"active":${packet.active}}""",
                "FindPhone"
            )
            is ControlPacket.Ping -> encodeUtf8Bounded(
                """{"message":"${escapeJson(packet.message)}"}""",
                "Ping"
            )
            is ControlPacket.SftpInfo -> encodeUtf8Bounded(
                """{"port":${packet.port},"user":"${escapeJson(packet.user)}","ephemeral_token":"${escapeJson(packet.ephemeralToken)}","root_path":"${escapeJson(packet.rootPath)}"}""",
                "SftpInfo"
            )
            is ControlPacket.RemoteFs -> {
                val safePath = sanitizeRemotePath(packet.path)
                    ?: throw IllegalArgumentException("Invalid remote path traversal: ${packet.path}")
                encodeUtf8Bounded(
                    """{"op":"${escapeJson(packet.op)}","path":"${escapeJson(safePath)}","payload":"${escapeJson(packet.payload)}"}""",
                    "RemoteFs"
                )
            }
            is ControlPacket.SmsSync -> encodeUtf8Bounded(
                """{"op":"${escapeJson(packet.op)}","thread_id":"${escapeJson(packet.threadId)}","items_json":"${escapeJson(packet.itemsJson)}"}""",
                "SmsSync"
            )
            is ControlPacket.SmsSend -> encodeUtf8Bounded(
                """{"address":"${escapeJson(packet.address)}","body":"${escapeJson(packet.body)}"}""",
                "SmsSend"
            )
            is ControlPacket.CallEvent -> encodeUtf8Bounded(
                """{"state":"${escapeJson(packet.state)}","number":"${escapeJson(packet.number)}","name":"${escapeJson(packet.name)}","mute_cmd":${packet.muteCmd}}""",
                "CallEvent"
            )
            is ControlPacket.DesktopLock -> {
                if (packet.action == "unlock") {
                    require(packet.biometricVerified) { "Desktop unlock requires biometric verification" }
                }
                encodeUtf8Bounded(
                    """{"action":"${escapeJson(packet.action)}","biometric_verified":${packet.biometricVerified}}""",
                    "DesktopLock"
                )
            }
            is ControlPacket.CanonicalHandshake -> encodeUtf8Bounded(
                encodeCanonicalHandshakeJson(packet),
                "CanonicalHandshake"
            )
            is ControlPacket.NotificationDeckConfigSync -> {
                require(parseJsonObject(packet.payloadJson) != null) { "Invalid NotificationDeckConfigSync JSON" }
                encodeUtf8Bounded(packet.payloadJson.trim(), "NotificationDeckConfigSync")
            }
            is ControlPacket.TelemetrySnapshotRequest -> ByteArray(0)
            is ControlPacket.DisplaySessionControl -> {
                val normAction = packet.action.trim().uppercase()
                require(normAction in VALID_DISPLAY_ACTIONS) { "Invalid DisplaySessionControl action: ${packet.action}" }
                val json = """{"action":"$normAction","width":${packet.width.coerceIn(320, 7680)},"height":${packet.height.coerceIn(240, 4320)},"fps":${packet.fps.coerceIn(15, 240)},"window_id":"${escapeJson(packet.windowId)}"}"""
                encodeUtf8Bounded(json, "DisplaySessionControl")
            }
            is ControlPacket.ScriptBundlePush -> {
                val scriptsArr = packet.scripts.joinToString(",") { item ->
                    val safeName = sanitizeBundleScriptName(item.filename)
                    """{"filename":"${escapeJson(safeName)}","content_utf8":"${escapeJson(item.contentUtf8)}","sha256":"${escapeJson(item.sha256.trim().lowercase())}"}"""
                }
                val json = """{"scripts":[$scriptsArr],"auto_approve_trusted":${packet.autoApproveTrusted}}"""
                encodeUtf8Bounded(json, "ScriptBundlePush")
            }
            is ControlPacket.SyncAck -> {
                val safeStatus = if (packet.status.equals("error", ignoreCase = true)) "error" else "ok"
                val json = """{"packet_type":${packet.packetType},"revision_hash":"${escapeJson(packet.revisionHash)}","status":"$safeStatus","message":"${escapeJson(packet.message)}"}"""
                encodeUtf8Bounded(json, "SyncAck")
            }
            is ControlPacket.CommandAbort -> {
                val safeExecId = packet.execId.trim()
                require(safeExecId.isNotEmpty() && safeExecId.length <= 96) { "Invalid exec_id for CommandAbort" }
                val safeSig = packet.signal.trim().uppercase().takeIf { it in setOf("SIGINT", "SIGTERM", "SIGKILL") } ?: "SIGINT"
                encodeUtf8Bounded(
                    """{"exec_id":"${escapeJson(safeExecId)}","signal":"$safeSig"}""",
                    "CommandAbort"
                )
            }
            else -> ProtocolV17Ext.encode(packet)
                ?: ProtocolV19Ext.encode(packet)
                ?: throw IllegalArgumentException("Unsupported control packet: ${packet::class.simpleName}")
        }

        val frame = ByteBuffer.allocate(3 + payload.size).order(ByteOrder.BIG_ENDIAN)
        frame.put(packet.typeId)
        frame.putShort(payload.size.toShort())
        frame.put(payload)
        return frame.array()
    }

    internal fun encodeUtf8Bounded(text: String, label: String): ByteArray {
        val utf8 = text.toByteArray(StandardCharsets.UTF_8)
        require(utf8.size <= MAX_CONTROL_PAYLOAD_BYTES) { "$label payload exceeds max $MAX_CONTROL_PAYLOAD_BYTES bytes" }
        return utf8
    }

    fun decodeControlFrame(frameBytes: ByteArray): ControlPacket {
        require(frameBytes.size >= 3) { "Control frame too short: ${frameBytes.size} bytes" }
        val buffer = ByteBuffer.wrap(frameBytes).order(ByteOrder.BIG_ENDIAN)
        val type = buffer.get()
        val payloadLength = buffer.short.toInt() and 0xFFFF
        require(frameBytes.size >= 3 + payloadLength) {
            "Truncated control frame: expected ${3 + payloadLength}, got ${frameBytes.size}"
        }
        val payload = ByteArray(payloadLength)
        buffer.get(payload)
        return decodeControlPayload(type, payload)
    }

    fun readControlPacket(input: DataInputStream): ControlPacket? {
        val typeByte = try {
            input.readByte()
        } catch (_: EOFException) {
            return null
        }
        val payloadLength = input.readUnsignedShort()
        if (payloadLength > MAX_CONTROL_PAYLOAD_BYTES) {
            throw IOException("Invalid control payload length: $payloadLength")
        }
        val payload = ByteArray(payloadLength)
        input.readFully(payload)
        return decodeControlPayload(typeByte, payload)
    }

    fun decodeControlPayload(type: Byte, payload: ByteArray): ControlPacket {
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        return when (type) {
            TYPE_POINTER -> {
                require(payload.size == POINTER_PAYLOAD_SIZE)
                ControlPacket.Pointer(
                    xNorm = sanitizeFloat(buf.float, -1f, 1f),
                    yNorm = sanitizeFloat(buf.float, -1f, 1f),
                    action = buf.get(),
                    pointerId = buf.get()
                )
            }
            TYPE_STYLUS -> {
                require(payload.size == STYLUS_PAYLOAD_SIZE)
                ControlPacket.Stylus(
                    xNorm = sanitizeUnitFloat(buf.float),
                    yNorm = sanitizeUnitFloat(buf.float),
                    pressure = sanitizeUnitFloat(buf.float),
                    tilt = sanitizeFloat(buf.float, -1.5708f, 1.5708f),
                    action = buf.get()
                )
            }
            TYPE_KEY -> {
                require(payload.size == KEY_PAYLOAD_SIZE)
                ControlPacket.Key(buf.int, buf.get(), buf.get() != 0.toByte())
            }
            TYPE_CLIPBOARD -> ControlPacket.Clipboard(decodeUtf8Safe(payload))
            TYPE_PING_PONG -> {
                require(payload.size == PING_PONG_PAYLOAD_SIZE)
                ControlPacket.PingPong(buf.long)
            }
            TYPE_STREAM_CONFIG -> ControlPacket.StreamConfigFeedback(decodeUtf8Safe(payload))
            TYPE_FILE_CHUNK -> {
                require(payload.size >= 10) { "FileChunk payload too short" }
                val nameLen = buf.short.toInt() and 0xFFFF
                require(payload.size >= 2 + nameLen + 8) { "FileChunk truncated header" }
                val nameBytes = ByteArray(nameLen)
                buf.get(nameBytes)
                val chunkIndex = buf.int
                val totalChunks = buf.int
                val data = ByteArray(buf.remaining())
                buf.get(data)
                ControlPacket.FileChunk(
                    filename = sanitizeFilename(String(nameBytes, StandardCharsets.UTF_8)),
                    chunkIndex = chunkIndex,
                    totalChunks = totalChunks,
                    data = data
                )
            }
            TYPE_SYSTEM_STATS -> {
                val stats = decodeSystemStatsJson(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid SystemStats JSON payload")
                ControlPacket.SystemStats(stats)
            }
            TYPE_BATTERY -> {
                val battery = decodeBatteryJson(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid Battery JSON payload")
                ControlPacket.Battery(battery)
            }
            TYPE_MEDIA_STATE -> {
                val media = decodeMediaStateJson(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid MediaState JSON payload")
                ControlPacket.MediaState(media)
            }
            TYPE_MEDIA_COMMAND -> {
                require(payload.isNotEmpty()) { "MediaCommand payload empty" }
                val cmdId = buf.get()
                when {
                    cmdId == MEDIA_CMD_SEEK_TO && payload.size == 9 ->
                        ControlPacket.MediaCommand(cmdId = cmdId, positionMs = buf.long)
                    cmdId == MEDIA_CMD_SELECT_PLAYER -> {
                        val nameBytes = ByteArray(buf.remaining())
                        buf.get(nameBytes)
                        ControlPacket.MediaCommand(
                            cmdId = cmdId,
                            playerName = String(nameBytes, StandardCharsets.UTF_8)
                        )
                    }
                    payload.size == 5 -> ControlPacket.MediaCommand(
                        cmdId = cmdId,
                        volume = sanitizeUnitFloat(buf.float)
                    )
                    payload.size == 1 -> ControlPacket.MediaCommand(cmdId = cmdId)
                    else -> throw IllegalArgumentException("Invalid MediaCommand length: ${payload.size}")
                }
            }
            TYPE_ACTION_TRIGGER -> {
                require(payload.size >= 2) { "ActionTrigger payload too short" }
                val confirmed = buf.get() != 0.toByte()
                val actionIdBytes = ByteArray(buf.remaining())
                buf.get(actionIdBytes)
                ControlPacket.ActionTrigger(
                    actionId = String(actionIdBytes, StandardCharsets.UTF_8),
                    confirmed = confirmed
                )
            }
            TYPE_ACTION_RESULT -> {
                require(payload.size >= 3) { "ActionResult payload too short" }
                val status = buf.get()
                val idLen = buf.short.toInt() and 0xFFFF
                require(payload.size >= 3 + idLen) { "ActionResult truncated action_id" }
                val idBytes = ByteArray(idLen)
                buf.get(idBytes)
                val msgBytes = ByteArray(buf.remaining())
                buf.get(msgBytes)
                ControlPacket.ActionResult(
                    isOk = status == ACTION_STATUS_OK,
                    actionId = String(idBytes, StandardCharsets.UTF_8),
                    message = String(msgBytes, StandardCharsets.UTF_8)
                )
            }
            TYPE_HEARTBEAT -> {
                require(payload.size == HEARTBEAT_PAYLOAD_SIZE)
                ControlPacket.Heartbeat(buf.long)
            }
            TYPE_POWER_PROFILE_SET -> {
                require(payload.size >= 2)
                val confirmed = buf.get() != 0.toByte()
                val profileBytes = ByteArray(buf.remaining())
                buf.get(profileBytes)
                ControlPacket.PowerProfileSet(
                    profileName = String(profileBytes, StandardCharsets.UTF_8),
                    confirmed = confirmed
                )
            }
            TYPE_HANDSHAKE -> ControlPacket.Handshake(String(payload, StandardCharsets.UTF_8))

            TYPE_NOTIFICATION_POST -> {
                val notif = decodeNotificationPostJson(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid NotificationPost JSON")
                ControlPacket.NotificationPost(notif)
            }
            TYPE_NOTIFICATION_DISMISS -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid NotificationDismiss JSON")
                ControlPacket.NotificationDismiss(map["id"]?.toString().orEmpty())
            }
            TYPE_NOTIFICATION_ACTION -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid NotificationAction JSON")
                ControlPacket.NotificationAction(
                    id = map["id"]?.toString().orEmpty(),
                    actionIndex = map["action_index"].asIntOrNull() ?: 0,
                    replyText = map["reply_text"]?.toString().orEmpty()
                )
            }
            TYPE_SHARE_CONTENT -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid ShareContent JSON")
                ControlPacket.ShareContent(
                    kind = map["kind"]?.toString().orEmpty(),
                    content = map["content"]?.toString().orEmpty()
                )
            }
            TYPE_PRESENTER_EVENT -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid PresenterEvent JSON")
                ControlPacket.PresenterEvent(
                    cmd = map["cmd"]?.toString().orEmpty(),
                    xNorm = sanitizeUnitFloat(map["x_norm"].asDoubleOrNull()?.toFloat() ?: 0.5f, 0.5f),
                    yNorm = sanitizeUnitFloat(map["y_norm"].asDoubleOrNull()?.toFloat() ?: 0.5f, 0.5f)
                )
            }
            TYPE_FIND_PHONE -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid FindPhone JSON")
                ControlPacket.FindPhone(active = map["active"] as? Boolean ?: false)
            }
            TYPE_PING -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid Ping JSON")
                ControlPacket.Ping(message = map["message"]?.toString().orEmpty())
            }
            TYPE_SFTP_INFO -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid SftpInfo JSON")
                ControlPacket.SftpInfo(
                    port = map["port"].asIntOrNull() ?: DEFAULT_SFTP_PORT,
                    user = map["user"]?.toString().orEmpty(),
                    ephemeralToken = map["ephemeral_token"]?.toString().orEmpty(),
                    rootPath = map["root_path"]?.toString().orEmpty()
                )
            }
            TYPE_REMOTE_FS -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid RemoteFs JSON")
                val safePath = sanitizeRemotePath(map["path"]?.toString().orEmpty())
                    ?: throw IllegalArgumentException("Invalid remote path")
                ControlPacket.RemoteFs(
                    op = map["op"]?.toString().orEmpty(),
                    path = safePath,
                    payload = map["payload"]?.toString().orEmpty()
                )
            }
            TYPE_SMS_SYNC -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid SmsSync JSON")
                ControlPacket.SmsSync(
                    op = map["op"]?.toString().orEmpty(),
                    threadId = map["thread_id"]?.toString().orEmpty(),
                    itemsJson = map["items_json"]?.toString().orEmpty()
                )
            }
            TYPE_SMS_SEND -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid SmsSend JSON")
                ControlPacket.SmsSend(
                    address = map["address"]?.toString().orEmpty(),
                    body = map["body"]?.toString().orEmpty()
                )
            }
            TYPE_CALL_EVENT -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid CallEvent JSON")
                ControlPacket.CallEvent(
                    state = map["state"]?.toString().orEmpty(),
                    number = map["number"]?.toString().orEmpty(),
                    name = map["name"]?.toString().orEmpty(),
                    muteCmd = map["mute_cmd"] as? Boolean ?: false
                )
            }
            TYPE_DESKTOP_LOCK -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid DesktopLock JSON")
                ControlPacket.DesktopLock(
                    action = map["action"]?.toString().orEmpty(),
                    biometricVerified = map["biometric_verified"] as? Boolean ?: false
                )
            }
            TYPE_CANONICAL_HANDSHAKE -> decodeCanonicalHandshakeJson(String(payload, StandardCharsets.UTF_8))
            TYPE_NOTIFICATION_DECK_CONFIG_SYNC -> {
                val text = String(payload, StandardCharsets.UTF_8)
                require(parseJsonObject(text) != null) { "Invalid NotificationDeckConfigSync JSON" }
                ControlPacket.NotificationDeckConfigSync(text)
            }
            TYPE_TELEMETRY_SNAPSHOT_REQUEST -> ControlPacket.TelemetrySnapshotRequest
            TYPE_DISPLAY_SESSION_CONTROL -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid DisplaySessionControl JSON")
                val action = map["action"]?.toString()?.trim()?.uppercase().orEmpty()
                require(action in VALID_DISPLAY_ACTIONS) { "Invalid DisplaySessionControl action: $action" }
                ControlPacket.DisplaySessionControl(
                    action = action,
                    width = map["width"].asIntOrNull() ?: 1920,
                    height = map["height"].asIntOrNull() ?: 1080,
                    fps = map["fps"].asIntOrNull() ?: 60,
                    windowId = map["window_id"]?.toString().orEmpty()
                )
            }
            TYPE_SCRIPT_BUNDLE_PUSH -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid ScriptBundlePush JSON")
                @Suppress("UNCHECKED_CAST")
                val rawScripts = (map["scripts"] as? List<Any?>).orEmpty()
                val scripts = rawScripts.mapNotNull { entry ->
                    val obj = entry as? Map<String, Any?> ?: return@mapNotNull null
                    val filename = sanitizeBundleScriptName(obj["filename"]?.toString().orEmpty())
                    ScriptBundleItem(
                        filename = filename,
                        contentUtf8 = obj["content_utf8"]?.toString().orEmpty(),
                        sha256 = obj["sha256"]?.toString()?.trim()?.lowercase().orEmpty()
                    )
                }
                ControlPacket.ScriptBundlePush(
                    scripts = scripts,
                    autoApproveTrusted = map["auto_approve_trusted"] as? Boolean ?: false
                )
            }
            TYPE_SYNC_ACK -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid SyncAck JSON")
                val status = map["status"]?.toString()?.trim()?.lowercase().takeIf { it == "error" } ?: "ok"
                ControlPacket.SyncAck(
                    packetType = map["packet_type"].asIntOrNull() ?: 0,
                    revisionHash = map["revision_hash"]?.toString().orEmpty(),
                    status = status,
                    message = map["message"]?.toString().orEmpty()
                )
            }
            TYPE_COMMAND_ABORT -> {
                val map = parseJsonObject(String(payload, StandardCharsets.UTF_8))
                    ?: throw IllegalArgumentException("Invalid CommandAbort JSON")
                val execId = map["exec_id"]?.toString()?.trim().orEmpty()
                require(execId.isNotEmpty()) { "CommandAbort missing exec_id" }
                val sig = map["signal"]?.toString()?.trim()?.uppercase()
                    ?.takeIf { it in setOf("SIGINT", "SIGTERM", "SIGKILL") } ?: "SIGINT"
                ControlPacket.CommandAbort(execId = execId, signal = sig)
            }
            else -> ProtocolV19Ext.decode(type, payload)
                ?: ProtocolV17Ext.decode(type, payload)
                ?: throw IllegalArgumentException("Unknown control packet type: 0x${type.toUByte().toString(16)}")
        }
    }

    fun readLengthPrefixedFrame(input: DataInputStream, maxBytes: Int): ByteArray? {
        val boundedMax = maxBytes.coerceIn(1, MAX_FRAME_CAP_BYTES)
        val length = try {
            input.readInt()
        } catch (_: EOFException) {
            return null
        }
        if (length <= 0 || length > boundedMax) {
            throw IOException("Invalid frame length: $length (max=$boundedMax)")
        }
        val frame = ByteArray(length)
        input.readFully(frame)
        return frame
    }

    fun readVideoFrame(input: DataInputStream): ByteArray? =
        readLengthPrefixedFrame(input, MAX_VIDEO_FRAME_BYTES)

    fun readAudioFrame(input: DataInputStream): ByteArray? =
        readLengthPrefixedFrame(input, MAX_AUDIO_FRAME_BYTES)

    fun writeVideoFrame(output: OutputStream, nalPayload: ByteArray) {
        require(nalPayload.size <= MAX_VIDEO_FRAME_BYTES)
        val header = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(nalPayload.size).array()
        output.write(header)
        output.write(nalPayload)
        output.flush()
    }

    fun encodeSystemStatsJson(s: SystemStatsPayload): String {
        val cores = s.cpuCores.joinToString(",") { formatNum(it) }
        val cpuTemp = s.cpuTemp?.let { formatNum(it) } ?: "null"
        val gpuUtil = s.gpuUtil?.let { formatNum(it) } ?: "null"
        val gpuTemp = s.gpuTemp?.let { formatNum(it) } ?: "null"
        val vramUsed = s.vramUsed?.let { formatNum(it) } ?: "null"
        val vramTotal = s.vramTotal?.let { formatNum(it) } ?: "null"
        val loadAvg = s.loadAvg?.let { "\"${escapeJson(it)}\"" } ?: "null"
        return """{"cpu":${formatNum(s.cpu)},"cpu_temp":$cpuTemp,"cpu_cores":[$cores],"load_avg":$loadAvg,"ram_used":${formatNum(s.ramUsed)},"ram_total":${formatNum(s.ramTotal)},"swap_used":${formatNum(s.swapUsed)},"gpu_util":$gpuUtil,"gpu_temp":$gpuTemp,"vram_used":$vramUsed,"vram_total":$vramTotal,"disk_used":${formatNum(s.diskUsed)},"net_up_mbps":${formatNum(s.netUpMbps)},"net_down_mbps":${formatNum(s.netDownMbps)},"uptime_s":${s.uptimeSeconds}}"""
    }

    fun decodeSystemStatsJson(rawJson: String): SystemStatsPayload? {
        val map = parseJsonObject(rawJson.trim()) ?: return null
        val coresRaw = map["cpu_cores"] as? List<*> ?: emptyList<Any?>()
        val cores = coresRaw.mapNotNull { it.asDoubleOrNull()?.toFloat() }
        return SystemStatsPayload(
            cpu = map["cpu"].asDoubleOrNull()?.toFloat() ?: 0f,
            cpuTemp = map["cpu_temp"].asDoubleOrNull()?.toFloat(),
            cpuCores = cores,
            loadAvg = map["load_avg"]?.toString()?.takeUnless { it == "null" || it.isBlank() },
            ramUsed = map["ram_used"].asDoubleOrNull()?.toFloat() ?: 0f,
            ramTotal = map["ram_total"].asDoubleOrNull()?.toFloat() ?: 0f,
            swapUsed = map["swap_used"].asDoubleOrNull()?.toFloat() ?: 0f,
            gpuUtil = map["gpu_util"].asDoubleOrNull()?.toFloat(),
            gpuTemp = map["gpu_temp"].asDoubleOrNull()?.toFloat(),
            vramUsed = map["vram_used"].asDoubleOrNull()?.toFloat(),
            vramTotal = map["vram_total"].asDoubleOrNull()?.toFloat(),
            diskUsed = map["disk_used"].asDoubleOrNull()?.toFloat() ?: 0f,
            netUpMbps = map["net_up_mbps"].asDoubleOrNull()?.toFloat() ?: 0f,
            netDownMbps = map["net_down_mbps"].asDoubleOrNull()?.toFloat() ?: 0f,
            uptimeSeconds = map["uptime_s"].asLongOrNull() ?: 0L
        )
    }

    fun encodeBatteryJson(b: BatteryPayload): String {
        val rem = b.timeRemainingSeconds?.toString() ?: "null"
        return """{"percent":${b.percent.coerceIn(0, 100)},"charging":${b.charging},"time_remaining_s":$rem,"profile":"${escapeJson(b.profile)}"}"""
    }

    fun decodeBatteryJson(rawJson: String): BatteryPayload? {
        val map = parseJsonObject(rawJson.trim()) ?: return null
        return BatteryPayload(
            percent = map["percent"].asIntOrNull()?.coerceIn(0, 100) ?: 0,
            charging = map["charging"] as? Boolean ?: false,
            timeRemainingSeconds = map["time_remaining_s"].asLongOrNull(),
            profile = map["profile"]?.toString()?.takeUnless { it == "null" || it.isBlank() } ?: "balanced"
        )
    }

    fun encodeMediaStateJson(m: MediaStatePayload): String {
        val art = m.artBase64Jpeg?.let { "\"${escapeJson(it)}\"" } ?: "null"
        val players = m.players.joinToString(",") { "\"${escapeJson(it)}\"" }
        return """{"title":"${escapeJson(m.title)}","artist":"${escapeJson(m.artist)}","album":"${escapeJson(m.album)}","art_base64_jpeg_or_null":$art,"position_ms":${m.positionMs.coerceAtLeast(0L)},"duration_ms":${m.durationMs.coerceAtLeast(0L)},"playing":${m.playing},"volume":${formatNum(sanitizeUnitFloat(m.volume))},"muted":${m.muted},"players":[$players],"active_player":"${escapeJson(m.activePlayer)}"}"""
    }

    fun decodeMediaStateJson(rawJson: String): MediaStatePayload? {
        val map = parseJsonObject(rawJson.trim()) ?: return null
        val artRaw = map["art_base64_jpeg_or_null"]?.toString()
            ?: map["art_base64_jpeg"]?.toString()
        val artClean = artRaw?.takeUnless { it.isBlank() || it == "null" }
        val players = (map["players"] as? List<*>)?.mapNotNull { it?.toString()?.trim() }?.filter { it.isNotEmpty() }
            ?: emptyList()
        return MediaStatePayload(
            title = map["title"]?.toString()?.takeUnless { it == "null" }.orEmpty(),
            artist = map["artist"]?.toString()?.takeUnless { it == "null" }.orEmpty(),
            album = map["album"]?.toString()?.takeUnless { it == "null" }.orEmpty(),
            artBase64Jpeg = artClean,
            positionMs = map["position_ms"].asLongOrNull() ?: 0L,
            durationMs = map["duration_ms"].asLongOrNull() ?: 0L,
            playing = map["playing"] as? Boolean ?: false,
            volume = sanitizeUnitFloat(map["volume"].asDoubleOrNull()?.toFloat() ?: 0f),
            muted = map["muted"] as? Boolean ?: false,
            players = players,
            activePlayer = map["active_player"]?.toString()?.takeUnless { it == "null" }.orEmpty()
        )
    }

    fun encodeNotificationPostJson(n: NotificationPayload): String {
        val actionsJson = n.actions.joinToString(",") { "\"${escapeJson(it)}\"" }
        val icon = n.iconBase64?.let { "\"${escapeJson(it)}\"" } ?: "null"
        return """{"id":"${escapeJson(n.id)}","app_name":"${escapeJson(n.appName)}","package":"${escapeJson(n.packageName)}","title":"${escapeJson(n.title)}","text":"${escapeJson(n.text)}","priority":${n.priority},"icon_b64":$icon,"actions":[$actionsJson],"can_reply":${n.canReply},"timestamp_ms":${n.timestampMs}}"""
    }

    fun decodeNotificationPostJson(rawJson: String): NotificationPayload? {
        val map = parseJsonObject(rawJson.trim()) ?: return null
        val actions = (map["actions"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        val iconClean = map["icon_b64"]?.toString()?.takeUnless { it.isBlank() || it == "null" }
        return NotificationPayload(
            id = map["id"]?.toString().orEmpty(),
            appName = map["app_name"]?.toString().orEmpty(),
            packageName = map["package"]?.toString().orEmpty(),
            title = map["title"]?.toString().orEmpty(),
            text = map["text"]?.toString().orEmpty(),
            priority = map["priority"].asIntOrNull() ?: 0,
            iconBase64 = iconClean,
            actions = actions,
            canReply = map["can_reply"] as? Boolean ?: false,
            timestampMs = map["timestamp_ms"].asLongOrNull() ?: 0L
        )
    }

    fun buildAbrFeedbackJson(
        targetBitrateMbps: Int,
        rttMs: Int,
        jitterMs: Int,
        droppedFrames: Int,
        fps: Int
    ): String {
        val bitrate = targetBitrateMbps.coerceIn(4, 40)
        val rtt = rttMs.coerceAtLeast(0)
        val jitter = jitterMs.coerceAtLeast(0)
        val dropped = droppedFrames.coerceAtLeast(0)
        val safeFps = fps.coerceAtLeast(0)
        return """{"protocol":"$PROTOCOL_VERSION","bitrate_mbps":$bitrate,"rtt_ms":$rtt,"jitter_ms":$jitter,"dropped_frames":$dropped,"fps":$safeFps}"""
    }

    fun parseQrPairingPayload(rawJson: String): QrPairingPayload? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || trimmed.length > 16_384) return null
        return runCatching {
            val fields = parseJsonObject(trimmed) ?: return@runCatching null
            val ip = fields["ip"]?.toString()?.trim().orEmpty()
            if (ip.isBlank() || ip.any { it.isWhitespace() || it < ' ' }) return@runCatching null
            val videoPort = fields["video_port"].asIntOrNull()?.coerceIn(1, 65535) ?: DEFAULT_VIDEO_PORT
            val ctrlPort = fields["ctrl_port"].asIntOrNull()?.coerceIn(1, 65535) ?: DEFAULT_CONTROL_PORT
            val audioPort = fields["audio_port"].asIntOrNull()?.coerceIn(1, 65535) ?: DEFAULT_AUDIO_PORT
            val pin = fields["pin"]?.toString().orEmpty().filter(Char::isDigit).take(6)
            val hostName = fields["host_name"]?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: ip
            val version = fields["version"]?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: AppVersion.APP_VERSION
            val tls = fields["tls"] as? Boolean ?: isVersionAtLeast(version, 1, 6)
            val sha256PinRaw = fields["sha256_pin"]?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                ?: fields["tls_sha256"]?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                ?: ""
            val sha256Pin = sha256PinRaw.replace(":", "").trim().lowercase()
            val deviceId = fields["device_id"]?.toString()?.trim().takeUnless { it.isNullOrBlank() || it == "null" }.orEmpty()
            QrPairingPayload(
                ip = ip,
                videoPort = videoPort,
                ctrlPort = ctrlPort,
                audioPort = audioPort,
                pin = pin,
                hostName = hostName,
                version = version,
                tls = tls,
                sha256Pin = sha256Pin,
                deviceId = deviceId
            )
        }.getOrNull()
    }

    fun sanitizeFilename(raw: String): String {
        val base = raw.replace('\\', '/').substringAfterLast('/').trim()
        val cleaned = base.replace(Regex("[^\\p{L}\\p{N}._\\- ]"), "_").trimStart('.')
        val nonEmpty = cleaned.ifBlank { "darkdesk_file_${System.currentTimeMillis()}" }
        return truncateUtf8Bytes(nonEmpty, 240)
            .ifBlank { "darkdesk_file_${System.currentTimeMillis()}" }
    }

    fun runSelfTest(): ProtocolSelfTestResult {
        val samples = listOf(
            ControlPacket.Pointer(0.42f, 0.78f, ACTION_MOVE, 1),
            ControlPacket.Stylus(0.65f, 0.25f, 0.82f, 0.31f, ACTION_MOVE),
            ControlPacket.Key(44, MOD_CTRL, true),
            ControlPacket.Clipboard("${AppVersion.DISPLAY_TITLE} ready"),
            ControlPacket.PingPong(System.nanoTime()),
            ControlPacket.StreamConfigFeedback(buildAbrFeedbackJson(16, 12, 2, 0, 60)),
            ControlPacket.FileChunk("hello.txt", 0, 1, "hi".toByteArray(StandardCharsets.UTF_8)),
            ControlPacket.SystemStats(
                SystemStatsPayload(
                    cpu = 28.5f, cpuTemp = 58.0f, cpuCores = listOf(22f, 35f),
                    ramUsed = 6.2f, ramTotal = 16.0f, swapUsed = 0.5f,
                    gpuUtil = null, gpuTemp = null, vramUsed = null, vramTotal = null,
                    diskUsed = 44.0f, netUpMbps = 1.2f, netDownMbps = 8.4f, uptimeSeconds = 93_600L
                )
            ),
            ControlPacket.Battery(BatteryPayload(82, true, 5400L, "balanced")),
            ControlPacket.MediaState(MediaStatePayload("Midnight", "Artist", "Album", null, 12000L, 180000L, true, 0.7f, false, listOf("spotify", "vlc"), "spotify")),
            ControlPacket.MediaCommand(MEDIA_CMD_VOLUME_SET, volume = 0.65f),
            ControlPacket.ActionTrigger("LOCK_SCREEN", false),
            ControlPacket.ActionResult(true, "LOCK_SCREEN", "Locked"),
            ControlPacket.Heartbeat(1_735_000_000_123L),
            ControlPacket.PowerProfileSet("performance", true),
            ControlPacket.Handshake(buildHandshakeRequestJson("123456", "dev_1", "Pixel", listOf("notifications"), true)),
            ControlPacket.NotificationPost(
                NotificationPayload("n1", "Messages", "com.android.mms", "Alex", "Hey!", 1, null, listOf("Mark Read"), true, 1_735_000_000_000L)
            ),
            ControlPacket.NotificationDismiss("n1"),
            ControlPacket.NotificationAction("n1", 0, "On my way"),
            ControlPacket.ShareContent("url", "https://example.org"),
            ControlPacket.PresenterEvent("laser", 0.5f, 0.35f),
            ControlPacket.FindPhone(true),
            ControlPacket.Ping("Ping!"),
            ControlPacket.SftpInfo(DEFAULT_SFTP_PORT, "darkdesk", "tok_abc", "/shared"),
            ControlPacket.RemoteFs("list", "/Documents", "[]"),
            ControlPacket.SmsSync("threads", "t1", "[]"),
            ControlPacket.SmsSend("+15551234567", "Hi"),
            ControlPacket.CallEvent("ringing", "+15551234567", "Alex", false),
            ControlPacket.DesktopLock("unlock", true),
            buildV21Handshake(platform = "android", sessionMode = SESSION_MODE_CONTROL_ONLY),
            ControlPacket.NotificationDeckConfigSync("""{"enabled":true,"collapsed_count":3}"""),
            ControlPacket.TelemetrySnapshotRequest,
            ControlPacket.DisplaySessionControl(DISPLAY_ACTION_START_EXTEND, 2560, 1440, 120, ""),
            ControlPacket.ScriptBundlePush(
                scripts = listOf(ScriptBundleItem("deploy.sh", "#!/usr/bin/env bash\necho ok\n", "0".repeat(64))),
                autoApproveTrusted = true
            ),
            ControlPacket.SyncAck(0x50, "rev_abc123", "ok", "synced")
        ) + ProtocolV17Ext.selfTestSamples() + ProtocolV19Ext.selfTestSamples()
        var totalBytes = 0
        for (sample in samples) {
            val encoded = encodeControlPacket(sample)
            totalBytes += encoded.size
            val decoded = decodeControlFrame(encoded)
            val matches = when {
                sample is ControlPacket.FileChunk && decoded is ControlPacket.FileChunk ->
                    sample.filename == decoded.filename &&
                        sample.chunkIndex == decoded.chunkIndex &&
                        sample.totalChunks == decoded.totalChunks &&
                        sample.data.contentEquals(decoded.data)
                else -> decoded == sample
            }
            if (!matches) {
                return ProtocolSelfTestResult(
                    passed = false,
                    packetCount = samples.size,
                    totalBytes = totalBytes,
                    detail = "Mismatch on 0x${sample.typeId.toUByte().toString(16)}"
                )
            }
        }
        return ProtocolSelfTestResult(
            passed = true,
            packetCount = samples.size,
            totalBytes = totalBytes,
            detail = "${samples.size}/${samples.size} ${AppVersion.PROTOCOL_LABEL} packet types verified ($totalBytes B)"
        )
    }

    internal fun formatNum(value: Float): String {
        if (!value.isFinite()) return "0.0"
        val rounded = kotlin.math.round(value.toDouble() * 100.0) / 100.0
        return rounded.toString()
    }

    internal fun escapeJson(raw: String): String = buildString(raw.length + 8) {
        for (c in raw) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
        }
    }

    internal fun Any?.asDoubleOrNull(): Double? = when (this) {
        is Number -> this.toDouble()
        is String -> this.toDoubleOrNull()
        else -> null
    }

    internal fun Any?.asIntOrNull(): Int? = when (this) {
        is Number -> this.toInt()
        is String -> this.toIntOrNull() ?: this.toDoubleOrNull()?.toInt()
        else -> null
    }

    internal fun Any?.asLongOrNull(): Long? = when (this) {
        is Number -> this.toLong()
        is String -> this.toLongOrNull() ?: this.toDoubleOrNull()?.toLong()
        else -> null
    }

    internal fun parseJsonObject(json: String): Map<String, Any?>? {
        val parser = MiniJsonParser(json)
        val value = parser.parseValue() ?: return null
        parser.skipWs()
        if (!parser.isDone()) return null
        @Suppress("UNCHECKED_CAST")
        return value as? Map<String, Any?>
    }

    private class MiniJsonParser(private val src: String) {
        private var pos = 0
        private var depth = 0

        fun isDone(): Boolean = pos >= src.length

        fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> if (src.startsWith("true", pos)) { pos += 4; true } else null
                'f' -> if (src.startsWith("false", pos)) { pos += 5; false } else null
                'n' -> if (src.startsWith("null", pos)) { pos += 4; null } else null
                '-', in '0'..'9' -> parseNumber()
                else -> null
            }
        }

        private fun parseObject(): Map<String, Any?>? {
            if (++depth > 16) return null
            try {
                val map = linkedMapOf<String, Any?>()
                pos++
                skipWs()
                if (pos < src.length && src[pos] == '}') {
                    pos++
                    return map
                }
                while (pos < src.length) {
                    skipWs()
                    if (pos >= src.length || src[pos] != '"') return null
                    val key = parseString() ?: return null
                    skipWs()
                    if (pos >= src.length || src[pos] != ':') return null
                    pos++
                    skipWs()
                    val isNull = src.startsWith("null", pos)
                    val value = parseValue()
                    if (value == null && !isNull) return null
                    map[key] = value
                    skipWs()
                    if (pos >= src.length) return null
                    when (src[pos]) {
                        ',' -> pos++
                        '}' -> {
                            pos++
                            return map
                        }
                        else -> return null
                    }
                }
                return null
            } finally {
                depth--
            }
        }

        private fun parseArray(): List<Any?>? {
            if (++depth > 16) return null
            try {
                val list = mutableListOf<Any?>()
                pos++
                skipWs()
                if (pos < src.length && src[pos] == ']') {
                    pos++
                    return list
                }
                while (pos < src.length) {
                    skipWs()
                    val isNull = src.startsWith("null", pos)
                    val value = parseValue()
                    if (value == null && !isNull) return null
                    list.add(value)
                    skipWs()
                    if (pos >= src.length) return null
                    when (src[pos]) {
                        ',' -> pos++
                        ']' -> {
                            pos++
                            return list
                        }
                        else -> return null
                    }
                }
                return null
            } finally {
                depth--
            }
        }

        private fun parseString(): String? {
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                if (c == '"') return sb.toString()
                if (c == '\\') {
                    if (pos >= src.length) return null
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) return null
                            val hex = src.substring(pos, pos + 4)
                            sb.append(hex.toIntOrNull(16)?.toChar() ?: return null)
                            pos += 4
                        }
                        else -> return null
                    }
                } else {
                    sb.append(c)
                }
            }
            return null
        }

        private fun parseNumber(): Number? {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDoubleOrNull() else token.toLongOrNull() ?: token.toDoubleOrNull()
        }
    }
}

@Immutable
data class SystemStatsPayload(
    val cpu: Float = 0f,
    val cpuTemp: Float? = null,
    val cpuCores: List<Float> = emptyList(),
    val loadAvg: String? = null,
    val ramUsed: Float = 0f,
    val ramTotal: Float = 0f,
    val swapUsed: Float = 0f,
    val gpuUtil: Float? = null,
    val gpuTemp: Float? = null,
    val vramUsed: Float? = null,
    val vramTotal: Float? = null,
    val diskUsed: Float = 0f,
    val netUpMbps: Float = 0f,
    val netDownMbps: Float = 0f,
    val uptimeSeconds: Long = 0L
) {
    val ramPercent: Float
        get() = if (ramTotal <= 0f) 0f else ((ramUsed / ramTotal) * 100f).coerceIn(0f, 100f)
}

@Immutable
data class BatteryPayload(
    val percent: Int = 0,
    val charging: Boolean = false,
    val timeRemainingSeconds: Long? = null,
    val profile: String = "balanced"
)

@Immutable
data class MediaStatePayload(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artBase64Jpeg: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playing: Boolean = false,
    val volume: Float = 0.5f,
    val muted: Boolean = false,
    val players: List<String> = emptyList(),
    val activePlayer: String = ""
)

@Immutable
data class NotificationPayload(
    val id: String,
    val appName: String,
    val packageName: String,
    val title: String,
    val text: String,
    val priority: Int = 0,
    val iconBase64: String? = null,
    val actions: List<String> = emptyList(),
    val canReply: Boolean = false,
    val timestampMs: Long = 0L
)

@Immutable
data class HandshakeInfo(
    val hostVersion: String,
    val protocolVersion: String,
    val capabilities: List<String> = emptyList(),
    val sha256Pin: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val enabledPlugins: List<String> = emptyList(),
    val tlsEnabled: Boolean = false,
    val platform: String = "",
    val sessionMode: String = DarkDeskProtocol.SESSION_MODE_CONTROL_ONLY
) {
    val supportsCompanion: Boolean
        get() = DarkDeskProtocol.isVersionAtLeast(protocolVersion, 1, 4) ||
            capabilities.contains("stats")

    val supportsEcosystem: Boolean
        get() = DarkDeskProtocol.isVersionAtLeast(protocolVersion, 1, 6) ||
            capabilities.contains("notifications") ||
            capabilities.contains("tls")

    val supportsV17: Boolean
        get() = DarkDeskProtocol.isVersionAtLeast(protocolVersion, 1, 7) ||
            capabilities.contains("terminal") ||
            capabilities.contains("panic_lock")

    val supportsV21: Boolean
        get() = DarkDeskProtocol.isVersionAtLeast(protocolVersion, 2, 1) ||
            capabilities.contains("control_plane")
}

@Immutable
data class ScriptBundleItem(
    val filename: String,
    val contentUtf8: String,
    val sha256: String
)

sealed class ControlPacket(val typeId: Byte) {
    data class Pointer(
        val xNorm: Float,
        val yNorm: Float,
        val action: Byte,
        val pointerId: Byte = 0
    ) : ControlPacket(DarkDeskProtocol.TYPE_POINTER)

    data class Stylus(
        val xNorm: Float,
        val yNorm: Float,
        val pressure: Float,
        val tilt: Float,
        val action: Byte
    ) : ControlPacket(DarkDeskProtocol.TYPE_STYLUS)

    data class Key(
        val keycode: Int,
        val modifiers: Byte = DarkDeskProtocol.MOD_NONE,
        val isDown: Boolean = true
    ) : ControlPacket(DarkDeskProtocol.TYPE_KEY)

    data class Clipboard(val text: String) : ControlPacket(DarkDeskProtocol.TYPE_CLIPBOARD)
    data class PingPong(val timestampNanos: Long) : ControlPacket(DarkDeskProtocol.TYPE_PING_PONG)
    data class StreamConfigFeedback(val jsonPayload: String) : ControlPacket(DarkDeskProtocol.TYPE_STREAM_CONFIG)

    data class FileChunk(
        val filename: String,
        val chunkIndex: Int,
        val totalChunks: Int,
        val data: ByteArray
    ) : ControlPacket(DarkDeskProtocol.TYPE_FILE_CHUNK) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is FileChunk) return false
            return filename == other.filename &&
                chunkIndex == other.chunkIndex &&
                totalChunks == other.totalChunks &&
                data.contentEquals(other.data)
        }

        override fun hashCode(): Int {
            var result = filename.hashCode()
            result = 31 * result + chunkIndex
            result = 31 * result + totalChunks
            result = 31 * result + data.contentHashCode()
            return result
        }
    }

    data class SystemStats(val stats: SystemStatsPayload) : ControlPacket(DarkDeskProtocol.TYPE_SYSTEM_STATS)
    data class Battery(val state: BatteryPayload) : ControlPacket(DarkDeskProtocol.TYPE_BATTERY)
    data class MediaState(val state: MediaStatePayload) : ControlPacket(DarkDeskProtocol.TYPE_MEDIA_STATE)

    data class MediaCommand(
        val cmdId: Byte,
        val volume: Float? = null,
        val positionMs: Long? = null,
        val playerName: String? = null
    ) : ControlPacket(DarkDeskProtocol.TYPE_MEDIA_COMMAND)

    data class ActionTrigger(val actionId: String, val confirmed: Boolean = false) : ControlPacket(DarkDeskProtocol.TYPE_ACTION_TRIGGER)
    data class ActionResult(val isOk: Boolean, val actionId: String, val message: String) : ControlPacket(DarkDeskProtocol.TYPE_ACTION_RESULT)
    data class Heartbeat(val timestampMs: Long) : ControlPacket(DarkDeskProtocol.TYPE_HEARTBEAT)
    data class PowerProfileSet(val profileName: String, val confirmed: Boolean = true) : ControlPacket(DarkDeskProtocol.TYPE_POWER_PROFILE_SET)
    data class Handshake(val jsonPayload: String) : ControlPacket(DarkDeskProtocol.TYPE_HANDSHAKE)

    // v1.6 Ecosystem packets (0x11–0x1D)
    data class NotificationPost(val notification: NotificationPayload) : ControlPacket(DarkDeskProtocol.TYPE_NOTIFICATION_POST)
    data class NotificationDismiss(val id: String) : ControlPacket(DarkDeskProtocol.TYPE_NOTIFICATION_DISMISS)
    data class NotificationAction(val id: String, val actionIndex: Int, val replyText: String = "") : ControlPacket(DarkDeskProtocol.TYPE_NOTIFICATION_ACTION)
    data class ShareContent(val kind: String, val content: String) : ControlPacket(DarkDeskProtocol.TYPE_SHARE_CONTENT)
    data class PresenterEvent(val cmd: String, val xNorm: Float = 0.5f, val yNorm: Float = 0.5f) : ControlPacket(DarkDeskProtocol.TYPE_PRESENTER_EVENT)
    data class FindPhone(val active: Boolean) : ControlPacket(DarkDeskProtocol.TYPE_FIND_PHONE)
    data class Ping(val message: String) : ControlPacket(DarkDeskProtocol.TYPE_PING)
    data class SftpInfo(val port: Int, val user: String, val ephemeralToken: String, val rootPath: String) : ControlPacket(DarkDeskProtocol.TYPE_SFTP_INFO)
    data class RemoteFs(val op: String, val path: String, val payload: String = "") : ControlPacket(DarkDeskProtocol.TYPE_REMOTE_FS)
    data class SmsSync(val op: String, val threadId: String = "", val itemsJson: String = "[]") : ControlPacket(DarkDeskProtocol.TYPE_SMS_SYNC)
    data class SmsSend(val address: String, val body: String) : ControlPacket(DarkDeskProtocol.TYPE_SMS_SEND)
    data class CallEvent(val state: String, val number: String = "", val name: String = "", val muteCmd: Boolean = false) : ControlPacket(DarkDeskProtocol.TYPE_CALL_EVENT)
    data class DesktopLock(val action: String, val biometricVerified: Boolean = false) : ControlPacket(DarkDeskProtocol.TYPE_DESKTOP_LOCK)

    // v1.7 Ultimate Suite packets (0x20–0x4C)
    data class WindowSelect(val windowId: String, val screenIndex: Int = 0, val pip: Boolean = false, val title: String = "") : ControlPacket(DarkDeskProtocol.TYPE_WINDOW_SELECT)
    data class HostRecord(val active: Boolean, val elapsedSeconds: Long = 0L) : ControlPacket(DarkDeskProtocol.TYPE_HOST_RECORD)
    data class HostScreenshot(val saveToHost: Boolean = true, val label: String = "") : ControlPacket(DarkDeskProtocol.TYPE_HOST_SCREENSHOT)
    data class CursorHighlight(val enabled: Boolean, val scale: Float = 1.5f, val spotlight: Boolean = true, val ripple: Boolean = true) : ControlPacket(DarkDeskProtocol.TYPE_CURSOR_HIGHLIGHT)
    data class KeyboardLayout(val layout: String, val availableJson: String = "[]") : ControlPacket(DarkDeskProtocol.TYPE_KBD_LAYOUT)
    data class TextInject(val kind: String, val text: String) : ControlPacket(DarkDeskProtocol.TYPE_TEXT_INJECT)
    data class WindowSnap(val direction: String) : ControlPacket(DarkDeskProtocol.TYPE_WINDOW_SNAP)
    data class WebcamConfig(val active: Boolean, val facing: String = "back", val width: Int = 1280, val height: Int = 720, val fps: Int = 30, val preset: String = "standard") : ControlPacket(DarkDeskProtocol.TYPE_WEBCAM_CONFIG)
    data class MicConfig(val active: Boolean, val muted: Boolean = false, val sampleRate: Int = 16000, val noiseSuppress: Boolean = true) : ControlPacket(DarkDeskProtocol.TYPE_MIC_CONFIG)
    data class CallAudioRoute(val route: String) : ControlPacket(DarkDeskProtocol.TYPE_CALL_AUDIO_ROUTE)
    data class DocumentScan(val filename: String, val mime: String = "image/png", val pages: Int = 1, val sizeBytes: Long = 0L) : ControlPacket(DarkDeskProtocol.TYPE_DOC_SCAN)
    data class OcrPush(val text: String, val pushClipboard: Boolean = true) : ControlPacket(DarkDeskProtocol.TYPE_OCR_PUSH)
    data class AmbientLux(val lux: Float, val autoBrightness: Boolean = true) : ControlPacket(DarkDeskProtocol.TYPE_AMBIENT_LUX)
    data class PtyTerminal(val op: String, val sessionId: String = "pts0", val data: String = "", val cols: Int = 80, val rows: Int = 24) : ControlPacket(DarkDeskProtocol.TYPE_PTY_TERMINAL)
    data class SshKeyAction(val op: String, val label: String = "", val publicKey: String = "") : ControlPacket(DarkDeskProtocol.TYPE_SSH_KEY)
    data class BuildAlert(val title: String, val exitCode: Int, val durationSeconds: Long = 0L, val summary: String = "") : ControlPacket(DarkDeskProtocol.TYPE_BUILD_ALERT)
    data class GitStatus(val repo: String, val branch: String, val dirty: Int = 0, val ahead: Int = 0, val behind: Int = 0) : ControlPacket(DarkDeskProtocol.TYPE_GIT_STATUS)
    data class DockerControl(val op: String, val containerId: String = "", val itemsJson: String = "[]") : ControlPacket(DarkDeskProtocol.TYPE_DOCKER_CONTROL)
    data class SystemdControl(val op: String, val unit: String = "", val userScope: Boolean = true, val itemsJson: String = "[]") : ControlPacket(DarkDeskProtocol.TYPE_SYSTEMD_CONTROL)
    data class LogStream(val op: String, val unit: String = "", val query: String = "", val line: String = "") : ControlPacket(DarkDeskProtocol.TYPE_LOG_STREAM)
    data class PortForward(val op: String, val localPort: Int, val remotePort: Int, val label: String = "") : ControlPacket(DarkDeskProtocol.TYPE_PORT_FORWARD)
    data class ProcessControl(val op: String, val pid: Int = 0, val confirmed: Boolean = false, val itemsJson: String = "[]") : ControlPacket(DarkDeskProtocol.TYPE_PROCESS_CONTROL)
    data class HealthAlert(val kind: String, val value: Float, val threshold: Float, val message: String = "") : ControlPacket(DarkDeskProtocol.TYPE_HEALTH_ALERT)
    data class HostPingGraph(val target: String, val rttMs: Float, val lossPercent: Float = 0f) : ControlPacket(DarkDeskProtocol.TYPE_HOST_PING_GRAPH)
    data class UptimeHistory(val op: String, val entriesJson: String = "[]") : ControlPacket(DarkDeskProtocol.TYPE_UPTIME_HISTORY)
    data class WeeklyReport(val extensionHours: Float, val transferredMb: Float, val commandsRun: Int, val focusMinutes: Int) : ControlPacket(DarkDeskProtocol.TYPE_WEEKLY_REPORT)
    data class HomeAssistantCmd(val entityId: String, val service: String = "toggle", val state: String = "", val isSmartPlug: Boolean = false) : ControlPacket(DarkDeskProtocol.TYPE_HOME_ASSISTANT)
    data class WolRequest(val macAddress: String, val broadcastIp: String = "255.255.255.255", val deviceName: String = "") : ControlPacket(DarkDeskProtocol.TYPE_WOL_REQUEST)
    data class CalendarAgenda(val op: String, val eventsJson: String = "[]") : ControlPacket(DarkDeskProtocol.TYPE_CALENDAR_AGENDA)
    data class ReminderPush(val id: String, val title: String, val dueEpochMs: Long) : ControlPacket(DarkDeskProtocol.TYPE_REMINDER_PUSH)
    data class FolderSync(val op: String, val relativePath: String, val hash: String = "", val modifiedMs: Long = 0L) : ControlPacket(DarkDeskProtocol.TYPE_FOLDER_SYNC)
    data class PhotoBackup(val op: String, val filename: String = "", val pendingCount: Int = 0, val enabled: Boolean = false) : ControlPacket(DarkDeskProtocol.TYPE_PHOTO_BACKUP)
    data class FileSearch(val query: String, val scope: String = "both", val resultsJson: String = "[]") : ControlPacket(DarkDeskProtocol.TYPE_FILE_SEARCH)
    data class TransferResume(val transferId: String, val filename: String, val offsetBytes: Long, val totalBytes: Long) : ControlPacket(DarkDeskProtocol.TYPE_TRANSFER_RESUME)
    data class GuestDropUrl(val active: Boolean, val url: String = "", val expiresSeconds: Int = 0) : ControlPacket(DarkDeskProtocol.TYPE_GUEST_DROP_URL)
    data class AuditLogSync(val op: String, val entriesJson: String = "[]") : ControlPacket(DarkDeskProtocol.TYPE_AUDIT_LOG)
    data class AccessProfileSync(val role: String, val deviceId: String = "", val guestMode: Boolean = false) : ControlPacket(DarkDeskProtocol.TYPE_ACCESS_PROFILE)
    data class KeyPolicy(val rotationDays: Int = 30, val requireVpn: Boolean = false, val rotateNow: Boolean = false) : ControlPacket(DarkDeskProtocol.TYPE_KEY_POLICY)
    data class PanicLock(val reason: String = "manual", val wipeTokens: Boolean = true, val muteAudio: Boolean = true, val stopStreams: Boolean = true) : ControlPacket(DarkDeskProtocol.TYPE_PANIC_LOCK)
    data class PomodoroSync(val phase: String = "focus", val running: Boolean = false, val remainingSeconds: Int = 1500, val completedCycles: Int = 0) : ControlPacket(DarkDeskProtocol.TYPE_POMODORO_SYNC)
    data class FocusMode(val enabled: Boolean, val pauseStream: Boolean = true, val enableDnd: Boolean = true) : ControlPacket(DarkDeskProtocol.TYPE_FOCUS_MODE)
    data class TaskNoteSync(val kind: String, val op: String, val payloadJson: String = "[]") : ControlPacket(DarkDeskProtocol.TYPE_TASK_NOTE_SYNC)
    data class DndSync(val enabled: Boolean, val source: String = "android") : ControlPacket(DarkDeskProtocol.TYPE_DND_SYNC)
    data class AppTimeStats(val itemsJson: String = "[]") : ControlPacket(DarkDeskProtocol.TYPE_APP_TIME_STATS)
    data class MeetingMode(val active: Boolean, val elapsedSeconds: Long = 0L, val muteMic: Boolean = true, val disableCam: Boolean = true) : ControlPacket(DarkDeskProtocol.TYPE_MEETING_MODE)

    // v1.9 Two-Way Macro Studio & Quick Settings packets (0x50–0x54)
    data class MacroCatalogSync(val revisionHash: String, val updatedAtMs: Long, val macrosJson: String) : ControlPacket(DarkDeskProtocol.TYPE_MACRO_CATALOG_SYNC)
    data class MacroUpsert(val macroId: String, val macroJson: String, val requiresHostApproval: Boolean = false, val updatedAtMs: Long = System.currentTimeMillis()) : ControlPacket(DarkDeskProtocol.TYPE_MACRO_UPSERT)
    data class MacroDelete(val macroId: String) : ControlPacket(DarkDeskProtocol.TYPE_MACRO_DELETE)
    data class MacroCommandExecute(
        val macroId: String,
        val confirmed: Boolean = false,
        val sourceSurface: String = "companion",
        val execId: String = "",
        val biometricVerified: Boolean = false,
        val requiresRoot: Boolean = false
    ) : ControlPacket(DarkDeskProtocol.TYPE_MACRO_COMMAND_EXECUTE)
    data class MacroCommandOutput(
        val macroId: String,
        val status: String,
        val exitCode: Int = 0,
        val stdoutChunk: String = "",
        val stderrChunk: String = "",
        val durationMs: Long = 0L,
        val execId: String = ""
    ) : ControlPacket(DarkDeskProtocol.TYPE_MACRO_COMMAND_OUTPUT)

    // v2.0 & v2.1 Canonical Handshake (0x00), Shade Sync (0x55–0x56), On-Demand Display, Bundle Transfer & SyncAck (0x57–0x59)
    data class CanonicalHandshake(
        val version: String = DarkDeskProtocol.PROTOCOL_VERSION,
        val protocolVersion: String = DarkDeskProtocol.PROTOCOL_VERSION,
        val platform: String = "android",
        val sessionMode: String = DarkDeskProtocol.SESSION_MODE_CONTROL_ONLY,
        val capabilities: List<String> = AppVersion.V21_CANONICAL_CAPABILITIES,
        val deviceId: String = "",
        val deviceName: String = "",
        val pin: String = "",
        val companionVersion: String = ""
    ) : ControlPacket(DarkDeskProtocol.TYPE_CANONICAL_HANDSHAKE)

    data class NotificationDeckConfigSync(val payloadJson: String) : ControlPacket(DarkDeskProtocol.TYPE_NOTIFICATION_DECK_CONFIG_SYNC)
    data object TelemetrySnapshotRequest : ControlPacket(DarkDeskProtocol.TYPE_TELEMETRY_SNAPSHOT_REQUEST)

    data class DisplaySessionControl(
        val action: String = DarkDeskProtocol.DISPLAY_ACTION_STOP,
        val width: Int = 1920,
        val height: Int = 1080,
        val fps: Int = 60,
        val windowId: String = ""
    ) : ControlPacket(DarkDeskProtocol.TYPE_DISPLAY_SESSION_CONTROL)

    data class ScriptBundlePush(
        val scripts: List<ScriptBundleItem>,
        val autoApproveTrusted: Boolean = false
    ) : ControlPacket(DarkDeskProtocol.TYPE_SCRIPT_BUNDLE_PUSH)

    data class SyncAck(
        val packetType: Int,
        val revisionHash: String = "",
        val status: String = "ok",
        val message: String = ""
    ) : ControlPacket(DarkDeskProtocol.TYPE_SYNC_ACK)

    data class CommandAbort(
        val execId: String,
        val signal: String = "SIGINT"
    ) : ControlPacket(DarkDeskProtocol.TYPE_COMMAND_ABORT)
}

/**
 * Incremental big-endian `[1-byte type][2-byte length][payload]` stream frame decoder matching Linux `ControlStreamDecoder`.
 */
class ControlStreamDecoder {
    private var buf = ByteArray(1024)
    private var readPos = 0
    private var writePos = 0

    fun reset() {
        readPos = 0
        writePos = 0
    }

    fun feed(chunk: ByteArray): List<ControlPacket> {
        if (chunk.isEmpty()) return emptyList()
        ensureCapacity(chunk.size)
        System.arraycopy(chunk, 0, buf, writePos, chunk.size)
        writePos += chunk.size

        val out = mutableListOf<ControlPacket>()
        try {
            while (writePos - readPos >= 3) {
                val typeByte = buf[readPos]
                val lenHigh = buf[readPos + 1].toInt() and 0xFF
                val lenLow = buf[readPos + 2].toInt() and 0xFF
                val payloadLen = (lenHigh shl 8) or lenLow
                if (payloadLen > DarkDeskProtocol.MAX_CONTROL_PAYLOAD_BYTES) {
                    reset()
                    throw IOException("Invalid control payload length: $payloadLen")
                }
                val totalLen = 3 + payloadLen
                if (writePos - readPos < totalLen) break
                val payload = buf.copyOfRange(readPos + 3, readPos + totalLen)
                readPos += totalLen
                out.add(DarkDeskProtocol.decodeControlPayload(typeByte, payload))
            }
        } finally {
            compactIfNeeded()
        }
        return out
    }

    private fun ensureCapacity(extra: Int) {
        if (writePos + extra <= buf.size) return
        compactIfNeeded(force = true)
        if (writePos + extra <= buf.size) return
        val required = writePos.toLong() + extra.toLong()
        if (required > DarkDeskProtocol.MAX_STREAM_DECODER_BUFFER_BYTES) {
            reset()
            throw IOException("Control stream buffer overflow ($required bytes)")
        }
        val newCap = maxOf(buf.size * 2, required.toInt())
        buf = buf.copyOf(newCap)
    }

    private fun compactIfNeeded(force: Boolean = false) {
        if (readPos == 0) return
        if (readPos == writePos) {
            readPos = 0
            writePos = 0
        } else if (force || readPos > 4096) {
            val remaining = writePos - readPos
            System.arraycopy(buf, readPos, buf, 0, remaining)
            readPos = 0
            writePos = remaining
        }
    }
}

@Immutable
data class QrPairingPayload(
    val ip: String,
    val videoPort: Int = DarkDeskProtocol.DEFAULT_VIDEO_PORT,
    val ctrlPort: Int = DarkDeskProtocol.DEFAULT_CONTROL_PORT,
    val audioPort: Int = DarkDeskProtocol.DEFAULT_AUDIO_PORT,
    val pin: String = "",
    val hostName: String = ip,
    val version: String = AppVersion.APP_VERSION,
    val tls: Boolean = true,
    val sha256Pin: String = "",
    val deviceId: String = ""
)

data class ProtocolSelfTestResult(
    val passed: Boolean,
    val packetCount: Int,
    val totalBytes: Int,
    val detail: String
)

enum class ConnectionMode(val label: String) {
    WIFI("Wi-Fi"),
    USB("USB"),
    TLS("TLS"),
    LOCAL_TEST("Local Test")
}

@Immutable
data class DiscoveredHost(
    val id: String,
    val name: String,
    val ipAddress: String,
    val videoPort: Int = DarkDeskProtocol.DEFAULT_VIDEO_PORT,
    val controlPort: Int = DarkDeskProtocol.DEFAULT_CONTROL_PORT,
    val audioPort: Int = DarkDeskProtocol.DEFAULT_AUDIO_PORT,
    val resolution: String = "1920x1080",
    val distroHint: String = "Linux",
    val connectionMode: ConnectionMode = ConnectionMode.WIFI,
    val pinRequired: Boolean = false,
    val latencyMs: Int? = null,
    val hostVersion: String = AppVersion.APP_VERSION,
    val tlsSupported: Boolean = true,
    val sha256Pin: String = "",
    val deviceId: String = ""
)

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Discovering : ConnectionState
    data class Connecting(val target: DiscoveredHost) : ConnectionState
    data class Reconnecting(val target: DiscoveredHost, val secondsLeft: Int) : ConnectionState
    data class Connected(val host: DiscoveredHost, val isTlsActive: Boolean = false) : ConnectionState
    data object LocalTestMode : ConnectionState
    data class Error(val message: String, val lastHost: DiscoveredHost? = null) : ConnectionState
}

@Immutable
data class TelemetrySnapshot(
    val fps: Int = 0,
    val bitrateMbps: Float = 0f,
    val latencyMs: Int = 0,
    val jitterMs: Int = 0,
    val droppedFrames: Int = 0,
    val connectionMode: ConnectionMode = ConnectionMode.WIFI,
    val codec: String = "H.264",
    val resolution: String = "—",
    val adaptiveTargetMbps: Int = 16
)

enum class SyncRevisionDecision {
    APPLY,
    SKIP_ECHO_SAME_REVISION,
    SKIP_STALE_TIMESTAMP,
    SKIP_TIE_BREAK_LOCAL
}

/**
 * Deterministic `0x59` SyncAck and monotonic `updated_at_ms` conflict resolver preventing infinite
 * `0x50` (Macro Catalog) and `0x55` (Notification Shade Deck) echo loops between Android and Linux Host.
 */
object SyncLoopGuard {
    fun computeRevisionHash(canonicalJson: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonicalJson.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun evaluateRemoteSync(
        localRevisionHash: String,
        localUpdatedAtMs: Long,
        remoteRevisionHash: String,
        remoteUpdatedAtMs: Long,
        lastAckedRevisionHash: String? = null
    ): SyncRevisionDecision {
        val normLocal = localRevisionHash.trim().lowercase()
        val normRemote = remoteRevisionHash.trim().lowercase()
        val normAcked = lastAckedRevisionHash?.trim()?.lowercase()
        if (normRemote.isNotEmpty() && (normRemote == normLocal || normRemote == normAcked)) {
            return SyncRevisionDecision.SKIP_ECHO_SAME_REVISION
        }
        if (remoteUpdatedAtMs < localUpdatedAtMs) {
            return SyncRevisionDecision.SKIP_STALE_TIMESTAMP
        }
        if (remoteUpdatedAtMs == localUpdatedAtMs && normLocal.isNotEmpty() && normRemote <= normLocal) {
            return SyncRevisionDecision.SKIP_TIE_BREAK_LOCAL
        }
        return SyncRevisionDecision.APPLY
    }

    fun buildSyncAck(
        packetType: Byte,
        revisionHash: String,
        ok: Boolean = true,
        message: String = if (ok) "synced" else "rejected"
    ): ControlPacket.SyncAck = ControlPacket.SyncAck(
        packetType = packetType.toInt() and 0xFF,
        revisionHash = revisionHash.trim().lowercase(),
        status = if (ok) "ok" else "error",
        message = message
    )
}

/**
 * Per-session stateful echo-suppression and `0x59` SyncAck ledger for bidirectional state channels.
 */
class SyncAckTracker {
    private data class TrackedState(
        var lastSentHash: String = "",
        var lastSentAtMs: Long = 0L,
        var lastAckedHash: String = "",
        var lastAppliedRemoteHash: String = "",
        var highestUpdatedAtMs: Long = 0L
    )

    private val lock = Any()
    private val byType = mutableMapOf<Int, TrackedState>()

    private fun stateFor(typeInt: Int): TrackedState = byType.getOrPut(typeInt) { TrackedState() }

    fun shouldSend(
        packetType: Byte,
        revisionHash: String,
        nowMs: Long = System.currentTimeMillis(),
        minCooldownMs: Long = 250L
    ): Boolean = synchronized(lock) {
        val hash = revisionHash.trim().lowercase()
        if (hash.isEmpty()) return true
        val st = stateFor(packetType.toInt() and 0xFF)
        if (hash == st.lastAckedHash || hash == st.lastAppliedRemoteHash) return false
        if (hash == st.lastSentHash && (nowMs - st.lastSentAtMs) < minCooldownMs) return false
        true
    }

    fun markSent(
        packetType: Byte,
        revisionHash: String,
        updatedAtMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ) = synchronized(lock) {
        val st = stateFor(packetType.toInt() and 0xFF)
        st.lastSentHash = revisionHash.trim().lowercase()
        st.lastSentAtMs = nowMs
        if (updatedAtMs > st.highestUpdatedAtMs) st.highestUpdatedAtMs = updatedAtMs
    }

    fun evaluateIncoming(
        packetType: Byte,
        localRevisionHash: String,
        localUpdatedAtMs: Long,
        remoteRevisionHash: String,
        remoteUpdatedAtMs: Long
    ): SyncRevisionDecision = synchronized(lock) {
        val typeInt = packetType.toInt() and 0xFF
        val st = stateFor(typeInt)
        val effectiveTs = maxOf(localUpdatedAtMs, st.highestUpdatedAtMs)
        val decision = SyncLoopGuard.evaluateRemoteSync(
            localRevisionHash = localRevisionHash.ifBlank { st.lastSentHash },
            localUpdatedAtMs = effectiveTs,
            remoteRevisionHash = remoteRevisionHash,
            remoteUpdatedAtMs = remoteUpdatedAtMs,
            lastAckedRevisionHash = st.lastAckedHash
        )
        if (decision == SyncRevisionDecision.APPLY) {
            st.lastAppliedRemoteHash = remoteRevisionHash.trim().lowercase()
            if (remoteUpdatedAtMs > st.highestUpdatedAtMs) st.highestUpdatedAtMs = remoteUpdatedAtMs
        }
        decision
    }

    fun onReceiveAck(ack: ControlPacket.SyncAck): Boolean = synchronized(lock) {
        if (!ack.status.equals("ok", ignoreCase = true)) return false
        val st = stateFor(ack.packetType and 0xFF)
        val normHash = ack.revisionHash.trim().lowercase()
        if (normHash.isEmpty()) return false
        st.lastAckedHash = normHash
        true
    }

    fun lastAckedRevision(packetType: Byte): String = synchronized(lock) {
        byType[packetType.toInt() and 0xFF]?.lastAckedHash.orEmpty()
    }

    fun reset() = synchronized(lock) {
        byType.clear()
    }
}
