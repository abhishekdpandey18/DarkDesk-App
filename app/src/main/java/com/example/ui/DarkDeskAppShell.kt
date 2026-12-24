package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CastConnected
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.darkdesk.commanddeck.CommandHistoryScreen
import com.darkdesk.commanddeck.LivePtyTerminalSheet
import com.example.AppVersion
import com.example.DarkDeskViewModel
import com.example.data.UnifiedMacro
import com.example.network.ConnectionState
import com.example.ui.components.AppLockOverlay
import com.example.ui.components.FindPhoneOverlay
import com.example.ui.components.HostConnectionSheet
import com.example.ui.components.MacroOutputSheet
import com.example.ui.components.OnboardingWizard
import com.example.ui.components.PairingVerifyDialog
import com.example.ui.components.QrPairingDialog
import com.example.ui.components.QuickRunCommandSheet
import com.example.ui.components.ScreenLampOverlay
import com.example.ui.components.ShareTargetSheet
import com.example.ui.components.UnifiedMacroEditorDialog
import com.example.ui.components.V17HubSheetHost
import com.example.ui.components.VersionPill
import com.example.ui.screens.CommandDeckHomeScreen
import com.example.ui.screens.CompanionScreen
import com.example.ui.screens.DisplayCanvasScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.MacrosScreen
import com.example.ui.screens.NotificationStudioScreen
import com.example.ui.screens.PresenterModeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.DarkDeskThemeTokens

enum class DarkDeskTab(
    val route: String,
    val label: String,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector
) {
    COMMAND_DECK("command_deck", "Deck", Icons.Rounded.CastConnected, Icons.Outlined.CastConnected),
    COMPANION("companion", "Host", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    MACROS("macros", "Macros", Icons.Rounded.Bolt, Icons.Outlined.Bolt),
    HISTORY("history", "History", Icons.Rounded.History, Icons.Outlined.History),
    FILES("files", "Files", Icons.Rounded.Folder, Icons.Outlined.Folder),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

@Composable
fun DarkDeskAppShell(viewModel: DarkDeskViewModel) {
    val isCanvasOpen by viewModel.isCanvasOpen.collectAsStateWithLifecycle()
    val isPresenterOpen by viewModel.isPresenterOpen.collectAsStateWithLifecycle()
    val isNotificationStudioOpen by viewModel.isNotificationStudioOpen.collectAsStateWithLifecycle()
    val isHostSheetOpen by viewModel.isHostSheetOpen.collectAsStateWithLifecycle()
    val findPhoneActive by viewModel.findPhoneActive.collectAsStateWithLifecycle()
    val pendingPairing by viewModel.pendingPairing.collectAsStateWithLifecycle()
    val pendingShare by viewModel.pendingShareItem.collectAsStateWithLifecycle()
    val trustedHosts by viewModel.trustedHosts.collectAsStateWithLifecycle()
    val discoveredHosts by viewModel.discoveredHosts.collectAsStateWithLifecycle()
    val hostLatencies by viewModel.hostLatencies.collectAsStateWithLifecycle()
    val isUsbReady by viewModel.isUsbTunnelReady.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val transportMode by viewModel.sessionTransportMode.collectAsStateWithLifecycle()
    val activeHostId by viewModel.activeHostId.collectAsStateWithLifecycle()
    val lastManualIp by viewModel.lastManualIp.collectAsStateWithLifecycle()
    val lastManualPort by viewModel.lastManualPort.collectAsStateWithLifecycle()
    val quickRunState by viewModel.quickRunExecutionState.collectAsStateWithLifecycle()
    val macroExecStates by viewModel.macroExecutionStates.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val v17State by viewModel.v17State.collectAsStateWithLifecycle()
    val pendingTab by viewModel.pendingTabSwitch.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(DarkDeskTab.COMMAND_DECK) }
    var showQrDialog by rememberSaveable { mutableStateOf(false) }
    var showQuickRunSheet by rememberSaveable { mutableStateOf(false) }
    var editingMacro by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<UnifiedMacro?>(null) }
    var showNewMacroEditor by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var outputMacro by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<UnifiedMacro?>(null) }

    val activePtyEntry by viewModel.activePtyEntry.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.resetMacroButtonGlows()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(pendingTab) {
        val idx = pendingTab ?: return@LaunchedEffect
        DarkDeskTab.entries.getOrNull(idx)?.let { currentTab = it }
        viewModel.consumeTabSwitch()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isPresenterOpen) {
            PresenterModeScreen(viewModel = viewModel)
        } else if (isCanvasOpen) {
            DisplayCanvasScreen(viewModel = viewModel)
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DarkDeskThemeTokens.colors.bgCanvas)
            ) {
                val isExpanded = maxWidth >= 840.dp

                if (isExpanded) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        OneUiSidebarRail(currentTab = currentTab, onSelectTab = { currentTab = it })
                        VerticalDivider(thickness = 1.dp, color = DarkDeskThemeTokens.colors.borderDivider.copy(alpha = 0.6f))
                        Box(modifier = Modifier.weight(1f)) {
                            TabContent(
                                currentTab = currentTab,
                                viewModel = viewModel,
                                onEditMacro = { editingMacro = it },
                                onNewMacro = { showNewMacroEditor = true },
                                onViewOutput = { outputMacro = it },
                                onOpenQuickRun = { showQuickRunSheet = true }
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f)) {
                            TabContent(
                                currentTab = currentTab,
                                viewModel = viewModel,
                                onEditMacro = { editingMacro = it },
                                onNewMacro = { showNewMacroEditor = true },
                                onViewOutput = { outputMacro = it },
                                onOpenQuickRun = { showQuickRunSheet = true }
                            )
                        }
                        OneUiBottomNavBar(
                            currentTab = currentTab,
                            onSelectTab = { currentTab = it }
                        )
                    }
                }
            }
        }

        if (findPhoneActive) {
            FindPhoneOverlay(onStop = viewModel::stopFindPhone)
        }

        pendingPairing?.let { req ->
            PairingVerifyDialog(request = req)
        }

        pendingShare?.let { item ->
            ShareTargetSheet(
                item = item,
                hosts = trustedHosts,
                onPickHost = { hostId -> viewModel.dispatchSharedItemToHost(hostId, item) },
                onDismiss = viewModel::dismissPendingShare
            )
        }

        // v1.7 One UI 7 Hub Modal Sheets
        V17HubSheetHost(viewModel = viewModel)

        if (isNotificationStudioOpen) {
            NotificationStudioScreen(
                viewModel = viewModel,
                onClose = { viewModel.closeNotificationStudio() }
            )
        }

        if (v17State.screenLampOn) {
            ScreenLampOverlay(onDismiss = { viewModel.toggleScreenLamp(false) })
        }

        if (isHostSheetOpen) {
            HostConnectionSheet(
                connectionState = connectionState,
                transportMode = transportMode,
                discoveredHosts = discoveredHosts,
                trustedHosts = trustedHosts,
                hostLatencies = hostLatencies,
                isUsbTunnelReady = isUsbReady,
                isScanning = isScanning,
                lastManualIp = lastManualIp,
                lastManualPort = lastManualPort,
                onAutoConnect = { viewModel.runUnifiedAutoConnect() },
                onRescan = { viewModel.refreshDiscoveryAndUsb() },
                onConnectUsb = { viewModel.connectHost(com.example.network.DiscoveredHost(id = "usb_tunnel", name = "USB Host", ipAddress = com.example.network.DarkDeskProtocol.USB_LOOPBACK_HOST, connectionMode = com.example.network.ConnectionMode.USB), openCanvas = false) },
                onConnectHost = { host -> viewModel.connectHost(host, openCanvas = false) },
                onConnectTrusted = { trusted -> viewModel.connectTrustedHost(trusted) },
                onRemoveTrusted = { id -> viewModel.removeTrustedHost(id) },
                onConnectManual = { ip, port -> viewModel.connectManual(ip, port, "1920x1080") },
                onDisconnect = {
                    val id = activeHostId ?: (connectionState as? ConnectionState.Connected)?.host?.id
                    if (id != null) viewModel.disconnectHost(id)
                },
                onOpenQrScanner = { showQrDialog = true },
                onBroadcastUdp = { viewModel.broadcastUdpDiscovery() },
                onDismiss = { viewModel.closeHostSheet() }
            )
        }

        if (showQrDialog) {
            QrPairingDialog(
                onDismiss = { showQrDialog = false },
                onPaired = { payload ->
                    showQrDialog = false
                    viewModel.connectFromQr(payload)
                }
            )
        }

        if (showNewMacroEditor || editingMacro != null) {
            UnifiedMacroEditorDialog(
                existing = editingMacro,
                onDismiss = {
                    showNewMacroEditor = false
                    editingMacro = null
                },
                onSave = { saved ->
                    viewModel.saveUnifiedMacro(saved)
                    showNewMacroEditor = false
                    editingMacro = null
                }
            )
        }

        outputMacro?.let { target ->
            MacroOutputSheet(
                macro = target,
                executionState = macroExecStates[target.id],
                onCopy = { text -> viewModel.copyTextToClipboard("Macro output", text) },
                onRerun = { viewModel.executeUnifiedMacro(target, confirmed = true, sourceSurface = "command_deck") },
                onDismiss = { outputMacro = null }
            )
        }

        if (showQuickRunSheet) {
            QuickRunCommandSheet(
                executionState = quickRunState,
                isConnected = connectionState is ConnectionState.Connected || connectionState is ConnectionState.LocalTestMode,
                onRunCommand = { cmd -> viewModel.runQuickCommand(cmd) },
                onCopy = { text -> viewModel.copyTextToClipboard("Command output", text) },
                onDismiss = { showQuickRunSheet = false }
            )
        }

        activePtyEntry?.let { entry ->
            LivePtyTerminalSheet(
                title = entry.label,
                execId = entry.execId,
                command = entry.command,
                output = entry.output,
                status = entry.status,
                exitCode = entry.exitCode,
                durationMs = entry.durationMs,
                onAbortCtrlC = { execId -> viewModel.abortCommandExec(execId) },
                onCopyOutput = { plain -> viewModel.copyTextToClipboard("Terminal output", plain) },
                onDismiss = { viewModel.closePtySheet() }
            )
        }

        if (!settings.onboardingCompleted) {
            OnboardingWizard(
                settings = settings,
                onSelectTheme = { mode -> viewModel.updateSettings { it.copy(themeMode = mode) } },
                onSelectAccent = { preset -> viewModel.updateSettings { it.copy(accentPreset = preset, customAccentHex = "") } },
                onOpenQrScan = { showQrDialog = true },
                onConnectUsb = { viewModel.connectUsb() },
                onComplete = { viewModel.completeOnboarding() }
            )
        }

        if (v17State.appLocked) {
            AppLockOverlay(onUnlock = { viewModel.unlockAppWithBiometrics() })
        }
    }
}

@Composable
private fun TabContent(
    currentTab: DarkDeskTab,
    viewModel: DarkDeskViewModel,
    onEditMacro: (UnifiedMacro) -> Unit,
    onNewMacro: () -> Unit,
    onViewOutput: (UnifiedMacro) -> Unit,
    onOpenQuickRun: () -> Unit
) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val transportMode by viewModel.sessionTransportMode.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val sysStats by viewModel.systemStats.collectAsStateWithLifecycle()
    val macros by viewModel.unifiedMacros.collectAsStateWithLifecycle()
    val execStates by viewModel.macroExecutionStates.collectAsStateWithLifecycle()
    val isDisplayActive by viewModel.isDisplayActive.collectAsStateWithLifecycle()

    AnimatedContent(
        targetState = currentTab,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "darkdesk_tab_switch"
    ) { tab ->
        when (tab) {
            DarkDeskTab.COMMAND_DECK -> CommandDeckHomeScreen(
                connectionState = connectionState,
                transportMode = transportMode,
                telemetry = telemetry,
                cpuPercent = sysStats?.cpu?.toInt(),
                ramPercent = sysStats?.ramPercent?.toInt(),
                macros = macros,
                executionStates = execStates,
                isDisplayActive = isDisplayActive,
                onOpenHostSheet = { viewModel.openHostSheet() },
                onToggleScreen = { viewModel.toggleDisplaySession() },
                onExecuteMacro = { macro, confirmed ->
                    viewModel.executeUnifiedMacro(macro, confirmed = confirmed, sourceSurface = "command_deck")
                },
                onEditMacro = onEditMacro,
                onNewMacro = onNewMacro,
                onViewOutput = onViewOutput,
                onOpenQuickRun = onOpenQuickRun
            )
            DarkDeskTab.COMPANION -> CompanionScreen(viewModel = viewModel)
            DarkDeskTab.MACROS -> MacrosScreen(viewModel = viewModel)
            DarkDeskTab.HISTORY -> {
                val history by viewModel.commandHistory.collectAsStateWithLifecycle()
                CommandHistoryScreen(
                    entries = history,
                    subtitle = if (history.isEmpty()) AppVersion.DISPLAY_TITLE else "${history.size} run · ${AppVersion.PROTOCOL_LABEL}",
                    onInspectEntry = { entry -> viewModel.openPtySheet(entry) },
                    onRerunEntry = { entry -> viewModel.rerunHistoryEntry(entry) },
                    onCopyOutput = { entry ->
                        viewModel.copyTextToClipboard(
                            "Command output",
                            com.darkdesk.commanddeck.AnsiTextParser.stripAnsi(entry.output.ifBlank { entry.command })
                        )
                    },
                    onClearHistory = { viewModel.clearCommandHistory() }
                )
            }
            DarkDeskTab.FILES -> FilesScreen(viewModel = viewModel)
            DarkDeskTab.SETTINGS -> SettingsScreen(viewModel = viewModel)
        }
    }
}

@Composable
private fun OneUiSidebarRail(
    currentTab: DarkDeskTab,
    onSelectTab: (DarkDeskTab) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .width(DarkDeskThemeTokens.SidebarWidth)
            .fillMaxHeight()
            .background(DarkDeskThemeTokens.colors.bgSurfaceSubtle)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 24.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Text(AppVersion.APP_NAME, style = MaterialTheme.typography.headlineMedium, color = DarkDeskThemeTokens.colors.textPrimary)
            VersionPill(text = AppVersion.APP_VERSION)
        }
        Text(
            text = "Protocol v${AppVersion.PROTOCOL_VERSION}",
            style = MaterialTheme.typography.bodyMedium,
            color = DarkDeskThemeTokens.colors.textSecondary,
            modifier = Modifier.padding(start = 12.dp, top = 2.dp, bottom = 24.dp)
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DarkDeskTab.entries.forEach { tab ->
                val selected = tab == currentTab
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) DarkDeskThemeTokens.colors.accentSoft else DarkDeskThemeTokens.colors.bgSurfaceSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectTab(tab)
                        }
                        .testTag("sidebar_tab_${tab.route}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (selected) tab.activeIcon else tab.inactiveIcon,
                            contentDescription = tab.label,
                            tint = if (selected) DarkDeskThemeTokens.colors.accentContent else DarkDeskThemeTokens.colors.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) DarkDeskThemeTokens.colors.accentContent else DarkDeskThemeTokens.colors.textPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OneUiBottomNavBar(
    currentTab: DarkDeskTab,
    onSelectTab: (DarkDeskTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val navBg = if (DarkDeskThemeTokens.colors.isLight) DarkDeskThemeTokens.colors.bgSurface else DarkDeskThemeTokens.colors.bgCanvas
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = navBg
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 1.dp,
                color = DarkDeskThemeTokens.colors.borderDivider
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DarkDeskTab.entries.forEach { tab ->
                    val selected = tab == currentTab
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectTab(tab)
                            }
                            .padding(horizontal = 2.dp, vertical = 4.dp)
                            .testTag("bottom_tab_${tab.route}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (selected) DarkDeskThemeTokens.colors.accentSoft
                                    else navBg
                                )
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (selected) tab.activeIcon else tab.inactiveIcon,
                                contentDescription = tab.label,
                                tint = if (selected) DarkDeskThemeTokens.colors.accentContent else DarkDeskThemeTokens.colors.textSecondary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                letterSpacing = (-0.1).sp
                            ),
                            color = if (selected) DarkDeskThemeTokens.colors.accentContent else DarkDeskThemeTokens.colors.textSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
