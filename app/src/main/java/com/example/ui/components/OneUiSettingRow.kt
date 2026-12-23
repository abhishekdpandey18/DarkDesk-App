package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.DarkDeskMotion
import com.example.core.ui.LocalMotionPolicy
import com.example.ui.theme.DarkDeskThemeTokens
import com.example.ui.theme.performProfiledHaptic

/**
 * Standard Samsung One UI row inside a [OneUiCardGroup].
 * Features 17sp primary text, 13sp secondary text, 18dp inset ripple clipping,
 * subtle 0.98 press scale, and enforced 48dp minimum touch targets.
 */
@Composable
fun OneUiSettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    useMonospaceSubtitle: Boolean = false,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color = DarkDeskThemeTokens.colors.accentContent,
    leadingContainerColor: Color = DarkDeskThemeTokens.colors.accentSoft,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val hapticProfile = DarkDeskThemeTokens.hapticProfile
    val motion = LocalMotionPolicy.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null && enabled && !motion.reduceMotion) 0.985f else 1f,
        animationSpec = if (motion.reduceMotion) snap() else DarkDeskMotion.springFloatSpec(),
        label = "one_ui_row_scale"
    )

    val rowClickable = if (onClick != null && enabled) {
        Modifier
            .clip(RoundedCornerShape(DarkDeskThemeTokens.RowRippleCorner))
            .background(
                if (pressed) DarkDeskThemeTokens.colors.bgSurfaceInteractive.copy(alpha = 0.65f)
                else Color.Transparent
            )
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = DarkDeskThemeTokens.colors.accentSoft)
            ) {
                performProfiledHaptic(haptic, hapticProfile)
                onClick()
            }
    } else {
        Modifier
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .defaultMinSize(minHeight = 64.dp)
            .then(rowClickable)
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(DarkDeskThemeTokens.IconContainerCorner))
                    .background(leadingContainerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = leadingIconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = DarkDeskThemeTokens.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = if (useMonospaceSubtitle) {
                        MaterialTheme.typography.labelSmall
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    color = DarkDeskThemeTokens.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

        if (trailing != null) {
            Spacer(modifier = Modifier.width(10.dp))
            trailing()
        }
    }
}

/**
 * Convenience One UI setting row with the signature `48×28dp` [OneUiSwitch].
 */
@Composable
fun OneUiSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val haptic = LocalHapticFeedback.current
    val hapticProfile = DarkDeskThemeTokens.hapticProfile
    OneUiSettingRow(
        title = title,
        subtitle = subtitle,
        leadingIcon = leadingIcon,
        enabled = enabled,
        modifier = modifier,
        testTag = testTag,
        onClick = {
            performProfiledHaptic(haptic, hapticProfile, emphasize = true)
            onCheckedChange(!checked)
        },
        trailing = {
            OneUiSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled
            )
        }
    )
}
