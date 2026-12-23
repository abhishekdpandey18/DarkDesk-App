package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

fun macroIconForKey(iconKey: String): ImageVector = when (iconKey.lowercase()) {
    "undo" -> Icons.AutoMirrored.Rounded.Undo
    "copy" -> Icons.Rounded.ContentCopy
    "paste" -> Icons.Rounded.ContentPaste
    "workspace" -> Icons.Rounded.ViewCarousel
    "workspace_left" -> Icons.AutoMirrored.Rounded.KeyboardArrowLeft
    "workspace_right" -> Icons.AutoMirrored.Rounded.KeyboardArrowRight
    "desktop" -> Icons.Rounded.DesktopWindows
    "mute" -> Icons.AutoMirrored.Rounded.VolumeOff
    "screenshot" -> Icons.Rounded.ScreenshotMonitor
    "terminal" -> Icons.Rounded.Terminal
    "lock" -> Icons.Rounded.Lock
    "sleep" -> Icons.Rounded.Bedtime
    "power" -> Icons.Rounded.PowerSettingsNew
    "backup" -> Icons.Rounded.Backup
    "play" -> Icons.Rounded.PlayArrow
    "night" -> Icons.Rounded.NightlightRound
    else -> Icons.Rounded.Bolt
}

fun parseOptionalHexColor(hex: String, fallback: Color): Color {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6 && clean.length != 8) return fallback
    return try {
        val parsed = clean.toLong(16)
        if (clean.length == 6) Color(0xFF000000L or parsed) else Color(parsed)
    } catch (_: Exception) {
        fallback
    }
}
