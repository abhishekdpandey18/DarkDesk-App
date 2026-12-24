package com.example.data

import com.example.network.DarkDeskProtocol

enum class ShadeGridLayout(
    val id: String,
    val label: String,
    val rows: Int,
    val cols: Int
) {
    GRID_1X3("1x3", "1×3", 1, 3),
    GRID_1X4("1x4", "1×4", 1, 4),
    GRID_2X3("2x3", "2×3", 2, 3),
    GRID_2X4("2x4", "2×4", 2, 4),
    GRID_3X3("3x3", "3×3", 3, 3),
    GRID_3X4("3x4", "3×4", 3, 4);

    val capacity: Int get() = rows * cols

    companion object {
        fun fromId(raw: String?): ShadeGridLayout =
            entries.firstOrNull { it.id == raw } ?: GRID_3X4
    }
}

enum class ShadeButtonDensity(val id: String, val label: String) {
    COMPACT("compact", "Compact"),
    STANDARD("standard", "Standard"),
    LARGE("large", "Large");

    companion object {
        fun fromId(raw: String?): ShadeButtonDensity =
            entries.firstOrNull { it.id == raw } ?: STANDARD
    }
}

enum class ShadeButtonShape(val id: String, val label: String) {
    SQUIRCLE("squircle", "Squircle"),
    PILL("pill", "Pill"),
    ROUNDED("rounded", "Rounded");

    companion object {
        fun fromId(raw: String?): ShadeButtonShape =
            entries.firstOrNull { it.id == raw } ?: SQUIRCLE
    }
}

enum class ShadeTintMode(val id: String, val label: String) {
    APP_ACCENT("accent", "App Accent"),
    PER_BUTTON("per_button", "Per-Button"),
    MONOCHROME("mono", "Monochrome");

    companion object {
        fun fromId(raw: String?): ShadeTintMode =
            entries.firstOrNull { it.id == raw } ?: PER_BUTTON
    }
}

enum class ShadeStatMetric(val id: String, val label: String, val placeholder: String) {
    CPU("cpu", "CPU", "CPU --%"),
    CPU_TEMP("temp", "Temp", "--°C"),
    RAM("ram", "RAM", "RAM --%"),
    GPU("gpu", "GPU", "GPU --%"),
    HOST_BATTERY("bat", "Bat", "BAT --%"),
    NET_SPEED("net", "Net", "-- KB/s"),
    PING("ping", "Ping", "-- ms"),
    MEDIA_TRACK("media", "Track", "No Media");

    companion object {
        fun fromId(raw: String?): ShadeStatMetric? =
            entries.firstOrNull { it.id == raw }
    }
}

enum class ShadeLockMode(val id: String, val label: String) {
    OFF("off", "Off"),
    TWO_TAP("two_tap", "2-Tap Guard"),
    BIOMETRIC("biometric", "Biometric");

    companion object {
        fun fromId(raw: String?): ShadeLockMode =
            entries.firstOrNull { it.id == raw } ?: TWO_TAP
    }
}

enum class ShadeLockScreenPolicy(val id: String, val label: String) {
    SHOW_FULL("full", "Full"),
    HIDE_SENSITIVE("hide_sensitive", "Hide Sensitive"),
    STATS_ONLY("stats_only", "Stats Only"),
    HIDDEN("hidden", "Hidden");

    companion object {
        fun fromId(raw: String?): ShadeLockScreenPolicy =
            entries.firstOrNull { it.id == raw } ?: HIDE_SENSITIVE
    }
}

enum class ShadeActionCategory(val label: String) {
    POWER("Power"),
    MEDIA("Media"),
    DISPLAY("Display"),
    WINDOW("Window"),
    PRODUCTIVITY("Tools"),
    MACRO("Macros")
}

enum class ShadeSlotFeedback {
    IDLE,
    ARMED_2TAP,
    RUNNING,
    SUCCESS,
    ERROR;

    fun badgeText(): String = when (this) {
        IDLE -> ""
        ARMED_2TAP -> "?"
        RUNNING -> "…"
        SUCCESS -> "✓"
        ERROR -> "!"
    }
}

enum class ShadePreset(
    val id: String,
    val label: String,
    val gridLayout: ShadeGridLayout,
    val collapsedSlots: List<String>,
    val expandedSlots: List<String>,
    val statMetrics: List<ShadeStatMetric>
) {
    DEVELOPER(
        id = "developer",
        label = "Developer",
        gridLayout = ShadeGridLayout.GRID_2X3,
        collapsedSlots = listOf("lock_pc", "mute_audio", "clip_to_pc"),
        expandedSlots = listOf("terminal_macro", "git_macro", "docker_macro", "build_macro", "lock_pc", "clip_to_pc"),
        statMetrics = listOf(ShadeStatMetric.CPU, ShadeStatMetric.RAM, ShadeStatMetric.CPU_TEMP, ShadeStatMetric.PING)
    ),
    MEDIA_COUCH(
        id = "media_couch",
        label = "Media & Couch",
        gridLayout = ShadeGridLayout.GRID_2X3,
        collapsedSlots = listOf("play_pause", "next_track", "mute_audio"),
        expandedSlots = listOf("play_pause", "next_track", "vol_down", "vol_up", "mute_audio", "sleep_pc"),
        statMetrics = listOf(ShadeStatMetric.MEDIA_TRACK, ShadeStatMetric.HOST_BATTERY, ShadeStatMetric.PING)
    ),
    STREAMER(
        id = "streamer",
        label = "Streamer",
        gridLayout = ShadeGridLayout.GRID_2X3,
        collapsedSlots = listOf("webcam_mode", "record_screen", "mute_mic"),
        expandedSlots = listOf("extend_display", "webcam_mode", "record_screen", "pc_screenshot", "mute_mic", "focus_mode"),
        statMetrics = listOf(ShadeStatMetric.CPU, ShadeStatMetric.GPU, ShadeStatMetric.NET_SPEED, ShadeStatMetric.PING)
    ),
    MINIMAL(
        id = "minimal",
        label = "Minimal",
        gridLayout = ShadeGridLayout.GRID_1X3,
        collapsedSlots = listOf("lock_pc", "mute_audio", "clip_to_pc"),
        expandedSlots = listOf("lock_pc", "mute_audio", "clip_to_pc"),
        statMetrics = listOf(ShadeStatMetric.CPU, ShadeStatMetric.RAM, ShadeStatMetric.PING)
    );

    companion object {
        fun fromId(raw: String?): ShadePreset? =
            entries.firstOrNull { it.id == raw }
    }
}

/**
 * Unified descriptor for every built-in PC action or synced v1.9 macro assignable to a shade slot.
 */
data class ShadeActionSpec(
    val id: String,
    val shortLabel: String,
    val fullLabel: String,
    val category: ShadeActionCategory,
    val iconKey: String,
    val colorHex: String,
    val opcodeByte: Byte,
    val commandPayload: String,
    val isSensitive: Boolean = false,
    val isMacroRef: Boolean = false
)

object ShadeActionCatalog {
    const val MACRO_PREFIX = "macro:"

    val BUILT_IN: List<ShadeActionSpec> = listOf(
        // Power & Session
        ShadeActionSpec("lock_pc", "Lock", "Lock PC", ShadeActionCategory.POWER, "lock", "#00E5FF", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "lock_screen", isSensitive = false),
        ShadeActionSpec("sleep_pc", "Sleep", "Sleep PC", ShadeActionCategory.POWER, "sleep", "#8B5CF6", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "sleep", isSensitive = true),
        ShadeActionSpec("shutdown_pc", "Power", "Shutdown PC", ShadeActionCategory.POWER, "power", "#EF4444", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "shutdown", isSensitive = true),
        ShadeActionSpec("reboot_pc", "Reboot", "Reboot PC", ShadeActionCategory.POWER, "refresh", "#F97316", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "reboot", isSensitive = true),
        ShadeActionSpec("panic_lock", "Panic", "Panic Lock", ShadeActionCategory.POWER, "shield", "#EF4444", DarkDeskProtocol.TYPE_PANIC_LOCK, "panic_lock", isSensitive = true),
        ShadeActionSpec("screen_off", "DPMS", "Screen Off", ShadeActionCategory.POWER, "display", "#64748B", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "screen_off", isSensitive = false),
        ShadeActionSpec("unlock_pc", "Unlock", "Unlock PC", ShadeActionCategory.POWER, "unlock", "#10B981", DarkDeskProtocol.TYPE_DESKTOP_LOCK, "unlock", isSensitive = true),

        // Media & Volume
        ShadeActionSpec("play_pause", "Play", "Play / Pause", ShadeActionCategory.MEDIA, "play", "#10B981", DarkDeskProtocol.TYPE_MEDIA_COMMAND, "play_pause"),
        ShadeActionSpec("next_track", "Next", "Next Track", ShadeActionCategory.MEDIA, "next", "#10B981", DarkDeskProtocol.TYPE_MEDIA_COMMAND, "next"),
        ShadeActionSpec("prev_track", "Prev", "Prev Track", ShadeActionCategory.MEDIA, "prev", "#10B981", DarkDeskProtocol.TYPE_MEDIA_COMMAND, "prev"),
        ShadeActionSpec("vol_up", "Vol +", "Volume Up", ShadeActionCategory.MEDIA, "vol_up", "#3E91FF", DarkDeskProtocol.TYPE_MEDIA_COMMAND, "volume_up"),
        ShadeActionSpec("vol_down", "Vol -", "Volume Down", ShadeActionCategory.MEDIA, "vol_down", "#3E91FF", DarkDeskProtocol.TYPE_MEDIA_COMMAND, "volume_down"),
        ShadeActionSpec("mute_audio", "Mute", "Mute Audio", ShadeActionCategory.MEDIA, "mute", "#F59E0B", DarkDeskProtocol.TYPE_MEDIA_COMMAND, "mute"),
        ShadeActionSpec("mute_mic", "Mic", "Mute Mic", ShadeActionCategory.MEDIA, "mic_off", "#EC4899", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "toggle_mic"),

        // Display & Streaming
        ShadeActionSpec("extend_display", "Extend", "Extend Display", ShadeActionCategory.DISPLAY, "display", "#00E5FF", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "display_extend"),
        ShadeActionSpec("mirror_display", "Mirror", "Mirror Display", ShadeActionCategory.DISPLAY, "display", "#3E91FF", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "display_mirror"),
        ShadeActionSpec("single_window", "Window", "Single Window", ShadeActionCategory.DISPLAY, "window", "#8B5CF6", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "single_window"),
        ShadeActionSpec("webcam_mode", "Webcam", "Webcam Mode", ShadeActionCategory.DISPLAY, "camera", "#EC4899", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "webcam_mode"),
        ShadeActionSpec("record_screen", "Record", "Record Screen", ShadeActionCategory.DISPLAY, "record", "#EF4444", DarkDeskProtocol.TYPE_HOST_RECORD, "toggle_record"),
        ShadeActionSpec("pc_screenshot", "Shot", "PC Screenshot", ShadeActionCategory.DISPLAY, "screenshot", "#10B981", DarkDeskProtocol.TYPE_HOST_SCREENSHOT, "screenshot"),

        // Window & Navigation
        ShadeActionSpec("ws_prev", "WS ←", "Workspace ←", ShadeActionCategory.WINDOW, "prev", "#6366F1", DarkDeskProtocol.TYPE_KEY, "CTRL+ALT+LEFT"),
        ShadeActionSpec("ws_next", "WS →", "Workspace →", ShadeActionCategory.WINDOW, "next", "#6366F1", DarkDeskProtocol.TYPE_KEY, "CTRL+ALT+RIGHT"),
        ShadeActionSpec("snap_left", "Left", "Snap Left", ShadeActionCategory.WINDOW, "window", "#3E91FF", DarkDeskProtocol.TYPE_KEY, "SUPER+LEFT"),
        ShadeActionSpec("snap_right", "Right", "Snap Right", ShadeActionCategory.WINDOW, "window", "#3E91FF", DarkDeskProtocol.TYPE_KEY, "SUPER+RIGHT"),
        ShadeActionSpec("maximize", "Max", "Maximize", ShadeActionCategory.WINDOW, "display", "#3E91FF", DarkDeskProtocol.TYPE_KEY, "SUPER+UP"),
        ShadeActionSpec("show_desktop", "Desk", "Show Desktop", ShadeActionCategory.WINDOW, "display", "#00E5FF", DarkDeskProtocol.TYPE_KEY, "SUPER+D"),
        ShadeActionSpec("alt_tab", "Switch", "Alt+Tab", ShadeActionCategory.WINDOW, "window", "#8B5CF6", DarkDeskProtocol.TYPE_KEY, "ALT+TAB"),
        ShadeActionSpec("esc", "Esc", "Esc Key", ShadeActionCategory.WINDOW, "bolt", "#64748B", DarkDeskProtocol.TYPE_KEY, "ESC"),

        // Productivity & Tools
        ShadeActionSpec("clip_to_pc", "Clip →", "Clipboard → PC", ShadeActionCategory.PRODUCTIVITY, "clipboard", "#00E5FF", DarkDeskProtocol.TYPE_CLIPBOARD, "push_clipboard"),
        ShadeActionSpec("pc_to_clip", "← Clip", "PC → Clipboard", ShadeActionCategory.PRODUCTIVITY, "clipboard", "#3E91FF", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "pull_clipboard"),
        ShadeActionSpec("pomodoro_toggle", "Timer", "Pomodoro", ShadeActionCategory.PRODUCTIVITY, "focus", "#F97316", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "pomodoro_toggle"),
        ShadeActionSpec("focus_mode", "Focus", "Focus Mode", ShadeActionCategory.PRODUCTIVITY, "focus", "#10B981", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "focus_mode"),
        ShadeActionSpec("meeting_mode", "Meet", "Meeting Mode", ShadeActionCategory.PRODUCTIVITY, "camera", "#F59E0B", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "meeting_mode"),
        ShadeActionSpec("wol_wake", "Wake", "Wake-on-LAN", ShadeActionCategory.PRODUCTIVITY, "bolt", "#00E5FF", DarkDeskProtocol.TYPE_ACTION_TRIGGER, "wol_wake"),

        // Convenience Developer Preset Keys (fall back gracefully if no macro override exists)
        ShadeActionSpec("terminal_macro", "Term", "Open Terminal", ShadeActionCategory.WINDOW, "terminal", "#10B981", DarkDeskProtocol.TYPE_KEY, "CTRL+ALT+T"),
        ShadeActionSpec("git_macro", "Git", "Git Status", ShadeActionCategory.PRODUCTIVITY, "terminal", "#F97316", DarkDeskProtocol.TYPE_MACRO_COMMAND_EXECUTE, "macro_git_status", isSensitive = false),
        ShadeActionSpec("docker_macro", "Docker", "Docker PS", ShadeActionCategory.PRODUCTIVITY, "terminal", "#3E91FF", DarkDeskProtocol.TYPE_MACRO_COMMAND_EXECUTE, "macro_docker_ps", isSensitive = false),
        ShadeActionSpec("build_macro", "Build", "Run Build", ShadeActionCategory.PRODUCTIVITY, "bolt", "#8B5CF6", DarkDeskProtocol.TYPE_MACRO_COMMAND_EXECUTE, "macro_build", isSensitive = true)
    )

    private val builtInMap = BUILT_IN.associateBy { it.id }

    fun fromMacro(macro: UnifiedMacro): ShadeActionSpec {
        val opcode = if (macro.type == MacroActionType.HOST_COMMAND) {
            DarkDeskProtocol.TYPE_MACRO_COMMAND_EXECUTE
        } else {
            DarkDeskProtocol.TYPE_KEY
        }
        val icon = when (macro.iconKey.lowercase()) {
            "terminal", "code", "git", "docker" -> "terminal"
            "lock" -> "lock"
            "shield" -> "shield"
            "media", "play" -> "play"
            "camera" -> "camera"
            "display", "monitor" -> "display"
            "folder", "clip" -> "clipboard"
            else -> "bolt"
        }
        val label = macro.label.trim().split(" ").firstOrNull().orEmpty().ifBlank { "Macro" }.take(8)
        return ShadeActionSpec(
            id = "$MACRO_PREFIX${macro.id}",
            shortLabel = label,
            fullLabel = macro.label.ifBlank { "Macro" },
            category = ShadeActionCategory.MACRO,
            iconKey = icon,
            colorHex = macro.colorHex.ifBlank { "#00E5FF" },
            opcodeByte = opcode,
            commandPayload = if (macro.type == MacroActionType.HOST_COMMAND) macro.id else macro.keyChord,
            isSensitive = macro.requireConfirm || macro.type == MacroActionType.HOST_COMMAND,
            isMacroRef = true
        )
    }

    fun resolve(id: String, macros: List<UnifiedMacro> = emptyList()): ShadeActionSpec {
        if (id.startsWith(MACRO_PREFIX)) {
            val macroId = id.removePrefix(MACRO_PREFIX)
            val macro = macros.firstOrNull { it.id == macroId }
            if (macro != null) return fromMacro(macro)
        }
        return builtInMap[id] ?: builtInMap.getValue("lock_pc")
    }

    fun allAvailable(macros: List<UnifiedMacro>): List<ShadeActionSpec> =
        BUILT_IN + macros.map(::fromMacro)
}

data class NotificationDeckConfig(
    val enabled: Boolean = true,
    val persistent: Boolean = true,
    val autoShowOnConnect: Boolean = true,
    val collapsedCount: Int = 3,
    val gridLayout: ShadeGridLayout = ShadeGridLayout.GRID_3X4,
    val buttonDensity: ShadeButtonDensity = ShadeButtonDensity.STANDARD,
    val showLabels: Boolean = true,
    val buttonShape: ShadeButtonShape = ShadeButtonShape.SQUIRCLE,
    val tintMode: ShadeTintMode = ShadeTintMode.PER_BUTTON,
    val showStatsRow: Boolean = true,
    val statMetrics: List<ShadeStatMetric> = listOf(
        ShadeStatMetric.CPU,
        ShadeStatMetric.RAM,
        ShadeStatMetric.CPU_TEMP,
        ShadeStatMetric.PING
    ),
    val refreshIntervalSec: Int = 2,
    val lockMode: ShadeLockMode = ShadeLockMode.TWO_TAP,
    val lockScreenPolicy: ShadeLockScreenPolicy = ShadeLockScreenPolicy.HIDE_SENSITIVE,
    val autoLockMinutes: Int = 0,
    val isShadeLocked: Boolean = false,
    val lastUnlockedAtMs: Long = 0L,
    val collapsedSlots: List<String> = ShadePreset.DEVELOPER.collapsedSlots,
    val expandedSlots: List<String> = listOf(
        "lock_pc", "mute_audio", "play_pause", "extend_display",
        "clip_to_pc", "terminal_macro", "pc_screenshot", "mute_mic",
        "git_macro", "docker_macro", "focus_mode", "panic_lock"
    ),
    val activePresetId: String = "custom"
) {
    fun effectiveCollapsedSlots(): List<String> =
        collapsedSlots.take(collapsedCount.coerceIn(0, 3))

    fun effectiveExpandedSlots(): List<String> {
        val target = gridLayout.capacity
        if (expandedSlots.size >= target) return expandedSlots.take(target)
        val fallback = ShadeActionCatalog.BUILT_IN.map { it.id }
        return buildList {
            addAll(expandedSlots)
            for (id in fallback) {
                if (size >= target) break
                if (id !in this) add(id)
            }
        }
    }
}

data class NotificationDeckLiveState(
    val isConnected: Boolean = false,
    val hostName: String = "",
    val pingMs: Long? = null,
    val cpuPercent: Int? = null,
    val cpuTempC: Int? = null,
    val ramPercent: Int? = null,
    val gpuPercent: Int? = null,
    val hostBatteryPercent: Int? = null,
    val netDownKbps: Int? = null,
    val netUpKbps: Int? = null,
    val mediaTrack: String = "",
    val isKeyguardLocked: Boolean = false,
    val slotFeedback: Map<String, ShadeSlotFeedback> = emptyMap(),
    val armedSlotKey: String? = null,
    val armedAtMs: Long = 0L,
    val lastFeedbackAtMs: Long = 0L,
    val activeHostIndex: Int = 0,
    val pairedHostCount: Int = 0,
    val transportLabel: String = "",
    val isDisplayActive: Boolean = false
) {
    fun formatStat(metric: ShadeStatMetric): String = when (metric) {
        ShadeStatMetric.CPU -> cpuPercent?.let { "CPU $it%" } ?: metric.placeholder
        ShadeStatMetric.CPU_TEMP -> cpuTempC?.let { "${it}°C" } ?: metric.placeholder
        ShadeStatMetric.RAM -> ramPercent?.let { "RAM $it%" } ?: metric.placeholder
        ShadeStatMetric.GPU -> gpuPercent?.let { "GPU $it%" } ?: metric.placeholder
        ShadeStatMetric.HOST_BATTERY -> hostBatteryPercent?.let { "BAT $it%" } ?: metric.placeholder
        ShadeStatMetric.NET_SPEED -> {
            val down = netDownKbps
            when {
                down == null -> metric.placeholder
                down >= 1024 -> "${"%.1f".format(down / 1024f)} MB/s"
                else -> "$down KB/s"
            }
        }
        ShadeStatMetric.PING -> pingMs?.let { "${it} ms" } ?: metric.placeholder
        ShadeStatMetric.MEDIA_TRACK -> mediaTrack.trim().ifBlank { metric.placeholder }.take(14)
    }
}

/**
 * Pure-Kotlin JSON codec (no `org.json` dependency) so serialization tests run directly on the JVM.
 */
object NotificationDeckCodec {
    fun encode(config: NotificationDeckConfig): String {
        val cSlots = config.collapsedSlots.joinToString(",") { "\"${DarkDeskProtocol.escapeJson(it)}\"" }
        val eSlots = config.expandedSlots.joinToString(",") { "\"${DarkDeskProtocol.escapeJson(it)}\"" }
        val stats = config.statMetrics.take(4).joinToString(",") { "\"${it.id}\"" }
        return buildString {
            append('{')
            append("\"enabled\":").append(config.enabled).append(',')
            append("\"persistent\":").append(config.persistent).append(',')
            append("\"auto_show\":").append(config.autoShowOnConnect).append(',')
            append("\"collapsed_count\":").append(config.collapsedCount.coerceIn(0, 3)).append(',')
            append("\"grid_layout\":\"").append(config.gridLayout.id).append("\",")
            append("\"button_density\":\"").append(config.buttonDensity.id).append("\",")
            append("\"show_labels\":").append(config.showLabels).append(',')
            append("\"button_shape\":\"").append(config.buttonShape.id).append("\",")
            append("\"tint_mode\":\"").append(config.tintMode.id).append("\",")
            append("\"show_stats\":").append(config.showStatsRow).append(',')
            append("\"stats_csv\":\"").append(config.statMetrics.take(4).joinToString(",") { it.id }).append("\",")
            append("\"refresh_sec\":").append(config.refreshIntervalSec.coerceIn(1, 10)).append(',')
            append("\"lock_mode\":\"").append(config.lockMode.id).append("\",")
            append("\"lock_screen_policy\":\"").append(config.lockScreenPolicy.id).append("\",")
            append("\"auto_lock_min\":").append(config.autoLockMinutes.coerceIn(0, 60)).append(',')
            append("\"is_locked\":").append(config.isShadeLocked).append(',')
            append("\"unlocked_at_ms\":").append(config.lastUnlockedAtMs).append(',')
            append("\"collapsed_csv\":\"").append(DarkDeskProtocol.escapeJson(config.collapsedSlots.joinToString(","))).append("\",")
            append("\"expanded_csv\":\"").append(DarkDeskProtocol.escapeJson(config.expandedSlots.joinToString(","))).append("\",")
            append("\"preset_id\":\"").append(DarkDeskProtocol.escapeJson(config.activePresetId)).append('"')
            append('}')
        }.also {
            // Suppress unused local warnings when extending array forms in future wire sync
            cSlots.length + eSlots.length + stats.length
        }
    }

    fun decode(raw: String?): NotificationDeckConfig {
        if (raw.isNullOrBlank()) return NotificationDeckConfig()
        val m = DarkDeskProtocol.parseJsonObject(raw) ?: return NotificationDeckConfig()
        val stats = m["stats_csv"]?.toString()
            ?.split(",")
            ?.mapNotNull { ShadeStatMetric.fromId(it.trim()) }
            ?.distinct()
            ?.take(4)
            ?.ifEmpty { null }
            ?: listOf(ShadeStatMetric.CPU, ShadeStatMetric.RAM, ShadeStatMetric.CPU_TEMP, ShadeStatMetric.PING)
        val cSlots = m["collapsed_csv"]?.toString()
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.take(3)
            ?.ifEmpty { null }
            ?: ShadePreset.DEVELOPER.collapsedSlots
        val eSlots = m["expanded_csv"]?.toString()
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.take(12)
            ?.ifEmpty { null }
            ?: NotificationDeckConfig().expandedSlots

        return NotificationDeckConfig(
            enabled = m["enabled"] as? Boolean ?: true,
            persistent = m["persistent"] as? Boolean ?: true,
            autoShowOnConnect = m["auto_show"] as? Boolean ?: true,
            collapsedCount = ((m["collapsed_count"] as? Number)?.toInt() ?: 3).coerceIn(0, 3),
            gridLayout = ShadeGridLayout.fromId(m["grid_layout"]?.toString()),
            buttonDensity = ShadeButtonDensity.fromId(m["button_density"]?.toString()),
            showLabels = m["show_labels"] as? Boolean ?: true,
            buttonShape = ShadeButtonShape.fromId(m["button_shape"]?.toString()),
            tintMode = ShadeTintMode.fromId(m["tint_mode"]?.toString()),
            showStatsRow = m["show_stats"] as? Boolean ?: true,
            statMetrics = stats,
            refreshIntervalSec = ((m["refresh_sec"] as? Number)?.toInt() ?: 2).coerceIn(1, 10),
            lockMode = ShadeLockMode.fromId(m["lock_mode"]?.toString()),
            lockScreenPolicy = ShadeLockScreenPolicy.fromId(m["lock_screen_policy"]?.toString()),
            autoLockMinutes = ((m["auto_lock_min"] as? Number)?.toInt() ?: 0).coerceIn(0, 60),
            isShadeLocked = m["is_locked"] as? Boolean ?: false,
            lastUnlockedAtMs = (m["unlocked_at_ms"] as? Number)?.toLong() ?: 0L,
            collapsedSlots = cSlots,
            expandedSlots = eSlots,
            activePresetId = m["preset_id"]?.toString().orEmpty().ifBlank { "custom" }
        )
    }
}
