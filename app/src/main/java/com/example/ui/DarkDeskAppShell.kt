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
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppVersion
import com.example.DarkDeskViewModel
import com.example.ui.components.AppLockOverlay
import com.example.ui.components.FindPhoneOverlay
import com.example.ui.components.OnboardingWizard
import com.example.ui.components.PairingVerifyDialog
import com.example.ui.components.ScreenLampOverlay
import com.example.ui.components.ShareTargetSheet
import com.example.ui.components.V17HubSheetHost
import com.example.ui.components.VersionPill
import com.example.ui.screens.CompanionScreen
import com.example.ui.screens.ConnectScreen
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
    CONNECT("connect", "Connect", Icons.Rounded.CastConnected, Icons.Outlined.CastConnected),
    COMPANION("companion", "Companion", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    MACROS("macros", "Macros", Icons.Rounded.Bolt, Icons.Outlined.Bolt),
    FILES("files", "Files", Icons.Rounded.Folder, Icons.Outlined.Folder),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

@Composable
fun DarkDeskAppShell(viewModel: DarkDeskViewModel) {
    val isCanvasOpen by viewModel.isCanvasOpen.collectAsStateWithLifecycle()
    val isPresenterOpen by viewModel.isPresenterOpen.collectAsStateWithLifecycle()
    val isNotificationStudioOpen by viewModel.isNotificationStudioOpen.collectAsStateWithLifecycle()
    val findPhoneActive by viewModel.findPhoneActive.collectAsStateWithLifecycle()
    val pendingPairing by viewModel.pendingPairing.collectAsStateWithLifecycle()
    val pendingShare by viewModel.pendingShareItem.collectAsStateWithLifecycle()
    val trustedHosts by viewModel.trustedHosts.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val v17State by viewModel.v17State.collectAsStateWithLifecycle()
    val pendingTab by viewModel.pendingTabSwitch.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(DarkDeskTab.CONNECT) }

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
                            TabContent(currentTab = currentTab, viewModel = viewModel)
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f)) {
                            TabContent(currentTab = currentTab, viewModel = viewModel)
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

        if (!settings.onboardingCompleted) {
            OnboardingWizard(
                settings = settings,
                onSelectTheme = { mode -> viewModel.updateSettings { it.copy(themeMode = mode) } },
                onSelectAccent = { preset -> viewModel.updateSettings { it.copy(accentPreset = preset, customAccentHex = "") } },
                onOpenQrScan = { currentTab = DarkDeskTab.CONNECT },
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
private fun TabContent(currentTab: DarkDeskTab, viewModel: DarkDeskViewModel) {
    AnimatedContent(
        targetState = currentTab,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "darkdesk_tab_switch"
    ) { tab ->
        when (tab) {
            DarkDeskTab.CONNECT -> ConnectScreen(viewModel = viewModel)
            DarkDeskTab.COMPANION -> CompanionScreen(viewModel = viewModel)
            DarkDeskTab.MACROS -> MacrosScreen(viewModel = viewModel)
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
