package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Low-latency PCM audio receiver (`PERFORMANCE_MODE_LOW_LATENCY` on API 26+)
 * with proper AudioFocus management consuming DarkDesk Audio Channel (TCP port 5902).
 */
class LowLatencyAudioPlayer(
    context: Context? = null,
    private val sampleRateHz: Int = 48_000,
    private val channelConfig: Int = AudioFormat.CHANNEL_OUT_STEREO,
    private val encoding: Int = AudioFormat.ENCODING_PCM_16BIT
) {
    private val audioManager: AudioManager? =
        context?.applicationContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var track: AudioTrack? = null
    private val isStarted = AtomicBoolean(false)
    @Volatile
    private var currentVolume: Float = 0.85f

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> track?.setVolume(currentVolume * 0.25f)
            AudioManager.AUDIOFOCUS_GAIN -> track?.setVolume(currentVolume)
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> track?.setVolume(0f)
        }
    }

    @Synchronized
    fun start(initialVolume: Float = 0.85f) {
        stop()
        currentVolume = initialVolume.coerceIn(0f, 1f)
        runCatching {
            val rawMin = AudioTrack.getMinBufferSize(sampleRateHz, channelConfig, encoding)
            val minBuf = (if (rawMin > 0) rawMin else 8192).coerceAtLeast(4096)
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            requestAudioFocus(attributes)
            val format = AudioFormat.Builder()
                .setSampleRate(sampleRateHz)
                .setChannelMask(channelConfig)
                .setEncoding(encoding)
                .build()
            val audioTrack = runCatching {
                val builder = AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                }
                builder.build()
            }.getOrElse {
                AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }
            audioTrack.setVolume(currentVolume)
            audioTrack.play()
            track = audioTrack
            isStarted.set(true)
            Log.d(TAG, "Low-latency AudioTrack started (${sampleRateHz}Hz)")
        }.onFailure { e ->
            Log.w(TAG, "AudioTrack start failed: ${e.message}")
            abandonAudioFocus()
        }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        currentVolume = clamped
        track?.setVolume(clamped)
    }

    fun writePcmFrame(frame: ByteArray) {
        if (!isStarted.get() || frame.isEmpty()) return
        val activeTrack = track ?: return
        runCatching {
            activeTrack.write(frame, 0, frame.size, AudioTrack.WRITE_NON_BLOCKING)
        }
    }

    @Synchronized
    fun stop() {
        isStarted.set(false)
        val active = track
        track = null
        if (active != null) {
            runCatching { active.pause() }
            runCatching { active.flush() }
            runCatching { active.release() }
        }
        abandonAudioFocus()
    }

    private fun requestAudioFocus(attributes: AudioAttributes) {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = req
            runCatching { am.requestAudioFocus(req) }
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) }
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { req -> runCatching { am.abandonAudioFocusRequest(req) } }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.abandonAudioFocus(focusListener) }
        }
    }

    companion object {
        private const val TAG = "DarkDeskAudio"
    }
}
