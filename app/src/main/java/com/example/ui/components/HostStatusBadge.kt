package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.example.data.HostHealthState
import com.example.data.HostStatusSnapshot
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * Compact One UI status pill displaying live host health (`Online · 4ms`, `Stale`, or `Offline`).
 */
@Composable
fun HostStatusBadge(
    status: HostStatusSnapshot,
    modifier: Modifier = Modifier
) {
    val (label, dotColor, pulse) = when (status.health) {
        HostHealthState.ONLINE -> {
            val rttText = status.rttMs?.let { " · ${it}ms" }.orEmpty()
            Triple("Online$rttText", DarkDeskThemeTokens.colors.statusSuccess, false)
        }
        HostHealthState.STALE -> Triple("Stale", DarkDeskThemeTokens.colors.statusWarning, true)
        HostHealthState.OFFLINE -> Triple("Offline", DarkDeskThemeTokens.colors.statusError, false)
    }

    OneUiStatusPill(
        text = label,
        dotColor = dotColor,
        pulse = pulse,
        modifier = modifier.testTag("host_status_badge")
    )
}
