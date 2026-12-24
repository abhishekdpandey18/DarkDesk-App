package com.example.security

import java.util.Arrays

/**
 * Deterministic zeroization helpers for sensitive pairing tokens, PINs, and key material.
 * Ensures secret byte/char buffers are overwritten immediately after use rather than waiting for GC.
 */
object SecretBuffer {

    /**
     * Executes [block] with [bytes] and wipes every byte to `0` in a `finally` block.
     */
    inline fun <R> useBytes(bytes: ByteArray, block: (ByteArray) -> R): R = try {
        block(bytes)
    } finally {
        wipe(bytes)
    }

    /**
     * Executes [block] with [chars] and wipes every character to `'\u0000'` in a `finally` block.
     */
    inline fun <R> useChars(chars: CharArray, block: (CharArray) -> R): R = try {
        block(chars)
    } finally {
        wipe(chars)
    }

    /**
     * Overwrites [bytes] with zeros.
     */
    fun wipe(bytes: ByteArray?) {
        if (bytes != null && bytes.isNotEmpty()) {
            Arrays.fill(bytes, 0.toByte())
        }
    }

    /**
     * Overwrites [chars] with null characters.
     */
    fun wipe(chars: CharArray?) {
        if (chars != null && chars.isNotEmpty()) {
            Arrays.fill(chars, '\u0000')
        }
    }
}
