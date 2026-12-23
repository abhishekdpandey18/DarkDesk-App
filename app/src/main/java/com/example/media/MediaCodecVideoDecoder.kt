package com.example.media

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure descriptor for a video decoder candidate returned by [MediaCodecList] inspection.
 */
data class DecoderCandidate(
    val name: String,
    val mimeType: String,
    val isHardwareAccelerated: Boolean,
    val supportsLowLatency: Boolean
) {
    val summaryLabel: String
        get() {
            val tags = buildList {
                add(if (isHardwareAccelerated) "HW" else "SW")
                if (supportsLowLatency) add("LL")
            }.joinToString(" · ")
            return "$name ($tags)"
        }
}

/**
 * Zero-copy hardware-accelerated H.264 / H.265 decoder rendering directly to a [SurfaceView]'s [Surface].
 *
 * Applies v1.8 real-hardware negotiation:
 * - Ranks hardware-accelerated and `FEATURE_LowLatency` decoders via [MediaCodecList].
 * - Automatically falls back from HEVC (H.265) to AVC (H.264) if the primary decoder rejects config.
 * - Applies `KEY_LOW_LATENCY = 1` (API 30+), `KEY_OPERATING_RATE = Short.MAX_VALUE`, and `KEY_PRIORITY = 0`.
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
    private val isStopping = AtomicBoolean(false)
    private val bufferInfo = MediaCodec.BufferInfo()
    private val startTimeNanos = System.nanoTime()

    var activeCodecName: String = mimeType
        private set
    var activeMimeType: String = mimeType
        private set
    var usedFallbackCodec: Boolean = false
        private set

    fun isActive(): Boolean = isRunning.get() && !isStopping.get()

    @Synchronized
    fun start(surface: Surface): Boolean {
        stop()
        isStopping.set(false)
        if (!surface.isValid) {
            onDecoderError?.invoke("Output surface is not valid.")
            return false
        }
        val safeWidth = width.coerceAtLeast(320)
        val safeHeight = height.coerceAtLeast(240)
        val mimeOrder = buildFallbackMimeOrder(mimeType)

        var lastError: String? = null
        mimeOrder.forEachIndexed { index, candidateMime ->
            if (isStopping.get() || !surface.isValid) return false
            val candidate = findBestDecoder(candidateMime)
            val attempt = tryStartDecoder(
                surface = surface,
                targetMime = candidateMime,
                preferredName = candidate?.name,
                supportsLowLatency = candidate?.supportsLowLatency ?: false,
                safeWidth = safeWidth,
                safeHeight = safeHeight
            )
            if (attempt.isSuccess) {
                usedFallbackCodec = index > 0
                activeMimeType = candidateMime
                return true
            }
            lastError = attempt.exceptionOrNull()?.message
        }

        val err = lastError ?: "Hardware decoder initialization failed."
        onDecoderError?.invoke(err)
        stop()
        return false
    }

    private fun tryStartDecoder(
        surface: Surface,
        targetMime: String,
        preferredName: String?,
        supportsLowLatency: Boolean,
        safeWidth: Int,
        safeHeight: Int
    ): Result<Unit> {
        val tunedFormat = MediaFormat.createVideoFormat(targetMime, safeWidth, safeHeight).apply {
            runCatching { setInteger(MediaFormat.KEY_PRIORITY, 0) }
            runCatching { setInteger(MediaFormat.KEY_FRAME_RATE, targetFrameRate) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsLowLatency) {
                runCatching { setInteger(MediaFormat.KEY_LOW_LATENCY, 1) }
            }
            runCatching { setInteger(MediaFormat.KEY_OPERATING_RATE, Short.MAX_VALUE.toInt()) }
            runCatching { setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 2 * 1024 * 1024) }
        }
        val baselineFormat = MediaFormat.createVideoFormat(targetMime, safeWidth, safeHeight).apply {
            runCatching { setInteger(MediaFormat.KEY_FRAME_RATE, targetFrameRate) }
        }

        val firstTry = configureAndStart(surface, targetMime, preferredName, tunedFormat)
        if (firstTry.isSuccess) return firstTry
        return configureAndStart(surface, targetMime, preferredName, baselineFormat)
    }

    private fun configureAndStart(
        surface: Surface,
        targetMime: String,
        preferredName: String?,
        format: MediaFormat
    ): Result<Unit> = runCatching {
        if (isStopping.get() || !surface.isValid) {
            throw IllegalStateException("Decoder surface closed before start")
        }
        val decoder = if (preferredName != null) {
            runCatching { MediaCodec.createByCodecName(preferredName) }
                .getOrElse { MediaCodec.createDecoderByType(targetMime) }
        } else {
            MediaCodec.createDecoderByType(targetMime)
        }
        try {
            activeCodecName = decoder.name
            decoder.configure(format, surface, null, 0)
            decoder.start()
            if (isStopping.get() || !surface.isValid) {
                runCatching { decoder.stop() }
                runCatching { decoder.release() }
                throw IllegalStateException("Decoder stopped during startup")
            }
            codec = decoder
            isRunning.set(true)
            Log.d(TAG, "Started $activeCodecName ($targetMime)")
        } catch (e: Exception) {
            runCatching { decoder.release() }
            throw e
        }
    }

    @Synchronized
    fun decodeFrame(nalBytes: ByteArray) {
        if (!isRunning.get() || isStopping.get() || nalBytes.isEmpty()) return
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
            while (!isStopping.get()) {
                val outputIndex = decoder.dequeueOutputBuffer(bufferInfo, OUTPUT_TIMEOUT_US)
                if (outputIndex >= 0) {
                    decoder.releaseOutputBuffer(outputIndex, true)
                } else {
                    break
                }
            }
        } catch (e: MediaCodec.CodecException) {
            Log.w(TAG, "MediaCodec error (recoverable=${e.isRecoverable}): ${e.diagnosticInfo}")
            if (!e.isRecoverable && !isStopping.get()) {
                onDecoderError?.invoke("Decoder error: ${e.message}")
            }
        } catch (e: Exception) {
            if (!isStopping.get()) {
                Log.w(TAG, "Decoder frame error: ${e.message}")
                onDecoderError?.invoke("Decoder error: ${e.message}")
            }
        }
    }

    fun requestStop() {
        isStopping.set(true)
        isRunning.set(false)
    }

    @Synchronized
    fun stop() {
        isStopping.set(true)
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
        private const val INPUT_TIMEOUT_US = 0L
        private const val OUTPUT_TIMEOUT_US = 0L

        /**
         * Returns ordered MIME types attempting the requested codec first, falling back to AVC (H.264).
         */
        fun buildFallbackMimeOrder(requestedMime: String): List<String> = buildList {
            add(requestedMime)
            if (!requestedMime.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true)) {
                add(MediaFormat.MIMETYPE_VIDEO_AVC)
            }
        }

        /**
         * Pure ranking helper selecting the best hardware-accelerated low-latency decoder.
         */
        fun selectPreferredCandidate(candidates: List<DecoderCandidate>): DecoderCandidate? =
            candidates.maxByOrNull { c ->
                var score = 0
                if (c.isHardwareAccelerated) score += 10
                if (c.supportsLowLatency) score += 5
                score
            }

        fun findBestDecoder(mimeType: String): DecoderCandidate? = runCatching {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val candidates = list.codecInfos.mapNotNull { info ->
                if (info.isEncoder) return@mapNotNull null
                val matchedType = info.supportedTypes.firstOrNull { it.equals(mimeType, ignoreCase = true) }
                    ?: return@mapNotNull null
                val hw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    info.isHardwareAccelerated && !info.isSoftwareOnly
                } else {
                    !info.name.startsWith("OMX.google.", ignoreCase = true) &&
                        !info.name.startsWith("c2.android.", ignoreCase = true)
                }
                val ll = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching {
                        info.getCapabilitiesForType(matchedType)
                            .isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)
                    }.getOrDefault(false)
                } else {
                    false
                }
                DecoderCandidate(
                    name = info.name,
                    mimeType = matchedType,
                    isHardwareAccelerated = hw,
                    supportsLowLatency = ll
                )
            }
            selectPreferredCandidate(candidates)
        }.getOrNull()

        /**
         * Returns the preferred hardware decoder summary on this device for display in Settings -> About.
         */
        fun queryPreferredHardwareDecoder(mimeType: String): String {
            val best = findBestDecoder(mimeType)
            if (best != null) return best.summaryLabel
            val fallback = if (!mimeType.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true)) {
                findBestDecoder(MediaFormat.MIMETYPE_VIDEO_AVC)
            } else null
            return fallback?.let { "Fallback: ${it.summaryLabel}" } ?: "Unavailable ($mimeType)"
        }
    }
}
