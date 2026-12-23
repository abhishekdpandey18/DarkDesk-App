package com.example.ui.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.AppVersion
import com.example.data.DarkDeskSettings
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.DarkDeskThemeTokens
import com.example.ui.theme.ThemeMode

/**
 * 3-step Samsung One UI 7 onboarding wizard for DarkDesk v1.7.
 * Strictly follows anti-clutter rules: short labels, icon-first, skippable.
 */
@Composable
fun OnboardingWizard(
    settings: DarkDeskSettings,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectAccent: (AccentPreset) -> Unit,
    onOpenQrScan: () -> Unit,
    onConnectUsb: () -> Unit,
    onComplete: () -> Unit
) {
    val c = DarkDeskThemeTokens.colors
    var step by remember { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions are optional and reflected live on Connect/Settings */ }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("onboarding_wizard"),
        color = c.bgCanvas
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar with version branding + Skip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = c.accentSoft,
                    border = BorderStroke(1.dp, c.accentBorder)
                ) {
                    Text(
                        text = AppVersion.APP_FULL_TITLE,
                        style = MaterialTheme.typography.labelMedium,
                        color = c.accentContent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                TextButton(
                    onClick = onComplete,
                    modifier = Modifier.testTag("onboarding_skip_button")
                ) {
                    Text("Skip", color = c.textSecondary)
                }
            }

            // Animated Step Body
            AnimatedContent(
                targetState = step,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "onboarding_step"
            ) { currentStep ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (currentStep) {
                        0 -> {
                            Text(
                                text = "Appearance",
                                style = MaterialTheme.typography.displayLarge,
                                color = c.textPrimary
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ThemeChoiceCard(
                                    label = "Dark",
                                    icon = Icons.Rounded.DarkMode,
                                    selected = settings.themeMode == ThemeMode.DARK,
                                    onClick = { onSelectTheme(ThemeMode.DARK) },
                                    modifier = Modifier.weight(1f)
                                )
                                ThemeChoiceCard(
                                    label = "Light",
                                    icon = Icons.Rounded.LightMode,
                                    selected = settings.themeMode == ThemeMode.LIGHT,
                                    onClick = { onSelectTheme(ThemeMode.LIGHT) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(modifier = Modifier.height(20.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                            ) {
                                AccentPreset.entries.forEach { preset ->
                                    val selected = settings.accentPreset == preset && settings.customAccentHex.isBlank()
                                    Surface(
                                        onClick = { onSelectAccent(preset) },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (selected) preset.soft else c.bgSurface,
                                        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) preset.primary else c.borderDivider)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clip(CircleShape)
                                                    .background(preset.primary),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (selected) {
                                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = preset.onAccent, modifier = Modifier.size(11.dp))
                                                }
                                            }
                                            Text(preset.label.substringBefore(" "), style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                                        }
                                    }
                                }
                            }
                        }
                        1 -> {
                            Surface(
                                shape = CircleShape,
                                color = c.accentSoft,
                                modifier = Modifier.size(72.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Security, contentDescription = null, tint = c.accentContent, modifier = Modifier.size(34.dp))
                                }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Permissions",
                                style = MaterialTheme.typography.displayLarge,
                                color = c.textPrimary
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner),
                                color = c.bgSurface,
                                border = BorderStroke(1.dp, c.borderDivider)
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    PermissionRow(Icons.Rounded.CameraAlt, "QR & Webcam")
                                    PermissionRow(Icons.Rounded.Mic, "Host Mic")
                                    PermissionRow(Icons.Rounded.Notifications, "Sync Alerts")
                                }
                            }
                            Spacer(modifier = Modifier.height(20.dp))
                            OneUiPillButton(
                                text = "Grant Access",
                                variant = PillButtonVariant.SECONDARY,
                                onClick = {
                                    val perms = buildList {
                                        add(Manifest.permission.CAMERA)
                                        add(Manifest.permission.RECORD_AUDIO)
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            add(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    }
                                    permissionLauncher.launch(perms.toTypedArray())
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        else -> {
                            Text(
                                text = "Pair Host",
                                style = MaterialTheme.typography.displayLarge,
                                color = c.textPrimary
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                            OneUiPillButton(
                                text = "Scan QR",
                                leadingIcon = Icons.Rounded.QrCodeScanner,
                                onClick = {
                                    onComplete()
                                    onOpenQrScan()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "onboarding_scan_qr"
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            OneUiPillButton(
                                text = "USB Connect",
                                leadingIcon = Icons.Rounded.Usb,
                                variant = PillButtonVariant.SECONDARY,
                                onClick = {
                                    onComplete()
                                    onConnectUsb()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "onboarding_usb_connect"
                            )
                        }
                    }
                }
            }

            // Progress dots + Next/Finish button
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) { idx ->
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .size(width = if (idx == step) 24.dp else 6.dp, height = 6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (idx == step) c.accentContent else c.borderDivider)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (step > 0) {
                        OneUiPillButton(
                            text = "Back",
                            variant = PillButtonVariant.SECONDARY,
                            onClick = { step-- },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OneUiPillButton(
                        text = if (step < 2) "Next" else "Get Started",
                        onClick = {
                            if (step < 2) step++ else onComplete()
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "onboarding_next_button"
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeChoiceCard(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = DarkDeskThemeTokens.colors
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner),
        color = if (selected) c.accentSoft else c.bgSurface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c.accentContent else c.borderDivider)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) c.accentContent else c.textSecondary, modifier = Modifier.size(28.dp))
            Text(label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = c.textPrimary)
        }
    }
}

@Composable
private fun PermissionRow(icon: ImageVector, title: String) {
    val c = DarkDeskThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(c.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = c.accentContent, modifier = Modifier.size(18.dp))
        }
        Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
    }
}
