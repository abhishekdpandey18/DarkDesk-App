package com.example.util

import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.example.AppVersion
import com.example.data.CalendarEventItem
import com.example.data.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

object V17SystemHelpers {

    /** Sends a standard IEEE 802.3 Wake-on-LAN magic packet over UDP port 9. */
    suspend fun sendWakeOnLan(mac: String, broadcastIp: String = "255.255.255.255"): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = mac.replace(":", "").replace("-", "").trim()
                if (clean.length != 12) return@runCatching false
                val macBytes = ByteArray(6) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
                val packet = ByteArray(102)
                for (i in 0..5) packet[i] = 0xFF.toByte()
                for (i in 1..16) System.arraycopy(macBytes, 0, packet, i * 6, 6)
                DatagramSocket().use { sock ->
                    sock.broadcast = true
                    val addr = InetAddress.getByName(broadcastIp.ifBlank { "255.255.255.255" })
                    sock.send(DatagramPacket(packet, packet.size, addr, 9))
                }
                true
            }.getOrDefault(false)
        }

    /** Reads today's upcoming events from Android CalendarContract when permission is granted. */
    fun readUpcomingCalendarEvents(context: Context): List<CalendarEventItem> {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CALENDAR)
            != PackageManager.PERMISSION_GRANTED
        ) return emptyList()
        return runCatching {
            val now = System.currentTimeMillis()
            val endWindow = now + 24L * 3_600_000L
            val projection = arrayOf(
                CalendarContract.Events._ID,
                CalendarContract.Events.TITLE,
                CalendarContract.Events.DTSTART,
                CalendarContract.Events.DTEND,
                CalendarContract.Events.EVENT_LOCATION
            )
            val selection = "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?"
            val args = arrayOf(now.toString(), endWindow.toString())
            val out = mutableListOf<CalendarEventItem>()
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                args,
                "${CalendarContract.Events.DTSTART} ASC"
            )?.use { c ->
                while (c.moveToNext() && out.size < 10) {
                    out += CalendarEventItem(
                        id = c.getLong(0).toString(),
                        title = c.getString(1).orEmpty().ifBlank { "Event" },
                        startEpochMs = c.getLong(2),
                        endEpochMs = c.getLong(3),
                        location = c.getString(4).orEmpty()
                    )
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    /** Reads or updates Do Not Disturb state when notification policy access is granted. */
    fun isDndEnabled(context: Context): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        return nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
    }

    fun setDndEnabled(context: Context, enabled: Boolean): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!nm.isNotificationPolicyAccessGranted) return false
        return runCatching {
            nm.setInterruptionFilter(
                if (enabled) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL
            )
            true
        }.getOrDefault(false)
    }

    /** Checks if the active network is Wi-Fi without an active VPN transport. */
    fun isUnprotectedWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        val onWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        val hasVpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        return onWifi && !hasVpn
    }

    /**
     * Compares two semantic version tags (e.g., "v1.8.1" vs "v1.8" or "1.7.2").
     * Returns > 0 if [remote] is newer than [current], 0 if equal, < 0 if older.
     */
    fun compareSemVer(remote: String, current: String): Int {
        fun parseParts(v: String): List<Int> =
            v.trim().removePrefix("v").removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
                .split('.')
                .map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }

        val r = parseParts(remote)
        val c = parseParts(current)
        val maxLen = maxOf(r.size, c.size, 3)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv.compareTo(cv)
        }
        return 0
    }

    /** Fetches latest DarkDesk release metadata from GitHub Releases API. */
    suspend fun checkLatestRelease(): UpdateCheckResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(AppVersion.GITHUB_RELEASES_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "${AppVersion.APP_NAME}/${AppVersion.CLIENT_VERSION_NUMBER}")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return@withContext UpdateCheckResult(
                    latestTag = AppVersion.APP_VERSION,
                    currentTag = AppVersion.APP_VERSION,
                    hasUpdate = false,
                    changelog = "No published GitHub releases found yet.",
                    releaseUrl = AppVersion.GITHUB_RELEASES_URL
                )
            }
            if (code == 403) {
                return@withContext UpdateCheckResult(
                    latestTag = AppVersion.APP_VERSION,
                    currentTag = AppVersion.APP_VERSION,
                    hasUpdate = false,
                    changelog = "",
                    releaseUrl = AppVersion.GITHUB_RELEASES_URL,
                    errorMessage = "GitHub rate limit reached. Try again later."
                )
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult(
                    latestTag = AppVersion.APP_VERSION,
                    currentTag = AppVersion.APP_VERSION,
                    hasUpdate = false,
                    changelog = "",
                    releaseUrl = AppVersion.GITHUB_RELEASES_URL,
                    errorMessage = "Release check failed (HTTP $code)."
                )
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", AppVersion.APP_VERSION).ifBlank { AppVersion.APP_VERSION }
            val notes = json.optString("body", "No changelog notes.").take(2000)
            val url = json.optString("html_url", AppVersion.GITHUB_RELEASES_URL)
            val hasUpdate = compareSemVer(tag, AppVersion.CLIENT_VERSION_NUMBER) > 0
            UpdateCheckResult(
                latestTag = tag,
                currentTag = AppVersion.APP_VERSION,
                hasUpdate = hasUpdate,
                changelog = notes,
                releaseUrl = url
            )
        } catch (e: Exception) {
            UpdateCheckResult(
                latestTag = AppVersion.APP_VERSION,
                currentTag = AppVersion.APP_VERSION,
                hasUpdate = false,
                changelog = "",
                releaseUrl = AppVersion.GITHUB_RELEASES_URL,
                errorMessage = "Offline or unreachable (${e.javaClass.simpleName})."
            )
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /** Exports rolling telemetry samples to app-accessible CSV file. */
    fun exportStatsCsv(context: Context, rows: List<String>): File? = runCatching {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "DarkDesk").apply { mkdirs() }
        val file = File(dir, "stats_${System.currentTimeMillis()}.csv")
        file.writeText(buildString {
            appendLine("timestamp_ms,cpu_pct,ram_pct,latency_ms")
            rows.forEach { appendLine(it) }
        })
        file
    }.getOrNull()
}
