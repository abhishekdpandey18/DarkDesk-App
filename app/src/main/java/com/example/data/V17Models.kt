package com.example.data

import androidx.compose.runtime.Immutable
import com.example.AppVersion
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Per-device cryptographic access roles enforced on both Android UI and Linux host (0x44).
 */
enum class AccessRole(val id: String, val label: String) {
    ADMIN("admin", "Admin"),
    STANDARD("standard", "Standard"),
    VIEWER("viewer", "Viewer"),
    GUEST("guest", "Guest");

    val canUseTerminal: Boolean get() = this == ADMIN
    val canControlDevOps: Boolean get() = this == ADMIN
    val canBrowseFiles: Boolean get() = this == ADMIN || this == STANDARD
    val canUseDisplayAndMedia: Boolean get() = this != VIEWER || true
    val canTriggerActions: Boolean get() = this == ADMIN || this == STANDARD

    companion object {
        fun fromId(id: String?): AccessRole = entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: STANDARD
    }
}

@Immutable
data class AlertThresholds(
    val cpuTempC: Int = 90,
    val ramPercent: Int = 90,
    val gpuTempC: Int = 88,
    val diskFreePercent: Int = 10
)

@Immutable
data class ClipboardHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val pinned: Boolean = false,
    val isImage: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

@Immutable
data class TextSnippet(
    val id: String = UUID.randomUUID().toString(),
    val trigger: String,
    val expansion: String
)

@Immutable
data class WolDevice(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val macAddress: String,
    val broadcastIp: String = "255.255.255.255"
)

@Immutable
data class DockerContainerItem(
    val id: String,
    val name: String,
    val image: String = "",
    val state: String = "stopped"
)

@Immutable
data class SystemdServiceItem(
    val unit: String,
    val activeState: String = "inactive",
    val userScope: Boolean = true
)

@Immutable
data class ProcessItem(
    val pid: Int,
    val name: String,
    val cpuPercent: Float,
    val memMb: Float
)

@Immutable
data class PortForwardRule(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val localPort: Int,
    val remotePort: Int,
    val active: Boolean = false
)

@Immutable
data class SshKeyEntry(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val publicKey: String,
    val addedAtMs: Long = System.currentTimeMillis()
)

@Immutable
data class CalendarEventItem(
    val id: String,
    val title: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val location: String = ""
) {
    fun minutesUntil(nowMs: Long = System.currentTimeMillis()): Long =
        ((startEpochMs - nowMs) / 60_000L).coerceAtLeast(0L)
}

@Immutable
data class ReminderItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val dueEpochMs: Long = System.currentTimeMillis() + 3_600_000L,
    val done: Boolean = false
)

@Immutable
data class TaskItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val done: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Immutable
data class QuickNoteItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Immutable
data class AuditLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val category: String,
    val summary: String,
    val severity: String = "info",
    val timestampMs: Long = System.currentTimeMillis()
)

@Immutable
data class AppTimeEntry(
    val appName: String,
    val minutes: Int
)

@Immutable
data class RemoteWindowItem(
    val id: String,
    val title: String,
    val appClass: String = ""
)

@Immutable
data class UptimeEntry(
    val bootTime: String,
    val duration: String
)

@Immutable
data class GitStatusState(
    val repo: String = "",
    val branch: String = "",
    val dirty: Int = 0,
    val ahead: Int = 0,
    val behind: Int = 0
)

@Immutable
data class PomodoroState(
    val phase: String = "focus",
    val running: Boolean = false,
    val remainingSeconds: Int = 25 * 60,
    val completedCycles: Int = 0
) {
    val formattedTime: String
        get() = "%02d:%02d".format(remainingSeconds / 60, remainingSeconds % 60)
}

@Immutable
data class WeeklyUsageSummary(
    val extensionHours: Float = 0f,
    val transferredMb: Float = 0f,
    val commandsRun: Int = 0,
    val focusMinutes: Int = 0
)

@Immutable
data class UpdateCheckResult(
    val latestTag: String,
    val currentTag: String,
    val hasUpdate: Boolean,
    val changelog: String,
    val releaseUrl: String,
    val errorMessage: String? = null
)

@Immutable
data class V17LiveState(
    val activeWindowTitle: String = "Full Desktop",
    val screenIndex: Int = 0,
    val availableWindows: List<RemoteWindowItem> = emptyList(),
    val recordingActive: Boolean = false,
    val recordingElapsedSec: Long = 0L,
    val cursorHighlightOn: Boolean = false,
    val keyboardLayout: String = "us",
    val webcamActive: Boolean = false,
    val webcamFacing: String = "back",
    val webcamPreset: String = "standard",
    val webcamFps: Int = 30,
    val micActive: Boolean = false,
    val micMuted: Boolean = false,
    val callAudioRoute: String = "host",
    val airMouseActive: Boolean = false,
    val torchOn: Boolean = false,
    val screenLampOn: Boolean = false,
    val ambientLux: Float = 0f,
    val terminalLines: List<String> = listOf("${AppVersion.APP_FULL_TITLE} PTY Ready"),
    val gitStatus: GitStatusState = GitStatusState(),
    val dockerContainers: List<DockerContainerItem> = emptyList(),
    val systemdServices: List<SystemdServiceItem> = emptyList(),
    val logLines: List<String> = emptyList(),
    val logsPaused: Boolean = false,
    val processes: List<ProcessItem> = emptyList(),
    val pingHistory: List<Float> = emptyList(),
    val uptimeEntries: List<UptimeEntry> = emptyList(),
    val batteryCycles: Int? = null,
    val batteryWearPercent: Int? = null,
    val fanRpms: List<Int> = emptyList(),
    val upsStatus: String = "",
    val weeklyReport: WeeklyUsageSummary = WeeklyUsageSummary(),
    val calendarEvents: List<CalendarEventItem> = emptyList(),
    val guestDropUrl: String = "",
    val guestDropExpiresSec: Int = 0,
    val folderSyncStatus: String = "Idle",
    val photoBackupPending: Int = 0,
    val searchResults: List<RemoteFsEntry> = emptyList(),
    val lastScreenshotName: String = "",
    val publicWifiWarning: Boolean = false,
    val activeRole: AccessRole = AccessRole.STANDARD,
    val pomodoro: PomodoroState = PomodoroState(),
    val focusModeOn: Boolean = false,
    val dndEnabled: Boolean = false,
    val meetingActive: Boolean = false,
    val meetingElapsedSec: Long = 0L,
    val appTimeStats: List<AppTimeEntry> = emptyList(),
    val latestUpdate: UpdateCheckResult? = null,
    val lastCrashLog: String = "",
    val vaultLocked: Boolean = true,
    val companionUnlocked: Boolean = true,
    val appLocked: Boolean = false
)

object V17JsonCodec {
    fun encodeClipboard(items: List<ClipboardHistoryEntry>): String = JSONArray().apply {
        items.take(50).forEach { e ->
            put(JSONObject().put("id", e.id).put("text", e.text).put("pinned", e.pinned).put("isImage", e.isImage).put("ts", e.timestampMs))
        }
    }.toString()

    fun decodeClipboard(raw: String?): List<ClipboardHistoryEntry> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ClipboardHistoryEntry(o.optString("id"), o.optString("text"), o.optBoolean("pinned"), o.optBoolean("isImage"), o.optLong("ts"))
        }.sortedWith(compareByDescending<ClipboardHistoryEntry> { it.pinned }.thenByDescending { it.timestampMs })
    }.getOrDefault(emptyList())

    fun encodeSnippets(items: List<TextSnippet>): String = JSONArray().apply {
        items.forEach { put(JSONObject().put("id", it.id).put("trigger", it.trigger).put("expansion", it.expansion)) }
    }.toString()

    fun decodeSnippets(raw: String?): List<TextSnippet> = runCatching {
        if (raw.isNullOrBlank()) return defaultSnippets()
        val arr = JSONArray(raw)
        val out = List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            TextSnippet(o.optString("id"), o.optString("trigger"), o.optString("expansion"))
        }
        out.ifEmpty { defaultSnippets() }
    }.getOrDefault(defaultSnippets())

    fun defaultSnippets(): List<TextSnippet> = listOf(
        TextSnippet("snip_sig", ";sig", "Sent from ${AppVersion.APP_FULL_TITLE}"),
        TextSnippet("snip_shrug", ";shrug", "¯\\_(ツ)_/¯"),
        TextSnippet("snip_git", ";gs", "git status -sb")
    )

    fun encodeWol(items: List<WolDevice>): String = JSONArray().apply {
        items.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("mac", it.macAddress).put("bcast", it.broadcastIp)) }
    }.toString()

    fun decodeWol(raw: String?): List<WolDevice> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            WolDevice(o.optString("id"), o.optString("name"), o.optString("mac"), o.optString("bcast", "255.255.255.255"))
        }
    }.getOrDefault(emptyList())

    fun encodeTasks(items: List<TaskItem>): String = JSONArray().apply {
        items.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("done", it.done).put("ts", it.createdAtMs)) }
    }.toString()

    fun decodeTasks(raw: String?): List<TaskItem> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            TaskItem(o.optString("id"), o.optString("title"), o.optBoolean("done"), o.optLong("ts"))
        }
    }.getOrDefault(emptyList())

    fun encodeNotes(items: List<QuickNoteItem>): String = JSONArray().apply {
        items.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("body", it.body).put("ts", it.updatedAtMs)) }
    }.toString()

    fun decodeNotes(raw: String?): List<QuickNoteItem> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            QuickNoteItem(o.optString("id"), o.optString("title"), o.optString("body"), o.optLong("ts"))
        }
    }.getOrDefault(emptyList())

    fun encodeReminders(items: List<ReminderItem>): String = JSONArray().apply {
        items.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("due", it.dueEpochMs).put("done", it.done)) }
    }.toString()

    fun decodeReminders(raw: String?): List<ReminderItem> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ReminderItem(o.optString("id"), o.optString("title"), o.optLong("due"), o.optBoolean("done"))
        }
    }.getOrDefault(emptyList())

    fun encodeAudit(items: List<AuditLogEntry>): String = JSONArray().apply {
        items.take(200).forEach { put(JSONObject().put("id", it.id).put("cat", it.category).put("sum", it.summary).put("sev", it.severity).put("ts", it.timestampMs)) }
    }.toString()

    fun decodeAudit(raw: String?): List<AuditLogEntry> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            AuditLogEntry(o.optString("id"), o.optString("cat"), o.optString("sum"), o.optString("sev", "info"), o.optLong("ts"))
        }
    }.getOrDefault(emptyList())

    fun encodeSshKeys(items: List<SshKeyEntry>): String = JSONArray().apply {
        items.forEach { put(JSONObject().put("id", it.id).put("label", it.label).put("key", it.publicKey).put("ts", it.addedAtMs)) }
    }.toString()

    fun decodeSshKeys(raw: String?): List<SshKeyEntry> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            SshKeyEntry(o.optString("id"), o.optString("label"), o.optString("key"), o.optLong("ts"))
        }
    }.getOrDefault(emptyList())

    fun encodePortForwards(items: List<PortForwardRule>): String = JSONArray().apply {
        items.forEach { put(JSONObject().put("id", it.id).put("label", it.label).put("local", it.localPort).put("remote", it.remotePort).put("active", it.active)) }
    }.toString()

    fun decodePortForwards(raw: String?): List<PortForwardRule> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            PortForwardRule(o.optString("id"), o.optString("label"), o.optInt("local"), o.optInt("remote"), o.optBoolean("active"))
        }
    }.getOrDefault(emptyList())
}
