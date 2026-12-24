package com.darkdesk.commanddeck

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darkdesk.protocol.CommandExecutionStatus

/**
 * Lightweight ANSI SGR parser producing plain stripped text for clipboard copy and styled
 * [AnnotatedString] output for the Live PTY Terminal sheet.
 */
object AnsiTextParser {
    private val ANSI_REGEX = Regex("""\u001B\[([0-9;]*)m""")

    fun stripAnsi(input: String): String = ANSI_REGEX.replace(input, "")

    fun parseToAnnotatedString(input: String, defaultColor: Color): AnnotatedString = buildAnnotatedString {
        var currentColor = defaultColor
        var isBold = false
        var cursor = 0
        ANSI_REGEX.findAll(input).forEach { match ->
            if (match.range.first > cursor) {
                val segment = input.substring(cursor, match.range.first)
                val start = length
                append(segment)
                addStyle(
                    SpanStyle(
                        color = currentColor,
                        fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal
                    ),
                    start,
                    length
                )
            }
            val codes = match.groupValues[1]
                .split(';')
                .filter { it.isNotEmpty() }
                .mapNotNull { it.toIntOrNull() }
                .ifEmpty { listOf(0) }
            codes.forEach { code ->
                when (code) {
                    0 -> {
                        currentColor = defaultColor
                        isBold = false
                    }
                    1 -> isBold = true
                    22 -> isBold = false
                    30 -> currentColor = Color(0xFF7D8590)
                    31, 91 -> currentColor = Color(0xFFFF6B6B)
                    32, 92 -> currentColor = Color(0xFF51CF66)
                    33, 93 -> currentColor = Color(0xFFFCC419)
                    34, 94 -> currentColor = Color(0xFF5C9DFF)
                    35, 95 -> currentColor = Color(0xFFCC5DE8)
                    36, 96 -> currentColor = Color(0xFF22D3EE)
                    37, 97 -> currentColor = defaultColor
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < input.length) {
            val start = length
            append(input.substring(cursor))
            addStyle(
                SpanStyle(
                    color = currentColor,
                    fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal
                ),
                start,
                length
            )
        }
    }
}

/**
 * Collapsible monospace Live PTY Terminal sheet rendering ANSI-colored `0x54` output
 * with a 1-tap `Stop (Ctrl+C)` pill tied to [execId] and clipboard copy action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LivePtyTerminalSheet(
    title: String,
    execId: String,
    command: String,
    output: String,
    status: CommandExecutionStatus,
    exitCode: Int?,
    durationMs: Long,
    onAbortCtrlC: (execId: String) -> Unit,
    onCopyOutput: (plainText: String) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val styledOutput = remember(output, cs.onSurface) {
        AnsiTextParser.parseToAnnotatedString(output.ifEmpty { "Waiting for output…" }, cs.onSurface)
    }
    val plainOutput = remember(output) { AnsiTextParser.stripAnsi(output) }
    val isRunning = status == CommandExecutionStatus.RUNNING || status == CommandExecutionStatus.FIRING

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { "Live Terminal" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface
                    )
                    val meta = buildString {
                        append(status.label)
                        if (exitCode != null) append(" · Exit $exitCode")
                        if (durationMs > 0L) append(" · ${durationMs}ms")
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = when (status) {
                            CommandExecutionStatus.SUCCESS -> cs.tertiary
                            CommandExecutionStatus.FAILED, CommandExecutionStatus.ABORTED -> cs.error
                            else -> cs.primary
                        }
                    )
                }

                IconButton(
                    onClick = { onCopyOutput(plainOutput) },
                    modifier = Modifier.testTag("pty_copy_output_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy Output",
                        tint = cs.onSurfaceVariant
                    )
                }
            }

            if (command.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "$ $command",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = cs.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 380.dp)
            ) {
                Text(
                    text = styledOutput,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(14.dp)
                        .background(Color.Transparent)
                        .testTag("pty_output_text")
                )
            }

            if (isRunning && execId.isNotBlank()) {
                FilledTonalButton(
                    onClick = { onAbortCtrlC(execId) },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = cs.errorContainer,
                        contentColor = cs.onErrorContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pty_abort_ctrl_c_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "Stop Ctrl+C",
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    Text("Stop (Ctrl+C)")
                }
            }
        }
    }
}
