package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.AppVersion
import com.example.util.DiagnosticStatus
import com.example.util.HardwareDiagnosticReport
import com.example.DarkDeskViewModel
import com.example.data.AccessRole
import com.example.data.AuditLogEntry
import com.example.data.ClipboardHistoryEntry
import com.example.data.QuickNoteItem
import com.example.data.TaskItem
import com.example.data.TextSnippet
import com.example.data.V17LiveState
import com.example.security.VaultFileEntry
import com.example.ui.theme.DarkDeskThemeTokens

@Composable
internal fun ProductivityHubSheet(
    state: V17LiveState,
    tasks: List<TaskItem>,
    notes: List<QuickNoteItem>,
    viewModel: DarkDeskViewModel
) {
    val c = DarkDeskThemeTokens.colors
    var tab by remember { mutableIntStateOf(0) }
    var taskText by remember { mutableStateOf("") }
    var noteTitle by remember { mutableStateOf("") }
    var noteBody by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeaderRow("Productivity")
        HubTabRow(listOf("Focus", "Tasks", "Notes", "Apps"), tab) { tab = it }

        when (tab) {
            0 -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = c.bgSurfaceInteractive
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = state.pomodoro.phase.replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelMedium,
                            color = c.accentContent
                        )
                        Text(
                            text = state.pomodoro.formattedTime,
                            style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                            color = c.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OneUiPillButton(if (state.pomodoro.running) "Pause" else "Start", onClick = { viewModel.togglePomodoroRunning() })
                            OneUiPillButton("Reset", variant = PillButtonVariant.SECONDARY, onClick = { viewModel.resetPomodoro() })
                        }
                    }
                }
                HubCardRow("Focus Mode", if (state.focusModeOn) "Active · DND" else "Off") {
                    OneUiSwitch(state.focusModeOn, { viewModel.toggleFocusMode() })
                }
                HubCardRow(
                    "Meeting Mode",
                    if (state.meetingActive) "%02d:%02d".format(state.meetingElapsedSec / 60, state.meetingElapsedSec % 60) else "Off"
                ) {
                    OneUiSwitch(state.meetingActive, { viewModel.toggleMeetingMode() })
                }
            }
            1 -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = taskText, onValueChange = { taskText = it }, label = { Text("New Task") }, singleLine = true, modifier = Modifier.weight(1f))
                    OneUiPillButton("Add", onClick = { viewModel.addTask(taskText); taskText = "" })
                }
                if (tasks.isEmpty()) HubEmptyState("No Tasks")
                tasks.forEach { t ->
                    HubCardRow(t.title, if (t.done) "Done" else "Open") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OneUiSwitch(t.done, { viewModel.toggleTaskDone(t.id) })
                            IconButton(onClick = { viewModel.deleteTask(t.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = c.statusError)
                            }
                        }
                    }
                }
            }
            2 -> {
                OutlinedTextField(value = noteTitle, onValueChange = { noteTitle = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = noteBody, onValueChange = { noteBody = it }, label = { Text("Quick Note") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                OneUiPillButton("Save Note", onClick = {
                    viewModel.addNote(noteTitle, noteBody)
                    noteTitle = ""
                    noteBody = ""
                }, modifier = Modifier.fillMaxWidth())
                notes.forEach { n ->
                    HubCardRow(n.title, n.body.take(40)) {
                        IconButton(onClick = { viewModel.deleteNote(n.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = c.statusError)
                        }
                    }
                }
            }
            else -> {
                if (state.appTimeStats.isEmpty()) HubEmptyState("No Usage Data")
                state.appTimeStats.forEach { a ->
                    HubCardRow(a.appName, "${a.minutes} min")
                }
            }
        }
    }
}

@Composable
internal fun SecurityVaultHubSheet(
    state: V17LiveState,
    vaultEntries: List<VaultFileEntry>,
    auditLog: List<AuditLogEntry>,
    activeHostId: String?,
    viewModel: DarkDeskViewModel
) {
    val c = DarkDeskThemeTokens.colors
    var tab by remember { mutableIntStateOf(0) }
    var secretName by remember { mutableStateOf("") }
    var secretVal by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeaderRow("Security & Vault")
        HubTabRow(listOf("Vault", "Roles", "Audit"), tab) { tab = it }

        when (tab) {
            0 -> {
                if (state.vaultLocked) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = c.accentContent, modifier = Modifier.size(40.dp))
                        Text("AES-256-GCM Locked", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        OneUiPillButton("Unlock Vault", onClick = { viewModel.unlockVault() })
                    }
                } else {
                    OutlinedTextField(value = secretName, onValueChange = { secretName = it }, label = { Text("Secret Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = secretVal, onValueChange = { secretVal = it }, label = { Text("Value") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OneUiPillButton("Encrypt", onClick = {
                            viewModel.addVaultSecret(secretName, secretVal)
                            secretName = ""
                            secretVal = ""
                        }, modifier = Modifier.weight(1f))
                        OneUiPillButton("Lock", variant = PillButtonVariant.SECONDARY, onClick = { viewModel.lockVault() }, modifier = Modifier.weight(1f))
                    }
                    vaultEntries.forEach { e ->
                        HubCardRow(e.name, "${e.sizeBytes} B") {
                            Row {
                                IconButton(onClick = { viewModel.copyVaultSecret(e.name) }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = c.accentContent)
                                }
                                IconButton(onClick = { viewModel.deleteVaultSecret(e.name) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = c.statusError)
                                }
                            }
                        }
                    }
                    if (vaultEntries.isNotEmpty()) {
                        OneUiPillButton("Wipe Vault", variant = PillButtonVariant.DESTRUCTIVE, onClick = { viewModel.wipeVaultAll() }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            1 -> {
                Text("Access Profile", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    AccessRole.entries.forEach { role ->
                        HubChip(role.label, state.activeRole == role) {
                            viewModel.updateHostRole(activeHostId ?: "default", role)
                        }
                    }
                }
                OneUiPillButton("Rotate TLS Keys", variant = PillButtonVariant.SECONDARY, onClick = { viewModel.rotateKeysNow() }, modifier = Modifier.fillMaxWidth())
                OneUiPillButton("Panic Lock", variant = PillButtonVariant.DESTRUCTIVE, onClick = { viewModel.triggerPanicLock("sheet") }, modifier = Modifier.fillMaxWidth())
            }
            else -> {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OneUiPillButton("Clear", variant = PillButtonVariant.GHOST, onClick = { viewModel.clearAuditLog() })
                }
                if (auditLog.isEmpty()) HubEmptyState("No Events")
                auditLog.take(25).forEach { entry ->
                    HubCardRow(entry.summary, entry.category.uppercase())
                }
            }
        }
    }
}

@Composable
internal fun HealthReportsHubSheet(
    state: V17LiveState,
    viewModel: DarkDeskViewModel
) {
    val c = DarkDeskThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeaderRow("Health & Reports")
        if (state.pingHistory.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().height(90.dp),
                shape = RoundedCornerShape(16.dp),
                color = c.bgSurfaceInteractive
            ) {
                val accent = c.accentContent
                Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                    val maxV = (state.pingHistory.maxOrNull() ?: 10f).coerceAtLeast(1f)
                    val step = if (state.pingHistory.size > 1) size.width / (state.pingHistory.size - 1) else size.width
                    val path = Path()
                    state.pingHistory.forEachIndexed { idx, v ->
                        val x = idx * step
                        val y = size.height - (v / maxV) * size.height
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = accent, style = Stroke(width = 3f))
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HubMetricCard("Hours", "%.1f".format(state.weeklyReport.extensionHours), Modifier.weight(1f))
            HubMetricCard("MB", "%.0f".format(state.weeklyReport.transferredMb), Modifier.weight(1f))
            HubMetricCard("Focus", "${state.weeklyReport.focusMinutes}m", Modifier.weight(1f))
        }
        if (state.uptimeEntries.isNotEmpty()) {
            state.uptimeEntries.take(5).forEach { u ->
                HubCardRow(u.bootTime, u.duration)
            }
        }
        OneUiPillButton(
            text = "Export CSV",
            leadingIcon = Icons.Rounded.Download,
            onClick = { viewModel.exportTelemetryCsv() },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun InputToolsHubSheet(
    state: V17LiveState,
    clipboardHistory: List<ClipboardHistoryEntry>,
    snippets: List<TextSnippet>,
    viewModel: DarkDeskViewModel
) {
    val c = DarkDeskThemeTokens.colors
    var tab by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var debouncedSearch by remember { mutableStateOf("") }
    LaunchedEffect(search) {
        delay(250L)
        debouncedSearch = search
    }
    var snipTrig by remember { mutableStateOf("") }
    var snipBody by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeaderRow("Input Tools")
        HubTabRow(listOf("Clipboard", "Snippets", "Symbols", "Layout"), tab) { tab = it }

        when (tab) {
            0 -> {
                OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val filtered = remember(clipboardHistory, debouncedSearch) {
                    clipboardHistory.filter { debouncedSearch.isBlank() || it.text.contains(debouncedSearch, true) }
                }
                if (filtered.isEmpty()) HubEmptyState("No History")
                filtered.take(20).forEach { entry ->
                    HubCardRow(entry.text.take(44), if (entry.pinned) "Pinned" else "") {
                        Row {
                            IconButton(onClick = { viewModel.togglePinClipboardEntry(entry.id) }) {
                                Icon(Icons.Rounded.PushPin, contentDescription = "Pin", tint = if (entry.pinned) c.accentContent else c.textTertiary)
                            }
                            IconButton(onClick = { viewModel.injectRemoteText(entry.text) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Paste", tint = c.textPrimary)
                            }
                            IconButton(onClick = { viewModel.deleteClipboardEntry(entry.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = c.statusError)
                            }
                        }
                    }
                }
            }
            1 -> {
                snippets.forEach { s ->
                    HubCardRow(s.trigger, s.expansion) {
                        Row {
                            OneUiPillButton("Use", variant = PillButtonVariant.SECONDARY, onClick = { viewModel.injectRemoteText(s.expansion) })
                            IconButton(onClick = { viewModel.deleteTextSnippet(s.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = c.statusError)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = snipTrig, onValueChange = { snipTrig = it }, label = { Text("Trigger") }, singleLine = true, modifier = Modifier.weight(0.9f))
                    OutlinedTextField(value = snipBody, onValueChange = { snipBody = it }, label = { Text("Text") }, singleLine = true, modifier = Modifier.weight(1.4f))
                }
                OneUiPillButton("Add Snippet", leadingIcon = Icons.Rounded.Add, onClick = {
                    viewModel.addTextSnippet(snipTrig, snipBody)
                    snipTrig = ""
                    snipBody = ""
                }, modifier = Modifier.fillMaxWidth())
            }
            2 -> {
                val symbols = listOf("→", "←", "↑", "↓", "λ", "π", "∑", "√", "≈", "≠", "≤", "≥", "∞", "°", "€", "₹", "👍", "🚀", "🔥", "¯\\_(ツ)_/¯")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    symbols.chunked(5).forEach { col ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                            col.forEach { sym ->
                                HubChip(sym, false) { viewModel.injectRemoteText(sym) }
                            }
                        }
                    }
                }
            }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("us" to "US", "de" to "DE", "fr" to "FR", "es" to "ES", "gb" to "GB").forEach { (code, lbl) ->
                        HubChip(lbl, state.keyboardLayout == code) { viewModel.switchKeyboardLayout(code) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun UpdaterChangelogHubSheet(
    state: V17LiveState,
    isChecking: Boolean,
    onRetry: () -> Unit
) {
    val c = DarkDeskThemeTokens.colors
    val context = LocalContext.current
    val update = state.latestUpdate

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeaderRow(
            title = "Updates",
            actionLabel = if (isChecking) "Checking…" else "Refresh",
            onAction = onRetry
        )
        HubCardRow(
            title = "${AppVersion.APP_FULL_TITLE} (Android App)",
            subtitle = "Protocol v${AppVersion.PROTOCOL_VERSION} · ${AppVersion.GITHUB_REPO}"
        )
        when {
            isChecking && update == null -> {
                HubEmptyState("Checking GitHub Releases…")
            }
            update?.errorMessage != null -> {
                HubCardRow(
                    title = "Check Failed",
                    subtitle = update.errorMessage
                )
                OneUiPillButton(
                    text = "Retry",
                    variant = PillButtonVariant.SECONDARY,
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            update != null -> {
                HubCardRow(
                    title = if (update.hasUpdate) "Update ${update.latestTag}" else "Up to Date",
                    subtitle = "Latest: ${update.latestTag} · Current: ${update.currentTag}"
                )
                if (update.changelog.isNotBlank()) {
                    Text(update.changelog, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
                OneUiPillButton(
                    text = "Open Release",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            else -> {
                Text(
                    text = "${AppVersion.APP_FULL_TITLE}: GitHub release readiness, real-hardware codec fallback, low-latency Wi-Fi locking, and 1-tap Self-Test diagnostics.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary
                )
            }
        }
    }
}

@Composable
internal fun HardwareDiagnosticsSheet(
    report: HardwareDiagnosticReport?,
    isRunning: Boolean,
    onRerun: () -> Unit,
    onCopyReport: (String) -> Unit
) {
    val c = DarkDeskThemeTokens.colors

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeaderRow(
            title = "Self-Test",
            actionLabel = if (isRunning) "Running…" else "Re-run",
            onAction = onRerun
        )
        if (report != null && report.items.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HubMetricCard("Pass", report.passCount.toString(), Modifier.weight(1f))
                HubMetricCard("Warn", report.warnCount.toString(), Modifier.weight(1f))
                HubMetricCard("Fail", report.failCount.toString(), Modifier.weight(1f))
            }
            report.items.forEach { item ->
                val pillBg = when (item.status) {
                    DiagnosticStatus.PASS -> c.statusSuccess.copy(alpha = 0.14f)
                    DiagnosticStatus.WARN -> c.statusWarning.copy(alpha = 0.14f)
                    DiagnosticStatus.FAIL -> c.statusErrorContainer
                }
                val pillFg = when (item.status) {
                    DiagnosticStatus.PASS -> c.statusSuccess
                    DiagnosticStatus.WARN -> c.statusWarning
                    DiagnosticStatus.FAIL -> c.statusError
                }
                HubCardRow(
                    title = item.title,
                    subtitle = item.detail,
                    trailing = {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = pillBg
                        ) {
                            Text(
                                text = item.status.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = pillFg,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                )
            }
            OneUiPillButton(
                text = "Copy Report",
                variant = PillButtonVariant.SECONDARY,
                onClick = { onCopyReport(report.toShareableText()) },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            HubEmptyState(if (isRunning) "Probing hardware…" else "Tap Re-run to test device.")
        }
    }
}

@Composable
private fun HubMetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    val c = DarkDeskThemeTokens.colors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = c.bgSurfaceInteractive
    ) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold), color = c.accentContent)
            Text(label, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
        }
    }
}

/**
 * Full-screen white fill lamp overlay for video calls.
 */
@Composable
fun ScreenLampOverlay(onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier.padding(bottom = 48.dp),
            shape = RoundedCornerShape(999.dp),
            color = Color.Black.copy(alpha = 0.25f)
        ) {
            Text("Tap to close lamp", color = Color.Black, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp), fontSize = 13.sp)
        }
    }
}

/**
 * Full-screen biometric app lock overlay triggered on launch or inactivity timeout.
 */
@Composable
fun AppLockOverlay(onUnlock: () -> Unit) {
    val c = DarkDeskThemeTokens.colors
    Surface(modifier = Modifier.fillMaxSize(), color = c.bgCanvas) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(shape = CircleShape, color = c.accentSoft, modifier = Modifier.size(72.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = c.accentContent, modifier = Modifier.size(36.dp))
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text("DarkDesk Locked", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            Spacer(modifier = Modifier.height(20.dp))
            OneUiPillButton("Unlock", onClick = onUnlock)
        }
    }
}
