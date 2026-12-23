package com.example

import com.example.data.AppTimeEntry
import com.example.data.AuditLogEntry
import com.example.data.CalendarEventItem
import com.example.data.DockerContainerItem
import com.example.data.ProcessItem
import com.example.data.RemoteFsEntry
import com.example.data.RemoteWindowItem
import com.example.data.SystemdServiceItem
import com.example.data.UptimeEntry
import org.json.JSONArray
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Top-level One UI 7 hub modal sheets introduced in DarkDesk v1.7.
 */
enum class V17HubSheet {
    TERMINAL,
    DEVOPS,
    SENSORS_MEDIA,
    SMART_HOME_REMOTE,
    PRODUCTIVITY,
    SECURITY_VAULT,
    HEALTH_REPORTS,
    INPUT_TOOLS,
    UPDATER_CHANGELOG,
    HARDWARE_DIAGNOSTICS
}

/**
 * Strict, crash-safe JSON list parsers for incoming v1.7 control packets (`0x20`–`0x4C`).
 */
object V17PacketParsers {

    fun parseDockerList(raw: String): List<DockerContainerItem> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            DockerContainerItem(
                id = o.optString("id", ""),
                name = o.optString("name", "container"),
                image = o.optString("image", ""),
                state = o.optString("state", "stopped")
            )
        }.filter { it.id.isNotBlank() }
    }.getOrDefault(emptyList())

    fun parseSystemdList(raw: String): List<SystemdServiceItem> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            SystemdServiceItem(
                unit = o.optString("unit", ""),
                activeState = o.optString("state", "inactive"),
                userScope = o.optBoolean("user_scope", true)
            )
        }.filter { it.unit.isNotBlank() }
    }.getOrDefault(emptyList())

    fun parseProcessList(raw: String): List<ProcessItem> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ProcessItem(
                pid = o.optInt("pid", 0),
                name = o.optString("name", "proc"),
                cpuPercent = o.optDouble("cpu", 0.0).toFloat(),
                memMb = o.optDouble("mem_mb", 0.0).toFloat()
            )
        }.filter { it.pid > 0 }
    }.getOrDefault(emptyList())

    fun parseUptimeList(raw: String): List<UptimeEntry> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            UptimeEntry(
                bootTime = o.optString("boot", ""),
                duration = o.optString("duration", "")
            )
        }.filter { it.bootTime.isNotBlank() || it.duration.isNotBlank() }
    }.getOrDefault(emptyList())

    fun parseCalendarEvents(raw: String): List<CalendarEventItem> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            CalendarEventItem(
                id = o.optString("id", "ev_$i"),
                title = o.optString("title", "Event"),
                startEpochMs = o.optLong("start_ms", System.currentTimeMillis()),
                endEpochMs = o.optLong("end_ms", System.currentTimeMillis() + 1_800_000L),
                location = o.optString("location", "")
            )
        }
    }.getOrDefault(emptyList())

    fun parseFileSearchResults(raw: String): List<RemoteFsEntry> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            RemoteFsEntry(
                name = o.optString("name", ""),
                path = o.optString("path", "/"),
                isDirectory = o.optBoolean("is_dir", false),
                sizeBytes = o.optLong("size", 0L),
                modifiedEpochMs = o.optLong("mtime", 0L)
            )
        }.filter { it.name.isNotBlank() }
    }.getOrDefault(emptyList())

    fun parseAppTimeStats(raw: String): List<AppTimeEntry> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            AppTimeEntry(
                appName = o.optString("app", "App"),
                minutes = o.optInt("minutes", 0).coerceAtLeast(0)
            )
        }
    }.getOrDefault(emptyList())

    fun parseRemoteWindows(raw: String): List<RemoteWindowItem> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            RemoteWindowItem(
                id = o.optString("id", ""),
                title = o.optString("title", "Window"),
                appClass = o.optString("class", "")
            )
        }.filter { it.id.isNotBlank() }
    }.getOrDefault(emptyList())

    fun parseAuditEntries(raw: String): List<AuditLogEntry> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            AuditLogEntry(
                id = o.optString("id", "aud_${System.currentTimeMillis()}_$i"),
                category = o.optString("category", "host"),
                summary = o.optString("summary", ""),
                severity = o.optString("severity", "info"),
                timestampMs = o.optLong("ts", System.currentTimeMillis())
            )
        }.filter { it.summary.isNotBlank() }
    }.getOrDefault(emptyList())

    fun encodeCalendarEvents(events: List<CalendarEventItem>): String = JSONArray().apply {
        events.take(12).forEach { e ->
            put(
                org.json.JSONObject()
                    .put("id", e.id)
                    .put("title", e.title)
                    .put("start_ms", e.startEpochMs)
                    .put("end_ms", e.endEpochMs)
                    .put("location", e.location)
            )
        }
    }.toString()
}

/**
 * Bounded rolling buffer of telemetry rows for one-tap CSV export.
 */
class V17StatsCsvBuffer(private val maxRows: Int = 600) {
    private val rows = CopyOnWriteArrayList<String>()

    fun append(cpuPct: Int, ramPct: Int, latencyMs: Int) {
        rows.add("${System.currentTimeMillis()},$cpuPct,$ramPct,$latencyMs")
        while (rows.size > maxRows) {
            rows.removeAt(0)
        }
    }

    fun snapshot(): List<String> = rows.toList()
}
