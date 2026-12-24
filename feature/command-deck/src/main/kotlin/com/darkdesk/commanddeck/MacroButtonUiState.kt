package com.darkdesk.commanddeck

import com.darkdesk.protocol.newExecId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Deterministic one-click state machine for every DarkDesk macro / command button.
 *
 * Guarantees that **no button can ever remain stuck glowing**:
 * - [Idle]: zero glow, neutral border.
 * - [Firing]: single-shot `250ms` pulse while `0x53` is dispatched.
 * - [Success]: brief `300ms` green/cyan flash, automatically returning to [Idle].
 * - [Failed]: brief `400ms` red flash, automatically returning to [Idle].
 */
sealed interface MacroButtonUiState {
    data object Idle : MacroButtonUiState
    data class Firing(val execId: String) : MacroButtonUiState
    data class Success(val execId: String, val durationMs: Long = 0L) : MacroButtonUiState
    data class Failed(val execId: String, val reason: String = "") : MacroButtonUiState

    val isGlowing: Boolean get() = this !is Idle
}

/**
 * Coroutine-backed controller managing per-button transitions, auto-off flashes,
 * hard `3_000ms` watchdog timeouts, `finally` resets, and `ON_STOP` cleanup.
 */
class MacroButtonController(
    private val scope: CoroutineScope,
    private val firingPulseMs: Long = FIRING_PULSE_MS,
    private val successFlashMs: Long = SUCCESS_FLASH_MS,
    private val failedFlashMs: Long = FAILED_FLASH_MS,
    private val watchdogTimeoutMs: Long = WATCHDOG_TIMEOUT_MS
) {
    private val _states = MutableStateFlow<Map<String, MacroButtonUiState>>(emptyMap())
    val states: StateFlow<Map<String, MacroButtonUiState>> = _states.asStateFlow()

    private val activeJobs = HashMap<String, Job>()
    private val lock = Any()

    /**
     * Dispatches a one-click command with guaranteed auto-reset back to [MacroButtonUiState.Idle].
     *
     * @param trackRemoteCompletion If `false` (fire-and-forget), transitions `Firing (250ms) -> Idle`
     *   immediately after [dispatchAction] completes without waiting for a host response.
     *   If `true`, stays active for at most [watchdogTimeoutMs] (`3_000ms`) before `finally` resets it.
     */
    fun triggerOneClick(
        macroId: String,
        trackRemoteCompletion: Boolean = false,
        execId: String = newExecId("mac"),
        dispatchAction: suspend (execId: String) -> Boolean
    ): String {
        val prevJob: Job?
        synchronized(lock) {
            prevJob = activeJobs.remove(macroId)
        }
        prevJob?.cancel()

        setState(macroId, MacroButtonUiState.Firing(execId))
        val job = scope.launch {
            var completedWithFlash = false
            try {
                withTimeout(watchdogTimeoutMs) {
                    val dispatchedOk = dispatchAction(execId)
                    if (!dispatchedOk) {
                        setState(macroId, MacroButtonUiState.Failed(execId, "Dispatch failed"))
                        delay(failedFlashMs)
                        completedWithFlash = true
                    } else if (!trackRemoteCompletion) {
                        delay(firingPulseMs)
                        completedWithFlash = true
                    } else {
                        // Await remote 0x54 completion up to watchdogTimeoutMs; finally resets cleanly.
                        delay(watchdogTimeoutMs)
                    }
                }
            } catch (_: CancellationException) {
                // Cancelled cleanly by a newer tap, remote completion flash, or ON_STOP.
                return@launch
            } catch (t: Throwable) {
                setState(macroId, MacroButtonUiState.Failed(execId, t.message.orEmpty()))
                delay(failedFlashMs)
                completedWithFlash = true
            } finally {
                synchronized(lock) {
                    activeJobs.remove(macroId)
                }
                resetToIdle(macroId)
            }
        }
        synchronized(lock) {
            activeJobs[macroId] = job
        }
        return execId
    }

    /**
     * Records a host completion result (`0x54`) and flashes briefly before auto-resetting to [Idle].
     */
    fun recordResult(macroId: String, execId: String, ok: Boolean, durationMs: Long = 0L, reason: String = "") {
        val prevJob: Job?
        synchronized(lock) {
            prevJob = activeJobs.remove(macroId)
        }
        prevJob?.cancel()

        val flashJob = scope.launch {
            try {
                if (ok) {
                    setState(macroId, MacroButtonUiState.Success(execId, durationMs))
                    delay(successFlashMs)
                } else {
                    setState(macroId, MacroButtonUiState.Failed(execId, reason))
                    delay(failedFlashMs)
                }
            } finally {
                synchronized(lock) {
                    activeJobs.remove(macroId)
                }
                resetToIdle(macroId)
            }
        }
        synchronized(lock) {
            activeJobs[macroId] = flashJob
        }
    }

    fun resetToIdle(macroId: String) {
        _states.update { current ->
            if (current[macroId] == null || current[macroId] is MacroButtonUiState.Idle) current
            else current - macroId
        }
    }

    /**
     * Cancels every transient pulse/watchdog and clears all buttons back to [MacroButtonUiState.Idle].
     * Call on `Lifecycle.Event.ON_STOP` and disconnect.
     */
    fun resetAllToIdle() {
        val snapshot: List<Job>
        synchronized(lock) {
            snapshot = activeJobs.values.toList()
            activeJobs.clear()
        }
        snapshot.forEach { it.cancel() }
        _states.value = emptyMap()
    }

    fun currentState(macroId: String): MacroButtonUiState =
        _states.value[macroId] ?: MacroButtonUiState.Idle

    private fun setState(macroId: String, state: MacroButtonUiState) {
        _states.update { it + (macroId to state) }
    }

    companion object {
        const val FIRING_PULSE_MS = 250L
        const val SUCCESS_FLASH_MS = 300L
        const val FAILED_FLASH_MS = 400L
        const val WATCHDOG_TIMEOUT_MS = 3_000L
    }
}
