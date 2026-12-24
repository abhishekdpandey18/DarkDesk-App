package com.darkdesk.transport

import android.net.Network
import com.darkdesk.protocol.AppVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import javax.net.ssl.SSLContext

/**
 * L1 cached metadata for a previously paired DarkDesk host enabling sub-100ms reconnect.
 */
data class CachedTrustedHost(
    val deviceId: String,
    val hostName: String,
    val spkiPin: String,
    val lastIp: String,
    val lastPort: Int = AppVersion.CONTROL_PORT,
    val lastSeenMs: Long = System.currentTimeMillis(),
    val avgRttMs: Int = 0
)

/**
 * Which parallel Happy Eyeballs lane won the fast-path reconnect race.
 */
enum class FastPathLane(val label: String) {
    USB_LOOPBACK("USB"),
    CACHED_LAN_IP("LAN-Fast"),
    UDP_WAKE("LAN-UDP")
}

data class FastPathCandidate(
    val lane: FastPathLane,
    val ip: String,
    val port: Int = AppVersion.CONTROL_PORT,
    val expectedDeviceId: String = "",
    val hostName: String = "",
    val spkiPin: String = ""
)

data class FastPathWinner(
    val candidate: FastPathCandidate,
    val rttMs: Int
)

/**
 * Atomic file-backed L1 trusted host cache storing `{device_id, host_name, spki_pin, last_ip, last_port, last_seen_ms, avg_rtt_ms}`.
 * Uses pure Kotlin serialization (no `org.json`) so JVM tests run cleanly without Android stubs.
 */
class TrustedHostCache(private val storeFile: File? = null) {
    private val lock = Any()
    private val memory = LinkedHashMap<String, CachedTrustedHost>()

    init {
        if (storeFile != null) {
            loadFromDisk()
        }
    }

    fun upsert(entry: CachedTrustedHost) {
        if (entry.deviceId.isBlank() || entry.lastIp.isBlank()) return
        synchronized(lock) {
            val prev = memory[entry.deviceId]
            val smoothedRtt = when {
                entry.avgRttMs <= 0 -> prev?.avgRttMs ?: 0
                prev == null || prev.avgRttMs <= 0 -> entry.avgRttMs
                else -> ((prev.avgRttMs * 3) + entry.avgRttMs) / 4
            }
            memory[entry.deviceId] = entry.copy(avgRttMs = smoothedRtt)
            saveToDiskLocked()
        }
    }

    fun remove(deviceId: String) {
        synchronized(lock) {
            if (memory.remove(deviceId) != null) {
                saveToDiskLocked()
            }
        }
    }

    fun listMostRecent(): List<CachedTrustedHost> = synchronized(lock) {
        memory.values.sortedByDescending { it.lastSeenMs }
    }

    fun get(deviceId: String): CachedTrustedHost? = synchronized(lock) {
        memory[deviceId]
    }

    fun clear() {
        synchronized(lock) {
            memory.clear()
            saveToDiskLocked()
        }
    }

    private fun saveToDiskLocked() {
        val file = storeFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val payload = memory.values.joinToString("\n") { h ->
                listOf(
                    encodeField(h.deviceId),
                    encodeField(h.hostName),
                    encodeField(h.spkiPin),
                    encodeField(h.lastIp),
                    h.lastPort.toString(),
                    h.lastSeenMs.toString(),
                    h.avgRttMs.toString()
                ).joinToString("\t")
            }
            val tmp = File(file.parentFile ?: File("."), "${file.name}.tmp")
            tmp.writeText(payload, StandardCharsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, StandardCharsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private fun loadFromDisk() {
        val file = storeFile ?: return
        if (!file.exists()) return
        synchronized(lock) {
            runCatching {
                file.readLines(StandardCharsets.UTF_8).forEach { line ->
                    if (line.isBlank()) return@forEach
                    val parts = line.split('\t')
                    if (parts.size < 7) return@forEach
                    val entry = CachedTrustedHost(
                        deviceId = decodeField(parts[0]),
                        hostName = decodeField(parts[1]),
                        spkiPin = decodeField(parts[2]),
                        lastIp = decodeField(parts[3]),
                        lastPort = parts[4].toIntOrNull()?.coerceIn(1, 65535) ?: AppVersion.CONTROL_PORT,
                        lastSeenMs = parts[5].toLongOrNull() ?: 0L,
                        avgRttMs = parts[6].toIntOrNull()?.coerceAtLeast(0) ?: 0
                    )
                    if (entry.deviceId.isNotBlank() && entry.lastIp.isNotBlank()) {
                        memory[entry.deviceId] = entry
                    }
                }
            }
        }
    }

    private fun encodeField(raw: String): String =
        raw.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")

    private fun decodeField(raw: String): String =
        raw.replace("\\n", "\n").replace("\\t", "\t").replace("\\\\", "\\")
}

/**
 * Configures 1-RTT TLS 1.3 client `SSLSessionContext` caching while keeping strict SPKI pinning
 * and CVE-2025-66270 post-TLS identity correlation enforced by the caller.
 */
object TlsSessionResumptionConfig {
    const val DEFAULT_SESSION_CACHE_SIZE = 32
    const val DEFAULT_SESSION_TIMEOUT_SECONDS = 60 * 60 * 6 // 6 hours

    fun configureClientSessionContext(
        sslContext: SSLContext,
        cacheSize: Int = DEFAULT_SESSION_CACHE_SIZE,
        timeoutSeconds: Int = DEFAULT_SESSION_TIMEOUT_SECONDS
    ): Boolean = runCatching {
        val sessionCtx = sslContext.clientSessionContext ?: return@runCatching false
        sessionCtx.sessionCacheSize = cacheSize.coerceAtLeast(1)
        sessionCtx.sessionTimeout = timeoutSeconds.coerceAtLeast(60)
        true
    }.getOrDefault(false)
}

/**
 * Parallel 3-lane "Happy Eyeballs" fast-path reconnect engine matching DarkDesk Host (Rust) v2.7:
 * - Lane 1 (`0ms` — USB): `127.0.0.1:5901` (`adb reverse`)
 * - Lane 2 (`<20ms` — Cached IP): direct TCP `SYN` to `last_ip:5901` (400ms timeout, Wi-Fi-bound)
 * - Lane 3 (Fallback — UDP `5901` wake): optional callback sending unicast + subnet broadcast wake
 *
 * Returns the first verified winner and cancels every losing lane immediately.
 */
object FastPathTrustConnect {
    const val DIRECT_TCP_TIMEOUT_MS = 400
    const val OVERALL_RACE_TIMEOUT_MS = 1_200L

    fun buildCandidates(
        cachedHosts: List<CachedTrustedHost>,
        includeUsbLoopback: Boolean = true,
        usbPort: Int = AppVersion.CONTROL_PORT
    ): List<FastPathCandidate> {
        val out = ArrayList<FastPathCandidate>(cachedHosts.size + 1)
        if (includeUsbLoopback) {
            out += FastPathCandidate(
                lane = FastPathLane.USB_LOOPBACK,
                ip = "127.0.0.1",
                port = usbPort,
                hostName = "USB Host"
            )
        }
        cachedHosts.sortedByDescending { it.lastSeenMs }.forEach { host ->
            if (host.lastIp.isNotBlank() && host.lastIp != "127.0.0.1") {
                out += FastPathCandidate(
                    lane = FastPathLane.CACHED_LAN_IP,
                    ip = host.lastIp,
                    port = host.lastPort.coerceIn(1, 65535),
                    expectedDeviceId = host.deviceId,
                    hostName = host.hostName,
                    spkiPin = host.spkiPin
                )
            }
        }
        return out
    }

    /**
     * Determines whether a newly detected link should upgrade the active session (`LAN -> USB`).
     */
    fun shouldUpgradeLink(currentLane: FastPathLane?, incomingLane: FastPathLane): Boolean {
        if (currentLane == null) return true
        return incomingLane == FastPathLane.USB_LOOPBACK && currentLane != FastPathLane.USB_LOOPBACK
    }

    suspend fun raceHappyEyeballs(
        candidates: List<FastPathCandidate>,
        timeoutMs: Long = OVERALL_RACE_TIMEOUT_MS,
        onFireUdpWake: (suspend (List<FastPathCandidate>) -> Unit)? = null,
        probe: suspend (FastPathCandidate) -> Int?
    ): FastPathWinner? = withContext(Dispatchers.IO) {
        if (candidates.isEmpty() && onFireUdpWake == null) return@withContext null

        val resultChannel = Channel<FastPathWinner?>(capacity = (candidates.size + 1).coerceAtLeast(2))
        val raceScope = CoroutineScope(coroutineContext + SupervisorJob())
        var remaining = candidates.size

        try {
            if (onFireUdpWake != null) {
                raceScope.launch {
                    runCatching { onFireUdpWake(candidates.filter { it.lane == FastPathLane.CACHED_LAN_IP }) }
                }
            }
            candidates.forEach { candidate ->
                raceScope.async {
                    val rtt = try {
                        probe(candidate)
                    } catch (_: CancellationException) {
                        null
                    } catch (_: Throwable) {
                        null
                    }
                    resultChannel.trySend(rtt?.let { FastPathWinner(candidate, it.coerceAtLeast(0)) })
                }
            }

            return@withContext withTimeoutOrNull(timeoutMs) {
                var best: FastPathWinner? = null
                while (remaining > 0) {
                    val item = resultChannel.receive()
                    remaining--
                    if (item != null) {
                        // Immediately prefer USB loopback or accept first verified LAN winner
                        best = item
                        raceScope.coroutineContext.cancelChildren()
                        break
                    }
                }
                best
            }
        } finally {
            raceScope.coroutineContext.cancelChildren()
            resultChannel.close()
        }
    }

    fun probeTcpConnect(
        candidate: FastPathCandidate,
        wifiNetwork: Network? = null,
        connectTimeoutMs: Int = DIRECT_TCP_TIMEOUT_MS
    ): Int? {
        val startNs = System.nanoTime()
        return runCatching {
            val socket = Socket()
            socket.use { s ->
                s.tcpNoDelay = true
                if (candidate.lane == FastPathLane.CACHED_LAN_IP && wifiNetwork != null) {
                    runCatching { wifiNetwork.bindSocket(s) }
                }
                s.connect(InetSocketAddress(candidate.ip, candidate.port), connectTimeoutMs)
            }
            ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
        }.getOrNull()
    }
}
