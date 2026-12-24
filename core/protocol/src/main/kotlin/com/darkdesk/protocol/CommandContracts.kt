package com.darkdesk.protocol

import java.util.UUID

/**
 * Pure JVM execution, abort, and command-history contracts shared across `:core:protocol`,
 * `:core:transport`, `:feature:command-deck`, and `:app`.
 */
object ProtocolV27Opcodes {
    const val TYPE_COMMAND_ABORT: Byte = 0x5A
}

enum class CommandExecutionStatus(val wireValue: String, val label: String) {
    FIRING("firing", "Firing"),
    RUNNING("running", "Running"),
    SUCCESS("done", "OK"),
    FAILED("error", "Failed"),
    ABORTED("aborted", "Aborted"),
    PENDING_APPROVAL("pending_approval", "Approval");

    companion object {
        fun fromWire(raw: String?, exitCode: Int = 0): CommandExecutionStatus = when (raw?.trim()?.lowercase()) {
            "firing" -> FIRING
            "running" -> RUNNING
            "aborted", "cancelled", "canceled" -> ABORTED
            "pending_approval" -> PENDING_APPROVAL
            "error", "failed" -> FAILED
            "done", "ok", "success" -> if (exitCode == 0) SUCCESS else FAILED
            else -> if (exitCode == 0) SUCCESS else FAILED
        }
    }
}

data class CommandAbortFrame(
    val execId: String,
    val signal: String = "SIGINT"
)

data class CommandHistoryEntry(
    val execId: String = newExecId(),
    val macroId: String = "",
    val command: String,
    val label: String = command,
    val status: CommandExecutionStatus = CommandExecutionStatus.SUCCESS,
    val exitCode: Int? = null,
    val durationMs: Long = 0L,
    val output: String = "",
    val requiresRoot: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

fun newExecId(prefix: String = "exec"): String =
    "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
