package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppVersion
import com.example.DarkDeskViewModel
import com.example.R
import com.example.data.TrustedHost
import com.example.network.ConnectionState
import com.example.network.DarkDeskProtocol
import com.example.network.DiscoveredHost
import com.example.ui.components.HostStatusBadge
import com.example.ui.components.OneUiBottomDialog
import com.example.ui.components.OneUiCardGroup
import com.example.ui.components.OneUiGroupDivider
import com.example.ui.components.OneUiPillButton
import com.example.ui.components.OneUiScaffold
import com.example.ui.components.OneUiSettingRow
import com.example.ui.components.OneUiStatusPill
import com.example.ui.components.PillButtonVariant
import com.example.ui.components.PluginsSheet
import com.example.ui.components.QrPairingDialog
import com.example.ui.components.VersionPill
import com.example.ui.theme.DarkDeskThemeTokens

@Composable
fun ConnectScreen(viewModel: DarkDeskViewModel) {
    val hosts by viewModel.discoveredHosts.collectAsStateWithLifecycle()
    val latencies by viewModel.hostLatencies.collectAsStateWithLifecycle()
    val trustedHosts by viewModel.trustedHosts.collectAsStateWithLifecycle()
    val activeHosts by viewModel.activeHosts.collectAsStateWithLifecycle()
    val activeHostId by viewModel.activeHostId.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val nsdError by viewModel.nsdError.collectAsStateWithLifecycle()
    val isUsbReady by viewModel.isUsbTunnelReady.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val isTlsActive by viewModel.isTlsActive.collectAsStateWithLifecycle()
    val hostStatus by viewModel.hostStatus.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val permissions by viewModel.permissionStatus.collectAsStateWithLifecycle()
    val lastIp by viewModel.lastManualIp.collectAsStateWithLifecycle()
    val lastPort by viewModel.lastManualPort.collectAsStateWithLifecycle()
    val v17State by viewModel.v17State.collectAsStateWithLifecycle()

    var showManualDialog by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var pendingPinHost by remember { mutableStateOf<DiscoveredHost?>(null) }
    var pluginHostId by remember { mutableStateOf<String?>(null) }

    val safFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.setSafTreeUri(uri)
    }

    val (statusLabel, statusDot, pulse) = when (connectionState) {
        is ConnectionState.Connected -> Triple(if (isTlsActive) "TLS-Pinned" else "Connected", DarkDeskThemeTokens.colors.statusSuccess, false)
        is ConnectionState.Reconnecting -> Triple(
            "Reconnecting ${(connectionState as ConnectionState.Reconnecting).secondsLeft}s",
            DarkDeskThemeTokens.colors.statusWarning,
            true
        )
        is ConnectionState.LocalTestMode -> Triple("Local Test", DarkDeskThemeTokens.colors.accentContent, false)
        is ConnectionState.Connecting -> Triple("Connecting", DarkDeskThemeTokens.colors.statusSearching, true)
        is ConnectionState.Error -> Triple(
            (connectionState as ConnectionState.Error).message.take(24),
            DarkDeskThemeTokens.colors.statusError,
            false
        )
        else -> when {
            isUsbReady -> Triple("USB Ready", DarkDeskThemeTokens.colors.statusSuccess, false)
            isScanning -> Triple("Scanning", DarkDeskThemeTokens.colors.statusSearching, true)
            else -> Triple("Standby", DarkDeskThemeTokens.colors.accentContent, false)
        }
    }

    OneUiScaffold(
        title = AppVersion.APP_NAME,
        titleBadge = { VersionPill(text = AppVersion.APP_FULL_TITLE) },
        headerContent = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HostStatusBadge(status = hostStatus)
                    OneUiStatusPill(text = statusLabel, dotColor = statusDot, pulse = pulse)
                }
                if (v17State.publicWifiWarning && settings.requireVpnOnPublicWifi) {
                    OneUiStatusPill(text = "No VPN", dotColor = DarkDeskThemeTokens.colors.statusWarning)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OneUiPillButton(
                        text = "Scan QR",
                        leadingIcon = Icons.Rounded.QrCodeScanner,
                        onClick = { showQrDialog = true },
                        testTag = "scan_host_qr_button"
                    )
                    if (connectionState is ConnectionState.Connected) {
                        OneUiPillButton(
                            text = "Panic",
                            leadingIcon = Icons.Rounded.Lock,
                            variant = PillButtonVariant.DESTRUCTIVE,
                            onClick = { viewModel.triggerPanicLock("connect_header") },
                            testTag = "connect_panic_button"
                        )
                    }
                }
            }
        },
        topBarActions = {
            IconButton(
                onClick = viewModel::refreshDiscoveryAndUsb,
                modifier = Modifier
                    .testTag("connect_refresh_button")
                    .semantics { contentDescription = "Refresh network scan" }
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = DarkDeskThemeTokens.colors.textPrimary
                )
            }
        },
        floatingActionButton = {
            OneUiPillButton(
                text = "Manual IP",
                variant = PillButtonVariant.SECONDARY,
                onClick = { showManualDialog = true },
                leadingIcon = Icons.Rounded.Add,
                testTag = "manual_ip_fab"
            )
        }
    ) {
        // Multi-device active session switcher
        if (activeHosts.size > 1) {
            item(key = "active_hosts_switcher") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    activeHosts.values.forEach { h ->
                        val selected = h.id == activeHostId
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) DarkDeskThemeTokens.colors.accentSoft else DarkDeskThemeTokens.colors.bgSurface,
                            border = BorderStroke(1.dp, if (selected) DarkDeskThemeTokens.colors.accentBorder else DarkDeskThemeTokens.colors.borderDivider),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { viewModel.switchActiveHost(h.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Computer, null, tint = if (selected) DarkDeskThemeTokens.colors.accentContent else DarkDeskThemeTokens.colors.textSecondary, modifier = Modifier.size(16.dp))
                                Text(h.name, style = MaterialTheme.typography.labelLarge, color = if (selected) DarkDeskThemeTokens.colors.accentContent else DarkDeskThemeTokens.colors.textPrimary, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // Active session resume banner + ecosystem quick pills
        if (connectionState is ConnectionState.Connected ||
            connectionState is ConnectionState.Reconnecting ||
            connectionState is ConnectionState.LocalTestMode
        ) {
            val sessionTitle = when (val s = connectionState) {
                is ConnectionState.Connected -> s.host.name
                is ConnectionState.Reconnecting -> "Reconnecting · ${s.target.name}"
                else -> "Local Test"
            }
            val sessionSubtitle = when (val s = connectionState) {
                is ConnectionState.Connected -> "${if (s.isTlsActive) "TLS · " else ""}${s.host.ipAddress}:${s.host.videoPort}"
                is ConnectionState.Reconnecting -> "${s.secondsLeft}s"
                else -> null
            }
            item(key = "active_session_banner") {
                OneUiCardGroup(
                    containerColor = DarkDeskThemeTokens.colors.accentSoft,
                    borderColor = DarkDeskThemeTokens.colors.accentBorder
                ) {
                    OneUiSettingRow(
                        title = sessionTitle,
                        subtitle = sessionSubtitle,
                        useMonospaceSubtitle = true,
                        leadingIcon = Icons.Rounded.DesktopWindows,
                        onClick = viewModel::reopenCanvas,
                        testTag = "resume_canvas_row",
                        trailing = {
                            OneUiPillButton(
                                text = "Open",
                                onClick = viewModel::reopenCanvas,
                                testTag = "resume_canvas_button"
                            )
                        }
                    )
                }
            }
            if (connectionState is ConnectionState.Connected) {
                item(key = "ecosystem_quick_actions") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OneUiPillButton("Ping", variant = PillButtonVariant.SECONDARY, leadingIcon = Icons.Rounded.Vibration, onClick = { viewModel.sendPingToHost() }, testTag = "quick_ping_button")
                        OneUiPillButton("Find Host", variant = PillButtonVariant.SECONDARY, leadingIcon = Icons.Rounded.NotificationsActive, onClick = { viewModel.triggerFindPhoneRemote(true) }, testTag = "quick_find_button")
                        OneUiPillButton("Send Clip", variant = PillButtonVariant.SECONDARY, leadingIcon = Icons.Rounded.ContentPasteGo, onClick = viewModel::sendCurrentClipboard, testTag = "quick_clip_button")
                        OneUiPillButton("Lock", variant = PillButtonVariant.SECONDARY, leadingIcon = Icons.Rounded.Lock, onClick = viewModel::lockDesktop, testTag = "quick_lock_button")
                        OneUiPillButton("Unlock", variant = PillButtonVariant.SECONDARY, leadingIcon = Icons.Rounded.LockOpen, onClick = viewModel::requestUnlockDesktop, testTag = "quick_unlock_button")
                    }
                }
            }
        }

        // Smart USB Plug-and-Play Hero Card
        if (isUsbReady) {
            item(key = "quick_usb_card") {
                OneUiCardGroup(
                    title = "USB",
                    borderColor = DarkDeskThemeTokens.colors.statusSuccess.copy(alpha = 0.5f)
                ) {
                    OneUiSettingRow(
                        title = "USB Ready",
                        subtitle = "127.0.0.1:5900 · 5902",
                        useMonospaceSubtitle = true,
                        leadingIcon = Icons.Rounded.Usb,
                        leadingIconTint = DarkDeskThemeTokens.colors.statusSuccess,
                        leadingContainerColor = DarkDeskThemeTokens.colors.statusSuccess.copy(alpha = 0.14f),
                        onClick = viewModel::connectUsb,
                        testTag = "quick_usb_connect_row",
                        trailing = {
                            OneUiPillButton(
                                text = "Connect",
                                onClick = viewModel::connectUsb,
                                testTag = "quick_usb_connect_button"
                            )
                        }
                    )
                }
            }
        }

        // Trusted Hosts (1-tap reconnect + per-device plugins)
        if (trustedHosts.isNotEmpty()) {
            item(key = "trusted_hosts_group") {
                OneUiCardGroup(title = "Trusted") {
                    trustedHosts.take(6).forEachIndexed { index, trusted ->
                        if (index > 0) OneUiGroupDivider(hasLeadingIcon = true)
                        val tlsTag = if (trusted.sha256Pin.isNotBlank()) " · TLS" else ""
                        OneUiSettingRow(
                            title = trusted.name,
                            subtitle = "${trusted.ipAddress}:${trusted.videoPort}$tlsTag · ${trusted.enabledPlugins.size} plugins",
                            useMonospaceSubtitle = true,
                            leadingIcon = Icons.Rounded.History,
                            onClick = { viewModel.connectTrustedHost(trusted) },
                            testTag = "trusted_host_${trusted.id}",
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { pluginHostId = trusted.id },
                                        modifier = Modifier
                                            .testTag("trusted_plugins_${trusted.id}")
                                            .semantics { contentDescription = "Plugins for ${trusted.name}" }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Extension,
                                            contentDescription = null,
                                            tint = DarkDeskThemeTokens.colors.accentContent,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.removeTrustedHost(trusted.id) },
                                        modifier = Modifier.semantics { contentDescription = "Forget ${trusted.name}" }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = null,
                                            tint = DarkDeskThemeTokens.colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // Discovered Linux Hosts (mDNS _darkdesk._tcp)
        item(key = "discovered_hosts_section") {
            OneUiCardGroup(title = "Hosts") {
                if (hosts.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(128.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.hero_darkdesk_cyan_1798031203469),
                                contentDescription = "DarkDesk wireless display",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, DarkDeskThemeTokens.colors.bgSurface.copy(alpha = 0.45f))
                                        )
                                    )
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (isScanning) "Scanning" else "No Hosts",
                            style = MaterialTheme.typography.titleMedium,
                            color = DarkDeskThemeTokens.colors.textPrimary,
                            textAlign = TextAlign.Center
                        )
                        if (nsdError != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = nsdError.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = DarkDeskThemeTokens.colors.statusWarning,
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OneUiPillButton(
                                text = "Rescan",
                                onClick = viewModel::refreshDiscoveryAndUsb,
                                variant = PillButtonVariant.SECONDARY,
                                leadingIcon = Icons.Rounded.Refresh,
                                modifier = Modifier.weight(1f),
                                testTag = "empty_rescan_button"
                            )
                            OneUiPillButton(
                                text = "Local Test",
                                onClick = viewModel::launchLocalTestCanvas,
                                variant = PillButtonVariant.PRIMARY,
                                leadingIcon = Icons.Rounded.TouchApp,
                                modifier = Modifier.weight(1f),
                                testTag = "launch_local_test_button"
                            )
                        }
                    }
                } else {
                    hosts.forEachIndexed { index, host ->
                        if (index > 0) OneUiGroupDivider(hasLeadingIcon = true)
                        val rtt = latencies[host.id]
                        val rttText = if (rtt != null) " · ${rtt}ms" else ""
                        OneUiSettingRow(
                            title = host.name,
                            subtitle = "${host.ipAddress}:${host.videoPort} · ${host.distroHint}$rttText",
                            useMonospaceSubtitle = true,
                            leadingIcon = Icons.Rounded.Computer,
                            onClick = {
                                if (host.pinRequired) pendingPinHost = host else viewModel.connectHost(host)
                            },
                            testTag = "discovered_host_${host.id}",
                            trailing = {
                                OneUiPillButton(
                                    text = "Connect",
                                    onClick = {
                                        if (host.pinRequired) pendingPinHost = host else viewModel.connectHost(host)
                                    },
                                    testTag = "connect_host_btn_${host.id}"
                                )
                            }
                        )
                    }
                }
            }
        }

        if (hosts.isNotEmpty()) {
            item(key = "local_test_group") {
                OneUiCardGroup(title = "Preview") {
                    OneUiSettingRow(
                        title = "Local Test",
                        leadingIcon = Icons.Rounded.TouchApp,
                        onClick = viewModel::launchLocalTestCanvas,
                        testTag = "local_test_row",
                        trailing = {
                            OneUiPillButton(
                                text = "Open",
                                variant = PillButtonVariant.SECONDARY,
                                onClick = viewModel::launchLocalTestCanvas
                            )
                        }
                    )
                }
            }
        }

        // Linux Host Setup Commands
        item(key = "linux_host_setup_group") {
            OneUiCardGroup(title = "Host v${AppVersion.PROTOCOL_VERSION}") {
                val usbCmd = "adb reverse tcp:5900 tcp:5900 && adb reverse tcp:5901 tcp:5901 && adb reverse tcp:5902 tcp:5902"
                OneUiSettingRow(
                    title = "USB Tunnel",
                    subtitle = usbCmd,
                    useMonospaceSubtitle = true,
                    leadingIcon = Icons.Rounded.Terminal,
                    onClick = { viewModel.copyTextToClipboard("ADB command", usbCmd) },
                    trailing = {
                        IconButton(
                            onClick = { viewModel.copyTextToClipboard("ADB command", usbCmd) },
                            modifier = Modifier.semantics { contentDescription = "Copy ADB command" }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                tint = DarkDeskThemeTokens.colors.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                val daemonCmd = "python3 linux_host/darkdesk_host.py"
                OneUiSettingRow(
                    title = "Host Daemon",
                    subtitle = daemonCmd,
                    useMonospaceSubtitle = true,
                    leadingIcon = Icons.Rounded.Lan,
                    onClick = { viewModel.copyTextToClipboard("host command", daemonCmd) }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSettingRow(
                    title = "Web Panel",
                    subtitle = AppVersion.WEB_PANEL_URL,
                    useMonospaceSubtitle = true,
                    leadingIcon = Icons.Rounded.Web,
                    onClick = { viewModel.copyTextToClipboard("web panel URL", AppVersion.WEB_PANEL_URL) }
                )
            }
        }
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

    if (showManualDialog) {
        ManualConnectDialogV13(
            initialIp = lastIp,
            initialPort = lastPort,
            initialResolution = settings.resolvedResolutionLabel,
            onDismiss = { showManualDialog = false },
            onConnect = { ip, port, res, pin ->
                showManualDialog = false
                viewModel.connectManual(ip, port, res, pin)
            }
        )
    }

    pendingPinHost?.let { host ->
        PinPromptDialog(
            hostName = host.name,
            onDismiss = { pendingPinHost = null },
            onConfirm = { pin ->
                pendingPinHost = null
                viewModel.connectHost(host, pin = pin)
            }
        )
    }

    pluginHostId?.let { id ->
        val host: TrustedHost? = trustedHosts.firstOrNull { it.id == id }
        if (host != null) {
            PluginsSheet(
                host = host,
                permissions = permissions,
                onTogglePlugin = { plugin -> viewModel.toggleHostPlugin(host.id, plugin) },
                onOpenNotificationSettings = viewModel::openNotificationListenerSettings,
                onPickSafFolder = { safFolderLauncher.launch(null) },
                onPermissionsUpdated = {
                    viewModel.refreshPermissionStatus()
                    viewModel.startCallMonitorIfPermitted()
                },
                onDismiss = { pluginHostId = null }
            )
        }
    }
}

@Composable
private fun ManualConnectDialogV13(
    initialIp: String,
    initialPort: Int,
    initialResolution: String,
    onDismiss: () -> Unit,
    onConnect: (String, Int, String, String) -> Unit
) {
    var ipText by remember { mutableStateOf(initialIp) }
    var portText by remember { mutableStateOf(initialPort.toString()) }
    var resText by remember { mutableStateOf(initialResolution) }
    var pinText by remember { mutableStateOf("") }

    val parsedPort = portText.toIntOrNull()
    val isValid = ipText.trim().isNotEmpty() && parsedPort != null && parsedPort in 1..65533

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = DarkDeskThemeTokens.colors.accentContent,
        unfocusedBorderColor = DarkDeskThemeTokens.colors.borderDivider,
        focusedContainerColor = DarkDeskThemeTokens.colors.bgSurfaceInteractive,
        unfocusedContainerColor = DarkDeskThemeTokens.colors.bgSurfaceInteractive,
        focusedTextColor = DarkDeskThemeTokens.colors.textPrimary,
        unfocusedTextColor = DarkDeskThemeTokens.colors.textPrimary,
        focusedLabelColor = DarkDeskThemeTokens.colors.accentContent,
        unfocusedLabelColor = DarkDeskThemeTokens.colors.textSecondary,
        cursorColor = DarkDeskThemeTokens.colors.accentContent
    )

    OneUiBottomDialog(
        title = "Manual Connect",
        onDismissRequest = onDismiss,
        confirmText = "Connect",
        confirmEnabled = isValid,
        onConfirm = {
            if (isValid && parsedPort != null) {
                onConnect(ipText.trim(), parsedPort, resText.trim(), pinText.take(4))
            }
        }
    ) {
        OutlinedTextField(
            value = ipText,
            onValueChange = { ipText = it },
            label = { Text("Host IP") },
            placeholder = { Text("192.168.1.42") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = fieldColors,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("manual_ip_input")
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = portText,
                onValueChange = { portText = it.filter(Char::isDigit) },
                label = { Text("Port") },
                placeholder = { Text(DarkDeskProtocol.DEFAULT_VIDEO_PORT.toString()) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors,
                modifier = Modifier.weight(0.9f)
            )
            OutlinedTextField(
                value = resText,
                onValueChange = { resText = it },
                label = { Text("Resolution") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors,
                modifier = Modifier.weight(1.2f)
            )
            OutlinedTextField(
                value = pinText,
                onValueChange = { pinText = it.filter(Char::isDigit).take(4) },
                label = { Text("PIN") },
                placeholder = { Text("Opt.") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors,
                modifier = Modifier.weight(0.8f)
            )
        }
    }
}

@Composable
private fun PinPromptDialog(
    hostName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    OneUiBottomDialog(
        title = "Enter PIN",
        onDismissRequest = onDismiss,
        confirmText = "Pair",
        confirmEnabled = pin.length == 4,
        onConfirm = { onConfirm(pin) }
    ) {
        Text(
            text = hostName,
            style = MaterialTheme.typography.titleMedium,
            color = DarkDeskThemeTokens.colors.textSecondary
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = pin,
            onValueChange = { pin = it.filter(Char::isDigit).take(4) },
            label = { Text("4-digit PIN") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pin_prompt_input")
        )
    }
}
