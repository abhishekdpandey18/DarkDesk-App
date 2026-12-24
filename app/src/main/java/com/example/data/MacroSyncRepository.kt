package com.example.data

import com.example.network.ControlPacket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/**
 * Pure conflict-resolution and bidirectional sync coordinator for DarkDesk v1.9 macros.
 * Works directly on top of [DarkDeskDataStore] with an offline mutation queue and
 * last-write-wins (`updatedAtMs`) merging across Android and Linux PC.
 */
class MacroSyncRepository(
    private val dataStore: DarkDeskDataStore,
    private val onSendPacket: (ControlPacket) -> Boolean,
    private val onRefreshTiles: () -> Unit = {}
) {
    private val _executionStates = MutableStateFlow<Map<String, MacroExecutionState>>(emptyMap())
    val executionStates: StateFlow<Map<String, MacroExecutionState>> = _executionStates.asStateFlow()

    private val _lastSyncEpochMs = MutableStateFlow<Long?>(null)
    val lastSyncEpochMs: StateFlow<Long?> = _lastSyncEpochMs.asStateFlow()

    private val _activeRevisionHash = MutableStateFlow("")
    val activeRevisionHash: StateFlow<String> = _activeRevisionHash.asStateFlow()

    suspend fun upsertLocal(macro: UnifiedMacro, isHostConnected: Boolean): UnifiedMacro {
        val current = dataStore.unifiedMacrosFlow.first()
        val now = System.currentTimeMillis()
        val isNewHostCmd = macro.type == MacroActionType.HOST_COMMAND && current.none { it.id == macro.id }
        val normalized = macro.copy(
            updatedAtMs = now,
            pendingHostApproval = if (isNewHostCmd) true else macro.pendingHostApproval
        )

        // Ensure Quick Settings tile slots (1..4) remain uniquely assigned
        val updated = current
            .map { existing ->
                if (normalized.qsSlot in 1..4 && existing.id != normalized.id && existing.qsSlot == normalized.qsSlot) {
                    existing.copy(qsSlot = 0, updatedAtMs = now)
                } else existing
            }
            .let { list ->
                val idx = list.indexOfFirst { it.id == normalized.id }
                if (idx >= 0) list.toMutableList().apply { set(idx, normalized) }
                else list + normalized.copy(order = list.size)
            }
            .sortedBy { it.order }

        persistAndNotify(updated)

        val packet = ControlPacket.MacroUpsert(
            macroId = normalized.id,
            macroJson = UnifiedMacroSerializer.encodeOne(normalized),
            requiresHostApproval = normalized.type == MacroActionType.HOST_COMMAND,
            updatedAtMs = now
        )
        if (isHostConnected && onSendPacket(packet)) {
            _lastSyncEpochMs.value = now
        } else {
            enqueueOffline(MacroSyncQueueEntry("UPSERT", normalized.id, packet.macroJson, now))
        }
        return normalized
    }

    suspend fun deleteLocal(macroId: String, isHostConnected: Boolean) {
        val current = dataStore.unifiedMacrosFlow.first()
        val updated = current.filterNot { it.id == macroId }.mapIndexed { idx, m -> m.copy(order = idx) }
        persistAndNotify(updated)
        _executionStates.update { it - macroId }

        val packet = ControlPacket.MacroDelete(macroId)
        if (isHostConnected && onSendPacket(packet)) {
            _lastSyncEpochMs.value = System.currentTimeMillis()
        } else {
            enqueueOffline(MacroSyncQueueEntry("DELETE", macroId, "", System.currentTimeMillis()))
        }
    }

    suspend fun reorderLocal(fromIndex: Int, delta: Int, isHostConnected: Boolean) {
        val current = dataStore.unifiedMacrosFlow.first().toMutableList()
        val target = (fromIndex + delta).coerceIn(0, current.lastIndex)
        if (fromIndex !in current.indices || fromIndex == target) return
        val item = current.removeAt(fromIndex)
        current.add(target, item)
        val now = System.currentTimeMillis()
        val reindexed = current.mapIndexed { idx, m -> m.copy(order = idx, updatedAtMs = now) }
        persistAndNotify(reindexed)
        if (isHostConnected) pushFullCatalog()
    }

    suspend fun resetToDefaults(isHostConnected: Boolean) {
        val defaults = UnifiedMacroPresets.defaultCatalog()
        persistAndNotify(defaults)
        _executionStates.value = emptyMap()
        if (isHostConnected) pushFullCatalog()
    }

    suspend fun pushFullCatalog(): Boolean {
        val list = dataStore.unifiedMacrosFlow.first()
        val hash = UnifiedMacroSerializer.computeRevisionHash(list)
        _activeRevisionHash.value = hash
        val ok = onSendPacket(
            ControlPacket.MacroCatalogSync(
                revisionHash = hash,
                updatedAtMs = System.currentTimeMillis(),
                macrosJson = UnifiedMacroSerializer.encodeList(list)
            )
        )
        if (ok) _lastSyncEpochMs.value = System.currentTimeMillis()
        return ok
    }

    suspend fun flushOfflineQueue() {
        val queue = dataStore.macroSyncQueueFlow.first()
        if (queue.isEmpty()) {
            pushFullCatalog()
            return
        }
        val remaining = mutableListOf<MacroSyncQueueEntry>()
        for (entry in queue) {
            val sent = when (entry.op) {
                "DELETE" -> onSendPacket(ControlPacket.MacroDelete(entry.macroId))
                else -> onSendPacket(
                    ControlPacket.MacroUpsert(
                        macroId = entry.macroId,
                        macroJson = entry.macroJson,
                        requiresHostApproval = false,
                        updatedAtMs = entry.updatedAtMs
                    )
                )
            }
            if (!sent) remaining += entry
        }
        dataStore.saveMacroSyncQueue(remaining)
        if (remaining.isEmpty()) {
            pushFullCatalog()
        }
    }

    suspend fun handleIncomingCatalog(packet: ControlPacket.MacroCatalogSync) {
        val local = dataStore.unifiedMacrosFlow.first()
        val remote = UnifiedMacroSerializer.decodeList(packet.macrosJson, fallbackToDefaults = false)
        val merged = mergeCatalogsLww(local, remote)
        persistAndNotify(merged)
        _lastSyncEpochMs.value = System.currentTimeMillis()
    }

    suspend fun handleIncomingUpsert(packet: ControlPacket.MacroUpsert) {
        val incoming = UnifiedMacroSerializer.decodeOne(packet.macroJson) ?: return
        val local = dataStore.unifiedMacrosFlow.first()
        val existing = local.firstOrNull { it.id == incoming.id }
        if (existing != null) {
            if (existing.updatedAtMs > incoming.updatedAtMs) return
            if (existing.updatedAtMs == incoming.updatedAtMs &&
                canonicalTieKey(existing) >= canonicalTieKey(incoming)
            ) {
                return
            }
        }
        val updated = (local.filterNot { it.id == incoming.id } + incoming.copy(pendingHostApproval = packet.requiresHostApproval))
            .sortedBy { it.order }
        persistAndNotify(updated)
        _lastSyncEpochMs.value = System.currentTimeMillis()
    }

    suspend fun handleIncomingDelete(packet: ControlPacket.MacroDelete) {
        val local = dataStore.unifiedMacrosFlow.first()
        val updated = local.filterNot { it.id == packet.macroId }.mapIndexed { idx, m -> m.copy(order = idx) }
        persistAndNotify(updated)
        _executionStates.update { it - packet.macroId }
        _lastSyncEpochMs.value = System.currentTimeMillis()
    }

    fun markExecutionStarted(macroId: String) {
        _executionStates.update { map ->
            map + (macroId to MacroExecutionState(macroId = macroId, phase = MacroRunPhase.RUNNING))
        }
        onRefreshTiles()
    }

    fun markExecutionResult(macroId: String, ok: Boolean, exitCode: Int = if (ok) 0 else 1, stdout: String = "", stderr: String = "", durationMs: Long = 0L) {
        _executionStates.update { map ->
            map + (
                macroId to MacroExecutionState(
                    macroId = macroId,
                    phase = if (ok) MacroRunPhase.SUCCESS else MacroRunPhase.ERROR,
                    exitCode = exitCode,
                    stdout = stdout,
                    stderr = stderr,
                    durationMs = durationMs
                )
            )
        }
        onRefreshTiles()
    }

    fun handleIncomingOutput(packet: ControlPacket.MacroCommandOutput) {
        _executionStates.update { map ->
            val prev = map[packet.macroId]
            val phase = when (packet.status.lowercase()) {
                "running" -> MacroRunPhase.RUNNING
                "pending_approval" -> MacroRunPhase.PENDING_APPROVAL
                "error" -> MacroRunPhase.ERROR
                else -> if (packet.exitCode == 0) MacroRunPhase.SUCCESS else MacroRunPhase.ERROR
            }
            val nextStdout = if (packet.status == "running" && prev != null) prev.stdout + packet.stdoutChunk else packet.stdoutChunk.ifEmpty { prev?.stdout.orEmpty() }
            val nextStderr = if (packet.status == "running" && prev != null) prev.stderr + packet.stderrChunk else packet.stderrChunk.ifEmpty { prev?.stderr.orEmpty() }
            map + (
                packet.macroId to MacroExecutionState(
                    macroId = packet.macroId,
                    phase = phase,
                    exitCode = packet.exitCode,
                    stdout = nextStdout,
                    stderr = nextStderr,
                    durationMs = packet.durationMs
                )
            )
        }
        onRefreshTiles()
    }

    fun clearExecutionState(macroId: String) {
        _executionStates.update { it - macroId }
        onRefreshTiles()
    }

    fun resetAllExecutionStates() {
        if (_executionStates.value.isNotEmpty()) {
            _executionStates.value = emptyMap()
            onRefreshTiles()
        }
    }

    private suspend fun enqueueOffline(entry: MacroSyncQueueEntry) {
        val current = dataStore.macroSyncQueueFlow.first()
        val deduped = current.filterNot { it.macroId == entry.macroId } + entry
        dataStore.saveMacroSyncQueue(deduped)
    }

    private suspend fun persistAndNotify(list: List<UnifiedMacro>) {
        dataStore.saveUnifiedMacros(list)
        _activeRevisionHash.value = UnifiedMacroSerializer.computeRevisionHash(list)
        onRefreshTiles()
    }

    companion object {
        /**
         * Pure Last-Write-Wins merge preferring the entry with the newer `updatedAtMs`.
         */
        fun mergeCatalogsLww(
            local: List<UnifiedMacro>,
            remote: List<UnifiedMacro>
        ): List<UnifiedMacro> {
            val merged = linkedMapOf<String, UnifiedMacro>()
            local.forEach { merged[it.id] = it }
            remote.forEach { r ->
                val existing = merged[r.id]
                if (existing == null ||
                    r.updatedAtMs > existing.updatedAtMs ||
                    (r.updatedAtMs == existing.updatedAtMs && canonicalTieKey(r) > canonicalTieKey(existing))
                ) {
                    merged[r.id] = r
                }
            }
            return merged.values.sortedBy { it.order }
        }

        private fun canonicalTieKey(m: UnifiedMacro): String =
            "${m.label}|${m.type.id}|${m.keyChord}|${m.command}|${m.scriptPath}|${m.cwd}|${m.qsSlot}|${m.order}"
    }
}
