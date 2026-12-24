package com.example.network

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
 * High-level session transport mode for DarkDesk v2.3.1 Command-First architecture.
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
 * Parallel multi-transport auto-connector for DarkDesk v2.3.1.
 *
 * Races USB loopback (`127.0.0.1:5901`), mDNS-discovered hosts, and saved trusted LAN IPs
 * simultaneously, locking onto the first responding mutual-TLS endpoint within [timeoutMs]
 * and immediately cancelling all losing probes.
 */
object UnifiedAutoConnector {

    const val DEFAULT_RACE_TIMEOUT_MS: Long = 290L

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
        probe: suspend (DiscoveredHost) -> Int? = ::defaultTcpProbe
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
                var winner: AutoConnectResult? = null
                var remaining = jobs.size
                while (remaining > 0 && winner == null) {
                    val next = results.tryReceive().getOrNull()
                    if (next != null) {
                        winner = next
                        break
                    }
                    // Wait for the earliest finishing job or incoming result
                    val received = withTimeoutOrNull(25L) { results.receive() }
                    if (received != null) {
                        winner = received
                        break
                    }
                    remaining = jobs.count { !it.isCompleted }
                }
                if (winner == null) {
                    winner = results.tryReceive().getOrNull()
                }
                jobs.forEach { it.cancel() }
                results.close()
                winner
            }
        }
    }

    fun transportLabelFor(host: DiscoveredHost): String = when {
        host.connectionMode == ConnectionMode.USB ||
            host.ipAddress == DarkDeskProtocol.USB_LOOPBACK_HOST -> "USB"
        host.connectionMode == ConnectionMode.TLS -> "TLS"
        host.connectionMode == ConnectionMode.LOCAL_TEST -> "Local"
        else -> "Wi-Fi"
    }

    suspend fun defaultTcpProbe(host: DiscoveredHost): Int? = withContext(Dispatchers.IO) {
        val startNanos = System.nanoTime()
        runCatching {
            Socket().use { socket ->
                val port = if (host.controlPort > 0) host.controlPort else AppVersion.CONTROL_PORT
                socket.connect(InetSocketAddress(host.ipAddress, port), DEFAULT_RACE_TIMEOUT_MS.toInt())
                val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).toInt().coerceAtLeast(1)
                elapsedMs
            }
        }.getOrNull()
    }
}
