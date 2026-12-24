package com.example.data

import androidx.compose.runtime.Immutable
import com.example.network.DarkDeskProtocol
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

enum class MacroActionType(val id: String, val badgeLabel: String, val displayLabel: String) {
    KEY_CHORD("key_chord", "KEY", "Key Chord"),
    HOST_COMMAND("host_command", "CMD", "Host Command");

    companion object {
        fun fromId(id: String?): MacroActionType =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: KEY_CHORD
    }
}

enum class MacroOutputMode(val id: String, val label: String) {
    SILENT("silent", "Silent"),
    TOAST_EXIT("toast_exit", "Toast Exit"),
    LIVE_SHEET("live_sheet", "Live Sheet");

    companion object {
        fun fromId(id: String?): MacroOutputMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: TOAST_EXIT
    }
}

enum class MacroCardSpan(val id: String, val label: String, val colSpan: Int, val rowSpan: Int) {
    ONE_BY_ONE("1x1", "1×1", 1, 1),
    TWO_BY_ONE("2x1", "2×1", 2, 1),
    TWO_BY_TWO("2x2", "2×2", 2, 2);

    companion object {
        fun fromId(id: String?): MacroCardSpan =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: ONE_BY_ONE
    }
}

enum class MacroRunPhase {
    IDLE,
    RUNNING,
    SUCCESS,
    ERROR,
    PENDING_APPROVAL
}

@Immutable
data class MacroExecutionState(
    val macroId: String,
    val phase: MacroRunPhase = MacroRunPhase.IDLE,
    val exitCode: Int? = null,
    val stdout: String = "",
    val stderr: String = "",
    val durationMs: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val summaryText: String
        get() = when (phase) {
            MacroRunPhase.IDLE -> ""
            MacroRunPhase.RUNNING -> "Running..."
            MacroRunPhase.SUCCESS -> "Exit ${exitCode ?: 0} · ${durationMs}ms"
            MacroRunPhase.ERROR -> "Exit ${exitCode ?: 1} · ${durationMs}ms"
            MacroRunPhase.PENDING_APPROVAL -> "Pending Approval"
        }
}

@Immutable
data class UnifiedMacro(
    val id: String = "mac_${UUID.randomUUID().toString().take(8)}",
    val label: String,
    val type: MacroActionType = MacroActionType.KEY_CHORD,
    val iconKey: String = "bolt",
    val monogram: String = "",
    val colorHex: String = "#00E5FF",
    // Key chord payload
    val keycode: Int = LinuxKeyCodes.KEY_SPACE,
    val modifiers: Byte = DarkDeskProtocol.MOD_NONE,
    val keyChord: String = "SPACE",
    val stepDelayMs: Int = 0,
    // Host command/script payload
    val command: String = "",
    val scriptPath: String = "",
    val cwd: String = "",
    val timeoutSeconds: Int = 30,
    val requireConfirm: Boolean = false,
    val outputMode: MacroOutputMode = MacroOutputMode.TOAST_EXIT,
    // Multi-surface placement
    val showInCompanion: Boolean = true,
    val showInEdgeBar: Boolean = true,
    val showInWidget: Boolean = false,
    val qsSlot: Int = 0, // 0 = unassigned, 1..4 = Quick Settings tile slot
    // v2.3.1 Command Deck customization
    val category: String = "System",
    val span: MacroCardSpan = MacroCardSpan.ONE_BY_ONE,
    val badgeOverride: String = "",
    val emoji: String = "",
    val borderGlow: Boolean = false,
    val hapticStrength: Int = 1, // 0 = Off, 1 = Soft, 2 = Strong
    // Sync metadata
    val order: Int = 0,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val pendingHostApproval: Boolean = false,
    // v2.7 Biometric elevation gate
    val requiresRoot: Boolean = false
) {
    val displayBadge: String
        get() = badgeOverride.trim().uppercase().ifBlank {
            when {
                type == MacroActionType.KEY_CHORD -> "KEY"
                scriptPath.isNotBlank() -> "SH"
                else -> "CMD"
            }
        }.take(4)

    val detailSubtitle: String
        get() = when (type) {
            MacroActionType.KEY_CHORD -> keyChord.ifBlank { "KEY" }
            MacroActionType.HOST_COMMAND -> command.ifBlank { scriptPath }.ifBlank { "Script" }
        }

    fun toLegacyShortcut(): MacroShortcut = MacroShortcut(
        id = id,
        label = label,
        iconKey = iconKey,
        keycode = keycode,
        modifiers = modifiers,
        comboDisplay = keyChord,
        colorHex = colorHex
    )
}

@Immutable
data class MacroSyncQueueEntry(
    val op: String, // "UPSERT" or "DELETE"
    val macroId: String,
    val macroJson: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
)

object UnifiedMacroPresets {
    val curatedIcons: List<String> = listOf(
        "terminal", "code", "git", "docker", "power", "media",
        "desktop", "lock", "folder", "rocket", "flame", "shield",
        "undo", "copy", "paste", "screenshot", "mute", "bolt"
    )

    val defaultCategories: List<String> = listOf(
        "All", "Scripts", "System", "DevOps", "Media"
    )

    val oneUiSwatches: List<Pair<String, String>> = listOf(
        "Cyan" to "#00E5FF",
        "Blue" to "#3E91FF",
        "Indigo" to "#6366F1",
        "Purple" to "#B388FF",
        "Pink" to "#FF4081",
        "Coral" to "#FF5252",
        "Orange" to "#FF8A3D",
        "Amber" to "#FFB300",
        "Lime" to "#AEEA00",
        "Green" to "#00E676",
        "Teal" to "#1DE9B6",
        "Slate" to "#9A9AA2"
    )

    fun defaultCatalog(): List<UnifiedMacro> = listOf(
        UnifiedMacro(
            id = "macro_term",
            label = "Terminal",
            type = MacroActionType.KEY_CHORD,
            iconKey = "terminal",
            colorHex = "#00E5FF",
            keycode = LinuxKeyCodes.KEY_T,
            modifiers = (DarkDeskProtocol.MOD_CTRL.toInt() or DarkDeskProtocol.MOD_ALT.toInt()).toByte(),
            keyChord = "CTRL+ALT+T",
            showInCompanion = true,
            showInEdgeBar = true,
            showInWidget = true,
            qsSlot = 1,
            category = "System",
            order = 0
        ),
        UnifiedMacro(
            id = "macro_lock",
            label = "Lock PC",
            type = MacroActionType.KEY_CHORD,
            iconKey = "lock",
            colorHex = "#FF5252",
            keycode = LinuxKeyCodes.KEY_L,
            modifiers = DarkDeskProtocol.MOD_SUPER,
            keyChord = "SUPER+L",
            requireConfirm = false,
            showInCompanion = true,
            showInEdgeBar = true,
            showInWidget = true,
            qsSlot = 2,
            category = "System",
            borderGlow = true,
            order = 1
        ),
        UnifiedMacro(
            id = "macro_git_status",
            label = "Git Status",
            type = MacroActionType.HOST_COMMAND,
            iconKey = "git",
            colorHex = "#00E676",
            command = "git status -sb",
            timeoutSeconds = 15,
            outputMode = MacroOutputMode.LIVE_SHEET,
            showInCompanion = true,
            showInEdgeBar = false,
            showInWidget = false,
            qsSlot = 3,
            category = "DevOps",
            order = 2
        ),
        UnifiedMacro(
            id = "macro_docker_ps",
            label = "Containers",
            type = MacroActionType.HOST_COMMAND,
            iconKey = "docker",
            colorHex = "#3E91FF",
            command = "docker ps --format '{{.Names}}: {{.Status}}'",
            timeoutSeconds = 20,
            outputMode = MacroOutputMode.LIVE_SHEET,
            showInCompanion = true,
            showInEdgeBar = false,
            showInWidget = false,
            qsSlot = 4,
            category = "DevOps",
            span = MacroCardSpan.TWO_BY_ONE,
            order = 3
        ),
        UnifiedMacro(
            id = "macro_undo",
            label = "Undo",
            type = MacroActionType.KEY_CHORD,
            iconKey = "undo",
            colorHex = "#B388FF",
            keycode = LinuxKeyCodes.KEY_Z,
            modifiers = DarkDeskProtocol.MOD_CTRL,
            keyChord = "CTRL+Z",
            showInCompanion = true,
            showInEdgeBar = true,
            category = "Scripts",
            order = 4
        ),
        UnifiedMacro(
            id = "macro_mute",
            label = "Mute Audio",
            type = MacroActionType.KEY_CHORD,
            iconKey = "mute",
            colorHex = "#FFB300",
            keycode = LinuxKeyCodes.KEY_MUTE,
            modifiers = DarkDeskProtocol.MOD_NONE,
            keyChord = "MUTE",
            showInCompanion = true,
            showInEdgeBar = true,
            showInWidget = true,
            category = "Media",
            order = 5
        )
    )
}

object UnifiedMacroSerializer {

    fun encodeOne(m: UnifiedMacro): String = toJsonObject(m).toString()

    fun decodeOne(raw: String?): UnifiedMacro? = runCatching {
        if (raw.isNullOrBlank()) return null
        fromJsonObject(JSONObject(raw), 0)
    }.getOrNull()

    fun encodeList(items: List<UnifiedMacro>): String = JSONArray().apply {
        items.sortedBy { it.order }.forEach { put(toJsonObject(it)) }
    }.toString()

    fun decodeList(raw: String?, fallbackToDefaults: Boolean = true): List<UnifiedMacro> = runCatching {
        if (raw.isNullOrBlank()) {
            return if (fallbackToDefaults) UnifiedMacroPresets.defaultCatalog() else emptyList()
        }
        val arr = JSONArray(raw)
        val out = List(arr.length()) { idx -> fromJsonObject(arr.getJSONObject(idx), idx) }
            .sortedBy { it.order }
        if (out.isEmpty() && fallbackToDefaults) UnifiedMacroPresets.defaultCatalog() else out
    }.getOrDefault(if (fallbackToDefaults) UnifiedMacroPresets.defaultCatalog() else emptyList())

    fun encodeQueue(items: List<MacroSyncQueueEntry>): String = JSONArray().apply {
        items.forEach { q ->
            put(
                JSONObject()
                    .put("op", q.op)
                    .put("macro_id", q.macroId)
                    .put("macro_json", q.macroJson)
                    .put("updated_at_ms", q.updatedAtMs)
            )
        }
    }.toString()

    fun decodeQueue(raw: String?): List<MacroSyncQueueEntry> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            MacroSyncQueueEntry(
                op = o.optString("op", "UPSERT"),
                macroId = o.optString("macro_id", ""),
                macroJson = o.optString("macro_json", ""),
                updatedAtMs = o.optLong("updated_at_ms", 0L)
            )
        }.filter { it.macroId.isNotBlank() }
    }.getOrDefault(emptyList())

    /**
     * Computes a deterministic SHA-256 revision hash over canonicalized macro catalog contents.
     */
    fun computeRevisionHash(items: List<UnifiedMacro>): String {
        val canonical = items.sortedBy { it.id }.joinToString("|") { m ->
            "${m.id}:${m.label}:${m.type.id}:${m.keyChord}:${m.command}:${m.scriptPath}:${m.updatedAtMs}:${m.qsSlot}:${m.order}"
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    private fun toJsonObject(m: UnifiedMacro): JSONObject = JSONObject()
        .put("id", m.id)
        .put("label", m.label)
        .put("type", m.type.id)
        .put("icon", m.iconKey)
        .put("monogram", m.monogram)
        .put("color", m.colorHex)
        .put("keycode", m.keycode)
        .put("modifiers", m.modifiers.toInt())
        .put("key_chord", m.keyChord)
        .put("step_delay_ms", m.stepDelayMs.coerceIn(0, 500))
        .put("command", m.command)
        .put("script_path", m.scriptPath)
        .put("cwd", m.cwd)
        .put("timeout_s", m.timeoutSeconds.coerceIn(5, 300))
        .put("require_confirm", m.requireConfirm)
        .put("output_mode", m.outputMode.id)
        .put(
            "surfaces",
            JSONObject()
                .put("companion", m.showInCompanion)
                .put("edge_bar", m.showInEdgeBar)
                .put("widget", m.showInWidget)
                .put("qs_slot", m.qsSlot.coerceIn(0, 4))
        )
        .put("category", m.category.ifBlank { "System" })
        .put("span", m.span.id)
        .put("badge", m.badgeOverride)
        .put("emoji", m.emoji)
        .put("border_glow", m.borderGlow)
        .put("haptic_strength", m.hapticStrength.coerceIn(0, 2))
        .put("order", m.order)
        .put("updated_at_ms", m.updatedAtMs)
        .put("pending_approval", m.pendingHostApproval)
        .put("requires_root", m.requiresRoot)

    private fun fromJsonObject(o: JSONObject, fallbackOrder: Int): UnifiedMacro {
        val surfaces = o.optJSONObject("surfaces")
        val type = MacroActionType.fromId(o.optString("type", "key_chord"))
        val defaultCategory = if (type == MacroActionType.HOST_COMMAND) "Scripts" else "System"
        return UnifiedMacro(
            id = o.optString("id", "mac_${UUID.randomUUID().toString().take(8)}"),
            label = o.optString("label", "Macro").take(28),
            type = type,
            iconKey = o.optString("icon", "bolt"),
            monogram = o.optString("monogram", "").take(2),
            colorHex = o.optString("color", "#00E5FF"),
            keycode = o.optInt("keycode", LinuxKeyCodes.KEY_SPACE),
            modifiers = o.optInt("modifiers", 0).toByte(),
            keyChord = o.optString("key_chord", "SPACE"),
            stepDelayMs = o.optInt("step_delay_ms", 0).coerceIn(0, 500),
            command = o.optString("command", ""),
            scriptPath = o.optString("script_path", ""),
            cwd = o.optString("cwd", ""),
            timeoutSeconds = o.optInt("timeout_s", 30).coerceIn(5, 300),
            requireConfirm = o.optBoolean("require_confirm", false),
            outputMode = MacroOutputMode.fromId(o.optString("output_mode", "toast_exit")),
            showInCompanion = surfaces?.optBoolean("companion", true) ?: true,
            showInEdgeBar = surfaces?.optBoolean("edge_bar", true) ?: true,
            showInWidget = surfaces?.optBoolean("widget", false) ?: false,
            qsSlot = (surfaces?.optInt("qs_slot", 0) ?: 0).coerceIn(0, 4),
            category = o.optString("category", defaultCategory).ifBlank { defaultCategory },
            span = MacroCardSpan.fromId(o.optString("span", "1x1")),
            badgeOverride = o.optString("badge", "").take(4),
            emoji = o.optString("emoji", "").take(4),
            borderGlow = o.optBoolean("border_glow", false),
            hapticStrength = o.optInt("haptic_strength", 1).coerceIn(0, 2),
            order = o.optInt("order", fallbackOrder),
            updatedAtMs = o.optLong("updated_at_ms", 0L),
            pendingHostApproval = o.optBoolean("pending_approval", false),
            requiresRoot = o.optBoolean("requires_root", false)
        )
    }
}
