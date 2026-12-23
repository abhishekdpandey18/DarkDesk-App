package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class VaultFileEntry(
    val name: String,
    val sizeBytes: Long,
    val modifiedMs: Long
)

/**
 * Hardware-backed AES-256-GCM encrypted local vault using AndroidKeyStore.
 * Files are stored encrypted inside app-private storage (`filesDir/vault`).
 */
class EncryptedVaultManager(private val context: Context) {

    private val vaultDir: File
        get() = File(context.filesDir, "vault").apply { if (!exists()) mkdirs() }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun storeEncrypted(displayName: String, plainBytes: ByteArray): VaultFileEntry {
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "secret_${System.currentTimeMillis()}" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plainBytes)
        val outFile = File(vaultDir, "$safeName.vault")
        outFile.outputStream().use { out ->
            out.write(iv.size)
            out.write(iv)
            out.write(ciphertext)
        }
        return VaultFileEntry(safeName, outFile.length(), outFile.lastModified())
    }

    fun readDecrypted(displayName: String): ByteArray? {
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(vaultDir, "$safeName.vault")
        if (!file.exists()) return null
        return runCatching {
            val all = file.readBytes()
            if (all.size < 14) return null
            val ivLen = all[0].toInt() and 0xFF
            val iv = all.copyOfRange(1, 1 + ivLen)
            val body = all.copyOfRange(1 + ivLen, all.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            cipher.doFinal(body)
        }.getOrNull()
    }

    fun listEntries(): List<VaultFileEntry> =
        vaultDir.listFiles { f -> f.isFile && f.name.endsWith(".vault") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { VaultFileEntry(it.name.removeSuffix(".vault"), it.length(), it.lastModified()) }
            ?: emptyList()

    fun deleteEntry(displayName: String): Boolean {
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(vaultDir, "$safeName.vault").delete()
    }

    fun wipeAll(): Int {
        val files = vaultDir.listFiles() ?: return 0
        var deleted = 0
        files.forEach { if (it.delete()) deleted++ }
        return deleted
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "darkdesk_vault_aes256_v17"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
