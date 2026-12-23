package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.DarkDeskViewModel
import com.example.V17HubSheet
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * Dispatcher mounting the active DarkDesk v1.7 One UI 7 modal hub sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun V17HubSheetHost(viewModel: DarkDeskViewModel) {
    val activeSheet by viewModel.activeHubSheet.collectAsStateWithLifecycle()
    val sheet = activeSheet ?: return
    val state by viewModel.v17State.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activeHostId by viewModel.activeHostId.collectAsStateWithLifecycle()
    val sshKeys by viewModel.sshKeys.collectAsStateWithLifecycle()
    val portForwards by viewModel.portForwards.collectAsStateWithLifecycle()
    val wolDevices by viewModel.wolDevices.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val vaultEntries by viewModel.vaultEntries.collectAsStateWithLifecycle()
    val auditLog by viewModel.auditLog.collectAsStateWithLifecycle()
    val clipboardHistory by viewModel.clipboardHistory.collectAsStateWithLifecycle()
    val snippets by viewModel.textSnippets.collectAsStateWithLifecycle()
    val diagnosticReport by viewModel.diagnosticReport.collectAsStateWithLifecycle()
    val isDiagnosticsRunning by viewModel.isDiagnosticsRunning.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
    val c = DarkDeskThemeTokens.colors

    ModalBottomSheet(
        onDismissRequest = { viewModel.closeHubSheet() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.bgSurfaceElevated,
        shape = RoundedCornerShape(topStart = DarkDeskThemeTokens.SheetCorner, topEnd = DarkDeskThemeTokens.SheetCorner)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
        ) {
            when (sheet) {
                V17HubSheet.TERMINAL -> TerminalHubSheet(state, sshKeys, viewModel)
                V17HubSheet.DEVOPS -> DevOpsHubSheet(state, portForwards, viewModel)
                V17HubSheet.SENSORS_MEDIA -> SensorsMediaHubSheet(
                    state = state,
                    kritaEnabled = settings.kritaProfileEnabled,
                    onToggleKrita = { enabled -> viewModel.updateSettings { it.copy(kritaProfileEnabled = enabled) } },
                    viewModel = viewModel
                )
                V17HubSheet.SMART_HOME_REMOTE -> SmartHomeRemoteHubSheet(state, wolDevices, reminders, viewModel)
                V17HubSheet.PRODUCTIVITY -> ProductivityHubSheet(state, tasks, notes, viewModel)
                V17HubSheet.SECURITY_VAULT -> SecurityVaultHubSheet(state, vaultEntries, auditLog, activeHostId, viewModel)
                V17HubSheet.HEALTH_REPORTS -> HealthReportsHubSheet(state, viewModel)
                V17HubSheet.INPUT_TOOLS -> InputToolsHubSheet(state, clipboardHistory, snippets, viewModel)
                V17HubSheet.UPDATER_CHANGELOG -> UpdaterChangelogHubSheet(
                    state = state,
                    isChecking = isCheckingUpdate,
                    onRetry = { viewModel.checkForAppUpdate() }
                )
                V17HubSheet.HARDWARE_DIAGNOSTICS -> HardwareDiagnosticsSheet(
                    report = diagnosticReport,
                    isRunning = isDiagnosticsRunning,
                    onRerun = { viewModel.runHardwareSelfTest() },
                    onCopyReport = { text -> viewModel.copyTextToClipboard("diagnostics report", text) }
                )
            }
        }
    }
}

@Composable
internal fun SheetHeaderRow(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val c = DarkDeskThemeTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = c.textPrimary
        )
        if (actionLabel != null && onAction != null) {
            OneUiPillButton(actionLabel, variant = PillButtonVariant.GHOST, onClick = onAction)
        }
    }
}

@Composable
internal fun HubTabRow(labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        labels.forEachIndexed { idx, label ->
            HubChip(label, selected = idx == selectedIndex) { onSelect(idx) }
        }
    }
}

@Composable
internal fun HubChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = DarkDeskThemeTokens.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) c.accentSoft else c.bgSurfaceInteractive,
        border = BorderStroke(1.dp, if (selected) c.accentBorder else c.borderDivider)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) c.accentContent else c.textPrimary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
        )
    }
}

@Composable
internal fun HubCardRow(
    title: String,
    subtitle: String = "",
    trailing: (@Composable () -> Unit)? = null
) {
    val c = DarkDeskThemeTokens.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = c.bgSurface,
        border = BorderStroke(1.dp, c.borderDivider)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailing != null) trailing()
        }
    }
}

@Composable
internal fun HubEmptyState(title: String) {
    val c = DarkDeskThemeTokens.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = c.bgSurface,
        border = BorderStroke(1.dp, c.borderDivider)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = c.textSecondary,
            modifier = Modifier.padding(20.dp)
        )
    }
}
