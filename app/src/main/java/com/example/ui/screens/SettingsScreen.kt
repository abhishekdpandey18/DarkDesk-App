package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DoNotTouch
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppVersion
import com.example.DarkDeskViewModel
import com.example.V17HubSheet
import com.example.data.InputMode
import com.example.data.PressureCurve
import com.example.data.ResolutionPreset
import com.example.data.VideoCodecOption
import com.example.ui.components.NotificationFilterSheet
import com.example.ui.components.OneUiBottomDialog
import com.example.ui.components.OneUiCardGroup
import com.example.ui.components.OneUiGroupDivider
import com.example.ui.components.OneUiPillButton
import com.example.ui.components.OneUiScaffold
import com.example.ui.components.OneUiSettingRow
import com.example.ui.components.OneUiSlider
import com.example.ui.components.OneUiSwitchRow
import com.example.ui.components.PillButtonVariant
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.DarkDeskThemeTokens
import com.example.ui.theme.HapticProfile
import com.example.ui.theme.ThemeMode

@Composable
fun SettingsScreen(viewModel: DarkDeskViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val trustedHosts by viewModel.trustedHosts.collectAsStateWithLifecycle()
    val decoderSummary by viewModel.decoderSummary.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val mutedPackages by viewModel.mutedPackages.collectAsStateWithLifecycle()
    val permissions by viewModel.permissionStatus.collectAsStateWithLifecycle()
    val diagnosticReport by viewModel.diagnosticReport.collectAsStateWithLifecycle()
    val deckConfig by viewModel.notificationDeckConfig.collectAsStateWithLifecycle()

    var showCustomResDialog by remember { mutableStateOf(false) }
    var showNotifFilters by remember { mutableStateOf(false) }

    val safFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.setSafTreeUri(uri)
    }
    val ringtoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            viewModel.updateSettings { it.copy(pingToneUri = uri?.toString().orEmpty()) }
        }
    }

    OneUiScaffold(
        title = "Settings"
    ) {
        // DISPLAY & ADAPTIVE BITRATE
        item(key = "settings_display") {
            OneUiCardGroup(title = "Display") {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    SettingLabelRow("Resolution", settings.resolvedResolutionLabel, true)
                    Spacer(modifier = Modifier.height(10.dp))
                    ChipRow(
                        items = ResolutionPreset.entries,
                        selected = settings.resolutionPreset,
                        labelOf = { it.label },
                        onSelect = { preset ->
                            viewModel.updateSettings { it.copy(resolutionPreset = preset) }
                            if (preset == ResolutionPreset.CUSTOM) showCustomResDialog = true
                        },
                        testTagPrefix = "res_chip"
                    )
                }
                OneUiGroupDivider(hasLeadingIcon = false)
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    SettingLabelRow("Refresh", "${settings.refreshRateHz} Hz", true)
                    Spacer(modifier = Modifier.height(10.dp))
                    ChipRow(
                        items = listOf(60, 90, 120),
                        selected = settings.refreshRateHz,
                        labelOf = { "$it Hz" },
                        onSelect = { hz -> viewModel.updateSettings { it.copy(refreshRateHz = hz) } },
                        testTagPrefix = "hz_chip"
                    )
                }
                OneUiGroupDivider(hasLeadingIcon = false)
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    SettingLabelRow("Codec", settings.videoCodec.label, true)
                    Spacer(modifier = Modifier.height(10.dp))
                    ChipRow(
                        items = VideoCodecOption.entries,
                        selected = settings.videoCodec,
                        labelOf = { it.label },
                        onSelect = { codec -> viewModel.updateSettings { it.copy(videoCodec = codec) } },
                        testTagPrefix = "codec_chip"
                    )
                }
                OneUiGroupDivider(hasLeadingIcon = false)
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                    SettingLabelRow("Bitrate", "${settings.bitrateMbps} Mbps", true)
                    OneUiSlider(
                        value = settings.bitrateMbps.toFloat(),
                        valueRange = 4f..40f,
                        onValueChange = { mbps ->
                            viewModel.updateSettings { it.copy(bitrateMbps = mbps.toInt().coerceIn(4, 40)) }
                        },
                        testTag = "bitrate_slider"
                    )
                }
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "ABR",
                    leadingIcon = Icons.Rounded.AutoMode,
                    checked = settings.adaptiveBitrate,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(adaptiveBitrate = enabled) } },
                    testTag = "switch_abr"
                )
            }
        }

        // AUDIO RECEIVER (PORT 5902)
        item(key = "settings_audio") {
            OneUiCardGroup(title = "Audio") {
                OneUiSwitchRow(
                    title = "Audio",
                    subtitle = "Port 5902",
                    leadingIcon = Icons.Rounded.VolumeUp,
                    checked = settings.audioReceiverEnabled,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(audioReceiverEnabled = enabled) } },
                    testTag = "switch_audio_receiver"
                )
                OneUiGroupDivider(hasLeadingIcon = false)
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                    SettingLabelRow("Volume", "${(settings.audioVolume * 100).toInt()}%", true)
                    OneUiSlider(
                        value = settings.audioVolume,
                        valueRange = 0f..1f,
                        onValueChange = { viewModel.setAudioVolume(it) },
                        testTag = "settings_audio_volume_slider"
                    )
                }
            }
        }

        // INPUT & STYLUS
        item(key = "settings_input") {
            OneUiCardGroup(title = "Input") {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    SettingLabelRow("Input Mode", settings.defaultInputMode.label)
                    Spacer(modifier = Modifier.height(10.dp))
                    ChipRow(
                        items = InputMode.entries,
                        selected = settings.defaultInputMode,
                        labelOf = { it.label },
                        onSelect = { mode -> viewModel.updateSettings { it.copy(defaultInputMode = mode) } },
                        testTagPrefix = "input_mode_chip"
                    )
                }
                OneUiGroupDivider(hasLeadingIcon = false)
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    SettingLabelRow("Pressure", settings.pressureCurve.label)
                    Spacer(modifier = Modifier.height(10.dp))
                    ChipRow(
                        items = PressureCurve.entries,
                        selected = settings.pressureCurve,
                        labelOf = { it.label },
                        onSelect = { curve -> viewModel.updateSettings { it.copy(pressureCurve = curve) } },
                        testTagPrefix = "curve_chip"
                    )
                }
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "Palm Reject",
                    leadingIcon = Icons.Rounded.DoNotTouch,
                    checked = settings.palmRejection,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(palmRejection = enabled) } }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "Haptics",
                    leadingIcon = Icons.Rounded.Vibration,
                    checked = settings.hapticFeedback,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(hapticFeedback = enabled) } }
                )
            }
        }

        // OLED & EXTRAS
        item(key = "settings_extras") {
            OneUiCardGroup(title = "Appearance") {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    SettingLabelRow("Theme", settings.themeMode.label)
                    Spacer(modifier = Modifier.height(10.dp))
                    ChipRow(
                        items = ThemeMode.entries,
                        selected = settings.themeMode,
                        labelOf = { it.label },
                        onSelect = { mode -> viewModel.updateSettings { it.copy(themeMode = mode) } },
                        testTagPrefix = "theme_mode_chip"
                    )
                }
                OneUiGroupDivider(hasLeadingIcon = false)
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    SettingLabelRow("Haptics Profile", settings.hapticProfile.label)
                    Spacer(modifier = Modifier.height(10.dp))
                    ChipRow(
                        items = HapticProfile.entries,
                        selected = settings.hapticProfile,
                        labelOf = { it.label },
                        onSelect = { hp -> viewModel.updateSettings { it.copy(hapticProfile = hp) } },
                        testTagPrefix = "haptic_chip"
                    )
                }
                OneUiGroupDivider(hasLeadingIcon = false)
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(DarkDeskThemeTokens.IconContainerCorner))
                                .background(DarkDeskThemeTokens.colors.accentSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = null,
                                tint = DarkDeskThemeTokens.colors.accentContent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text("Accent", style = MaterialTheme.typography.titleMedium, color = DarkDeskThemeTokens.colors.textPrimary)
                            Text(settings.accentPreset.label, style = MaterialTheme.typography.bodyMedium, color = DarkDeskThemeTokens.colors.textSecondary)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AccentPreset.entries.forEach { preset ->
                            val selected = settings.accentPreset == preset
                            val haptic = LocalHapticFeedback.current
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) preset.soft else DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                                border = if (selected) BorderStroke(1.5.dp, preset.primary) else null,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.updateSettings { it.copy(accentPreset = preset) }
                                    }
                                    .testTag("settings_accent_${preset.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(preset.primary)
                                    )
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) preset.primary else DarkDeskThemeTokens.colors.textPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "OLED Shift",
                    leadingIcon = Icons.Rounded.Security,
                    checked = settings.oledBurnInProtection,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(oledBurnInProtection = enabled) } }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "Left Edge Bar",
                    leadingIcon = Icons.Rounded.ViewSidebar,
                    checked = settings.edgeBarOnLeft,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(edgeBarOnLeft = enabled) } }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "Clipboard",
                    leadingIcon = Icons.Rounded.ContentPasteGo,
                    checked = settings.autoSyncClipboard,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(autoSyncClipboard = enabled) } }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "Keep Awake",
                    leadingIcon = Icons.Rounded.WbSunny,
                    checked = settings.keepScreenAwake,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(keepScreenAwake = enabled) } }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "Telemetry",
                    leadingIcon = Icons.Rounded.Speed,
                    checked = settings.showTelemetryOverlay,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(showTelemetryOverlay = enabled) } }
                )
            }
        }

        // CONNECTION
        item(key = "settings_connection") {
            OneUiCardGroup(title = "Connection") {
                OneUiSwitchRow(
                    title = "Auto-Reconnect",
                    subtitle = "15s",
                    leadingIcon = Icons.Rounded.Refresh,
                    checked = settings.autoReconnect,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(autoReconnect = enabled) } }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                val autoConnectLaunch by viewModel.autoConnectOnLaunch.collectAsStateWithLifecycle()
                OneUiSwitchRow(
                    title = "Auto-Connect",
                    subtitle = if (autoConnectLaunch) "On Launch" else "Manual",
                    leadingIcon = Icons.Rounded.Refresh,
                    checked = autoConnectLaunch,
                    onCheckedChange = { enabled -> viewModel.setAutoConnectOnLaunch(enabled) }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "Auto-USB",
                    leadingIcon = Icons.Rounded.Usb,
                    checked = settings.autoConnectOnUsbPlugIn,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(autoConnectOnUsbPlugIn = enabled) } }
                )
                if (trustedHosts.isNotEmpty()) {
                    OneUiGroupDivider(hasLeadingIcon = true)
                    OneUiSettingRow(
                        title = "Trusted Hosts",
                        subtitle = "${trustedHosts.size}",
                        leadingIcon = Icons.Rounded.DeleteSweep,
                        leadingIconTint = DarkDeskThemeTokens.colors.statusError,
                        leadingContainerColor = DarkDeskThemeTokens.colors.statusErrorContainer,
                        onClick = viewModel::clearTrustedHosts,
                        trailing = {
                            OneUiPillButton(
                                text = "Clear",
                                variant = PillButtonVariant.DESTRUCTIVE,
                                onClick = viewModel::clearTrustedHosts
                            )
                        }
                    )
                }
            }
        }

        // ECOSYSTEM (v1.6) & NOTIFICATION SHADE DECK (v2.0)
        item(key = "settings_ecosystem") {
            OneUiCardGroup(title = "Ecosystem") {
                OneUiSettingRow(
                    title = "Notification Panel",
                    subtitle = when {
                        !deckConfig.enabled -> "Off"
                        deckConfig.isShadeLocked -> "Locked · ${deckConfig.lockMode.label}"
                        else -> "Active · ${deckConfig.gridLayout.capacity} Buttons"
                    },
                    leadingIcon = Icons.Rounded.NotificationsActive,
                    onClick = { viewModel.openNotificationStudio() },
                    testTag = "settings_notif_studio_row",
                    trailing = {
                        OneUiPillButton(
                            text = "Customize",
                            variant = PillButtonVariant.SECONDARY,
                            onClick = { viewModel.openNotificationStudio() },
                            testTag = "open_notif_studio_button"
                        )
                    }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "TLS Default",
                    subtitle = if (settings.tlsPreferred) "TLS 1.3 / 1.2" else "Legacy TCP",
                    leadingIcon = Icons.Rounded.Lock,
                    checked = settings.tlsPreferred,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(tlsPreferred = enabled) } },
                    testTag = "switch_tls_preferred"
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "Pause Clip",
                    subtitle = if (settings.clipboardPaused) "Paused" else "Live",
                    leadingIcon = Icons.Rounded.PauseCircle,
                    checked = settings.clipboardPaused,
                    onCheckedChange = { paused -> viewModel.updateSettings { it.copy(clipboardPaused = paused) } },
                    testTag = "switch_clipboard_pause"
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSettingRow(
                    title = "App Filters",
                    subtitle = "${mutedPackages.size} muted",
                    leadingIcon = Icons.Rounded.FilterList,
                    onClick = {
                        viewModel.loadInstalledApps()
                        showNotifFilters = true
                    },
                    testTag = "settings_app_filters_row"
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSettingRow(
                    title = "Ping Tone",
                    subtitle = if (settings.pingToneUri.isBlank()) "Default" else "Custom",
                    leadingIcon = Icons.Rounded.NotificationsActive,
                    onClick = {
                        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_NOTIFICATION)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Ping Tone")
                        }
                        ringtoneLauncher.launch(intent)
                    },
                    testTag = "settings_ping_tone_row"
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSettingRow(
                    title = "SAF Folder",
                    subtitle = if (permissions.safFolderSelected) "Selected" else "Unset",
                    leadingIcon = Icons.Rounded.CreateNewFolder,
                    onClick = { safFolderLauncher.launch(null) },
                    testTag = "settings_saf_folder_row"
                )
            }
        }

        // SECURITY (v1.7)
        item(key = "settings_security_v17") {
            OneUiCardGroup(title = "Security") {
                OneUiSwitchRow(
                    title = "App Lock",
                    leadingIcon = Icons.Rounded.Lock,
                    checked = settings.appLockEnabled,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(appLockEnabled = enabled) } }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "VPN Guard",
                    leadingIcon = Icons.Rounded.Security,
                    checked = settings.requireVpnOnPublicWifi,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(requireVpnOnPublicWifi = enabled) } }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "DND Sync",
                    leadingIcon = Icons.Rounded.NotificationsActive,
                    checked = settings.dndSyncEnabled,
                    onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(dndSyncEnabled = enabled) } }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSettingRow(
                    title = "Vault & Audit",
                    leadingIcon = Icons.Rounded.Lock,
                    onClick = { viewModel.openHubSheet(V17HubSheet.SECURITY_VAULT) },
                    testTag = "settings_vault_row"
                )
            }
        }

        // DIAGNOSTICS (v1.8)
        item(key = "settings_diagnostics_v18") {
            OneUiCardGroup(title = "Diagnostics") {
                OneUiSettingRow(
                    title = "Self-Test",
                    subtitle = diagnosticReport?.summaryLine ?: "Hardware check",
                    leadingIcon = Icons.Rounded.HealthAndSafety,
                    onClick = { viewModel.runHardwareSelfTest() },
                    testTag = "settings_self_test_row",
                    trailing = {
                        OneUiPillButton(
                            text = "Run",
                            variant = PillButtonVariant.SECONDARY,
                            onClick = { viewModel.runHardwareSelfTest() },
                            testTag = "run_self_test_button"
                        )
                    }
                )
            }
        }

        // MANDATORY ABOUT & UPDATER CARD: DarkDesk v1.8 (Android App) + Protocol v1.7
        item(key = "settings_about") {
            OneUiCardGroup(title = "About") {
                OneUiSettingRow(
                    title = "${AppVersion.APP_FULL_TITLE} (Android App)",
                    subtitle = "Protocol v${AppVersion.PROTOCOL_VERSION} · 5900–${AppVersion.WEB_PANEL_PORT}",
                    useMonospaceSubtitle = true,
                    leadingIcon = Icons.Rounded.Info,
                    testTag = "about_version_row",
                    trailing = {
                        OneUiPillButton(
                            text = "Updates",
                            variant = PillButtonVariant.SECONDARY,
                            onClick = { viewModel.checkForAppUpdate() },
                            testTag = "check_update_button"
                        )
                    }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSettingRow(
                    title = "Decoder",
                    subtitle = decoderSummary,
                    useMonospaceSubtitle = true,
                    leadingIcon = Icons.Rounded.Memory
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSettingRow(
                    title = "Onboarding",
                    leadingIcon = Icons.Rounded.Refresh,
                    onClick = { viewModel.updateSettings { it.copy(onboardingCompleted = false) } }
                )
            }
        }
    }

    if (showCustomResDialog) {
        CustomResolutionDialog(
            initialWidth = settings.customWidth,
            initialHeight = settings.customHeight,
            onDismiss = { showCustomResDialog = false },
            onSave = { w, h ->
                viewModel.updateSettings { it.copy(customWidth = w, customHeight = h) }
                showCustomResDialog = false
            }
        )
    }

    if (showNotifFilters) {
        NotificationFilterSheet(
            apps = installedApps,
            onToggleMute = viewModel::toggleMutedPackage,
            onDismiss = { showNotifFilters = false }
        )
    }
}

@Composable
private fun SettingLabelRow(
    title: String,
    subtitle: String,
    useMonospace: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = DarkDeskThemeTokens.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = subtitle,
            style = if (useMonospace) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
            color = DarkDeskThemeTokens.colors.accentContent
        )
    }
}

@Composable
private fun <T> ChipRow(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    testTagPrefix: String
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEachIndexed { idx, item ->
            val isSelected = item == selected
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (isSelected) DarkDeskThemeTokens.colors.accentSoft
                else DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                border = if (isSelected) BorderStroke(1.dp, DarkDeskThemeTokens.colors.accentBorder) else null,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(item)
                    }
                    .testTag("${testTagPrefix}_$idx")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelOf(item),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) DarkDeskThemeTokens.colors.accentContent
                        else DarkDeskThemeTokens.colors.textPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomResolutionDialog(
    initialWidth: Int,
    initialHeight: Int,
    onDismiss: () -> Unit,
    onSave: (Int, Int) -> Unit
) {
    var widthStr by remember { mutableStateOf(initialWidth.toString()) }
    var heightStr by remember { mutableStateOf(initialHeight.toString()) }
    val w = widthStr.toIntOrNull()
    val h = heightStr.toIntOrNull()
    val valid = w != null && h != null && w in 640..3840 && h in 480..2400

    val colors = OutlinedTextFieldDefaults.colors(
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
        title = "Custom resolution",
        onDismissRequest = onDismiss,
        confirmText = "Apply",
        confirmEnabled = valid,
        onConfirm = { if (valid && w != null && h != null) onSave(w, h) }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = widthStr,
                onValueChange = { widthStr = it.filter(Char::isDigit) },
                label = { Text("Width") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(18.dp),
                colors = colors,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = heightStr,
                onValueChange = { heightStr = it.filter(Char::isDigit) },
                label = { Text("Height") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(18.dp),
                colors = colors,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
