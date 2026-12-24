package com.example.core.protocol

import com.example.network.DarkDeskProtocol
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets

/**
 * Dual-wire mode automatically detected from the very first byte of an incoming stream.
 */
enum class WireMode {
    BINARY,
    JSON_NETWORK_PACKET
}

/**
 * Unified frame representation bridging canonical binary `[opcode][len][payload]` frames
 * and KDE Connect–style newline-delimited JSON `NetworkPacket` envelopes.
 */
sealed class DualWireFrame(val wireMode: WireMode) {

    data class Binary(
        val opcode: Byte,
        val payload: ByteArray
    ) : DualWireFrame(WireMode.BINARY) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Binary) return false
            return opcode == other.opcode && payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int = 31 * opcode.hashCode() + payload.contentHashCode()
    }

    data class JsonNetworkPacket(
        val id: Long,
        val type: String,
        val bodyJson: String,
        val payloadSize: Long = 0L,
        val payloadTransferInfo: PayloadTransferInfo? = null
    ) : DualWireFrame(WireMode.JSON_NETWORK_PACKET) {
        fun hasOutOfBandPayload(): Boolean = payloadSize > 0L && payloadTransferInfo != null
    }
}

/**
 * Dual-wire frame codec matching `crates/darkdesk-protocol/src/frame.rs` byte-for-byte.
 *
 * First-byte detection rule:
 * - `'{'` (`0x7B`): newline-delimited JSON `NetworkPacket` (`64 KB` max line cap).
 * - Anything else: canonical binary `[1-byte opcode][2-byte big-endian length][payload]`
 *   with `16 MB` max-frame safety ceiling and `readFully` semantics.
 */
object DualWireFrameCodec {

    const val JSON_OPEN_BRACE: Byte = 0x7B // '{'
    const val MAX_JSON_LINE_BYTES: Int = 64 * 1024
    const val MAX_BINARY_FRAME_BYTES: Int = DarkDeskProtocol.MAX_FRAME_CAP_BYTES

    /**
     * Encodes a binary control frame as `[1-byte opcode][2-byte big-endian length][payload]`.
     */
    fun encodeBinary(opcode: Byte, payload: ByteArray): ByteArray {
        require(payload.size <= 0xFFFF) { "Binary control payload exceeds 65535 bytes: ${payload.size}" }
        val out = ByteArray(3 + payload.size)
        out[0] = opcode
        out[1] = ((payload.size ushr 8) and 0xFF).toByte()
        out[2] = (payload.size and 0xFF).toByte()
        System.arraycopy(payload, 0, out, 3, payload.size)
        return out
    }

    /**
     * Encodes a KDE Connect–style newline-delimited JSON `NetworkPacket`.
     */
    fun encodeJsonNetworkPacket(packet: DualWireFrame.JsonNetworkPacket): ByteArray {
        val json = buildString {
            append("""{"id":${packet.id},"type":"${DarkDeskProtocol.escapeJson(packet.type)}","body":${packet.bodyJson.ifBlank { "{}" }}""")
            if (packet.payloadSize > 0L && packet.payloadTransferInfo != null) {
                val info = packet.payloadTransferInfo
                append(""","payloadSize":${packet.payloadSize}""")
                append(""","payloadTransferInfo":{"port":${info.port},"token":"${DarkDeskProtocol.escapeJson(info.token)}","sha256":"${DarkDeskProtocol.escapeJson(info.sha256)}","resumeOffset":${info.resumeOffset}}""")
            }
            append("}\n")
        }
        val bytes = json.toByteArray(StandardCharsets.UTF_8)
        require(bytes.size <= MAX_JSON_LINE_BYTES) {
            "JSON NetworkPacket exceeds ${MAX_JSON_LINE_BYTES}B control-line cap (${bytes.size}B)"
        }
        return bytes
    }

    /**
     * Detects wire format from the first byte and reads one complete [DualWireFrame].
     * Returns `null` cleanly on EOF before any byte of the next frame is read.
     */
    fun readFrame(input: InputStream): DualWireFrame? {
        val first = input.read()
        if (first < 0) return null
        val firstByte = first.toByte()
        return if (firstByte == JSON_OPEN_BRACE) {
            readJsonNetworkPacket(firstByte, input)
        } else {
            readBinaryFrame(firstByte, input)
        }
    }

    private fun readBinaryFrame(opcode: Byte, input: InputStream): DualWireFrame.Binary {
        val dataIn = DataInputStream(input)
        val lenHi = input.read()
        val lenLo = input.read()
        if (lenHi < 0 || lenLo < 0) {
            throw EOFException("Truncated binary frame length header for opcode 0x${opcode.toUByte().toString(16)}")
        }
        val length = ((lenHi and 0xFF) shl 8) or (lenLo and 0xFF)
        if (length > MAX_BINARY_FRAME_BYTES) {
            throw IOException("Binary frame length $length exceeds $MAX_BINARY_FRAME_BYTES cap")
        }
        val payload = ByteArray(length)
        dataIn.readFully(payload)
        return DualWireFrame.Binary(opcode = opcode, payload = payload)
    }

    private fun readJsonNetworkPacket(firstByte: Byte, input: InputStream): DualWireFrame.JsonNetworkPacket {
        val buf = ByteArrayOutputStream(256)
        buf.write(firstByte.toInt())
        while (true) {
            val next = input.read()
            if (next < 0) {
                throw EOFException("Unterminated JSON NetworkPacket (missing newline)")
            }
            if (next == '\n'.code) break
            if (buf.size() >= MAX_JSON_LINE_BYTES) {
                throw IOException("JSON NetworkPacket exceeded ${MAX_JSON_LINE_BYTES}B line guard")
            }
            buf.write(next)
        }
        val raw = buf.toString(StandardCharsets.UTF_8.name()).trim()
        return parseJsonNetworkPacket(raw)
    }

    @Suppress("UNCHECKED_CAST")
    fun parseJsonNetworkPacket(rawJson: String): DualWireFrame.JsonNetworkPacket {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw IllegalArgumentException("Malformed JSON NetworkPacket envelope")
        }
        val map = DarkDeskProtocol.parseJsonObject(trimmed)
            ?: throw IllegalArgumentException("Invalid JSON NetworkPacket object")
        val id = (map["id"] as? Number)?.toLong() ?: System.currentTimeMillis()
        val type = map["type"]?.toString()?.trim().orEmpty()
        if (type.isEmpty()) {
            throw IllegalArgumentException("JSON NetworkPacket missing required 'type' field")
        }
        val bodyJson = extractRawBodyObject(trimmed) ?: "{}"
        val payloadSize = (map["payloadSize"] as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
        val transferMap = map["payloadTransferInfo"] as? Map<String, Any?>
        val transferInfo = if (payloadSize > 0L && transferMap != null) {
            val port = (transferMap["port"] as? Number)?.toInt() ?: 0
            val token = transferMap["token"]?.toString().orEmpty()
            val sha256 = transferMap["sha256"]?.toString().orEmpty()
            val resumeOffset = (transferMap["resumeOffset"] as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
            PayloadTransferInfo(port = port, token = token, sha256 = sha256, resumeOffset = resumeOffset)
        } else {
            null
        }
        return DualWireFrame.JsonNetworkPacket(
            id = id,
            type = type,
            bodyJson = bodyJson,
            payloadSize = payloadSize,
            payloadTransferInfo = transferInfo
        )
    }

    /**
     * Extracts the raw JSON substring for the top-level `"body": { ... }` object preserving nested JSON.
     */
    private fun extractRawBodyObject(raw: String): String? {
        val keyIdx = raw.indexOf("\"body\"")
        if (keyIdx < 0) return null
        val colonIdx = raw.indexOf(':', keyIdx + 6)
        if (colonIdx < 0) return null
        var start = colonIdx + 1
        while (start < raw.length && raw[start].isWhitespace()) start++
        if (start >= raw.length || raw[start] != '{') return null
        var depth = 0
        var inStr = false
        var escape = false
        for (i in start until raw.length) {
            val c = raw[i]
            when {
                escape -> escape = false
                c == '\\' && inStr -> escape = true
                c == '"' -> inStr = !inStr
                !inStr && c == '{' -> depth++
                !inStr && c == '}' -> {
                    depth--
                    if (depth == 0) return raw.substring(start, i + 1)
                }
            }
        }
        return null
    }
}
