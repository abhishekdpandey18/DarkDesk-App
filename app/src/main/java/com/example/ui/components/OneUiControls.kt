package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.ui.DarkDeskMotion
import com.example.core.ui.LocalMotionPolicy
import com.example.ui.theme.DarkDeskThemeTokens
import com.example.ui.theme.performProfiledHaptic

/**
 * Signature One UI pill toggle switch (`48dp × 28dp` track, `#3A3A3E` off, accent on, `#FAFAFA` thumb).
 */
@Composable
fun OneUiSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val haptic = LocalHapticFeedback.current
    val hapticProfile = DarkDeskThemeTokens.hapticProfile
    val motion = LocalMotionPolicy.current
    val checkedTrack = if (DarkDeskThemeTokens.colors.isLight) {
        DarkDeskThemeTokens.colors.accentContent
    } else {
        DarkDeskThemeTokens.colors.accent
    }
    val trackColor by animateColorAsState(
        targetValue = if (checked) checkedTrack else DarkDeskThemeTokens.colors.switchTrackOff,
        animationSpec = if (motion.reduceMotion) snap() else spring(
            dampingRatio = DarkDeskMotion.SPRING_DAMPING,
            stiffness = DarkDeskMotion.SPRING_STIFFNESS
        ),
        label = "one_ui_switch_track"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = if (motion.reduceMotion) snap() else DarkDeskMotion.springDpSpec(),
        label = "one_ui_switch_thumb"
    )

    // Minimum 48dp touch height wrapping the crisp 48x28 visual track
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = enabled) {
                performProfiledHaptic(haptic, hapticProfile, emphasize = true)
                onCheckedChange(!checked)
            }
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 28.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(trackColor),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

/**
 * Signature One UI thick slider (`6dp` track, `#2C2C30` inactive, accent active,
 * `20dp` white circular thumb with soft accent halo when dragging).
 */
@Composable
fun OneUiSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    testTag: String? = null
) {
    val density = LocalDensity.current
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }

    val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start))
        .coerceIn(0f, 1f)

    val motion = LocalMotionPolicy.current
    val haloScale by animateFloatAsState(
        targetValue = if (isDragging && !motion.reduceMotion) 1f else 0f,
        animationSpec = if (motion.reduceMotion) snap() else DarkDeskMotion.springFloatSpec(),
        label = "one_ui_slider_halo"
    )

    fun updateFromX(xPx: Float) {
        val ratio = (xPx / trackWidthPx).coerceIn(0f, 1f)
        val mapped = valueRange.start + ratio * (valueRange.endInclusive - valueRange.start)
        onValueChange(mapped)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .onSizeChanged { size -> trackWidthPx = size.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(valueRange) {
                detectTapGestures { offset ->
                    updateFromX(offset.x)
                    onValueChangeFinished?.invoke()
                }
            }
            .pointerInput(valueRange) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        updateFromX(offset.x)
                    },
                    onDragEnd = {
                        isDragging = false
                        onValueChangeFinished?.invoke()
                    },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        updateFromX(change.position.x)
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        // Inactive track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(DarkDeskThemeTokens.colors.borderDivider)
        )
        // Active fill
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction = fraction)
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(DarkDeskThemeTokens.colors.accent)
        )
        // Thumb + soft Cyan halo
        val thumbOffsetDp = with(density) { ((fraction * trackWidthPx) - 18.dp.toPx()).toDp() }
        Box(
            modifier = Modifier
                .offset(x = thumbOffsetDp)
                .size(36.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .graphicsLayer {
                        scaleX = haloScale
                        scaleY = haloScale
                    }
                    .clip(CircleShape)
                    .background(DarkDeskThemeTokens.colors.accentSoft)
            )
            Surface(
                modifier = Modifier.size(20.dp),
                shape = CircleShape,
                color = Color.White,
                border = BorderStroke(
                    width = if (DarkDeskThemeTokens.colors.isLight) 1.5.dp else 0.dp,
                    color = if (DarkDeskThemeTokens.colors.isLight) DarkDeskThemeTokens.colors.accentContent else Color.Transparent
                )
            ) {}
        }
    }
}

enum class PillButtonVariant { PRIMARY, SECONDARY, GHOST, DESTRUCTIVE }

/**
 * Full-pill One UI button (`48dp` height, sentence case `15sp` SemiBold, 0.97 press scale).
 */
@Composable
fun OneUiPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: PillButtonVariant = PillButtonVariant.PRIMARY,
    leadingIcon: ImageVector? = null,
    testTag: String? = null
) {
    val haptic = LocalHapticFeedback.current
    val hapticProfile = DarkDeskThemeTokens.hapticProfile
    val motion = LocalMotionPolicy.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !motion.reduceMotion) 0.97f else 1f,
        animationSpec = if (motion.reduceMotion) snap() else DarkDeskMotion.springFloatSpec(),
        label = "pill_button_scale"
    )

    val containerColor = when (variant) {
        PillButtonVariant.PRIMARY -> if (pressed) DarkDeskThemeTokens.colors.accentPressed else DarkDeskThemeTokens.colors.accent
        PillButtonVariant.SECONDARY -> if (pressed) DarkDeskThemeTokens.colors.bgSurfacePressed else DarkDeskThemeTokens.colors.bgSurfaceInteractive
        PillButtonVariant.GHOST -> if (pressed) DarkDeskThemeTokens.colors.accentSoft else Color.Transparent
        PillButtonVariant.DESTRUCTIVE -> DarkDeskThemeTokens.colors.statusErrorContainer
    }
    val contentColor = when (variant) {
        PillButtonVariant.PRIMARY -> DarkDeskThemeTokens.colors.textOnAccent
        PillButtonVariant.SECONDARY -> DarkDeskThemeTokens.colors.textPrimary
        PillButtonVariant.GHOST -> DarkDeskThemeTokens.colors.accentContent
        PillButtonVariant.DESTRUCTIVE -> DarkDeskThemeTokens.colors.statusError
    }

    Button(
        onClick = {
            performProfiledHaptic(haptic, hapticProfile)
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(999.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = DarkDeskThemeTokens.colors.bgSurfaceInteractive.copy(alpha = 0.45f),
            disabledContentColor = DarkDeskThemeTokens.colors.textTertiary
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        modifier = modifier
            .defaultMinSize(minHeight = DarkDeskThemeTokens.MinTouchTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        val resolvedContentColor = if (enabled) contentColor else DarkDeskThemeTokens.colors.textTertiary
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = resolvedContentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = resolvedContentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Translucent One UI status pill with animated pulsing dot.
 */
@Composable
fun OneUiStatusPill(
    text: String,
    dotColor: Color,
    modifier: Modifier = Modifier,
    pulse: Boolean = false
) {
    val motion = LocalMotionPolicy.current
    val animatedDotColor by animateColorAsState(
        targetValue = dotColor,
        animationSpec = if (motion.reduceMotion) snap() else spring(
            dampingRatio = DarkDeskMotion.SPRING_DAMPING,
            stiffness = DarkDeskMotion.SPRING_STIFFNESS
        ),
        label = "status_dot_color"
    )

    val dotAlpha = if (pulse && motion.allowContinuousPulse) {
        val transition = rememberInfiniteTransition(label = "status_pulse")
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.42f,
            animationSpec = infiniteRepeatable(
                animation = DarkDeskMotion.tweenSpec(DarkDeskMotion.MAX_DECORATIVE_MS),
                repeatMode = RepeatMode.Reverse
            ),
            label = "status_dot_alpha"
        ).value
    } else 1f

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = DarkDeskThemeTokens.colors.bgSurfaceElevated,
        border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.borderDivider)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .graphicsLayer { alpha = dotAlpha }
                    .clip(CircleShape)
                    .background(animatedDotColor)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = DarkDeskThemeTokens.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * One UI bottom-anchored dialog (`16dp` edge margins, `28dp` corner radius, `#1F1F22` elevated surface)
 * with a two-column action footer separated by a subtle vertical divider.
 */
@Composable
fun OneUiBottomDialog(
    title: String,
    onDismissRequest: () -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String = "Cancel",
    confirmEnabled: Boolean = true,
    isDestructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onDismissRequest
                )
                .navigationBarsPadding()
                .padding(horizontal = DarkDeskThemeTokens.DialogEdgeMargin, vertical = 16.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {}
                    ),
                shape = RoundedCornerShape(DarkDeskThemeTokens.SheetCorner),
                color = DarkDeskThemeTokens.colors.bgSurfaceElevated,
                border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.borderDivider)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp, bottom = 10.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = DarkDeskThemeTokens.colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        content = content
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = dismissText,
                                style = MaterialTheme.typography.labelLarge,
                                color = DarkDeskThemeTokens.colors.textSecondary
                            )
                        }
                        VerticalDivider(
                            modifier = Modifier.height(22.dp),
                            thickness = 1.dp,
                            color = DarkDeskThemeTokens.colors.borderDivider
                        )
                        TextButton(
                            onClick = onConfirm,
                            enabled = confirmEnabled,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = confirmText,
                                style = MaterialTheme.typography.labelLarge,
                                color = when {
                                    !confirmEnabled -> DarkDeskThemeTokens.colors.textTertiary
                                    isDestructive -> DarkDeskThemeTokens.colors.statusError
                                    else -> DarkDeskThemeTokens.colors.accentContent
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
