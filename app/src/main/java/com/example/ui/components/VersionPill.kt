package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.AppVersion
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * Subtle One UI capsule pill showing mandatory `DarkDesk v1.3` branding.
 */
@Composable
fun VersionPill(
    text: String = AppVersion.APP_FULL_TITLE,
    modifier: Modifier = Modifier,
    accentTinted: Boolean = true
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = if (accentTinted) DarkDeskThemeTokens.colors.accentSoft
        else DarkDeskThemeTokens.colors.bgSurfaceInteractive,
        border = BorderStroke(
            1.dp,
            if (accentTinted) DarkDeskThemeTokens.colors.accentBorder
            else DarkDeskThemeTokens.colors.borderDivider
        )
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (accentTinted) DarkDeskThemeTokens.colors.accentContent
            else DarkDeskThemeTokens.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
