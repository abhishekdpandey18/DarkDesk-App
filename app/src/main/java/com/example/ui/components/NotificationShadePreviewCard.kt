package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FilterCenterFocus
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.AppVersion
import com.example.data.NotificationDeckConfig
import com.example.data.NotificationDeckLiveState
import com.example.data.ShadeActionCatalog
import com.example.data.ShadeActionSpec
import com.example.data.ShadeButtonShape
import com.example.data.ShadeLockGuard
import com.example.data.ShadeSlotFeedback
import com.example.data.ShadeTintMode
import com.example.data.UnifiedMacro
import com.example.ui.theme.DarkDeskThemeTokens

fun shadeVectorIcon(iconKey: String): ImageVector = when (iconKey.lowercase()) {
    "lock" -> Icons.Rounded.Lock
    "unlock" -> Icons.Rounded.LockOpen
    "power" -> Icons.Rounded.PowerSettingsNew
    "sleep" -> Icons.Rounded.NightlightRound
    "shield" -> Icons.Rounded.Shield
    "play" -> Icons.Rounded.PlayArrow
    "next" -> Icons.Rounded.SkipNext
    "prev" -> Icons.Rounded.SkipPrevious
    "vol_up" -> Icons.Rounded.VolumeUp
    "vol_down" -> Icons.Rounded.VolumeDown
    "mute" -> Icons.Rounded.VolumeOff
    "mic_off" -> Icons.Rounded.MicOff
    "display" -> Icons.Rounded.DesktopWindows
    "camera" -> Icons.Rounded.Videocam
    "record" -> Icons.Rounded.FiberManualRecord
    "screenshot" -> Icons.Rounded.CameraAlt
    "window" -> Icons.Rounded.Splitscreen
    "clipboard" -> Icons.Rounded.ContentPaste
    "focus" -> Icons.Rounded.FilterCenterFocus
    "refresh" -> Icons.Rounded.Refresh
    "terminal" -> Icons.Rounded.Terminal
    else -> Icons.Rounded.Bolt
}

private fun shapeFor(shape: ShadeButtonShape): Shape = when (shape) {
    ShadeButtonShape.SQUIRCLE -> RoundedCornerShape(16.dp)
    ShadeButtonShape.PILL -> RoundedCornerShape(999.dp)
    ShadeButtonShape.ROUNDED -> RoundedCornerShape(10.dp)
}

/**
 * Pixel-accurate 1:1 Samsung One UI 7 Notification Shade mockup mirroring
 * `NotificationShadeRenderer` RemoteViews layout, slots, stats, shapes, tints, and lock state.
 */
@Composable
fun NotificationShadePreviewCard(
    config: NotificationDeckConfig,
    liveState: NotificationDeckLiveState,
    macros: List<UnifiedMacro>,
    previewExpanded: Boolean,
    previewLocked: Boolean,
    onToggleExpanded: (Boolean) -> Unit,
    onTogglePreviewLocked: (Boolean) -> Unit,
    onTapCollapsedSlot: (Int) -> Unit,
    onTapExpandedSlot: (Int) -> Unit,
    onFooterToggleLock: () -> Unit,
    onFooterRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = DarkDeskThemeTokens.colors
    val cardBg = if (c.isLight) Color(0xFFFFFFFF) else Color(0xFF17171A)
    val btnBg = if (c.isLight) Color(0xFFF0F2F7) else Color(0xFF1E2026)
    val btnBorder = if (c.isLight) Color(0xFFD8DCE6) else Color(0xFF2F333E)
    val pillBg = if (c.isLight) Color(0xFFE8EBF3) else Color(0xFF23262E)
    val pillBorder = if (c.isLight) Color(0xFFD4D8E4) else Color(0xFF343844)
    val shape = shapeFor(config.buttonShape)
    val effectiveLocked = previewLocked || ShadeLockGuard.isEffectivelyLocked(config)
    val statsOnly = ShadeLockGuard.isStatsOnlyMode(config, previewLocked)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Preview mode pill bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PreviewModePill(
                label = "Collapsed",
                selected = !previewExpanded,
                onClick = { onToggleExpanded(false) },
                testTag = "preview_mode_collapsed"
            )
            PreviewModePill(
                label = "Expanded",
                selected = previewExpanded,
                onClick = { onToggleExpanded(true) },
                testTag = "preview_mode_expanded"
            )
            Spacer(modifier = Modifier.weight(1f))
            PreviewModePill(
                label = if (previewLocked) "Locked" else "Unlocked",
                selected = previewLocked,
                onClick = { onTogglePreviewLocked(!previewLocked) },
                testTag = "preview_mode_lock"
            )
        }

        // Authentic One UI 7 Shade Notification Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = cardBg,
            border = BorderStroke(1.dp, if (c.isLight) Color(0xFFE2E6EE) else Color(0xFF26262B))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Android DecoratedCustomViewStyle header line
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(c.accentSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DesktopWindows,
                                contentDescription = null,
                                tint = c.accentContent,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${AppVersion.APP_NAME} · ${AppVersion.APP_FULL_TITLE}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = c.textSecondary,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "Tap slot to edit",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = c.textTertiary
                    )
                }

                if (!previewExpanded) {
                    // Collapsed 46dp layout mirror
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        effectiveLocked -> c.statusWarning
                                        liveState.isConnected -> c.statusSuccess
                                        else -> c.statusError
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            val title = if (liveState.isConnected && liveState.hostName.isNotBlank()) {
                                "${liveState.hostName}${liveState.pingMs?.let { " · ${it}ms" }.orEmpty()}"
                            } else {
                                AppVersion.APP_FULL_TITLE
                            }
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = c.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    effectiveLocked -> "Locked · ${config.lockMode.label}"
                                    liveState.isConnected -> "CPU ${liveState.cpuPercent ?: "--"}% · RAM ${liveState.ramPercent ?: "--"}%"
                                    else -> "Offline · ${AppVersion.APP_FULL_TITLE}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!statsOnly) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                config.effectiveCollapsedSlots().forEachIndexed { idx, actionId ->
                                    val spec = ShadeActionCatalog.resolve(actionId, macros)
                                    val restricted = ShadeLockGuard.isActionRestrictedOnLockScreen(config, previewLocked, spec)
                                    val tint = previewIconTint(config.tintMode, spec, c.accentContent, c.textPrimary, c.statusWarning, restricted, c.isLight)
                                    val slotKey = "c_$idx"
                                    val fb = liveState.slotFeedback[slotKey]
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(shape)
                                            .clickable { onTapCollapsedSlot(idx) }
                                            .testTag("preview_collapsed_slot_$idx")
                                            .semantics { contentDescription = "Edit collapsed slot ${idx + 1}" },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(shape)
                                                .background(btnBg)
                                                .border(1.dp, btnBorder, shape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (restricted) Icons.Rounded.Lock else shadeVectorIcon(spec.iconKey),
                                                contentDescription = null,
                                                tint = tint,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            if ((fb != null && fb != ShadeSlotFeedback.IDLE) || effectiveLocked) {
                                                Text(
                                                    text = if (fb != null && fb != ShadeSlotFeedback.IDLE) fb.badgeText() else "•",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                                    color = c.statusWarning,
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(top = 2.dp, end = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Expanded layout mirror
                    if (config.showStatsRow && config.statMetrics.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            config.statMetrics.take(4).forEach { metric ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(24.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(pillBg)
                                        .border(1.dp, pillBorder, RoundedCornerShape(999.dp))
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = liveState.formatStat(metric),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                        color = c.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (statsOnly) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(pillBg)
                                .border(1.dp, pillBorder, RoundedCornerShape(999.dp)),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = c.statusWarning,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Controls Locked · Unlock Phone",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = c.textSecondary
                            )
                        }
                    } else {
                        val cols = config.gridLayout.cols
                        val rows = config.gridLayout.rows
                        val slots = config.effectiveExpandedSlots()
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (r in 0 until rows) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    for (col in 0 until cols) {
                                        val idx = r * cols + col
                                        val actionId = slots.getOrNull(idx) ?: "lock_pc"
                                        val spec = ShadeActionCatalog.resolve(actionId, macros)
                                        val restricted = ShadeLockGuard.isActionRestrictedOnLockScreen(config, previewLocked, spec)
                                        val tint = previewIconTint(config.tintMode, spec, c.accentContent, c.textPrimary, c.statusWarning, restricted, c.isLight)
                                        val slotKey = "e_$idx"
                                        val fb = liveState.slotFeedback[slotKey]

                                        val buttonHeight = when (config.buttonDensity) {
                                            com.example.data.ShadeButtonDensity.COMPACT -> 44.dp
                                            com.example.data.ShadeButtonDensity.STANDARD -> 52.dp
                                            com.example.data.ShadeButtonDensity.LARGE -> 60.dp
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(buttonHeight)
                                                .clip(shape)
                                                .background(btnBg)
                                                .border(1.dp, btnBorder, shape)
                                                .clickable { onTapExpandedSlot(idx) }
                                                .testTag("preview_expanded_slot_$idx")
                                                .semantics { contentDescription = "Edit slot ${idx + 1}: ${spec.fullLabel}" }
                                        ) {
                                            Column(
                                                modifier = Modifier.align(Alignment.Center),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Icon(
                                                    imageVector = if (restricted) Icons.Rounded.Lock else shadeVectorIcon(spec.iconKey),
                                                    contentDescription = null,
                                                    tint = tint,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                if (config.showLabels) {
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = if (restricted) "Locked" else spec.shortLabel,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                                        color = c.textPrimary,
                                                        textAlign = TextAlign.Center,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            if ((fb != null && fb != ShadeSlotFeedback.IDLE) || effectiveLocked || restricted) {
                                                Text(
                                                    text = if (fb != null && fb != ShadeSlotFeedback.IDLE) fb.badgeText() else "•",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                                    color = when (fb) {
                                                        ShadeSlotFeedback.SUCCESS -> c.statusSuccess
                                                        ShadeSlotFeedback.ERROR -> c.statusError
                                                        else -> c.statusWarning
                                                    },
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(top = 3.dp, end = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Footer row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(pillBg)
                                .border(1.dp, pillBorder, RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            effectiveLocked -> c.statusWarning
                                            liveState.isConnected -> c.statusSuccess
                                            else -> c.statusError
                                        }
                                    )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (liveState.hostName.isNotBlank()) {
                                    val t = if (liveState.transportLabel.isNotBlank()) " · ${liveState.transportLabel}" else ""
                                    "${liveState.hostName}$t"
                                } else {
                                    AppVersion.APP_FULL_TITLE
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = c.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 30.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (liveState.isDisplayActive) c.accentSoft else pillBg)
                                .border(
                                    1.dp,
                                    if (liveState.isDisplayActive) c.accentContent.copy(alpha = 0.6f) else pillBorder,
                                    RoundedCornerShape(999.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DesktopWindows,
                                contentDescription = "Extend screen",
                                tint = if (liveState.isDisplayActive) c.accentContent else c.textPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (liveState.isDisplayActive) "Live" else "Screen",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = if (liveState.isDisplayActive) c.accentContent else c.textPrimary
                            )
                        }

                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 30.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(pillBg)
                                .border(1.dp, pillBorder, RoundedCornerShape(999.dp))
                                .clickable { onFooterToggleLock() }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (effectiveLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = "Toggle shade lock",
                                tint = if (effectiveLocked) c.statusWarning else c.textPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (effectiveLocked) "Locked" else "Lock",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = c.textPrimary
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(pillBg)
                                .border(1.dp, pillBorder, RoundedCornerShape(999.dp))
                                .clickable { onFooterRefresh() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh preview",
                                tint = c.textPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val c = DarkDeskThemeTokens.colors
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) c.accentSoft else c.bgSurfaceInteractive,
        border = if (selected) BorderStroke(1.dp, c.accentBorder) else null,
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) c.accentContent else c.textPrimary,
                maxLines = 1
            )
        }
    }
}

private fun previewIconTint(
    tintMode: ShadeTintMode,
    spec: ShadeActionSpec,
    accentContent: Color,
    primaryText: Color,
    warningColor: Color,
    restricted: Boolean,
    isLight: Boolean
): Color {
    if (restricted) return warningColor
    return when (tintMode) {
        ShadeTintMode.MONOCHROME -> primaryText
        ShadeTintMode.APP_ACCENT -> accentContent
        ShadeTintMode.PER_BUTTON -> {
            val base = parseOptionalHexColor(spec.colorHex, accentContent)
            if (isLight) {
                Color(
                    red = base.red * 0.72f,
                    green = base.green * 0.72f,
                    blue = base.blue * 0.72f,
                    alpha = 1f
                )
            } else base
        }
    }
}
