package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.example.AppVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import java.net.Socket

/**
 * High-level session transport mode for DarkDesk Command-First architecture.
 */
enum class SessionTransportMode(val badgeLabel: String) {
    OFFLINE("Offline"),
    CONNECTING("Connecting"),
    CONTROL_ACTIVE("Control Ready"),
    DISPLAY_ACTIVE("Display Live")
}

/**
 * Winning transport candidate returned by [UnifiedAutoConnector.raceTransports].
 */
data class AutoConnectResult(
    val host: DiscoveredHost,
    val transportLabel: String,
    val rttMs: Int
)

/**
 * Parallel multi-transport auto-connector for DarkDesk.
 *
 * Races USB loopback (`127.0.0.1:5901`), mDNS-discovered hosts, and saved trusted LAN IPs
 * simultaneously, binding non-loopback probes to the active Wi-Fi [Network] when available so
 * LAN checks never route over cellular data, and immediately cancelling all losing probes.
 */
object UnifiedAutoConnector {

    const val DEFAULT_RACE_TIMEOUT_MS: Long = 290L
    const val BASE_BACKOFF_MS: Long = 250L
    const val MAX_BACKOFF_MS: Long = 15_000L

    /**
     * Computes exponential reconnect backoff with bounded deterministic or random jitter.
     */
    fun computeBackoffDelayMs(
        attempt: Int,
        baseMs: Long = BASE_BACKOFF_MS,
        maxMs: Long = MAX_BACKOFF_MS,
        jitterFraction: Double = 0.0
    ): Long {
        val safeAttempt = attempt.coerceIn(0, 10)
        val exp = baseMs.coerceAtLeast(1L) shl safeAttempt
        val clamped = exp.coerceAtMost(maxMs.coerceAtLeast(baseMs))
        val clampedJitter = jitterFraction.coerceIn(-0.25, 0.25)
        val jittered = (clamped.toDouble() * (1.0 + clampedJitter)).toLong()
        return jittered.coerceIn(baseMs.coerceAtLeast(1L) / 2L, maxMs.coerceAtLeast(baseMs))
    }

    /**
     * Returns the active Wi-Fi [Network] from [ConnectivityManager], or `null` if unavailable.
     */
    @Suppress("DEPRECATION")
    fun findActiveWifiNetwork(context: Context): Network? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val active = cm.activeNetwork
        if (active != null && isWifiNetwork(cm, active)) return active
        return cm.allNetworks.firstOrNull { isWifiNetwork(cm, it) }
    }

    private fun isWifiNetwork(cm: ConnectivityManager, network: Network): Boolean {
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    /**
     * Returns `true` for USB adb-reverse loopback addresses that must never bind to Wi-Fi.
     */
    fun isLoopbackHost(ipAddress: String): Boolean {
        val trimmed = ipAddress.trim()
        return trimmed == DarkDeskProtocol.USB_LOOPBACK_HOST ||
            trimmed == "localhost" ||
            trimmed == "::1"
    }

    /**
     * Builds deduplicated candidate hosts ordered with USB loopback first (for deterministic
     * tie-breaking), followed by mDNS-discovered hosts, then saved trusted LAN IPs.
     */
    fun buildCandidates(
        usbHost: DiscoveredHost?,
        mdnsHosts: List<DiscoveredHost>,
        trustedHosts: List<DiscoveredHost>
    ): List<DiscoveredHost> {
        val seen = LinkedHashSet<String>()
        val result = ArrayList<DiscoveredHost>()

        fun addCandidate(candidate: DiscoveredHost) {
            val ip = candidate.ipAddress.trim()
            if (ip.isEmpty()) return
            val key = "$ip:${candidate.controlPort}"
            if (seen.add(key)) {
                result.add(candidate)
            }
        }

        usbHost?.let(::addCandidate)
        mdnsHosts.forEach(::addCandidate)
        trustedHosts.forEach(::addCandidate)
        return result
    }

    /**
     * Races all [candidates] in parallel and returns the first candidate whose probe succeeds,
     * cancelling remaining probes as soon as a winner responds or [timeoutMs] elapses.
     */
    suspend fun raceTransports(
        candidates: List<DiscoveredHost>,
        timeoutMs: Long = DEFAULT_RACE_TIMEOUT_MS,
        wifiNetwork: Network? = null,
        probe: suspend (DiscoveredHost) -> Int? = { host -> defaultTcpProbe(host, wifiNetwork) }
    ): AutoConnectResult? {
        if (candidates.isEmpty()) return null
        return withTimeoutOrNull(timeoutMs) {
            coroutineScope {
                val results = Channel<AutoConnectResult>(capacity = candidates.size)
                val jobs = candidates.map { candidate ->
                    async {
                        val rtt = runCatching { probe(candidate) }.getOrNull()
                        if (rtt != null && rtt >= 0) {
                            results.trySend(
                                AutoConnectResult(
                                    host = candidate.copy(latencyMs = rtt),
                                    transportLabel = transportLabelFor(candidate),
                                    rttMs = rtt
                                )
                            )
                        }
                    }
                }
                fun drainFastest(initial: AutoConnectResult): AutoConnectResult {
                    var best = initial
                    while (true) {
                        val extra = results.tryReceive().getOrNull() ?: break
                        if (extra.rttMs < best.rttMs) best = extra
                    }
                    return best
                }
                var winner: AutoConnectResult? = null
                var remaining = jobs.size
                while (remaining > 0 && winner == null) {
                    val next = results.tryReceive().getOrNull()
                    if (next != null) {
                        winner = drainFastest(next)
                        break
                    }
                    // Wait for the earliest finishing job or incoming result
                    val received = withTimeoutOrNull(25L) { results.receive() }
                    if (received != null) {
                        winner = drainFastest(received)
                        break
                    }
                    remaining = jobs.count { !it.isCompleted }
                }
                if (winner == null) {
                    winner = results.tryReceive().getOrNull()?.let(::drainFastest)
                }
                jobs.forEach { it.cancel() }
                results.close()
                winner
            }
        }
    }

    fun transportLabelFor(host: DiscoveredHost): String = when {
        host.connectionMode == ConnectionMode.USB ||
            isLoopbackHost(host.ipAddress) -> "USB"
        host.connectionMode == ConnectionMode.TLS -> "TLS"
        host.connectionMode == ConnectionMode.LOCAL_TEST -> "Local"
        else -> "Wi-Fi"
    }

    suspend fun defaultTcpProbe(
        host: DiscoveredHost,
        wifiNetwork: Network? = null
    ): Int? = withContext(Dispatchers.IO) {
        val startNanos = System.nanoTime()
        runCatching {
            Socket().use { socket ->
                if (wifiNetwork != null && !isLoopbackHost(host.ipAddress)) {
                    runCatching { wifiNetwork.bindSocket(socket) }
                }
                val port = if (host.controlPort > 0) host.controlPort else AppVersion.CONTROL_PORT
                socket.connect(InetSocketAddress(host.ipAddress, port), DEFAULT_RACE_TIMEOUT_MS.toInt())
                val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).toInt().coerceAtLeast(1)
                elapsedMs
            }
        }.getOrNull()
    }
}
