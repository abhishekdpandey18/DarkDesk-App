package com.example.data

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class StatTileId(val id: String, val label: String, val unit: String) {
    CPU("cpu", "CPU", "%"),
    MEMORY("memory", "Memory", "%"),
    GPU("gpu", "GPU", "%"),
    DISK("disk", "Disk /", "%"),
    NETWORK("network", "Network", "Mbps"),
    UPTIME("uptime", "Uptime", "");

    companion object {
        fun fromId(id: String?): StatTileId? = entries.firstOrNull { it.id == id }
    }
}

enum class HostHealthState {
    ONLINE,
    STALE,
    OFFLINE
}

@Immutable
data class HostStatusSnapshot(
    val health: HostHealthState = HostHealthState.OFFLINE,
    val rttMs: Int? = null,
    val lastSeenMillis: Long? = null
) {
    fun minutesSinceLastSeen(nowMillis: Long = System.currentTimeMillis()): Int {
        val seen = lastSeenMillis ?: return 0
        return ((nowMillis - seen).coerceAtLeast(0L) / 60_000L).toInt()
    }
}

enum class PowerProfileOption(val id: String, val label: String, val description: String) {
    PERFORMANCE("performance", "Performance", "Maximum CPU boost & GPU clocks"),
    BALANCED("balanced", "Balanced", "Adaptive speed and thermal efficiency"),
    POWER_SAVER("power-saver", "Power Saver", "Extend laptop battery runtime");

    companion object {
        fun fromId(raw: String?): PowerProfileOption {
            val normalized = raw?.trim()?.lowercase()?.replace('_', '-').orEmpty()
            return when {
                normalized.contains("perf") -> PERFORMANCE
                normalized.contains("save") || normalized.contains("low") -> POWER_SAVER
                else -> BALANCED
            }
        }
    }
}

@Immutable
data class CompanionActionButton(
    val id: String = UUID.randomUUID().toString(),
    val actionId: String,
    val label: String,
    val iconKey: String,
    val colorHex: String = "",
    val isDestructive: Boolean = false
)

object CompanionPresets {
    val allowlistedActionIds: List<Pair<String, String>> = listOf(
        "LOCK_SCREEN" to "Lock Screen",
        "MUTE_TOGGLE" to "Mute Audio",
        "SCREENSHOT" to "Screenshot",
        "OPEN_TERMINAL" to "Open Terminal",
        "WORKSPACE_LEFT" to "Workspace Left",
        "WORKSPACE_RIGHT" to "Workspace Right",
        "SHOW_DESKTOP" to "Show Desktop",
        "SLEEP" to "Sleep Host",
        "SHUTDOWN" to "Shut Down Host",
        "CUSTOM_BACKUP" to "Run Backup",
        "MEDIA_PLAY_PAUSE" to "Play / Pause",
        "NIGHT_LIGHT" to "Night Light"
    )

    val destructiveActionIds: Set<String> = setOf("SLEEP", "SHUTDOWN")

    val accentSwatches: List<Pair<String, String>> = listOf(
        "Default" to "",
        "Cyan" to "#00E5FF",
        "Blue" to "#3E91FF",
        "Green" to "#00E676",
        "Amber" to "#FFB300",
        "Red" to "#FF5252",
        "Violet" to "#B388FF"
    )

    val availableIcons: List<String> = listOf(
        "lock", "mute", "screenshot", "terminal", "workspace_left",
        "workspace_right", "desktop", "sleep", "power", "bolt",
        "backup", "play", "night"
    )

    fun defaultButtons(): List<CompanionActionButton> = listOf(
        CompanionActionButton("act_lock", "LOCK_SCREEN", "Lock Screen", "lock", "#3E91FF", false),
        CompanionActionButton("act_mute", "MUTE_TOGGLE", "Mute", "mute", "#00E5FF", false),
        CompanionActionButton("act_shot", "SCREENSHOT", "Screenshot", "screenshot", "#00E676", false),
        CompanionActionButton("act_term", "OPEN_TERMINAL", "Terminal", "terminal", "#00E5FF", false),
        CompanionActionButton("act_ws_l", "WORKSPACE_LEFT", "Workspace Left", "workspace_left", "#B388FF", false),
        CompanionActionButton("act_ws_r", "WORKSPACE_RIGHT", "Workspace Right", "workspace_right", "#B388FF", false),
        CompanionActionButton("act_desk", "SHOW_DESKTOP", "Show Desktop", "desktop", "#3E91FF", false),
        CompanionActionButton("act_sleep", "SLEEP", "Sleep", "sleep", "#FF5252", true)
    )
}

@Immutable
data class StatHistorySeries(
    val samples: List<Float> = emptyList(),
    val secondarySamples: List<Float> = emptyList()
) {
    val min: Float get() = samples.minOrNull() ?: 0f
    val max: Float get() = samples.maxOrNull() ?: 0f
    val avg: Float get() = if (samples.isEmpty()) 0f else samples.sum() / samples.size
}

@Immutable
data class ActionFeedbackBanner(
    val actionId: String,
    val message: String,
    val isOk: Boolean,
    val timestampMillis: Long = System.currentTimeMillis()
)

object CompanionActionJsonSerializer {
    fun encode(buttons: List<CompanionActionButton>): String {
        val array = JSONArray()
        buttons.forEach { b ->
            array.put(
                JSONObject()
                    .put("id", b.id)
                    .put("actionId", b.actionId)
                    .put("label", b.label)
                    .put("iconKey", b.iconKey)
                    .put("colorHex", b.colorHex)
                    .put("isDestructive", b.isDestructive)
            )
        }
        return array.toString()
    }

    fun decode(raw: String?): List<CompanionActionButton> {
        if (raw.isNullOrBlank()) return CompanionPresets.defaultButtons()
        return try {
            val array = JSONArray(raw)
            val result = mutableListOf<CompanionActionButton>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val actionId = obj.optString("actionId", "").trim()
                if (actionId.isEmpty()) continue
                result += CompanionActionButton(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    actionId = actionId,
                    label = obj.optString("label", actionId),
                    iconKey = obj.optString("iconKey", "bolt"),
                    colorHex = obj.optString("colorHex", ""),
                    isDestructive = obj.optBoolean(
                        "isDestructive",
                        actionId in CompanionPresets.destructiveActionIds
                    )
                )
            }
            if (result.isEmpty()) CompanionPresets.defaultButtons() else result
        } catch (_: Exception) {
            CompanionPresets.defaultButtons()
        }
    }
}

fun formatUptime(uptimeSeconds: Long): String {
    if (uptimeSeconds <= 0L) return "—"
    val days = uptimeSeconds / 86_400L
    val hours = (uptimeSeconds % 86_400L) / 3_600L
    val minutes = (uptimeSeconds % 3_600L) / 60L
    return when {
        days > 0 -> "${days}d ${hours}h ${minutes}m"
        hours > 0 -> "${hours}h ${minutes}m"
        else -> "${minutes}m"
    }
}

fun formatDurationSeconds(seconds: Long?): String {
    if (seconds == null || seconds <= 0L) return "Calculating…"
    val h = seconds / 3_600L
    val m = (seconds % 3_600L) / 60L
    return if (h > 0) "${h}h ${m}m left" else "${m}m left"
}

fun formatClockMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1_000L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
