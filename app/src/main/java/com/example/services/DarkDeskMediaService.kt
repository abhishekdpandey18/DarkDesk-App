package com.example.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.util.Base64
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.AppVersion
import com.example.MainActivity
import com.example.R
import com.example.data.EcosystemServiceBridge
import com.example.network.DarkDeskProtocol

/**
 * Mirrors desktop MPRIS playback into a native Android MediaSession & lock-screen notification.
 */
class DarkDeskMediaService : Service() {

    private var mediaSession: MediaSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        mediaSession = MediaSession(this, "DarkDeskMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    EcosystemServiceBridge.onMediaSessionCommand?.invoke(DarkDeskProtocol.MEDIA_CMD_PLAY_PAUSE, null)
                }

                override fun onPause() {
                    EcosystemServiceBridge.onMediaSessionCommand?.invoke(DarkDeskProtocol.MEDIA_CMD_PLAY_PAUSE, null)
                }

                override fun onSkipToNext() {
                    EcosystemServiceBridge.onMediaSessionCommand?.invoke(DarkDeskProtocol.MEDIA_CMD_NEXT, null)
                }

                override fun onSkipToPrevious() {
                    EcosystemServiceBridge.onMediaSessionCommand?.invoke(DarkDeskProtocol.MEDIA_CMD_PREV, null)
                }

                override fun onSeekTo(pos: Long) {
                    EcosystemServiceBridge.onMediaSessionCommand?.invoke(DarkDeskProtocol.MEDIA_CMD_SEEK_TO, pos.coerceAtLeast(0L))
                }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PLAY_PAUSE -> EcosystemServiceBridge.onMediaSessionCommand?.invoke(DarkDeskProtocol.MEDIA_CMD_PLAY_PAUSE, null)
            ACTION_NEXT -> EcosystemServiceBridge.onMediaSessionCommand?.invoke(DarkDeskProtocol.MEDIA_CMD_NEXT, null)
            ACTION_PREV -> EcosystemServiceBridge.onMediaSessionCommand?.invoke(DarkDeskProtocol.MEDIA_CMD_PREV, null)
            else -> {
                val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Media Control" }
                val artist = intent?.getStringExtra(EXTRA_ARTIST).orEmpty()
                val album = intent?.getStringExtra(EXTRA_ALBUM).orEmpty()
                val playing = intent?.getBooleanExtra(EXTRA_PLAYING, false) ?: false
                val posMs = intent?.getLongExtra(EXTRA_POSITION_MS, 0L) ?: 0L
                val durMs = intent?.getLongExtra(EXTRA_DURATION_MS, 0L) ?: 0L
                val artB64 = intent?.getStringExtra(EXTRA_ART_B64)
                updateSession(title, artist, album, playing, posMs, durMs, artB64)
                val notif = buildNotification(title, artist, playing)
                val startedForeground = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIFICATION_ID,
                            notif,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notif)
                    }
                    true
                }.onFailure { e ->
                    Log.w("DarkDeskMediaService", "Unable to start media FGS: ${e.message}")
                }.getOrDefault(false)
                if (!startedForeground) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun updateSession(
        title: String,
        artist: String,
        album: String,
        playing: Boolean,
        posMs: Long,
        durMs: Long,
        artB64: String?
    ) {
        val session = mediaSession ?: return
        val artBitmap = artB64?.takeIf { it.isNotBlank() }?.let { encoded ->
            runCatching {
                val bytes = Base64.decode(encoded, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
        val meta = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, durMs.coerceAtLeast(0L))
            .apply {
                if (artBitmap != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artBitmap)
            }
            .build()
        session.setMetadata(meta)

        val state = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackState.ACTION_SEEK_TO
            )
            .setState(
                if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                posMs.coerceAtLeast(0L),
                if (playing) 1f else 0f
            )
            .build()
        session.setPlaybackState(state)
    }

    private fun buildNotification(title: String, artist: String, playing: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val prevPi = actionIntent(ACTION_PREV, 1)
        val togglePi = actionIntent(ACTION_PLAY_PAUSE, 2)
        val nextPi = actionIntent(ACTION_NEXT, 3)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_darkdesk_notification)
            .setContentTitle(title)
            .setContentText(artist.ifBlank { AppVersion.APP_FULL_TITLE })
            .setContentIntent(openIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(playing)
            .addAction(android.R.drawable.ic_media_previous, "Prev", prevPi)
            .addAction(
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "Pause" else "Play",
                togglePi
            )
            .addAction(android.R.drawable.ic_media_next, "Next", nextPi)
            .setStyle(NotificationCompat.BigTextStyle().bigText(artist))
            .build()
    }

    private fun actionIntent(action: String, code: Int): PendingIntent =
        PendingIntent.getService(
            this,
            code,
            Intent(this, DarkDeskMediaService::class.java).apply { this.action = action },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    override fun onDestroy() {
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Media Mirror",
                NotificationManager.IMPORTANCE_LOW
            ).apply { setShowBadge(false) }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "darkdesk_media_v16"
        private const val NOTIFICATION_ID = 1602
        private const val ACTION_STOP = "com.example.darkdesk.MEDIA_STOP"
        private const val ACTION_PLAY_PAUSE = "com.example.darkdesk.MEDIA_TOGGLE"
        private const val ACTION_NEXT = "com.example.darkdesk.MEDIA_NEXT"
        private const val ACTION_PREV = "com.example.darkdesk.MEDIA_PREV"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_ARTIST = "artist"
        private const val EXTRA_ALBUM = "album"
        private const val EXTRA_PLAYING = "playing"
        private const val EXTRA_POSITION_MS = "pos_ms"
        private const val EXTRA_DURATION_MS = "dur_ms"
        private const val EXTRA_ART_B64 = "art_b64"

        fun update(
            context: Context,
            title: String,
            artist: String,
            album: String,
            playing: Boolean,
            posMs: Long,
            durMs: Long,
            artB64: String?
        ) {
            val intent = Intent(context, DarkDeskMediaService::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_ALBUM, album)
                putExtra(EXTRA_PLAYING, playing)
                putExtra(EXTRA_POSITION_MS, posMs)
                putExtra(EXTRA_DURATION_MS, durMs)
                // Avoid Binder transaction overflow with large cover art
                if (artB64 != null && artB64.length < 180_000) {
                    putExtra(EXTRA_ART_B64, artB64)
                }
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, DarkDeskMediaService::class.java).apply { action = ACTION_STOP }
                )
            }
        }
    }
}
