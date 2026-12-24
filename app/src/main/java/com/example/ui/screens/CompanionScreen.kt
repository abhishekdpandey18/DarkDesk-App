package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppVersion
import com.example.DarkDeskViewModel
import com.example.V17HubSheet
import com.example.data.CompanionActionButton
import com.example.data.HostHealthState
import com.example.data.PhoneBatterySnapshot
import com.example.data.PowerProfileOption
import com.example.data.StatHistorySeries
import com.example.data.StatTileId
import com.example.data.formatDurationSeconds
import com.example.data.formatUptime
import com.example.network.BatteryPayload
import com.example.network.ConnectionState
import com.example.network.DarkDeskProtocol
import com.example.network.SystemStatsPayload
import com.example.ui.components.ActionButtonGrid
import com.example.ui.components.CommandOutputSheet
import com.example.ui.components.CpuCoresMiniBars
import com.example.ui.components.HostStatusBadge
import com.example.ui.components.MediaCard
import com.example.ui.components.OneUiBottomDialog
import com.example.ui.components.OneUiCardGroup
import com.example.ui.components.OneUiPillButton
import com.example.ui.components.OneUiScaffold
import com.example.ui.components.PillButtonVariant
import com.example.ui.components.RemoteFsBrowserSheet
import com.example.ui.components.SmsSheet
import com.example.ui.components.StatHistoryBottomSheet
import com.example.ui.components.StatTile
import com.example.data.UnifiedMacro
import com.example.ui.components.MacroOutputSheet
import com.example.ui.components.PerfectedMacroGrid
import com.example.ui.theme.DarkDeskThemeTokens
import kotlinx.coroutines.delay

@Composable
fun CompanionScreen(viewModel: DarkDeskViewModel) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val hostStatus by viewModel.hostStatus.collectAsStateWithLifecycle()
    val handshakeInfo by viewModel.handshakeInfo.collectAsStateWithLifecycle()
    val stats by viewModel.systemStats.collectAsStateWithLifecycle()
    val histories by viewModel.statHistories.collectAsStateWithLifecycle()
    val battery by viewModel.batteryState.collectAsStateWithLifecycle()
    val phoneBattery by viewModel.phoneBattery.collectAsStateWithLifecycle()
    val media by viewModel.mediaState.collectAsStateWithLifecycle()
    val pinnedTiles by viewModel.pinnedStatTiles.collectAsStateWithLifecycle()
    val actionButtons by viewModel.companionActions.collectAsStateWithLifecycle()
    val actionFeedback by viewModel.actionFeedback.collectAsStateWithLifecycle()
    val commandOutput by viewModel.commandOutput.collectAsStateWithLifecycle()
    val remotePath by viewModel.remoteFsPath.collectAsStateWithLifecycle()
    val remoteEntries by viewModel.remoteFsEntries.collectAsStateWithLifecycle()
    val remoteLoading by viewModel.remoteFsLoading.collectAsStateWithLifecycle()
    val smsThreads by viewModel.smsThreads.collectAsStateWithLifecycle()
    val smsMessages by viewModel.smsMessages.collectAsStateWithLifecycle()
    val permissions by viewModel.permissionStatus.collectAsStateWithLifecycle()
    val v17State by viewModel.v17State.collectAsStateWithLifecycle()
    val unifiedMacros by viewModel.unifiedMacros.collectAsStateWithLifecycle()
    val macroExecStates by viewModel.macroExecutionStates.collectAsStateWithLifecycle()
    val companionMacros = remember(unifiedMacros) {
        unifiedMacros.filter { it.showInCompanion }
    }

    var inspectingTile by remember { mutableStateOf<StatTileId?>(null) }
    var pendingDestructiveAction by remember { mutableStateOf<CompanionActionButton?>(null) }
    var pendingPowerProfile by remember { mutableStateOf<PowerProfileOption?>(null) }
    var pendingCompanionMacro by remember { mutableStateOf<UnifiedMacro?>(null) }
    var outputMacroId by remember { mutableStateOf<String?>(null) }
    var showRemoteFs by remember { mutableStateOf(false) }
    var showSmsSheet by remember { mutableStateOf(false) }
    var showOutputSheet by remember { mutableStateOf(false) }

    val isConnected = connectionState is ConnectionState.Connected
    val hostOutdated = isConnected && handshakeInfo?.supportsCompanion == false
    val isOffline = !isConnected || hostStatus.health == HostHealthState.OFFLINE
    val controlsEnabled = isConnected && !hostOutdated && hostStatus.health != HostHealthState.OFFLINE

    // Auto-dismiss 0x0D action result feedback pill after 3 seconds
    LaunchedEffect(actionFeedback?.timestampMillis) {
        if (actionFeedback != null) {
            delay(3_000L)
            viewModel.clearActionFeedback()
        }
    }

    // Reorder tiles so pinned items stay at the top in user-pinned order
    val orderedTileIds = remember(pinnedTiles) {
        val all = StatTileId.entries
        pinnedTiles.filter { it in all } + all.filterNot { it in pinnedTiles }
    }

    val hostVersionRaw = handshakeInfo?.hostVersion?.trim().orEmpty()
    val hostVersionOutdated = isConnected && (hostOutdated || DarkDeskProtocol.isHostOutdated(hostVersionRaw))
    val hostVersionLabel = if (hostVersionRaw.isNotBlank()) {
        val normalized = if (hostVersionRaw.startsWith("v", ignoreCase = true)) hostVersionRaw else "v$hostVersionRaw"
        "Host $normalized"
    } else ""

    OneUiScaffold(
        title = "Companion",
        subtitle = AppVersion.COMPANION_TITLE,
        headerContent = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HostStatusBadge(status = hostStatus)
                if (isConnected && hostVersionLabel.isNotBlank()) {
                    val pillColor = if (hostVersionOutdated) {
                        DarkDeskThemeTokens.colors.statusWarning
                    } else {
                        DarkDeskThemeTokens.colors.statusSuccess
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = pillColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, pillColor.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("companion_host_version_pill")
                    ) {
                        Text(
                            text = if (hostVersionOutdated) "$hostVersionLabel · Update" else hostVersionLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = pillColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                AnimatedVisibility(
                    visible = actionFeedback != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    val fb = actionFeedback
                    if (fb != null) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (fb.isOk) DarkDeskThemeTokens.colors.statusSuccess.copy(alpha = 0.16f)
                            else DarkDeskThemeTokens.colors.statusErrorContainer,
                            border = BorderStroke(
                                1.dp,
                                if (fb.isOk) DarkDeskThemeTokens.colors.statusSuccess.copy(alpha = 0.5f)
                                else DarkDeskThemeTokens.colors.statusError.copy(alpha = 0.5f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (fb.isOk) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (fb.isOk) DarkDeskThemeTokens.colors.statusSuccess
                                    else DarkDeskThemeTokens.colors.statusError,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = fb.message,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = DarkDeskThemeTokens.colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    ) {
        // v1.7 Hub Quick-Launch Pill Strip
        item(key = "v17_hub_strip") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "Terminal" to V17HubSheet.TERMINAL,
                        "DevOps" to V17HubSheet.DEVOPS,
                        "Sensors" to V17HubSheet.SENSORS_MEDIA,
                        "Remote" to V17HubSheet.SMART_HOME_REMOTE,
                        "Focus" to V17HubSheet.PRODUCTIVITY,
                        "Health" to V17HubSheet.HEALTH_REPORTS,
                        "Vault" to V17HubSheet.SECURITY_VAULT,
                        "Input" to V17HubSheet.INPUT_TOOLS
                    ).forEach { (label, sheet) ->
                        OneUiPillButton(
                            text = label,
                            variant = PillButtonVariant.SECONDARY,
                            onClick = { viewModel.openHubSheet(sheet) },
                            testTag = "companion_hub_${label.lowercase()}"
                        )
                    }
                    OneUiPillButton(
                        text = "Panic",
                        variant = PillButtonVariant.DESTRUCTIVE,
                        onClick = { viewModel.triggerPanicLock("companion") },
                        testTag = "companion_panic_button"
                    )
                }
                if (v17State.pomodoro.running || v17State.meetingActive || v17State.calendarEvents.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (v17State.pomodoro.running) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = DarkDeskThemeTokens.colors.accentSoft
                            ) {
                                Text(
                                    text = "${v17State.pomodoro.formattedTime} Focus",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = DarkDeskThemeTokens.colors.accentContent,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        if (v17State.meetingActive) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = DarkDeskThemeTokens.colors.statusErrorContainer
                            ) {
                                Text(
                                    text = "Meeting %02d:%02d".format(v17State.meetingElapsedSec / 60, v17State.meetingElapsedSec % 60),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = DarkDeskThemeTokens.colors.statusError,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        v17State.calendarEvents.firstOrNull()?.let { nextEv ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = DarkDeskThemeTokens.colors.bgSurfaceInteractive
                            ) {
                                Text(
                                    text = "${nextEv.title.take(18)} · ${nextEv.minutesUntil()}m",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = DarkDeskThemeTokens.colors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Offline banner
        if (isOffline && !hostOutdated) {
            item(key = "companion_offline_banner") {
                val lastSeenText = hostStatus.lastSeenMillis?.let {
                    val mins = hostStatus.minutesSinceLastSeen()
                    if (mins <= 0) "now" else "${mins}m ago"
                } ?: "Unpaired"
                OneUiCardGroup(
                    borderColor = DarkDeskThemeTokens.colors.statusError.copy(alpha = 0.45f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = DarkDeskThemeTokens.colors.statusError,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Offline · $lastSeenText",
                            style = MaterialTheme.typography.titleMedium,
                            color = DarkDeskThemeTokens.colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Version mismatch info card (v1.3 or older host)
        if (hostOutdated) {
            item(key = "companion_version_mismatch") {
                OneUiCardGroup(
                    borderColor = DarkDeskThemeTokens.colors.statusWarning.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = DarkDeskThemeTokens.colors.statusWarning,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${AppVersion.PROTOCOL_LABEL} Host Required",
                                style = MaterialTheme.typography.titleMedium,
                                color = DarkDeskThemeTokens.colors.textPrimary
                            )
                            Text(
                                text = if (hostVersionLabel.isNotBlank()) hostVersionLabel else "Host Outdated",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = DarkDeskThemeTokens.colors.textSecondary
                            )
                        }
                    }
                }
            }
        }

        // Ecosystem quick launcher pills
        item(key = "companion_ecosystem_pills") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OneUiPillButton(
                    text = "Presenter",
                    leadingIcon = Icons.Rounded.Slideshow,
                    variant = PillButtonVariant.SECONDARY,
                    onClick = viewModel::openPresenterMode,
                    testTag = "companion_presenter_button"
                )
                OneUiPillButton(
                    text = "Browse Host",
                    leadingIcon = Icons.Rounded.FolderOpen,
                    variant = PillButtonVariant.SECONDARY,
                    onClick = { showRemoteFs = true },
                    testTag = "companion_browse_fs_button"
                )
                OneUiPillButton(
                    text = "Messages",
                    leadingIcon = Icons.Rounded.Sms,
                    variant = PillButtonVariant.SECONDARY,
                    onClick = { showSmsSheet = true },
                    testTag = "companion_sms_button"
                )
                if (commandOutput != null) {
                    OneUiPillButton(
                        text = "Output",
                        leadingIcon = Icons.Rounded.Terminal,
                        variant = PillButtonVariant.PRIMARY,
                        onClick = { showOutputSheet = true },
                        testTag = "companion_output_button"
                    )
                }
            }
        }

        // 1. Live System Stats Grid (tap for 60s graph, long-press to pin/unpin)
        item(key = "companion_stats_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Stats",
                    style = MaterialTheme.typography.labelLarge,
                    color = DarkDeskThemeTokens.colors.textSecondary
                )
            }
        }

        item(key = "companion_stats_grid") {
            val rows = remember(orderedTileIds) { orderedTileIds.chunked(2) }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { tileId ->
                            val history = histories[tileId] ?: StatHistorySeries()
                            RenderStatTile(
                                tileId = tileId,
                                stats = stats,
                                history = history,
                                isPinned = tileId in pinnedTiles,
                                isDimmed = isOffline || hostOutdated,
                                onTap = { inspectingTile = tileId },
                                onTogglePin = { viewModel.togglePinStatTile(tileId) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // 2. Two-Way Battery & Power Card (Laptop + Phone)
        item(key = "companion_battery_power") {
            BatteryAndPowerCard(
                battery = battery,
                phoneBattery = phoneBattery,
                enabled = controlsEnabled,
                onSelectProfile = { profile -> pendingPowerProfile = profile }
            )
        }

        // 3. Media Controls Card (with multi-player MPRIS switcher & seek)
        item(key = "companion_media") {
            MediaCard(
                media = media,
                enabled = controlsEnabled,
                onMediaCommand = { cmd, vol -> viewModel.sendMediaCommand(cmd, vol) },
                onSeekTo = { posMs -> viewModel.sendMediaCommand(DarkDeskProtocol.MEDIA_CMD_SEEK_TO, positionMs = posMs) },
                onSelectPlayer = { name -> viewModel.sendMediaCommand(DarkDeskProtocol.MEDIA_CMD_SELECT_PLAYER, playerName = name) }
            )
        }

        // 4. Stream Deck–Style Action Button Grid
        item(key = "companion_actions_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Deck",
                    style = MaterialTheme.typography.labelLarge,
                    color = DarkDeskThemeTokens.colors.textSecondary
                )
            }
        }

        item(key = "companion_actions_grid") {
            ActionButtonGrid(
                buttons = actionButtons,
                enabled = controlsEnabled,
                onTrigger = { button ->
                    if (button.isDestructive) {
                        pendingDestructiveAction = button
                    } else {
                        viewModel.triggerCompanionAction(button, confirmed = false)
                    }
                }
            )
        }

        if (companionMacros.isNotEmpty()) {
            item(key = "companion_macros_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Macros",
                        style = MaterialTheme.typography.labelLarge,
                        color = DarkDeskThemeTokens.colors.textSecondary
                    )
                    Text(
                        text = "${companionMacros.size} pinned",
                        style = MaterialTheme.typography.labelSmall,
                        color = DarkDeskThemeTokens.colors.textTertiary
                    )
                }
            }

            item(key = "companion_macros_grid") {
                PerfectedMacroGrid(
                    macros = companionMacros,
                    executionStates = macroExecStates,
                    enabled = controlsEnabled,
                    onTrigger = { macro ->
                        if (macro.requireConfirm) {
                            pendingCompanionMacro = macro
                        } else {
                            viewModel.executeUnifiedMacro(macro, sourceSurface = "companion", confirmed = false)
                        }
                    },
                    onViewOutput = { macro -> outputMacroId = macro.id }
                )
            }
        }
    }

    // 60s History Modal Bottom Sheet
    inspectingTile?.let { tileId ->
        val history = histories[tileId] ?: StatHistorySeries()
        val (latestValue, accent) = tileSummaryAndColor(tileId, stats)
        StatHistoryBottomSheet(
            tileId = tileId,
            series = history,
            latestLabel = latestValue,
            accentColor = accent,
            isPinned = tileId in pinnedTiles,
            onTogglePin = { viewModel.togglePinStatTile(tileId) },
            onDismiss = { inspectingTile = null }
        )
    }

    // Destructive Action Confirmation Dialog (SLEEP / SHUTDOWN)
    pendingDestructiveAction?.let { action ->
        OneUiBottomDialog(
            title = "${action.label}?",
            onDismissRequest = { pendingDestructiveAction = null },
            confirmText = action.label,
            isDestructive = true,
            onConfirm = {
                viewModel.triggerCompanionAction(action, confirmed = true)
                pendingDestructiveAction = null
            }
        ) {
            Text(
                text = action.actionId,
                style = MaterialTheme.typography.labelSmall,
                color = DarkDeskThemeTokens.colors.textSecondary
            )
        }
    }

    pendingCompanionMacro?.let { macro ->
        OneUiBottomDialog(
            title = "${macro.label}?",
            onDismissRequest = { pendingCompanionMacro = null },
            confirmText = "Run",
            isDestructive = true,
            onConfirm = {
                viewModel.executeUnifiedMacro(macro, sourceSurface = "companion", confirmed = true)
                pendingCompanionMacro = null
            }
        ) {
            Text(
                text = macro.detailSubtitle,
                style = MaterialTheme.typography.labelSmall,
                color = DarkDeskThemeTokens.colors.textSecondary
            )
        }
    }

    outputMacroId?.let { id ->
        val macro = unifiedMacros.firstOrNull { it.id == id }
        val exec = macroExecStates[id]
        if (macro != null && exec != null) {
            MacroOutputSheet(
                macro = macro,
                executionState = exec,
                onCopy = { txt -> viewModel.copyTextToClipboard("macro output", txt) },
                onDismiss = { outputMacroId = null },
                onRerun = {
                    if (macro.requireConfirm) {
                        pendingCompanionMacro = macro
                    } else {
                        viewModel.executeUnifiedMacro(macro, sourceSurface = "companion", confirmed = false)
                    }
                }
            )
        }
    }

    // Power Profile Change Confirmation Dialog (0x0F)
    pendingPowerProfile?.let { profile ->
        OneUiBottomDialog(
            title = "${profile.label}?",
            onDismissRequest = { pendingPowerProfile = null },
            confirmText = "Apply",
            onConfirm = {
                viewModel.setHostPowerProfile(profile, confirmed = true)
                pendingPowerProfile = null
            }
        ) {
            Text(
                text = profile.id,
                style = MaterialTheme.typography.labelSmall,
                color = DarkDeskThemeTokens.colors.textSecondary
            )
        }
    }

    if (showRemoteFs) {
        RemoteFsBrowserSheet(
            currentPath = remotePath,
            entries = remoteEntries,
            isLoading = remoteLoading,
            onNavigate = viewModel::browseRemotePath,
            onDownload = viewModel::downloadRemoteFile,
            onOpenOnHost = viewModel::openRemoteFileOnHost,
            onUploadUri = viewModel::uploadUriToHost,
            onDismiss = { showRemoteFs = false }
        )
    }

    if (showSmsSheet) {
        SmsSheet(
            hasPermission = permissions.smsGranted,
            threads = smsThreads,
            messages = smsMessages,
            onSearch = viewModel::loadSmsThreads,
            onOpenThread = viewModel::loadSmsMessages,
            onSendReply = viewModel::sendSmsMessage,
            onPermissionGranted = viewModel::refreshPermissionStatus,
            onDismiss = { showSmsSheet = false }
        )
    }

    if (showOutputSheet && commandOutput != null) {
        CommandOutputSheet(
            entry = commandOutput!!,
            onCopy = { viewModel.copyTextToClipboard("output", it) },
            onDismiss = { showOutputSheet = false }
        )
    }
}

@Composable
private fun RenderStatTile(
    tileId: StatTileId,
    stats: SystemStatsPayload?,
    history: StatHistorySeries,
    isPinned: Boolean,
    isDimmed: Boolean,
    onTap: () -> Unit,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (primary, accent) = tileSummaryAndColor(tileId, stats)
    val icon: ImageVector
    val secondary: String
    val sparkMax: Float
    var extra: (@Composable () -> Unit)? = null

    when (tileId) {
        StatTileId.CPU -> {
            icon = Icons.Rounded.Memory
            val temp = stats?.cpuTemp?.let { "${it.toInt()}°C" } ?: "—"
            val load = stats?.loadAvg?.let { " · $it" }.orEmpty()
            secondary = "$temp$load"
            sparkMax = 100f
            if (!stats?.cpuCores.isNullOrEmpty()) {
                val cores = stats!!.cpuCores
                extra = { CpuCoresMiniBars(coreLoads = cores, accentColor = accent) }
            }
        }
        StatTileId.MEMORY -> {
            icon = Icons.Rounded.Storage
            secondary = if (stats != null && stats.ramTotal > 0f) {
                "${"%.1f".format(stats.ramUsed)}/${"%.1f".format(stats.ramTotal)} GB"
            } else "—"
            sparkMax = 100f
        }
        StatTileId.GPU -> {
            icon = Icons.Rounded.GraphicEq
            secondary = if (stats?.gpuTemp != null) {
                val vram = if (stats.vramUsed != null && stats.vramTotal != null) {
                    " · ${"%.1f".format(stats.vramUsed)}/${"%.1f".format(stats.vramTotal)}G"
                } else ""
                "${stats.gpuTemp.toInt()}°C$vram"
            } else {
                "—"
            }
            sparkMax = 100f
        }
        StatTileId.DISK -> {
            icon = Icons.Rounded.Storage
            secondary = "/"
            sparkMax = 100f
        }
        StatTileId.NETWORK -> {
            icon = Icons.Rounded.NetworkCheck
            secondary = if (stats != null) {
                "↑ ${"%.1f".format(stats.netUpMbps)} · ↓ ${"%.1f".format(stats.netDownMbps)}"
            } else "—"
            sparkMax = (history.max.coerceAtLeast(10f)) * 1.15f
        }
        StatTileId.UPTIME -> {
            icon = Icons.Rounded.Schedule
            secondary = "Boot"
            sparkMax = (history.max.coerceAtLeast(10f)) * 1.15f
        }
    }

    StatTile(
        tileId = tileId,
        icon = icon,
        primaryValue = primary,
        secondaryLine = secondary,
        sparklineSamples = history.samples,
        sparklineMax = sparkMax,
        isPinned = isPinned,
        isDimmed = isDimmed,
        accentColor = accent,
        onTap = onTap,
        onTogglePin = onTogglePin,
        modifier = modifier,
        extraContent = extra
    )
}

@Composable
private fun tileSummaryAndColor(
    tileId: StatTileId,
    stats: SystemStatsPayload?
): Pair<String, Color> {
    val colors = DarkDeskThemeTokens.colors
    val accent = colors.accentContent
    val isLight = colors.isLight
    return when (tileId) {
        StatTileId.CPU -> {
            val txt = stats?.let { "${it.cpu.toInt()}%" } ?: "—"
            val c = when {
                (stats?.cpu ?: 0f) >= 85f -> colors.statusError
                (stats?.cpu ?: 0f) >= 65f -> colors.statusWarning
                else -> accent
            }
            txt to c
        }
        StatTileId.MEMORY -> {
            val txt = stats?.let { "${it.ramPercent.toInt()}%" } ?: "—"
            txt to if (isLight) Color(0xFF1659B8) else Color(0xFF3E91FF)
        }
        StatTileId.GPU -> {
            val txt = stats?.gpuUtil?.let { "${it.toInt()}%" } ?: "N/A"
            txt to if (isLight) Color(0xFF007A3D) else Color(0xFF00E676)
        }
        StatTileId.DISK -> {
            val txt = stats?.let { "${it.diskUsed.toInt()}%" } ?: "—"
            val c = if ((stats?.diskUsed ?: 0f) >= 88f) colors.statusWarning else if (isLight) Color(0xFF6A3CC7) else Color(0xFFB388FF)
            txt to c
        }
        StatTileId.NETWORK -> {
            val txt = stats?.let { "${"%.1f".format(it.netDownMbps)} Mbps" } ?: "—"
            txt to accent
        }
        StatTileId.UPTIME -> {
            val txt = stats?.let { formatUptime(it.uptimeSeconds) } ?: "—"
            txt to DarkDeskThemeTokens.colors.textPrimary
        }
    }
}

@Composable
private fun BatteryAndPowerCard(
    battery: BatteryPayload?,
    phoneBattery: PhoneBatterySnapshot,
    enabled: Boolean,
    onSelectProfile: (PowerProfileOption) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val activeProfile = PowerProfileOption.fromId(battery?.profile)
    val pct = battery?.percent
    val charging = battery?.charging == true

    OneUiCardGroup(
        title = "Battery",
        modifier = Modifier.alpha(if (enabled) 1f else 0.45f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (charging) DarkDeskThemeTokens.colors.statusSuccess.copy(alpha = 0.14f)
                                else DarkDeskThemeTokens.colors.accentSoft
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (charging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                            contentDescription = null,
                            tint = if (charging) DarkDeskThemeTokens.colors.statusSuccess else DarkDeskThemeTokens.colors.accentContent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (pct != null) "$pct%" else "—",
                            style = MaterialTheme.typography.headlineMedium,
                            color = DarkDeskThemeTokens.colors.textPrimary
                        )
                        Text(
                            text = when {
                                pct == null -> "AC"
                                charging -> "Charging · ${formatDurationSeconds(battery.timeRemainingSeconds)}"
                                else -> "Discharging · ${formatDurationSeconds(battery.timeRemainingSeconds)}"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = DarkDeskThemeTokens.colors.textSecondary
                        )
                    }
                }
                // Live Phone Battery badge
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                    border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.borderDivider)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneAndroid,
                            contentDescription = "Phone Battery",
                            tint = if (phoneBattery.charging) DarkDeskThemeTokens.colors.statusSuccess else DarkDeskThemeTokens.colors.accentContent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${phoneBattery.percent}%",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = DarkDeskThemeTokens.colors.textPrimary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PowerProfileOption.entries.forEach { option ->
                    val selected = battery != null && activeProfile == option
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) DarkDeskThemeTokens.colors.accentSoft
                        else DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                        border = if (selected) BorderStroke(1.dp, DarkDeskThemeTokens.colors.accentBorder) else null,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(enabled = enabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectProfile(option)
                            }
                            .testTag("power_profile_${option.id}")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) DarkDeskThemeTokens.colors.accentContent
                                else DarkDeskThemeTokens.colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
