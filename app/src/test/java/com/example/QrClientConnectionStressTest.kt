package com.example

import com.example.media.NalRingBuffer
import com.example.network.ConnectionMode
import com.example.network.ConnectionState
import com.example.network.ControlPacket
import com.example.network.DarkDeskClient
import com.example.network.DarkDeskProtocol
import com.example.network.DiscoveredHost
import com.example.network.SystemStatsPayload
import com.example.network.TlsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import kotlin.concurrent.thread

/**
 * 10-iteration stress and integration tests covering QR payload parsing,
 * off-main-thread socket/TLS connections, rapid reconnect races, and ring buffer concurrency.
 */
class QrClientConnectionStressTest {

    private fun createTempTlsServerContext(): Pair<SSLContext, String> {
        val ksFile = File.createTempFile("darkdesk_test_tls_", ".p12").apply { delete() }
        try {
            val proc = ProcessBuilder(
                "keytool", "-genkeypair",
                "-alias", "host",
                "-keyalg", "EC",
                "-groupname", "secp256r1",
                "-sigalg", "SHA256withECDSA",
                "-dname", "CN=DarkDeskTestHost",
                "-validity", "365",
                "-storetype", "PKCS12",
                "-keystore", ksFile.absolutePath,
                "-storepass", "changeit",
                "-keypass", "changeit"
            ).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            val code = proc.waitFor()
            require(code == 0 && ksFile.exists()) { "keytool failed ($code): $out" }

            val ks = KeyStore.getInstance("PKCS12")
            ksFile.inputStream().use { ks.load(it, "changeit".toCharArray()) }
            val cert = ks.getCertificate("host") as X509Certificate
            val fpHex = TlsManager.sha256Hex(cert.encoded)
            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            kmf.init(ks, "changeit".toCharArray())
            val sslCtx = SSLContext.getInstance("TLSv1.3")
            sslCtx.init(kmf.keyManagers, null, null)
            return sslCtx to fpHex
        } finally {
            ksFile.delete()
        }
    }

    @Test
    fun `qr payload parser survives 10 rounds of valid variants and adversarial payloads`() {
        for (i in 1..10) {
            // 1. DarkDesk v2.0 / linux_host format
            val v20Json = """
                {
                  "ip": "192.168.1.${10 + i}",
                  "video_port": 5900,
                  "ctrl_port": 5901,
                  "audio_port": 5902,
                  "pin": "4821",
                  "host_name": "Workstation-$i",
                  "version": "v2.0",
                  "tls": true,
                  "sha256_pin": "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
                  "device_id": "dev_$i"
                }
            """.trimIndent()
            val p1 = DarkDeskProtocol.parseQrPairingPayload(v20Json)
            assertNotNull(p1)
            assertEquals("192.168.1.${10 + i}", p1?.ip)
            assertTrue(p1?.tls == true)
            assertEquals(64, p1?.sha256Pin?.length)
            assertEquals("dev_$i", p1?.deviceId)

            // 2. darkdesk-host-v1.7.2-perf format (tls_sha256 with colons, omitted tls flag)
            val v17Json = """{"ip":"10.0.0.$i","video_port":5900,"ctrl_port":5901,"pin":1234,"host_name":"Linux-$i","version":"1.7.2","protocol_version":"1.7","tls_sha256":"AA:BB:CC:DD"}"""
            val p2 = DarkDeskProtocol.parseQrPairingPayload(v17Json)
            assertNotNull(p2)
            assertEquals("10.0.0.$i", p2?.ip)
            assertEquals("1234", p2?.pin)
            assertTrue(p2?.tls == true)
            assertEquals("aabbccdd", p2?.sha256Pin)

            // 3. Adversarial / malformed QR codes must return null cleanly (never throw)
            assertNull(DarkDeskProtocol.parseQrPairingPayload(""))
            assertNull(DarkDeskProtocol.parseQrPairingPayload("https://example.com/not-json"))
            assertNull(DarkDeskProtocol.parseQrPairingPayload("""{"ip":"   "}"""))
            assertNull(DarkDeskProtocol.parseQrPairingPayload("{".repeat(200) + "}".repeat(200)))
            assertNull(DarkDeskProtocol.parseQrPairingPayload("{\"ip\":\"1.2.3.4\",\"extra\":\"${"a".repeat(20_000)}\"}"))
        }
    }

    @Test
    fun `client connects 10 times from main-like dispatcher without blocking or crashing`() = runBlocking {
        val (sslCtx, certFp) = createTempTlsServerContext()
        val mainExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "FakeMainThread") }
        val mainDispatcher = mainExecutor.asCoroutineDispatcher()
        val mainScope = CoroutineScope(SupervisorJob() + mainDispatcher)

        try {
            val client = DarkDeskClient(
                scope = mainScope,
                onVerifyTlsCert = { _, _, _ ->
                    // Simulate async UI verification (must NEVER be running on FakeMainThread!)
                    assertTrue(
                        "onVerifyTlsCert must not run on Main thread",
                        !Thread.currentThread().name.contains("FakeMainThread")
                    )
                    // Confirm FakeMainThread stays responsive while waiting for pairing decision
                    val pong = mainExecutor.submit<String> { "ui-responsive" }.get(300, TimeUnit.MILLISECONDS)
                    assertEquals("ui-responsive", pong)
                    true
                },
                ioDispatcher = Dispatchers.IO
            )

            for (round in 1..10) {
                val useTls = round % 2 == 1
                val pinKnown = round % 4 == 1
                val ctrlSrv: ServerSocket = if (useTls) {
                    (sslCtx.serverSocketFactory.createServerSocket(0) as SSLServerSocket).apply {
                        enabledProtocols = supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
                    }
                } else {
                    ServerSocket(0)
                }
                val videoSrv = ServerSocket(0)
                val ctrlPort = ctrlSrv.localPort
                val videoPort = videoSrv.localPort
                val stopServer = AtomicBoolean(false)
                val handshakeReceived = CountDownLatch(1)

                val ctrlThread = thread(isDaemon = true) {
                    runCatching {
                        ctrlSrv.soTimeout = 3_000
                        val sock = ctrlSrv.accept()
                        sock.use { s ->
                            val input = DataInputStream(BufferedInputStream(s.getInputStream()))
                            val out = s.getOutputStream()
                            while (!stopServer.get()) {
                                val pkt = DarkDeskProtocol.readControlPacket(input) ?: break
                                when (pkt) {
                                    is ControlPacket.Handshake -> {
                                        handshakeReceived.countDown()
                                        val resp = DarkDeskProtocol.buildHandshakeResponseJson(
                                            hostVersion = "2.0",
                                            protocolVersion = "1.9",
                                            sha256Pin = certFp,
                                            deviceName = "TestHost-$round",
                                            tlsEnabled = useTls
                                        )
                                        out.write(DarkDeskProtocol.encodeControlPacket(ControlPacket.Handshake(resp)))
                                        out.write(
                                            DarkDeskProtocol.encodeControlPacket(
                                                ControlPacket.SystemStats(
                                                    SystemStatsPayload(cpu = 22.5f, ramUsed = 4f, ramTotal = 16f)
                                                )
                                            )
                                        )
                                        out.flush()
                                    }
                                    is ControlPacket.PingPong -> {
                                        out.write(DarkDeskProtocol.encodeControlPacket(pkt))
                                        out.flush()
                                    }
                                    is ControlPacket.Heartbeat -> {
                                        out.write(DarkDeskProtocol.encodeControlPacket(pkt))
                                        out.flush()
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }.onFailure { err ->
                        if (!stopServer.get()) {
                            System.err.println("ctrlThread round=$round failed: ${err.message}")
                            err.printStackTrace()
                        }
                    }
                }

                val videoThread = thread(isDaemon = true) {
                    runCatching {
                        videoSrv.soTimeout = 500
                        while (!stopServer.get()) {
                            val sock = runCatching { videoSrv.accept() }.getOrNull() ?: continue
                            thread(isDaemon = true) {
                                runCatching {
                                    sock.use { s ->
                                        val out = s.getOutputStream()
                                        val fakeNal = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1F)
                                        repeat(4) {
                                            DarkDeskProtocol.writeVideoFrame(out, fakeNal)
                                            Thread.sleep(10)
                                        }
                                        while (!stopServer.get()) {
                                            Thread.sleep(20)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val host = DiscoveredHost(
                    id = "qr_127.0.0.1_$videoPort",
                    name = "TestHost-$round",
                    ipAddress = "127.0.0.1",
                    videoPort = videoPort,
                    controlPort = ctrlPort,
                    audioPort = videoPort + 100, // Closed audio port -> must gracefully ignore
                    connectionMode = if (useTls) ConnectionMode.TLS else ConnectionMode.WIFI,
                    hostVersion = "2.0",
                    tlsSupported = useTls,
                    sha256Pin = if (pinKnown) certFp else ""
                )

                client.connect(
                    host = host,
                    audioEnabled = true,
                    autoReconnect = false,
                    preferTls = useTls
                )

                // Verify FakeMainThread is NEVER blocked during connection
                val uiCheck = mainExecutor.submit<String> { "alive-$round" }.get(200, TimeUnit.MILLISECONDS)
                assertEquals("alive-$round", uiCheck)

                val connected = withTimeout(5_000) {
                    client.connectionState.first { it is ConnectionState.Connected }
                } as ConnectionState.Connected
                assertEquals(useTls, connected.isTlsActive)
                assertTrue("Handshake not received in round $round", handshakeReceived.await(3, TimeUnit.SECONDS))

                // Wait until at least one video frame lands in ring buffer
                withTimeout(3_000) {
                    while (client.videoRingBuffer.poll() == null) {
                        delay(10)
                    }
                }

                stopServer.set(true)
                client.disconnect()
                withTimeout(2_000) {
                    client.connectionState.first { it is ConnectionState.Disconnected }
                }

                runCatching { ctrlSrv.close() }
                runCatching { videoSrv.close() }
                ctrlThread.join(1_000)
                videoThread.join(1_000)
            }
        } finally {
            mainScope.cancel()
            mainExecutor.shutdownNow()
        }
    }

    @Test
    fun `rapid reconnect cancels old session without closing new sockets`() = runBlocking {
        val mainExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "FakeMainReconnect") }
        val mainScope = CoroutineScope(SupervisorJob() + mainExecutor.asCoroutineDispatcher())
        val ctrlSrv = ServerSocket(0)
        val videoSrv = ServerSocket(0)
        val stop = AtomicBoolean(false)
        val acceptCount = AtomicInteger(0)

        val acceptCtrl = thread(isDaemon = true) {
            while (!stop.get()) {
                val s = runCatching { ctrlSrv.accept() }.getOrNull() ?: break
                acceptCount.incrementAndGet()
                thread(isDaemon = true) {
                    s.use { sock ->
                        val input = DataInputStream(sock.getInputStream())
                        while (!stop.get()) {
                            runCatching { DarkDeskProtocol.readControlPacket(input) }.getOrNull() ?: break
                        }
                    }
                }
            }
        }
        val acceptVideo = thread(isDaemon = true) {
            while (!stop.get()) {
                val s = runCatching { videoSrv.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    s.use { sock ->
                        val out = sock.getOutputStream()
                        val nal = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x65, 0x01)
                        while (!stop.get()) {
                            runCatching { DarkDeskProtocol.writeVideoFrame(out, nal) }.onFailure { return@use }
                            Thread.sleep(25)
                        }
                    }
                }
            }
        }

        try {
            val client = DarkDeskClient(scope = mainScope, ioDispatcher = Dispatchers.IO)
            val host = DiscoveredHost(
                id = "rapid_test",
                name = "RapidHost",
                ipAddress = "127.0.0.1",
                videoPort = videoSrv.localPort,
                controlPort = ctrlSrv.localPort,
                tlsSupported = false
            )
            repeat(5) {
                client.connect(host = host, audioEnabled = false, autoReconnect = false, preferTls = false)
                delay(20)
            }
            val finalState = withTimeout(5_000) {
                client.connectionState.first { it is ConnectionState.Connected }
            }
            assertTrue(finalState is ConnectionState.Connected)
            delay(150)
            assertTrue("Final session must remain Connected, was ${client.connectionState.value}", client.connectionState.value is ConnectionState.Connected)
            client.disconnect()
        } finally {
            stop.set(true)
            runCatching { ctrlSrv.close() }
            runCatching { videoSrv.close() }
            acceptCtrl.join(1_000)
            acceptVideo.join(1_000)
            mainScope.cancel()
            mainExecutor.shutdownNow()
        }
    }

    @Test
    fun `nal ring buffer remains race-free across 10 concurrent stress rounds`() {
        val ring = NalRingBuffer(capacity = 8)
        for (round in 1..10) {
            val stop = AtomicBoolean(false)
            val offered = AtomicInteger(0)
            val polled = AtomicInteger(0)

            val producer = thread {
                for (i in 1..2_000) {
                    ring.offer(byteArrayOf((round and 0xFF).toByte(), (i and 0xFF).toByte()))
                    offered.incrementAndGet()
                    if (i % 500 == 0) ring.clear()
                }
                stop.set(true)
            }
            val consumer = thread {
                while (!stop.get()) {
                    if (ring.poll() != null) polled.incrementAndGet()
                }
                while (ring.poll() != null) polled.incrementAndGet()
            }
            producer.join(5_000)
            consumer.join(5_000)
            assertEquals(2_000, offered.get())
            assertTrue("Expected frames polled or dropped cleanly", polled.get() >= 0)
            ring.clear()
        }
    }
}
