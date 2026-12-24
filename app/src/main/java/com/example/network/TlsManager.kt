package com.example.network

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Log
import java.io.IOException
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

/**
 * Mutual-auth TLS 1.3 / 1.2 helper backed by AndroidKeyStore.
 * Computes 6-digit SHA-256 verification codes for first-time pairing and pins
 * peer fingerprints for trusted hosts.
 */
object TlsManager {
    private const val TAG = "DarkDeskTLS"
    private const val KEY_ALIAS = "darkdesk_client_tls_v16"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val HANDSHAKE_TIMEOUT_MS = 5_000

    data class Identity(
        val privateKey: PrivateKey,
        val chain: Array<X509Certificate>,
        val fingerprintHex: String,
        val verificationCode: String
    )

    @Volatile
    private var cachedIdentity: Identity? = null

    fun ensureIdentity(): Identity? {
        cachedIdentity?.let { return it }
        return synchronized(this) {
            cachedIdentity?.let { return@synchronized it }
            try {
                val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
                if (!ks.containsAlias(KEY_ALIAS)) {
                    generateSelfSignedIdentity()
                }
                var entry = ks.getEntry(KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry
                    ?: run {
                        ks.deleteEntry(KEY_ALIAS)
                        generateSelfSignedIdentity()
                        ks.getEntry(KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry
                    }
                    ?: return@synchronized null
                val supportsDigestNone = runCatching {
                    val kf = KeyFactory.getInstance(entry.privateKey.algorithm, KEYSTORE_PROVIDER)
                    val info = kf.getKeySpec(entry.privateKey, KeyInfo::class.java)
                    KeyProperties.DIGEST_NONE in info.digests
                }.getOrDefault(true)
                if (!supportsDigestNone) {
                    ks.deleteEntry(KEY_ALIAS)
                    generateSelfSignedIdentity()
                    entry = ks.getEntry(KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry
                        ?: return@synchronized null
                }
                val chain = entry.certificateChain.filterIsInstance<X509Certificate>().toTypedArray()
                if (chain.isEmpty()) return@synchronized null
                val fp = sha256Hex(chain[0].encoded)
                Identity(
                    privateKey = entry.privateKey,
                    chain = chain,
                    fingerprintHex = fp,
                    verificationCode = fingerprintToSixDigits(fp)
                ).also { cachedIdentity = it }
            } catch (t: Throwable) {
                safeLogW("AndroidKeyStore identity unavailable: ${t.message}")
                null
            }
        }
    }

    private fun generateSelfSignedIdentity() {
        val now = System.currentTimeMillis()
        val end = now + 10L * 365L * 24L * 60L * 60L * 1000L
        val serial = BigInteger(63, SecureRandom()).abs().add(BigInteger.ONE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
        )
            .setAlgorithmParameterSpec(java.security.spec.ECGenParameterSpec("secp256r1"))
            .setDigests(
                KeyProperties.DIGEST_NONE,
                KeyProperties.DIGEST_SHA256,
                KeyProperties.DIGEST_SHA384
            )
            .setCertificateSubject(X500Principal("CN=DarkDesk-Android"))
            .setCertificateSerialNumber(serial)
            .setCertificateNotBefore(Date(now - 60_000L))
            .setCertificateNotAfter(Date(end))
            .build()
        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE_PROVIDER)
        kpg.initialize(spec)
        kpg.generateKeyPair()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    fun fingerprintToSixDigits(sha256Hex: String): String {
        val cleaned = sha256Hex.lowercase().filter { it in '0'..'9' || it in 'a'..'f' }
        if (cleaned.length < 8) return "000000"
        val value = cleaned.take(8).toLongOrNull(16) ?: 0L
        return String.format("%06d", value % 1_000_000L)
    }

    fun shortDisplayCode(code: String): String {
        val digits = code.filter(Char::isDigit).padStart(6, '0').take(6)
        return "${digits.substring(0, 3)} ${digits.substring(3, 6)}"
    }

    /**
     * Opens a TLS socket with certificate pinning. If the peer certificate does not match
     * [expectedFingerprint] (or is unpinned), [onVerifyUnknownCert] is invoked synchronously
     * on the worker thread so the user can accept/reject the 6-digit SHA-256 pairing code.
     */
    fun connectTlsSocket(
        host: String,
        port: Int,
        expectedFingerprint: String,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        handshakeTimeoutMs: Int = HANDSHAKE_TIMEOUT_MS,
        onVerifyUnknownCert: ((fingerprintHex: String, sixDigitCode: String) -> Boolean)? = null
    ): Pair<SSLSocket, String> {
        val identity = ensureIdentity()
        val capturedPeerFp = arrayOf("")
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull()
                    ?: throw CertificateException("Missing server certificate")
                val fp = sha256Hex(leaf.encoded)
                capturedPeerFp[0] = fp
                val expected = expectedFingerprint.replace(":", "").lowercase().trim()
                if (expected.isNotEmpty() && fp.equals(expected, ignoreCase = true)) {
                    return
                }
                val code = fingerprintToSixDigits(fp)
                val accepted = onVerifyUnknownCert?.invoke(fp, code) ?: false
                if (!accepted) {
                    throw CertificateException("TLS peer certificate rejected (code $code)")
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val sslContext = buildSslContext(identity, arrayOf(trustManager))
        val rawSocket = Socket()
        var sslSocket: SSLSocket? = null
        try {
            rawSocket.tcpNoDelay = true
            rawSocket.connect(InetSocketAddress(host, port), connectTimeoutMs)
            sslSocket = (sslContext.socketFactory.createSocket(rawSocket, host, port, true) as SSLSocket).apply {
                tcpNoDelay = true
                soTimeout = handshakeTimeoutMs
                enableModernProtocols(this)
            }
            sslSocket.startHandshake()
            sslSocket.soTimeout = 0
            return sslSocket to capturedPeerFp[0]
        } catch (e: Exception) {
            runCatching { sslSocket?.close() }
            runCatching { rawSocket.close() }
            throw IOException(e.message ?: "TLS handshake failed", e)
        }
    }

    fun createServerSocket(port: Int): SSLServerSocket? {
        val identity = ensureIdentity() ?: return null
        val trustAllPeers = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val sslContext = buildSslContext(identity, arrayOf(trustAllPeers))
        val server = sslContext.serverSocketFactory.createServerSocket(port) as SSLServerSocket
        server.reuseAddress = true
        server.enabledProtocols = server.supportedProtocols.filter {
            it == "TLSv1.3" || it == "TLSv1.2"
        }.toTypedArray().ifEmpty { server.enabledProtocols }
        return server
    }

    private fun buildSslContext(identity: Identity?, trustManagers: Array<TrustManager>): SSLContext {
        val keyManagers: Array<KeyManager>? = identity?.let { id ->
            arrayOf(object : X509ExtendedKeyManager() {
                override fun getClientAliases(keyType: String?, issuers: Array<out java.security.Principal>?): Array<String> =
                    arrayOf(KEY_ALIAS)

                override fun chooseClientAlias(
                    keyType: Array<out String>?,
                    issuers: Array<out java.security.Principal>?,
                    socket: Socket?
                ): String? {
                    val alg = id.privateKey.algorithm
                    return if (keyType == null || keyType.any {
                            it.equals(alg, ignoreCase = true) ||
                                (it.startsWith("EC", ignoreCase = true) && alg == "EC")
                        }
                    ) {
                        KEY_ALIAS
                    } else {
                        null
                    }
                }

                override fun getServerAliases(keyType: String?, issuers: Array<out java.security.Principal>?): Array<String> =
                    arrayOf(KEY_ALIAS)

                override fun chooseServerAlias(
                    keyType: String?,
                    issuers: Array<out java.security.Principal>?,
                    socket: Socket?
                ): String? {
                    val alg = id.privateKey.algorithm
                    return if (keyType == null ||
                        keyType.equals(alg, ignoreCase = true) ||
                        (keyType.startsWith("EC", ignoreCase = true) && alg == "EC")
                    ) {
                        KEY_ALIAS
                    } else {
                        null
                    }
                }

                override fun getCertificateChain(alias: String?): Array<X509Certificate>? =
                    if (alias == KEY_ALIAS) id.chain else null

                override fun getPrivateKey(alias: String?): PrivateKey? =
                    if (alias == KEY_ALIAS) id.privateKey else null
            })
        }
        val ctx = try {
            SSLContext.getInstance("TLSv1.3")
        } catch (_: Exception) {
            SSLContext.getInstance("TLSv1.2")
        }
        ctx.init(keyManagers, trustManagers, SecureRandom())
        com.darkdesk.transport.TlsSessionResumptionConfig.configureClientSessionContext(ctx)
        return ctx
    }

    private fun enableModernProtocols(socket: SSLSocket) {
        val preferred = socket.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }
        if (preferred.isNotEmpty()) {
            socket.enabledProtocols = preferred.toTypedArray()
        }
    }

    /**
     * Checks if the peer speaks TLS (ClientHello / ServerHello record starts with 0x16 0x03).
     */
    fun isTlsRecordHeader(firstByte: Int, secondByte: Int): Boolean =
        firstByte == 0x16 && secondByte == 0x03

    private fun safeLogW(msg: String) {
        runCatching { Log.w(TAG, msg) }
    }
}
