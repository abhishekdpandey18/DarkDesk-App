package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.TrustedHost
import com.example.network.ConnectionState
import com.example.network.DarkDeskProtocol
import com.example.network.DiscoveredHost
import com.example.network.SessionTransportMode
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * Compact One UI 7 bottom sheet housing host switching, parallel auto-connect retry,
 * USB tunnel status, mDNS discovery list, trusted hosts, manual IP entry, and QR pairing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostConnectionSheet(
    connectionState: ConnectionState,
    transportMode: SessionTransportMode,
    discoveredHosts: List<DiscoveredHost>,
    trustedHosts: List<TrustedHost>,
    hostLatencies: Map<String, Int>,
    isUsbTunnelReady: Boolean,
    isScanning: Boolean,
    lastManualIp: String,
    lastManualPort: Int,
    onAutoConnect: () -> Unit,
    onRescan: () -> Unit,
    onConnectUsb: () -> Unit,
    onConnectHost: (DiscoveredHost) -> Unit,
    onConnectTrusted: (TrustedHost) -> Unit,
    onRemoveTrusted: (String) -> Unit,
    onConnectManual: (ip: String, port: Int) -> Unit,
    onDisconnect: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onBroadcastUdp: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val c = DarkDeskThemeTokens.colors
    var showManual by remember { mutableStateOf(false) }
    var manualIp by remember(lastManualIp) { mutableStateOf(lastManualIp) }
    var manualPort by remember(lastManualPort) { mutableStateOf(lastManualPort.toString()) }

    val connectedHost = (connectionState as? ConnectionState.Connected)?.host
    val isConnected = connectedHost != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.bgSurfaceElevated,
        shape = RoundedCornerShape(
            topStart = DarkDeskThemeTokens.SheetCorner,
            topEnd = DarkDeskThemeTokens.SheetCorner
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SheetHeaderRow(
                title = "Hosts",
                actionLabel = if (isScanning) "Scanning" else "Rescan",
                onAction = onRescan
            )

            // Active status summary pill
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = c.bgSurfaceInteractive,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(
                                when (transportMode) {
                                    SessionTransportMode.DISPLAY_ACTIVE -> c.accent
                                    SessionTransportMode.CONTROL_ACTIVE -> c.statusSuccess
                                    SessionTransportMode.CONNECTING -> c.statusWarning
                                    SessionTransportMode.OFFLINE -> c.textSecondary.copy(alpha = 0.45f)
                                }
                            )
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = connectedHost?.name ?: transportMode.badgeLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textPrimary
                        )
                        val liveSub = when {
                            connectedHost != null -> {
                                val rtt = connectedHost.latencyMs?.let { " · ${it}ms" }.orEmpty()
                                "${transportMode.badgeLabel}$rtt"
                            }
                            isUsbTunnelReady -> "USB Tunnel Ready"
                            else -> "Idle"
                        }
                        Text(
                            text = liveSub,
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary
                        )
                    }
                    if (isConnected) {
                        OneUiPillButton(
                            text = "Disconnect",
                            variant = PillButtonVariant.SECONDARY,
                            onClick = onDisconnect,
                            testTag = "host_sheet_disconnect_button"
                        )
                    } else {
                        OneUiPillButton(
                            text = "Auto",
                            variant = PillButtonVariant.PRIMARY,
                            onClick = onAutoConnect,
                            testTag = "host_sheet_auto_connect_button"
                        )
                    }
                }
            }

            // Quick Actions: USB, QR, Manual IP
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OneUiPillButton(
                    text = if (isUsbTunnelReady) "USB Live" else "USB",
                    variant = if (isUsbTunnelReady) PillButtonVariant.PRIMARY else PillButtonVariant.SECONDARY,
                    leadingIcon = Icons.Rounded.Usb,
                    onClick = onConnectUsb,
                    modifier = Modifier.weight(1f),
                    testTag = "host_sheet_usb_button"
                )
                OneUiPillButton(
                    text = "Scan QR",
                    variant = PillButtonVariant.SECONDARY,
                    leadingIcon = Icons.Rounded.QrCodeScanner,
                    onClick = {
                        onDismiss()
                        onOpenQrScanner()
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "host_sheet_qr_button"
                )
                OneUiPillButton(
                    text = "Manual IP",
                    variant = PillButtonVariant.SECONDARY,
                    leadingIcon = Icons.Rounded.Add,
                    onClick = { showManual = !showManual },
                    modifier = Modifier.weight(1f),
                    testTag = "host_sheet_manual_toggle"
                )
            }

            OneUiPillButton(
                text = "Broadcast",
                variant = PillButtonVariant.SECONDARY,
                leadingIcon = Icons.Rounded.CellTower,
                onClick = onBroadcastUdp,
                modifier = Modifier.fillMaxWidth(),
                testTag = "host_sheet_broadcast_button"
            )

            if (showManual) {
                val tfColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = c.accentContent,
                    unfocusedBorderColor = c.borderDivider,
                    focusedContainerColor = c.bgSurfaceInteractive,
                    unfocusedContainerColor = c.bgSurfaceInteractive,
                    focusedTextColor = c.textPrimary,
                    unfocusedTextColor = c.textPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = { manualIp = it },
                        label = { Text("IP Address") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = tfColors,
                        modifier = Modifier.weight(1.7f)
                    )
                    OutlinedTextField(
                        value = manualPort,
                        onValueChange = { manualPort = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        colors = tfColors,
                        modifier = Modifier.weight(0.9f)
                    )
                }
                OneUiPillButton(
                    text = "Connect Host",
                    variant = PillButtonVariant.PRIMARY,
                    onClick = {
                        val ip = manualIp.trim()
                        val port = manualPort.toIntOrNull() ?: DarkDeskProtocol.DEFAULT_VIDEO_PORT
                        if (ip.isNotEmpty()) {
                            onConnectManual(ip, port)
                            onDismiss()
                        }
                    },
                    enabled = manualIp.trim().isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "host_sheet_manual_connect_button"
                )
            }

            // Trusted hosts
            if (trustedHosts.isNotEmpty()) {
                Text("Trusted Hosts", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                trustedHosts.forEach { trusted ->
                    val rtt = hostLatencies[trusted.ipAddress]
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = c.bgSurfaceInteractive,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onConnectTrusted(trusted)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Computer,
                                contentDescription = "Trusted host",
                                tint = c.accentContent,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = trusted.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = c.textPrimary
                                )
                                Text(
                                    text = trusted.ipAddress + (rtt?.let { " · ${it}ms" }.orEmpty()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.textSecondary
                                )
                            }
                            IconButton(onClick = { onRemoveTrusted(trusted.id) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove host",
                                    tint = c.textSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Discovered LAN hosts
            Text("Nearby Hosts", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            if (discoveredHosts.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = c.bgSurfaceInteractive,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "No hosts",
                            tint = c.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isScanning) "Scanning LAN…" else "No Hosts",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textSecondary
                        )
                    }
                }
            } else {
                discoveredHosts.forEach { host ->
                    val rtt = hostLatencies[host.ipAddress] ?: host.latencyMs
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = c.bgSurfaceInteractive,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onConnectHost(host)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Computer,
                                contentDescription = host.name,
                                tint = c.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = host.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = c.textPrimary
                                )
                                Text(
                                    text = host.ipAddress + (rtt?.let { " · ${it}ms" }.orEmpty()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.textSecondary
                                )
                            }
                            Text(
                                text = "Connect",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.accentContent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
