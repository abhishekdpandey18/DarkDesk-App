package com.example.core.perf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import java.security.MessageDigest

/**
 * Size-bounded in-memory thumbnail cache for Base64 album art and previews.
 * Decodes with `inJustDecodeBounds` + `inSampleSize` so large artwork never
 * allocates full-resolution bitmaps on the heap or re-decodes on recomposition.
 *
 * Holds no `Context` references.
 */
object ImageCache {
    private const val MAX_CACHE_BYTES = 4 * 1024 * 1024 // 4 MiB ceiling

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun decodeBase64Thumbnail(base64: String, maxPx: Int = 192): Bitmap? {
        if (base64.isBlank()) return null
        val key = cacheKey(base64, maxPx)
        cache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
            cache.remove(key)
        }
        val decoded = runCatching {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxPx, maxPx)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull() ?: return null

        cache.put(key, decoded)
        return decoded
    }

    fun evictAll() {
        cache.evictAll()
    }

    private fun cacheKey(base64: String, maxPx: Int): String {
        val digest = MessageDigest.getInstance("SHA-1")
        val hash = digest.digest(base64.toByteArray(Charsets.UTF_8))
        val hex = buildString(hash.size * 2) {
            for (b in hash) {
                val i = b.toInt() and 0xFF
                append("0123456789abcdef"[i ushr 4])
                append("0123456789abcdef"[i and 0x0F])
            }
        }
        return "$hex@$maxPx"
    }

    private fun calculateInSampleSize(
        width: Int,
        height: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
