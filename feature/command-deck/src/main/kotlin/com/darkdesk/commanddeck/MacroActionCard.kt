package com.darkdesk.commanddeck

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Hardware-grade One UI 7 macro card with **zero infinite glow animations**.
 *
 * Uses a strictly finite [Animatable] single-shot `250ms` pulse triggered by [MacroButtonUiState]
 * transitions so the GPU/UI thread stops animating completely the moment a tap finishes.
 */
@Composable
fun MacroActionCard(
    id: String,
    title: String,
    badge: String,
    subtitle: String = "",
    requiresRoot: Boolean = false,
    uiState: MacroButtonUiState = MacroButtonUiState.Idle,
    reduceMotion: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val pulse = remember(id) { Animatable(0f) }

    LaunchedEffect(uiState, reduceMotion) {
        if (reduceMotion || uiState is MacroButtonUiState.Idle) {
            pulse.snapTo(0f)
        } else {
            pulse.snapTo(1f)
            val duration = when (uiState) {
                is MacroButtonUiState.Firing -> 250
                is MacroButtonUiState.Success -> 300
                is MacroButtonUiState.Failed -> 400
                MacroButtonUiState.Idle -> 0
            }
            if (duration > 0) {
                pulse.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = duration, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    val flashColor = when (uiState) {
        is MacroButtonUiState.Firing -> cs.primary
        is MacroButtonUiState.Success -> cs.tertiary
        is MacroButtonUiState.Failed -> cs.error
        MacroButtonUiState.Idle -> cs.outlineVariant
    }

    val borderWidth = if (uiState is MacroButtonUiState.Idle) 1.dp else (1.dp + (1.dp * pulse.value))
    val borderColor = if (uiState is MacroButtonUiState.Idle) {
        cs.outlineVariant
    } else {
        flashColor.copy(alpha = (0.35f + 0.65f * pulse.value).coerceIn(0f, 1f))
    }

    val glowTint = if (uiState is MacroButtonUiState.Idle) {
        cs.primary.copy(alpha = 0.06f)
    } else {
        flashColor.copy(alpha = (0.22f * pulse.value).coerceIn(0f, 0.25f))
    }

    val pressScale = if (reduceMotion) 1f else 1f - (0.04f * pulse.value)

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(borderWidth, borderColor),
        modifier = modifier
            .defaultMinSize(minHeight = 96.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(22.dp))
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(
                    if (requiresRoot) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
                )
                onClick()
            }
            .semantics { contentDescription = "$title, $badge" }
            .testTag("macro_action_card_$id")
    ) {
        Column(
            modifier = Modifier
                .background(Brush.verticalGradient(listOf(glowTint, Color.Transparent)))
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(cs.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    when (uiState) {
                        is MacroButtonUiState.Success -> Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Success",
                            tint = cs.tertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        is MacroButtonUiState.Failed -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Failed",
                            tint = cs.error,
                            modifier = Modifier.size(18.dp)
                        )
                        else -> Icon(
                            imageVector = if (requiresRoot) Icons.Rounded.Lock else Icons.Rounded.Bolt,
                            contentDescription = title,
                            tint = if (requiresRoot) cs.error else cs.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    text = badge.take(4).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.primary
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
