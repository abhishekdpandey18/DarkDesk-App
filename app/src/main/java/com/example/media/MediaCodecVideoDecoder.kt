package com.example.media

import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Zero-copy hardware-accelerated H.264 / H.265 decoder rendering directly to a [SurfaceView]'s [Surface].
 *
 * Applies v1.3 ultra-low-latency tuning:
 * - `KEY_LOW_LATENCY = 1` (API 30+)
 * - `KEY_OPERATING_RATE = Short.MAX_VALUE` (API 23+)
 * - `KEY_PRIORITY = 0` (realtime)
 */
class MediaCodecVideoDecoder(
    private val mimeType: String,
    private val width: Int,
    private val height: Int,
    private val targetFrameRate: Int = 60,
    private val onDecoderError: ((String) -> Unit)? = null
) {
    private var codec: MediaCodec? = null
    private val isRunning = AtomicBoolean(false)
    private val bufferInfo = MediaCodec.BufferInfo()
    private val startTimeNanos = System.nanoTime()
    var activeCodecName: String = mimeType
        private set

    @Synchronized
    fun start(surface: Surface): Boolean {
        stop()
        if (!surface.isValid) {
            onDecoderError?.invoke("Output surface is not valid.")
            return false
        }
        return try {
            val safeWidth = width.coerceAtLeast(320)
            val safeHeight = height.coerceAtLeast(240)
            val format = MediaFormat.createVideoFormat(mimeType, safeWidth, safeHeight).apply {
                setInteger(MediaFormat.KEY_PRIORITY, 0)
                setInteger(MediaFormat.KEY_FRAME_RATE, targetFrameRate)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                }
                setInteger(MediaFormat.KEY_OPERATING_RATE, Short.MAX_VALUE.toInt())
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 2 * 1024 * 1024)
            }

            val decoder = MediaCodec.createDecoderByType(mimeType)
            activeCodecName = decoder.name
            decoder.configure(format, surface, null, 0)
            decoder.start()
            codec = decoder
            isRunning.set(true)
            Log.d(TAG, "Started $activeCodecName ($mimeType ${safeWidth}x${safeHeight})")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaCodec decoder for $mimeType", e)
            onDecoderError?.invoke(e.message ?: "Hardware decoder initialization failed.")
            stop()
            false
        }
    }

    @Synchronized
    fun decodeFrame(nalBytes: ByteArray) {
        if (!isRunning.get() || nalBytes.isEmpty()) return
        val decoder = codec ?: return
        try {
            val inputIndex = decoder.dequeueInputBuffer(INPUT_TIMEOUT_US)
            if (inputIndex >= 0) {
                val inputBuffer: ByteBuffer = decoder.getInputBuffer(inputIndex) ?: return
                inputBuffer.clear()
                if (nalBytes.size > inputBuffer.remaining()) {
                    decoder.queueInputBuffer(inputIndex, 0, 0, 0L, 0)
                } else {
                    inputBuffer.put(nalBytes)
                    val ptsUs = (System.nanoTime() - startTimeNanos) / 1_000L
                    decoder.queueInputBuffer(inputIndex, 0, nalBytes.size, ptsUs, 0)
                }
            }
            while (true) {
                val outputIndex = decoder.dequeueOutputBuffer(bufferInfo, OUTPUT_TIMEOUT_US)
                if (outputIndex >= 0) {
                    decoder.releaseOutputBuffer(outputIndex, true)
                } else {
                    break
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Decoder frame error: ${e.message}")
            onDecoderError?.invoke("Decoder error: ${e.message}")
        }
    }

    @Synchronized
    fun stop() {
        isRunning.set(false)
        val decoder = codec
        codec = null
        if (decoder != null) {
            runCatching { decoder.stop() }
            runCatching { decoder.release() }
        }
    }

    companion object {
        private const val TAG = "DarkDeskDecoder"
        private const val INPUT_TIMEOUT_US = 6_000L
        private const val OUTPUT_TIMEOUT_US = 0L

        /**
         * Returns the preferred hardware decoder name on this device for display in Settings -> About.
         */
        fun queryPreferredHardwareDecoder(mimeType: String): String {
            return runCatching {
                val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
                val match = list.codecInfos.firstOrNull { info ->
                    !info.isEncoder && info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) }
                }
                match?.name ?: "Unavailable ($mimeType)"
            }.getOrDefault("Default ($mimeType)")
        }
    }
}
