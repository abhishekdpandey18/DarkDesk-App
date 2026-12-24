package com.example.network

import java.nio.charset.StandardCharsets

/**
 * Protocol v1.9 extension codec covering two-way macro sync & live execution output (`0x50`–`0x54`).
 * Pure Kotlin (no `org.json` dependency) so framing tests run directly on the JVM.
 */
internal object ProtocolV19Ext {
    val VALID_SURFACES = setOf("qs_tile", "companion", "edge_bar", "widget", "wear", "macro_studio", "overlay_deck", "command_deck", "command_deck_quick_run", "history_tab")
    val VALID_OUTPUT_STATUSES = setOf("running", "done", "error", "pending_approval", "aborted")

    private val SAFE_MACRO_ID_REGEX = Regex("^[A-Za-z0-9_.:-]{1,96}$")

    fun isValidMacroId(id: String): Boolean = SAFE_MACRO_ID_REGEX.matches(id.trim())

    fun encode(packet: ControlPacket): ByteArray? = with(DarkDeskProtocol) {
        when (packet) {
            is ControlPacket.MacroCatalogSync -> {
                val json = """{"revision_hash":"${escapeJson(packet.revisionHash)}","updated_at_ms":${packet.updatedAtMs.coerceAtLeast(0L)},"macros_json":"${escapeJson(packet.macrosJson)}"}"""
                encodeUtf8Bounded(json, "MacroCatalogSync")
            }
            is ControlPacket.MacroUpsert -> {
                require(isValidMacroId(packet.macroId)) { "Invalid macro ID: ${packet.macroId}" }
                val json = """{"macro_id":"${escapeJson(packet.macroId.trim())}","macro_json":"${escapeJson(packet.macroJson)}","requires_host_approval":${packet.requiresHostApproval},"updated_at_ms":${packet.updatedAtMs.coerceAtLeast(0L)}}"""
                encodeUtf8Bounded(json, "MacroUpsert")
            }
            is ControlPacket.MacroDelete -> {
                require(isValidMacroId(packet.macroId)) { "Invalid macro ID: ${packet.macroId}" }
                encodeUtf8Bounded(packet.macroId.trim(), "MacroDelete")
            }
            is ControlPacket.MacroCommandExecute -> {
                require(isValidMacroId(packet.macroId)) { "Invalid macro ID: ${packet.macroId}" }
                val surface = packet.sourceSurface.lowercase().takeIf { it in VALID_SURFACES } ?: "companion"
                val extra = buildString {
                    if (packet.execId.isNotBlank()) append(""","exec_id":"${escapeJson(packet.execId.trim())}"""")
                    if (packet.biometricVerified) append(""","biometric_verified":true""")
                    if (packet.requiresRoot) append(""","requires_root":true""")
                }
                val json = """{"macro_id":"${escapeJson(packet.macroId.trim())}","confirmed":${packet.confirmed},"source_surface":"$surface"$extra}"""
                encodeUtf8Bounded(json, "MacroCommandExecute")
            }
            is ControlPacket.MacroCommandOutput -> {
                require(isValidMacroId(packet.macroId)) { "Invalid macro ID: ${packet.macroId}" }
                val status = packet.status.lowercase().takeIf { it in VALID_OUTPUT_STATUSES } ?: "done"
                val execField = if (packet.execId.isNotBlank()) ""","exec_id":"${escapeJson(packet.execId.trim())}"""" else ""
                val json = """{"macro_id":"${escapeJson(packet.macroId.trim())}","status":"$status","exit_code":${packet.exitCode},"stdout_chunk":"${escapeJson(packet.stdoutChunk)}","stderr_chunk":"${escapeJson(packet.stderrChunk)}","duration_ms":${packet.durationMs.coerceAtLeast(0L)}$execField}"""
                encodeUtf8Bounded(json, "MacroCommandOutput")
            }
            else -> null
        }
    }

    fun decode(type: Byte, payload: ByteArray): ControlPacket? = with(DarkDeskProtocol) {
        val text = String(payload, StandardCharsets.UTF_8)
        when (type) {
            TYPE_MACRO_CATALOG_SYNC -> {
                val map = parseJsonObject(text)
                    ?: throw IllegalArgumentException("Invalid MacroCatalogSync JSON")
                ControlPacket.MacroCatalogSync(
                    revisionHash = map["revision_hash"]?.toString().orEmpty(),
                    updatedAtMs = (map["updated_at_ms"] as? Number)?.toLong() ?: 0L,
                    macrosJson = map["macros_json"]?.toString().orEmpty().ifBlank { "[]" }
                )
            }
            TYPE_MACRO_UPSERT -> {
                val map = parseJsonObject(text)
                    ?: throw IllegalArgumentException("Invalid MacroUpsert JSON")
                ControlPacket.MacroUpsert(
                    macroId = map["macro_id"]?.toString().orEmpty(),
                    macroJson = map["macro_json"]?.toString().orEmpty().ifBlank { "{}" },
                    requiresHostApproval = map["requires_host_approval"] as? Boolean ?: false,
                    updatedAtMs = (map["updated_at_ms"] as? Number)?.toLong() ?: 0L
                )
            }
            TYPE_MACRO_DELETE -> {
                val id = text.trim()
                require(isValidMacroId(id)) { "Invalid MacroDelete ID: $id" }
                ControlPacket.MacroDelete(macroId = id)
            }
            TYPE_MACRO_COMMAND_EXECUTE -> {
                val map = parseJsonObject(text)
                    ?: throw IllegalArgumentException("Invalid MacroCommandExecute JSON")
                ControlPacket.MacroCommandExecute(
                    macroId = map["macro_id"]?.toString().orEmpty(),
                    confirmed = map["confirmed"] as? Boolean ?: false,
                    sourceSurface = map["source_surface"]?.toString().orEmpty().ifBlank { "companion" },
                    execId = map["exec_id"]?.toString().orEmpty(),
                    biometricVerified = map["biometric_verified"] as? Boolean ?: false,
                    requiresRoot = map["requires_root"] as? Boolean ?: false
                )
            }
            TYPE_MACRO_COMMAND_OUTPUT -> {
                val map = parseJsonObject(text)
                    ?: throw IllegalArgumentException("Invalid MacroCommandOutput JSON")
                ControlPacket.MacroCommandOutput(
                    macroId = map["macro_id"]?.toString().orEmpty(),
                    status = map["status"]?.toString().orEmpty().ifBlank { "done" },
                    exitCode = (map["exit_code"] as? Number)?.toInt() ?: 0,
                    stdoutChunk = map["stdout_chunk"]?.toString().orEmpty(),
                    stderrChunk = map["stderr_chunk"]?.toString().orEmpty(),
                    durationMs = (map["duration_ms"] as? Number)?.toLong() ?: 0L,
                    execId = map["exec_id"]?.toString().orEmpty()
                )
            }
            else -> null
        }
    }

    fun selfTestSamples(): List<ControlPacket> = listOf(
        ControlPacket.MacroCatalogSync("abc123", 1_700_000_000_000L, "[]"),
        ControlPacket.MacroUpsert("macro_deploy", """{"label":"Deploy"}""", true, 1_700_000_000_123L),
        ControlPacket.MacroDelete("macro_old"),
        ControlPacket.MacroCommandExecute("macro_deploy", true, "qs_tile"),
        ControlPacket.MacroCommandOutput("macro_deploy", "done", 0, "ok\n", "", 140L)
    )
}
