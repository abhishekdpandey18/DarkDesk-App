package com.example.core.transport

import com.example.core.error.DarkDeskError
import com.example.core.error.DarkDeskResult
import com.example.core.protocol.PayloadTransferInfo
import com.example.core.security.ProtocolV25Handshake
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Out-of-band resumable payload streamer keeping Port 5901 control frames instantaneous.
 *
 * Guarantees:
 * - Bounded 64 KB buffer (zero OOM on multi-GB files or `.darkdesk` bundles).
 * - Constant-time bearer token check before accepting bytes.
 * - Canonical root-directory path-traversal jail.
 * - Streaming SHA-256 verification after resume/completion.
 */
object PayloadStreamer {

    const val BUFFER_SIZE_BYTES = 64 * 1024

    /**
     * Resolves [relativePath] safely inside [rootDir], throwing/returning [DarkDeskError.Bundle]
     * on any `..`, absolute path, or symlink escape attempt.
     */
    fun resolveInsideJail(rootDir: File, relativePath: String): DarkDeskResult<File> {
        val cleaned = relativePath.trim()
        if (cleaned.isEmpty() || cleaned.startsWith("/") || cleaned.startsWith("\\")) {
            return DarkDeskResult.Err(
                DarkDeskError.Bundle(
                    userLabel = "Unsafe Path",
                    detail = "Absolute or empty payload path rejected",
                    pathViolation = true,
                    recoverable = false
                )
            )
        }
        val canonicalRoot = rootDir.canonicalFile
        val candidate = File(canonicalRoot, cleaned).canonicalFile
        val rootPrefix = canonicalRoot.path + File.separator
        if (candidate.path != canonicalRoot.path && !candidate.path.startsWith(rootPrefix)) {
            return DarkDeskResult.Err(
                DarkDeskError.Bundle(
                    userLabel = "Unsafe Path",
                    detail = "Payload path escapes destination directory",
                    pathViolation = true,
                    recoverable = false
                )
            )
        }
        return DarkDeskResult.Ok(candidate)
    }

    /**
     * Streams payload bytes into [destinationFile] inside [rootDir], supporting resume offsets,
     * constant-time token verification, and full-file SHA-256 integrity checking.
     */
    fun receiveStream(
        rootDir: File,
        relativePath: String,
        transferInfo: PayloadTransferInfo,
        presentedToken: String,
        input: InputStream
    ): DarkDeskResult<File> {
        if (!ProtocolV25Handshake.constantTimeEquals(presentedToken, transferInfo.token)) {
            return DarkDeskResult.Err(
                DarkDeskError.Security(
                    userLabel = "Token Denied",
                    detail = "Out-of-band payload token mismatch",
                    recoverable = false
                )
            )
        }
        val resolved = resolveInsideJail(rootDir, relativePath)
        val targetFile = resolved.getOrNull() ?: return DarkDeskResult.Err(
            resolved.errorOrNull() ?: DarkDeskError.Bundle(detail = "Invalid target path")
        )
        targetFile.parentFile?.mkdirs()

        return DarkDeskResult.catching {
            val offset = transferInfo.resumeOffset.coerceAtLeast(0L)
            RandomAccessFile(targetFile, "rw").use { raf ->
                if (offset == 0L) {
                    raf.setLength(0L)
                } else {
                    val safeOffset = offset.coerceAtMost(raf.length())
                    raf.seek(safeOffset)
                }
                val buffer = ByteArray(BUFFER_SIZE_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    raf.write(buffer, 0, read)
                }
            }

            val actualSha = sha256FileHex(targetFile)
            if (!ProtocolV25Handshake.constantTimeEquals(actualSha, transferInfo.sha256.lowercase())) {
                throw SecurityException("Payload SHA-256 integrity check failed")
            }
            targetFile
        }
    }

    fun sha256FileHex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE_BYTES)
        file.inputStream().use { fis ->
            while (true) {
                val read = fis.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
