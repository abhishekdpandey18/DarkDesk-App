package com.example.data

import com.example.network.BatteryPayload
import com.example.network.ControlPacket
import com.example.network.HandshakeInfo
import com.example.network.MediaStatePayload
import com.example.network.SystemStatsPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import java.util.concurrent.ConcurrentHashMap

/**
 * Lifecycle-safe Companion Mode state repository maintaining:
 * - Last-known system stats, battery, and media state (retained across brief disconnects / onStop).
 * - 60-second rolling sparkline/graph history buffers per [StatTileId].
 * - Heartbeat / Online / Stale / Offline health state and handshake capabilities.
 * - Client-side per-button rate guard (200ms debounce / max 5 triggers per second).
 */
class CompanionRepository(
    scope: CoroutineScope,
    dataStore: DarkDeskDataStore
) {
    private val _systemStats = MutableStateFlow<SystemStatsPayload?>(null)
    val systemStats: StateFlow<SystemStatsPayload?> = _systemStats.asStateFlow()

    private val _battery = MutableStateFlow<BatteryPayload?>(null)
    val battery: StateFlow<BatteryPayload?> = _battery.asStateFlow()

    private val _mediaState = MutableStateFlow<MediaStatePayload?>(null)
    val mediaState: StateFlow<MediaStatePayload?> = _mediaState.asStateFlow()

    private val _statHistories = MutableStateFlow<Map<StatTileId, StatHistorySeries>>(emptyMap())
    val statHistories: StateFlow<Map<StatTileId, StatHistorySeries>> = _statHistories.asStateFlow()

    private val _hostStatus = MutableStateFlow(HostStatusSnapshot())
    val hostStatus: StateFlow<HostStatusSnapshot> = _hostStatus.asStateFlow()

    private val _handshakeInfo = MutableStateFlow<HandshakeInfo?>(null)
    val handshakeInfo: StateFlow<HandshakeInfo?> = _handshakeInfo.asStateFlow()

    private val _latestActionFeedback = MutableStateFlow<ActionFeedbackBanner?>(null)
    val latestActionFeedback: StateFlow<ActionFeedbackBanner?> = _latestActionFeedback.asStateFlow()

    val pinnedStatTiles: StateFlow<List<StatTileId>> = dataStore.pinnedStatTilesFlow.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val actionButtons: StateFlow<List<CompanionActionButton>> = dataStore.companionActionsFlow.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CompanionPresets.defaultButtons()
    )

    private val lastTriggerTimes = ConcurrentHashMap<String, ArrayDeque<Long>>()

    fun onSystemStats(stats: SystemStatsPayload) {
        _systemStats.value = stats
        markHostSeen(rttMs = _hostStatus.value.rttMs)

        val current = _statHistories.value.toMutableMap()
        current[StatTileId.CPU] = appendHistory(current[StatTileId.CPU], stats.cpu)
        current[StatTileId.MEMORY] = appendHistory(current[StatTileId.MEMORY], stats.ramPercent)
        stats.gpuUtil?.let { gpu ->
            current[StatTileId.GPU] = appendHistory(current[StatTileId.GPU], gpu)
        }
        current[StatTileId.DISK] = appendHistory(current[StatTileId.DISK], stats.diskUsed)
        current[StatTileId.NETWORK] = appendHistory(
            current[StatTileId.NETWORK],
            stats.netDownMbps,
            stats.netUpMbps
        )
        current[StatTileId.UPTIME] = appendHistory(
            current[StatTileId.UPTIME],
            (stats.uptimeSeconds / 60f)
        )
        _statHistories.value = current
    }

    fun onBattery(payload: BatteryPayload) {
        _battery.value = payload
        markHostSeen(rttMs = _hostStatus.value.rttMs)
    }

    fun onMediaState(payload: MediaStatePayload) {
        _mediaState.value = payload
        markHostSeen(rttMs = _hostStatus.value.rttMs)
    }

    fun onActionResult(result: ControlPacket.ActionResult) {
        _latestActionFeedback.value = ActionFeedbackBanner(
            actionId = result.actionId,
            message = result.message.ifBlank { if (result.isOk) "Done" else "Rejected" },
            isOk = result.isOk
        )
        markHostSeen(rttMs = _hostStatus.value.rttMs)
    }

    fun clearActionFeedback() {
        _latestActionFeedback.value = null
    }

    fun onHandshake(info: HandshakeInfo) {
        _handshakeInfo.value = info
    }

    fun clearHandshake() {
        _handshakeInfo.value = null
    }

    fun markHostSeen(rttMs: Int? = null, nowMillis: Long = System.currentTimeMillis()) {
        _hostStatus.value = HostStatusSnapshot(
            health = HostHealthState.ONLINE,
            rttMs = rttMs ?: _hostStatus.value.rttMs,
            lastSeenMillis = nowMillis
        )
    }

    fun markHostDisconnected() {
        val current = _hostStatus.value
        _hostStatus.value = current.copy(health = HostHealthState.OFFLINE, rttMs = null)
    }

    fun evaluateHostHealth(isConnected: Boolean, nowMillis: Long = System.currentTimeMillis()) {
        if (!isConnected) {
            if (_hostStatus.value.health != HostHealthState.OFFLINE) {
                _hostStatus.value = _hostStatus.value.copy(health = HostHealthState.OFFLINE, rttMs = null)
            }
            return
        }
        val lastSeen = _hostStatus.value.lastSeenMillis ?: run {
            _hostStatus.value = _hostStatus.value.copy(health = HostHealthState.ONLINE, lastSeenMillis = nowMillis)
            return
        }
        val elapsed = nowMillis - lastSeen
        val nextHealth = when {
            elapsed >= OFFLINE_AFTER_MS -> HostHealthState.OFFLINE
            elapsed >= STALE_AFTER_MS -> HostHealthState.STALE
            else -> HostHealthState.ONLINE
        }
        if (nextHealth != _hostStatus.value.health) {
            _hostStatus.value = _hostStatus.value.copy(health = nextHealth)
        }
    }

    /**
     * Enforces 200ms debounce and max 5 triggers per rolling 1-second window per button.
     */
    fun canTriggerAction(actionId: String, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val deque = lastTriggerTimes.getOrPut(actionId) { ArrayDeque() }
        synchronized(deque) {
            val last = deque.lastOrNull()
            if (last != null && nowMillis - last < DEBOUNCE_MS) {
                return false
            }
            while (deque.isNotEmpty() && nowMillis - deque.first() > WINDOW_MS) {
                deque.removeFirst()
            }
            if (deque.size >= MAX_PER_SECOND) {
                return false
            }
            deque.addLast(nowMillis)
            return true
        }
    }

    private fun appendHistory(
        existing: StatHistorySeries?,
        primary: Float,
        secondary: Float? = null
    ): StatHistorySeries {
        val nextPrimary = ((existing?.samples ?: emptyList()) + primary).takeLast(HISTORY_CAPACITY)
        val nextSecondary = if (secondary != null) {
            ((existing?.secondarySamples ?: emptyList()) + secondary).takeLast(HISTORY_CAPACITY)
        } else {
            existing?.secondarySamples ?: emptyList()
        }
        return StatHistorySeries(samples = nextPrimary, secondarySamples = nextSecondary)
    }

    companion object {
        const val HISTORY_CAPACITY = 60
        private const val STALE_AFTER_MS = 4_000L
        private const val OFFLINE_AFTER_MS = 10_000L
        private const val DEBOUNCE_MS = 200L
        private const val WINDOW_MS = 1_000L
        private const val MAX_PER_SECOND = 5
    }
}
