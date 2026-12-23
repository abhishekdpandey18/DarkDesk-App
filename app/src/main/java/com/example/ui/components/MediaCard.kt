package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.perf.ImageCache
import com.example.data.formatClockMs
import com.example.network.DarkDeskProtocol
import com.example.network.MediaStatePayload
import com.example.ui.theme.DarkDeskThemeTokens
import com.example.ui.theme.performProfiledHaptic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Compact One UI Media Controls card displaying now-playing metadata, LRU-cached Base64 JPEG
 * album art decoded off the main thread, marquee title/artist, transport buttons, and volume (`0x0B`).
 */
@Composable
fun MediaCard(
    media: MediaStatePayload?,
    enabled: Boolean,
    onMediaCommand: (cmdId: Byte, volume: Float?) -> Unit,
    onSeekTo: ((positionMs: Long) -> Unit)? = null,
    onSelectPlayer: ((playerName: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val hapticProfile = DarkDeskThemeTokens.hapticProfile
    val artBase64 = media?.artBase64Jpeg
    var albumBitmap by remember(artBase64) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(artBase64) {
        albumBitmap = if (artBase64.isNullOrBlank()) null
        else withContext(Dispatchers.Default) {
            ImageCache.decodeBase64Thumbnail(artBase64, maxPx = 192)
        }
    }

    var localVolume by remember(media?.volume) { mutableFloatStateOf(media?.volume ?: 0.5f) }
    var lastVolumeSendMs by remember { mutableLongStateOf(0L) }

    val durationMs = media?.durationMs ?: 0L
    val positionMs = media?.positionMs ?: 0L
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    OneUiCardGroup(
        title = "Media",
        modifier = modifier.alpha(if (enabled) 1f else 0.45f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Album art or clean fallback placeholder
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(DarkDeskThemeTokens.colors.bgSurfaceInteractive),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = albumBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Album art",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = DarkDeskThemeTokens.colors.accentContent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = media?.title?.ifBlank { "Idle" } ?: "Idle",
                        style = MaterialTheme.typography.titleMedium,
                        color = DarkDeskThemeTokens.colors.textPrimary,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    val subtitle = buildString {
                        val artist = media?.artist.orEmpty()
                        val album = media?.album.orEmpty()
                        if (artist.isNotBlank()) append(artist)
                        if (artist.isNotBlank() && album.isNotBlank()) append(" · ")
                        if (album.isNotBlank()) append(album)
                    }
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = DarkDeskThemeTokens.colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.basicMarquee()
                        )
                    }
                }
            }

            // Multi-player MPRIS switcher chips
            val players = media?.players.orEmpty()
            if (players.size > 1 && onSelectPlayer != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    players.forEach { player ->
                        val selected = player.equals(media?.activePlayer, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) DarkDeskThemeTokens.colors.accentSoft else DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                            border = if (selected) BorderStroke(1.dp, DarkDeskThemeTokens.colors.accentBorder) else null,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(enabled = enabled) { onSelectPlayer(player) }
                                .testTag("media_player_$player")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = player.replaceFirstChar(Char::uppercase),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) DarkDeskThemeTokens.colors.accentContent else DarkDeskThemeTokens.colors.textSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Progress bar / seek slider & timestamps
            var seekDragFraction by remember(positionMs, durationMs) { mutableFloatStateOf(progress) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (durationMs > 0L && onSeekTo != null) {
                    OneUiSlider(
                        value = seekDragFraction,
                        valueRange = 0f..1f,
                        onValueChange = { seekDragFraction = it },
                        onValueChangeFinished = {
                            if (enabled) onSeekTo((seekDragFraction * durationMs).toLong())
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "media_seek_slider"
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { progress },
                        color = DarkDeskThemeTokens.colors.accentContent,
                        trackColor = DarkDeskThemeTokens.colors.borderDivider,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatClockMs(if (durationMs > 0L) (seekDragFraction * durationMs).toLong() else positionMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = DarkDeskThemeTokens.colors.textTertiary
                    )
                    Text(
                        text = if (durationMs > 0L) formatClockMs(durationMs) else "--:--",
                        style = MaterialTheme.typography.labelSmall,
                        color = DarkDeskThemeTokens.colors.textTertiary
                    )
                }
            }

            // Transport controls row (all 48dp+ touch targets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    enabled = enabled,
                    onClick = {
                        performProfiledHaptic(haptic, hapticProfile)
                        onMediaCommand(DarkDeskProtocol.MEDIA_CMD_PREV, null)
                    },
                    modifier = Modifier
                        .testTag("media_prev_button")
                        .semantics { contentDescription = "Previous track" }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = null,
                        tint = DarkDeskThemeTokens.colors.textPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = DarkDeskThemeTokens.colors.accent,
                    modifier = Modifier.size(52.dp)
                ) {
                    IconButton(
                        enabled = enabled,
                        onClick = {
                            performProfiledHaptic(haptic, hapticProfile)
                            onMediaCommand(DarkDeskProtocol.MEDIA_CMD_PLAY_PAUSE, null)
                        },
                        modifier = Modifier
                            .testTag("media_play_pause_button")
                            .semantics {
                                contentDescription = if (media?.playing == true) "Pause" else "Play"
                            }
                    ) {
                        Icon(
                            imageVector = if (media?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = DarkDeskThemeTokens.colors.textOnAccent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                IconButton(
                    enabled = enabled,
                    onClick = {
                        performProfiledHaptic(haptic, hapticProfile)
                        onMediaCommand(DarkDeskProtocol.MEDIA_CMD_NEXT, null)
                    },
                    modifier = Modifier
                        .testTag("media_next_button")
                        .semantics { contentDescription = "Next track" }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = null,
                        tint = DarkDeskThemeTokens.colors.textPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                IconButton(
                    enabled = enabled,
                    onClick = {
                        performProfiledHaptic(haptic, hapticProfile)
                        onMediaCommand(DarkDeskProtocol.MEDIA_CMD_MUTE_TOGGLE, null)
                    },
                    modifier = Modifier
                        .testTag("media_mute_button")
                        .semantics { contentDescription = if (media?.muted == true) "Unmute" else "Mute" }
                ) {
                    Icon(
                        imageVector = if (media?.muted == true) Icons.AutoMirrored.Rounded.VolumeOff
                        else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = if (media?.muted == true) DarkDeskThemeTokens.colors.statusWarning
                        else DarkDeskThemeTokens.colors.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Smooth host volume slider (0x0B VOLUME_SET, rate-limited during drag)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${(localVolume * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = DarkDeskThemeTokens.colors.textSecondary
                )
                OneUiSlider(
                    value = localVolume,
                    valueRange = 0f..1f,
                    onValueChange = { next ->
                        localVolume = next
                        val now = System.currentTimeMillis()
                        if (enabled && now - lastVolumeSendMs >= 80L) {
                            lastVolumeSendMs = now
                            onMediaCommand(DarkDeskProtocol.MEDIA_CMD_VOLUME_SET, next)
                        }
                    },
                    onValueChangeFinished = {
                        if (enabled) {
                            onMediaCommand(DarkDeskProtocol.MEDIA_CMD_VOLUME_SET, localVolume)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "media_volume_slider"
                )
            }
        }
    }
}
