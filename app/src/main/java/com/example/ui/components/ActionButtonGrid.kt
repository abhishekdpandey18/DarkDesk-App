package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.DarkDeskMotion
import com.example.core.ui.LocalMotionPolicy
import com.example.data.CompanionActionButton
import com.example.ui.theme.DarkDeskThemeTokens
import com.example.ui.theme.performProfiledHaptic

/**
 * Responsive Stream Deck–style button grid:
 * - 2 columns on phones
 * - 3 columns on tablets (`maxWidth >= 600.dp`)
 * Renders custom icon, label, accent tint, press scale spring, and haptic feedback.
 */
@Composable
fun ActionButtonGrid(
    buttons: List<CompanionActionButton>,
    enabled: Boolean,
    onTrigger: (CompanionActionButton) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 600.dp) 3 else 2
        val rows = remember(buttons, columns) { buttons.chunked(columns) }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.45f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { button ->
                        ActionDeckTile(
                            button = button,
                            enabled = enabled,
                            onClick = { onTrigger(button) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    // Keep grid columns aligned on trailing incomplete row
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionDeckTile(
    button: CompanionActionButton,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val hapticProfile = DarkDeskThemeTokens.hapticProfile
    val motion = LocalMotionPolicy.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !motion.reduceMotion) 0.95f else 1f,
        animationSpec = if (motion.reduceMotion) snap() else DarkDeskMotion.springFloatSpec(),
        label = "action_tile_scale"
    )

    val fallbackColor = if (button.isDestructive) {
        DarkDeskThemeTokens.colors.statusError
    } else {
        DarkDeskThemeTokens.colors.accentContent
    }
    val rawTint = parseOptionalHexColor(button.colorHex, fallbackColor)
    val tint = if (DarkDeskThemeTokens.colors.isLight) {
        com.example.ui.theme.computeAccessibleAccentForLight(rawTint)
    } else rawTint

    Surface(
        shape = RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner),
        color = DarkDeskThemeTokens.colors.bgSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (button.isDestructive) tint.copy(alpha = 0.42f)
            else DarkDeskThemeTokens.colors.borderDivider
        ),
        modifier = modifier
            .defaultMinSize(minHeight = 92.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null
            ) {
                performProfiledHaptic(haptic, hapticProfile, emphasize = button.isDestructive)
                onClick()
            }
            .testTag("companion_action_${button.actionId.lowercase()}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp)
        ) {
            if (button.isDestructive) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = "Confirmation required",
                    tint = DarkDeskThemeTokens.colors.statusWarning,
                    modifier = Modifier
                        .size(14.dp)
                        .align(Alignment.TopEnd)
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tint.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = macroIconForKey(button.iconKey),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = button.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = DarkDeskThemeTokens.colors.textPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
