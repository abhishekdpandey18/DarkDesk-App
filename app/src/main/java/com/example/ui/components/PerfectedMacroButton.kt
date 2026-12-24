package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ui.LocalMotionPolicy
import com.example.data.MacroExecutionState
import com.example.data.MacroRunPhase
import com.example.data.UnifiedMacro
import com.example.ui.theme.DarkDeskThemeTokens
import com.example.ui.theme.computeAccessibleAccentForLight
import com.example.ui.theme.performProfiledHaptic

private val MacroSquircleShape = RoundedCornerShape(22.dp)

/**
 * Hardware-grade One UI 7 squircle macro button supporting:
 * - Tonal gradient fill & dark/light hairline border (`#2E2E36` / `#E2E2E8`)
 * - Subtle bouncy press scale (`0.94f`, `Spring.DampingRatioMediumBouncy`) respecting [LocalMotionPolicy]
 * - `KEY`/`CMD` badge pill + shield dot when `requireConfirm` is enabled
 * - Monogram/emoji or curated vector icon
 * - 4 live execution states: Idle, Running (progress ring), Success flash, Error + View Output chip
 */
@Composable
fun PerfectedMacroButton(
    macro: UnifiedMacro,
    executionState: MacroExecutionState?,
    enabled: Boolean = true,
    onClick: () -> Unit,
    onViewOutput: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val c = DarkDeskThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    val hapticProfile = DarkDeskThemeTokens.hapticProfile
    val motion = LocalMotionPolicy.current

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !motion.reduceMotion) 0.94f else 1f,
        animationSpec = if (motion.reduceMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "perfected_macro_press"
    )

    val phase = executionState?.phase ?: MacroRunPhase.IDLE
    val pulse = remember(macro.id) { Animatable(0f) }
    LaunchedEffect(phase, executionState?.updatedAtMs, motion.reduceMotion) {
        if (motion.reduceMotion || phase == MacroRunPhase.IDLE) {
            pulse.snapTo(0f)
        } else {
            pulse.snapTo(1f)
            val dur = when (phase) {
                MacroRunPhase.RUNNING -> 250
                MacroRunPhase.SUCCESS -> 300
                MacroRunPhase.ERROR -> 400
                else -> 250
            }
            pulse.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = dur, easing = FastOutSlowInEasing)
            )
        }
    }
    val rawAccent = parseOptionalHexColor(macro.colorHex, c.accent)
    val accent = if (c.isLight) computeAccessibleAccentForLight(rawAccent) else rawAccent

    val idleBorder = if (c.isLight) Color(0xFFE2E2E8) else Color(0xFF2E2E36)
    val borderColor = when (phase) {
        MacroRunPhase.RUNNING -> if (pulse.value > 0.05f) accent.copy(alpha = 0.85f * pulse.value) else idleBorder
        MacroRunPhase.SUCCESS -> if (pulse.value > 0.05f) c.statusSuccess.copy(alpha = 0.80f * pulse.value) else idleBorder
        MacroRunPhase.ERROR -> if (pulse.value > 0.05f) c.statusError.copy(alpha = 0.85f * pulse.value) else idleBorder
        MacroRunPhase.PENDING_APPROVAL -> c.statusWarning.copy(alpha = 0.72f)
        MacroRunPhase.IDLE -> idleBorder
    }

    val topTint = when (phase) {
        MacroRunPhase.SUCCESS -> c.statusSuccess.copy(alpha = (if (c.isLight) 0.14f else 0.22f) * pulse.value)
        MacroRunPhase.ERROR -> c.statusError.copy(alpha = (if (c.isLight) 0.14f else 0.22f) * pulse.value)
        else -> accent.copy(alpha = if (c.isLight) 0.11f else 0.18f)
    }
    val bottomTint = c.bgSurface

    Surface(
        shape = MacroSquircleShape,
        color = Color.Transparent,
        border = BorderStroke(if (phase == MacroRunPhase.IDLE || pulse.value <= 0.05f) 1.dp else 1.5.dp, borderColor),
        modifier = modifier
            .defaultMinSize(minHeight = 112.dp)
            .alpha(if (enabled) 1f else 0.48f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(MacroSquircleShape)
            .background(Brush.verticalGradient(listOf(topTint, bottomTint)))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null
            ) {
                performProfiledHaptic(haptic, hapticProfile, emphasize = macro.requireConfirm)
                onClick()
            }
            .semantics { contentDescription = "${macro.label}, ${macro.type.displayLabel}" }
            .testTag("macro_btn_${macro.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top corner indicators: Shield dot + KEY/CMD badge pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (macro.requireConfirm) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = "Confirmation required",
                        tint = c.statusWarning,
                        modifier = Modifier.size(14.dp)
                    )
                } else if (macro.qsSlot in 1..4) {
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.20f)
                    ) {
                        Text(
                            text = "Q${macro.qsSlot}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.sp),
                            color = accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(14.dp))
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = if (c.isLight) 0.14f else 0.18f)
                ) {
                    Text(
                        text = macro.type.badgeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.sp),
                        color = accent,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Center icon / monogram + live state progress or flash badge
            Box(
                modifier = Modifier.size(44.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = if (c.isLight) 0.14f else 0.20f)),
                    contentAlignment = Alignment.Center
                ) {
                    when (phase) {
                        MacroRunPhase.SUCCESS -> Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Success",
                            tint = c.statusSuccess,
                            modifier = Modifier.size(24.dp)
                        )
                        MacroRunPhase.ERROR -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Error",
                            tint = c.statusError,
                            modifier = Modifier.size(24.dp)
                        )
                        else -> {
                            if (macro.monogram.isNotBlank()) {
                                Text(
                                    text = macro.monogram.take(2),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = accent
                                )
                            } else {
                                Icon(
                                    imageVector = macroIconForKey(macro.iconKey),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
                if (phase == MacroRunPhase.RUNNING) {
                    CircularProgressIndicator(
                        color = accent,
                        trackColor = accent.copy(alpha = 0.20f),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = macro.label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = c.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // Compact View Output chip on error or pending badge
            if (phase == MacroRunPhase.ERROR && onViewOutput != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    onClick = onViewOutput,
                    shape = RoundedCornerShape(999.dp),
                    color = c.statusErrorContainer,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = "View Output",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                        color = c.statusError,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            } else if (phase == MacroRunPhase.PENDING_APPROVAL || macro.pendingHostApproval) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Pending",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = c.statusWarning,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Responsive squircle macro grid (`2` columns on phones, `3` columns on tablets).
 */
@Composable
fun PerfectedMacroGrid(
    macros: List<UnifiedMacro>,
    executionStates: Map<String, MacroExecutionState>,
    enabled: Boolean = true,
    onTrigger: (UnifiedMacro) -> Unit,
    onViewOutput: ((UnifiedMacro) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 600.dp) 3 else 2
        val rows = remember(macros, columns) { macros.chunked(columns) }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { macro ->
                        PerfectedMacroButton(
                            macro = macro,
                            executionState = executionStates[macro.id],
                            enabled = enabled,
                            onClick = { onTrigger(macro) },
                            onViewOutput = onViewOutput?.let { cb -> { cb(macro) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
