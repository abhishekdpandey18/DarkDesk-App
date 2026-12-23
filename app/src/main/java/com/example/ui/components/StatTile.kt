package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.StatHistorySeries
import com.example.data.StatTileId
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * Zero-jank One UI squircle stat tile with reusable-Path Compose Canvas mini sparkline.
 * - Tap opens the 60-second history bottom sheet.
 * - Long-press pins/unpins the tile to the top row with crisp haptic feedback.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StatTile(
    tileId: StatTileId,
    icon: ImageVector,
    primaryValue: String,
    secondaryLine: String,
    sparklineSamples: List<Float>,
    sparklineMax: Float,
    isPinned: Boolean,
    isDimmed: Boolean,
    accentColor: Color,
    onTap: () -> Unit,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier,
    extraContent: (@Composable () -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val sparkPath = remember { Path() }
    val fillPath = remember { Path() }
    val lineStroke = remember { Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round) }

    Surface(
        shape = RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner),
        color = DarkDeskThemeTokens.colors.bgSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isPinned) accentColor.copy(alpha = 0.5f) else DarkDeskThemeTokens.colors.borderDivider
        ),
        modifier = modifier
            .alpha(if (isDimmed) 0.45f else 1f)
            .clip(RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner))
            .combinedClickable(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTap()
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onTogglePin()
                }
            )
            .testTag("stat_tile_${tileId.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(accentColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = tileId.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = DarkDeskThemeTokens.colors.textSecondary,
                        maxLines = 1
                    )
                }
                if (isPinned) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = "Pinned",
                        tint = accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Text(
                text = primaryValue,
                style = MaterialTheme.typography.headlineMedium,
                color = DarkDeskThemeTokens.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = secondaryLine,
                style = MaterialTheme.typography.labelSmall,
                color = DarkDeskThemeTokens.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (extraContent != null) {
                extraContent()
            } else {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    if (sparklineSamples.size < 2) {
                        drawLine(
                            color = accentColor.copy(alpha = 0.28f),
                            start = Offset(0f, h * 0.72f),
                            end = Offset(w, h * 0.72f),
                            strokeWidth = 2.5f
                        )
                        return@Canvas
                    }
                    val safeMax = sparklineMax.coerceAtLeast(1f)
                    val stepX = w / (sparklineSamples.size - 1).coerceAtLeast(1)

                    sparkPath.reset()
                    fillPath.reset()

                    for (i in sparklineSamples.indices) {
                        val x = i * stepX
                        val norm = (sparklineSamples[i] / safeMax).coerceIn(0f, 1f)
                        val y = h - (norm * (h - 6f)) - 3f
                        if (i == 0) {
                            sparkPath.moveTo(x, y)
                            fillPath.moveTo(x, h)
                            fillPath.lineTo(x, y)
                        } else {
                            sparkPath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    val lastX = (sparklineSamples.size - 1) * stepX
                    fillPath.lineTo(lastX, h)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(accentColor.copy(alpha = 0.26f), Color.Transparent),
                            startY = 0f,
                            endY = h
                        )
                    )
                    drawPath(path = sparkPath, color = accentColor, style = lineStroke)
                }
            }
        }
    }
}

/**
 * Per-core horizontal sparkline bars with zero allocations inside DrawScope.
 */
@Composable
fun CpuCoresMiniBars(
    coreLoads: List<Float>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
    ) {
        val count = coreLoads.size
        if (count == 0) {
            drawLine(
                color = accentColor.copy(alpha = 0.25f),
                start = Offset(0f, size.height * 0.85f),
                end = Offset(size.width, size.height * 0.85f),
                strokeWidth = 2.5f
            )
            return@Canvas
        }
        val gap = 4f
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(3f)
        for (i in 0 until count) {
            val pct = (coreLoads[i] / 100f).coerceIn(0.05f, 1f)
            val barH = size.height * pct
            val left = i * (barWidth + gap)
            val top = size.height - barH
            drawRect(
                color = accentColor.copy(alpha = 0.16f),
                topLeft = Offset(left, 0f),
                size = androidx.compose.ui.geometry.Size(barWidth, size.height)
            )
            drawRect(
                color = accentColor,
                topLeft = Offset(left, top),
                size = androidx.compose.ui.geometry.Size(barWidth, barH)
            )
        }
    }
}

/**
 * Full 60-second history bottom dialog opened when tapping any Companion stat tile.
 */
@Composable
fun StatHistoryBottomSheet(
    tileId: StatTileId,
    series: StatHistorySeries,
    latestLabel: String,
    accentColor: Color,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onDismiss: () -> Unit
) {
    val linePath = remember { Path() }
    val fillPath = remember { Path() }
    val stroke = remember { Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    val dividerColor = DarkDeskThemeTokens.colors.borderDivider
    val secondaryColor = DarkDeskThemeTokens.colors.statusSuccess

    val scaleMax = remember(series, tileId) {
        val rawMax = maxOf(
            series.samples.maxOrNull() ?: 0f,
            series.secondarySamples.maxOrNull() ?: 0f
        )
        when (tileId) {
            StatTileId.NETWORK -> rawMax.coerceAtLeast(5f) * 1.15f
            StatTileId.UPTIME -> rawMax.coerceAtLeast(10f) * 1.15f
            else -> 100f
        }
    }

    OneUiBottomDialog(
        title = "${tileId.label} · 60s",
        onDismissRequest = onDismiss,
        confirmText = if (isPinned) "Unpin" else "Pin",
        dismissText = "Close",
        onConfirm = {
            onTogglePin()
            onDismiss()
        }
    ) {
        Text(
            text = latestLabel,
            style = MaterialTheme.typography.titleMedium,
            color = accentColor
        )
        Spacer(modifier = Modifier.height(12.dp))
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = DarkDeskThemeTokens.colors.bgCanvas,
            border = BorderStroke(1.dp, dividerColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp)
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                val w = size.width
                val h = size.height
                // Horizontal reference gridlines
                for (step in 0..3) {
                    val y = (h / 3f) * step
                    drawLine(
                        color = dividerColor.copy(alpha = 0.65f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.5f
                    )
                }

                val samples = series.samples
                if (samples.size >= 2) {
                    val stepX = w / (samples.size - 1).coerceAtLeast(1)
                    linePath.reset()
                    fillPath.reset()
                    for (i in samples.indices) {
                        val x = i * stepX
                        val norm = (samples[i] / scaleMax).coerceIn(0f, 1f)
                        val y = h - (norm * h)
                        if (i == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, h)
                            fillPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo((samples.size - 1) * stepX, h)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(accentColor.copy(alpha = 0.28f), Color.Transparent),
                            startY = 0f,
                            endY = h
                        )
                    )
                    drawPath(path = linePath, color = accentColor, style = stroke)
                }

                val secondary = series.secondarySamples
                if (secondary.size >= 2) {
                    val stepX = w / (secondary.size - 1).coerceAtLeast(1)
                    linePath.reset()
                    for (i in secondary.indices) {
                        val x = i * stepX
                        val norm = (secondary[i] / scaleMax).coerceIn(0f, 1f)
                        val y = h - (norm * h)
                        if (i == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
                    }
                    drawPath(path = linePath, color = secondaryColor, style = stroke)
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            HistoryMetricColumn("Min", "${"%.1f".format(series.min)} ${tileId.unit}".trim())
            HistoryMetricColumn("Avg", "${"%.1f".format(series.avg)} ${tileId.unit}".trim())
            HistoryMetricColumn("Max", "${"%.1f".format(series.max)} ${tileId.unit}".trim())
        }
        if (series.samples.isEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "No Samples",
                style = MaterialTheme.typography.labelSmall,
                color = DarkDeskThemeTokens.colors.textSecondary
            )
        }
    }
}

@Composable
private fun HistoryMetricColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = DarkDeskThemeTokens.colors.textTertiary)
        Text(value, style = MaterialTheme.typography.titleMedium, color = DarkDeskThemeTokens.colors.textPrimary)
    }
}
