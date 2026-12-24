package com.example

import com.example.core.error.DarkDeskError
import com.example.core.protocol.PayloadTransferInfo
import com.example.core.transport.PayloadStreamer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory

/**
 * Verifies out-of-band `PayloadStreamer` token checks, streaming SHA-256 verification,
 * resumable byte offsets, and canonical path-traversal jailing.
 */
class PayloadStreamerTest {

    @Test
    fun streamsResumesAndVerifiesSha256() {
        val rootDir = createTempDirectory("dd_payload_test").toFile()
        try {
            val fullPayload = "DarkDesk-v2.5-out-of-band-resumable-payload".toByteArray(Charsets.UTF_8)
            val fullSha = sha256Hex(fullPayload)
            val prefix = fullPayload.copyOfRange(0, 12)
            val remainder = fullPayload.copyOfRange(12, fullPayload.size)

            val partialFile = File(rootDir, "bundles/export.darkdesk")
            partialFile.parentFile?.mkdirs()
            partialFile.writeBytes(prefix)

            val info = PayloadTransferInfo(
                port = 5912,
                token = "tok_resume_ok",
                sha256 = fullSha,
                resumeOffset = prefix.size.toLong()
            )
            val result = PayloadStreamer.receiveStream(
                rootDir = rootDir,
                relativePath = "bundles/export.darkdesk",
                transferInfo = info,
                presentedToken = "tok_resume_ok",
                input = ByteArrayInputStream(remainder)
            )
            assertTrue(result.isOk)
            assertEquals(String(fullPayload, Charsets.UTF_8), result.getOrNull()?.readText(Charsets.UTF_8))
        } finally {
            rootDir.deleteRecursively()
        }
    }

    @Test
    fun rejectsBadTokenShaMismatchAndPathTraversal() {
        val rootDir = createTempDirectory("dd_payload_sec").toFile()
        try {
            val bytes = "hello".toByteArray(Charsets.UTF_8)
            val goodSha = sha256Hex(bytes)
            val info = PayloadTransferInfo(port = 5912, token = "expected_tok", sha256 = goodSha)

            val badToken = PayloadStreamer.receiveStream(
                rootDir = rootDir,
                relativePath = "safe.bin",
                transferInfo = info,
                presentedToken = "wrong_tok",
                input = ByteArrayInputStream(bytes)
            )
            assertTrue(badToken.errorOrNull() is DarkDeskError.Security)

            val traversal = PayloadStreamer.resolveInsideJail(rootDir, "../escape.sh")
            assertTrue((traversal.errorOrNull() as DarkDeskError.Bundle).pathViolation)

            val absPath = PayloadStreamer.resolveInsideJail(rootDir, "/etc/passwd")
            assertTrue((absPath.errorOrNull() as DarkDeskError.Bundle).pathViolation)

            val badShaInfo = info.copy(sha256 = "0".repeat(64))
            val badSha = PayloadStreamer.receiveStream(
                rootDir = rootDir,
                relativePath = "safe.bin",
                transferInfo = badShaInfo,
                presentedToken = "expected_tok",
                input = ByteArrayInputStream(bytes)
            )
            assertTrue(badSha.isErr)
        } finally {
            rootDir.deleteRecursively()
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
