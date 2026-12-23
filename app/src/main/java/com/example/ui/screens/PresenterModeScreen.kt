package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.DarkDeskViewModel
import com.example.ui.theme.DarkDeskThemeTokens
import kotlinx.coroutines.delay

/**
 * Full-screen AMOLED slideshow presenter (`0x15`) with Prev/Next zones,
 * hardware volume-key control (handled in MainActivity), touch laser pointer,
 * elapsed presentation timer, fullscreen F5, and screen blackout toggle.
 */
@Composable
fun PresenterModeScreen(viewModel: DarkDeskViewModel) {
    val colors = DarkDeskThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    var laserActive by remember { mutableStateOf(false) }
    var blackoutActive by remember { mutableStateOf(false) }

    BackHandler { viewModel.closePresenterMode() }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            elapsedSeconds++
        }
    }

    val mm = (elapsedSeconds / 60L).toString().padStart(2, '0')
    val ss = (elapsedSeconds % 60L).toString().padStart(2, '0')

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("presenter_mode_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = colors.bgSurface,
                border = BorderStroke(1.dp, colors.borderDivider)
            ) {
                Text(
                    text = "$mm:$ss",
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = colors.accentContent,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
            Text(
                text = "Presenter",
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary
            )
            IconButton(
                onClick = { viewModel.closePresenterMode() },
                modifier = Modifier.testTag("presenter_close_button")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close Presenter", tint = colors.textPrimary)
            }
        }

        // Touch laser pad
        Surface(
            shape = RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner),
            color = if (laserActive) colors.accentSoft else colors.bgSurface,
            border = BorderStroke(1.dp, if (laserActive) colors.accentContent else colors.borderDivider),
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.9f)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { laserActive = true },
                        onDragEnd = {
                            laserActive = false
                            viewModel.sendPresenterEvent("laser_off")
                        },
                        onDragCancel = {
                            laserActive = false
                            viewModel.sendPresenterEvent("laser_off")
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val xNorm = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val yNorm = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            viewModel.sendPresenterEvent("laser", xNorm, yNorm)
                        }
                    )
                }
                .testTag("presenter_laser_pad")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(if (laserActive) colors.accentContent.copy(alpha = 0.22f) else colors.bgSurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = "Laser Pad",
                            tint = if (laserActive) colors.accentContent else colors.textSecondary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (laserActive) "Laser Active" else "Laser Pad",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (laserActive) colors.accentContent else colors.textSecondary
                    )
                }
            }
        }

        // Slide control row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner),
                color = colors.bgSurface,
                border = BorderStroke(1.dp, colors.borderDivider),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.sendPresenterEvent("prev")
                    }
                    .testTag("presenter_prev_button")
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Previous Slide",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Prev", style = MaterialTheme.typography.titleMedium, color = colors.textSecondary)
                }
            }

            Surface(
                shape = RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner),
                color = colors.accentSoft,
                border = BorderStroke(1.dp, colors.accentBorder),
                modifier = Modifier
                    .weight(1.3f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.sendPresenterEvent("next")
                    }
                    .testTag("presenter_next_button")
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Next Slide",
                        tint = colors.accentContent,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Next", style = MaterialTheme.typography.titleLarge, color = colors.accentContent)
                }
            }
        }

        // Utility pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (blackoutActive) colors.accentSoft else colors.bgSurface,
                border = BorderStroke(1.dp, if (blackoutActive) colors.accentContent else colors.borderDivider),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 52.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable {
                        blackoutActive = !blackoutActive
                        viewModel.sendPresenterEvent("blackout")
                    }
                    .testTag("presenter_blackout_button")
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    Icon(Icons.Rounded.VisibilityOff, contentDescription = "Blackout", tint = if (blackoutActive) colors.accentContent else colors.textPrimary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Blackout", style = MaterialTheme.typography.labelLarge, color = if (blackoutActive) colors.accentContent else colors.textPrimary)
                }
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = colors.bgSurface,
                border = BorderStroke(1.dp, colors.borderDivider),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 52.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { viewModel.sendPresenterEvent("fullscreen") }
                    .testTag("presenter_fullscreen_button")
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    Icon(Icons.Rounded.Fullscreen, contentDescription = "Fullscreen", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Fullscreen", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                }
            }
        }
    }
}
