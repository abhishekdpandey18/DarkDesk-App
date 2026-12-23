package com.example

import android.Manifest
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToLog
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import com.example.network.SystemStatsPayload
import com.example.network.TlsManager
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

/**
 * Live instrumentation stress test running on a real Android API 36 device/emulator.
 * Exercises MainActivity, real CameraX + ML Kit QrPairingDialog mounting/disposal,
 * DarkDeskConnectionService foreground service, TLS & plaintext sockets,
 * PairingVerifyDialog, DisplayCanvasScreen (SurfaceView + MediaCodecVideoDecoder),
 * and disconnect/back transitions across 10 consecutive cycles.
 */
@OptIn(ExperimentalTestApi::class)
@LargeTest
@RunWith(AndroidJUnit4::class)
class QrLiveEmulatorStabilityTest {

    private val grantPermissionsRule = object : ExternalResource() {
        override fun before() {
            val inst = InstrumentationRegistry.getInstrumentation()
            val pkg = inst.targetContext.packageName
            val uiAuto = inst.uiAutomation
            runCatching { uiAuto.grantRuntimePermission(pkg, Manifest.permission.CAMERA) }
            if (Build.VERSION.SDK_INT >= 33) {
                runCatching { uiAuto.grantRuntimePermission(pkg, Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }

    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(grantPermissionsRule).around(composeRule)

    private class FakeDarkDeskServer(
        private val useTls: Boolean,
        private val round: Int
    ) {
        private val stop = AtomicBoolean(false)
        private val ctrlSrv: ServerSocket = if (useTls) {
            TlsManager.ensureIdentity()
            checkNotNull(TlsManager.createServerSocket(0)) {
                "TlsManager.createServerSocket(0) returned null"
            }
        } else {
            ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        }
        private val videoSrv = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))

        val ctrlPort: Int get() = ctrlSrv.localPort
        val videoPort: Int get() = videoSrv.localPort
        val closedAudioPort: Int = videoSrv.localPort + 100
        val certSha256: String by lazy {
            if (!useTls) "" else probeServerFingerprint(ctrlPort)
        }

        private val ctrlThread = thread(isDaemon = true, name = "FakeCtrl-$round") {
            runCatching { ctrlSrv.soTimeout = 500 }
            while (!stop.get()) {
                val sock = runCatching { ctrlSrv.accept() }.getOrNull() ?: continue
                thread(isDaemon = true, name = "FakeCtrlClient-$round") {
                    runCatching {
                        sock.use { s ->
                            s.soTimeout = 10_000
                            val input = DataInputStream(BufferedInputStream(s.getInputStream()))
                            val out = s.getOutputStream()
                            while (!stop.get()) {
                                val pkt = runCatching { DarkDeskProtocol.readControlPacket(input) }.getOrNull() ?: break
                                when (pkt) {
                                    is ControlPacket.Handshake -> {
                                        val resp = DarkDeskProtocol.buildHandshakeResponseJson(
                                            hostVersion = "2.0",
                                            protocolVersion = "1.9",
                                            sha256Pin = certSha256,
                                            deviceName = "EmuHost-$round",
                                            tlsEnabled = useTls
                                        )
                                        out.write(DarkDeskProtocol.encodeControlPacket(ControlPacket.Handshake(resp)))
                                        out.write(
                                            DarkDeskProtocol.encodeControlPacket(
                                                ControlPacket.SystemStats(
                                                    SystemStatsPayload(cpu = 18.0f, ramUsed = 3.2f, ramTotal = 16.0f)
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
                    }
                }
            }
        }

        private val videoThread = thread(isDaemon = true, name = "FakeVideo-$round") {
            runCatching { videoSrv.soTimeout = 500 }
            // Valid minimal H.264 Baseline SPS + PPS Annex-B NALs
            val sps = byteArrayOf(
                0x00, 0x00, 0x00, 0x01,
                0x67, 0x42, 0xC0.toByte(), 0x1F, 0xDA.toByte(), 0x01, 0xE0.toByte(),
                0x08, 0x9F.toByte(), 0x96.toByte(), 0x10, 0x00, 0x00, 0x03, 0x00,
                0x10, 0x00, 0x00, 0x03, 0x03, 0xC8.toByte(), 0xF1.toByte(), 0x83.toByte(),
                0x19, 0x60
            )
            val pps = byteArrayOf(
                0x00, 0x00, 0x00, 0x01,
                0x68, 0xCE.toByte(), 0x38, 0x80.toByte()
            )
            while (!stop.get()) {
                val sock = runCatching { videoSrv.accept() }.getOrNull() ?: continue
                thread(isDaemon = true, name = "FakeVideoClient-$round") {
                    runCatching {
                        sock.use { s ->
                            val out = s.getOutputStream()
                            DarkDeskProtocol.writeVideoFrame(out, sps)
                            DarkDeskProtocol.writeVideoFrame(out, pps)
                            while (!stop.get()) {
                                SystemClock.sleep(50)
                            }
                        }
                    }
                }
            }
        }

        fun close() {
            stop.set(true)
            runCatching { ctrlSrv.close() }
            runCatching { videoSrv.close() }
            ctrlThread.join(1_000)
            videoThread.join(1_000)
        }

        private fun probeServerFingerprint(port: Int): String {
            val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            })
            val ctx = SSLContext.getInstance("TLS")
            ctx.init(null, trustAll, null)
            return (ctx.socketFactory.createSocket("127.0.0.1", port) as SSLSocket).use { s ->
                s.soTimeout = 3_000
                s.startHandshake()
                val cert = s.session.peerCertificates.first() as X509Certificate
                TlsManager.sha256Hex(cert.encoded)
            }
        }
    }

    @Test
    fun qrScanToConnectAndDisconnect_tenCyclesNoFreezeOrCrash() {
        composeRule.waitForIdle()
        // Wait briefly for initial settings / optional USB auto-connect on emulator to settle
        SystemClock.sleep(1_200L)

        // Ensure we start from ConnectScreen even if USB auto-connect or OnboardingWizard opened
        val readyDeadline = SystemClock.uptimeMillis() + 15_000L
        while (SystemClock.uptimeMillis() < readyDeadline) {
            composeRule.waitForIdle()
            val hasOnboarding = composeRule.onAllNodesWithTag("onboarding_skip_button").fetchSemanticsNodes().isNotEmpty()
            val hasPairing = composeRule.onAllNodesWithTag("pairing_reject_button").fetchSemanticsNodes().isNotEmpty()
            val hasScanQr = composeRule.onAllNodesWithTag("scan_host_qr_button").fetchSemanticsNodes().isNotEmpty()
            when {
                hasPairing -> {
                    Log.i("QrStressTest", "STARTUP clicking pairing_reject_button")
                    composeRule.onNodeWithTag("pairing_reject_button").performClick()
                }
                hasOnboarding -> {
                    Log.i("QrStressTest", "STARTUP clicking onboarding_skip_button")
                    runCatching { composeRule.onNodeWithTag("onboarding_skip_button").performScrollTo() }
                    composeRule.onNodeWithTag("onboarding_skip_button").performClick()
                }
                composeRule.onAllNodesWithText("Back").fetchSemanticsNodes().isNotEmpty() -> {
                    Log.i("QrStressTest", "STARTUP clicking Back")
                    composeRule.onNodeWithText("Back").performClick()
                }
                composeRule.onAllNodesWithText("Disconnect").fetchSemanticsNodes().isNotEmpty() -> {
                    Log.i("QrStressTest", "STARTUP scrolling & clicking Disconnect")
                    runCatching { composeRule.onNodeWithText("Disconnect").performScrollTo() }
                    composeRule.onNodeWithText("Disconnect").performClick()
                }
                composeRule.onAllNodesWithTag("edge_dock_handle").fetchSemanticsNodes().isNotEmpty() -> {
                    Log.i("QrStressTest", "STARTUP clicking edge_dock_handle")
                    composeRule.onNodeWithTag("edge_dock_handle").performClick()
                }
                hasScanQr -> {
                    Log.i("QrStressTest", "STARTUP found scan_host_qr_button cleanly")
                    break
                }
                else -> SystemClock.sleep(150L)
            }
        }
        if (composeRule.onAllNodesWithTag("scan_host_qr_button").fetchSemanticsNodes().isEmpty()) {
            composeRule.onRoot(useUnmergedTree = true).printToLog("QrStressTree")
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("scan_host_qr_button").fetchSemanticsNodes().isNotEmpty()
        }

        for (round in 1..10) {
            Log.i("QrStressTest", "ROUND $round START")
            val isUnreachableRound = (round == 9)
            val useTls = !isUnreachableRound && (round % 3 != 0)
            val server = if (!isUnreachableRound) FakeDarkDeskServer(useTls = useTls, round = round) else null

            try {
                // 1. Open QR scanner dialog (mounts real CameraX + ML Kit PreviewView)
                runCatching { composeRule.onNodeWithTag("scan_host_qr_button").performScrollTo() }
                composeRule.onNodeWithTag("scan_host_qr_button").performClick()
                composeRule.waitUntil(timeoutMillis = 8_000) {
                    composeRule.onAllNodesWithTag("qr_mode_paste_btn").fetchSemanticsNodes().isNotEmpty()
                }

                // Allow real CameraX + ML Kit preview/analyzer frames to run before transition
                SystemClock.sleep(if (round <= 2) 900L else 500L)

                // 2. Build QR JSON matching real host variants
                val qrJson = if (isUnreachableRound) {
                    val deadPort = ServerSocket(0).use { it.localPort }
                    """{"ip":"127.0.0.1","video_port":$deadPort,"ctrl_port":${deadPort + 1},"audio_port":${deadPort + 2},"pin":"1234","host_name":"DeadHost-$round","version":"2.0","tls":false}"""
                } else {
                    checkNotNull(server)
                    when {
                        !useTls -> {
                            """{"ip":"127.0.0.1","video_port":${server.videoPort},"ctrl_port":${server.ctrlPort},"audio_port":${server.closedAudioPort},"pin":"4821","host_name":"PlainHost-$round","version":"1.5","tls":false}"""
                        }
                        round == 2 || round == 5 || round == 8 -> {
                            // Unpinned TLS (or previously trusted) with tls_sha256 field omitted -> exercises PairingVerifyDialog
                            """{"ip":"127.0.0.1","video_port":${server.videoPort},"ctrl_port":${server.ctrlPort},"audio_port":${server.closedAudioPort},"pin":"4821","host_name":"TofuHost-$round","version":"2.0","tls":true}"""
                        }
                        round % 2 == 1 -> {
                            // linux_host/darkdesk_host.py sha256_pin format
                            """{"ip":"127.0.0.1","video_port":${server.videoPort},"ctrl_port":${server.ctrlPort},"audio_port":${server.closedAudioPort},"pin":"4821","host_name":"TlsPinHost-$round","version":"2.0","tls":true,"sha256_pin":"${server.certSha256}"}"""
                        }
                        else -> {
                            // perf-host tls_sha256 colon format
                            val colonFp = server.certSha256.chunked(2).joinToString(":")
                            """{"ip":"127.0.0.1","video_port":${server.videoPort},"ctrl_port":${server.ctrlPort},"audio_port":${server.closedAudioPort},"pin":"4821","host_name":"PerfHost-$round","version":"2.0","tls":true,"tls_sha256":"$colonFp"}"""
                        }
                    }
                }

                // 3. Switch to Paste tab and submit QR payload (triggers CameraX unbind + DisplayCanvas mount)
                Log.i("QrStressTest", "ROUND $round switching to paste and connecting")
                composeRule.onNodeWithTag("qr_mode_paste_btn").performClick()
                composeRule.onNodeWithTag("qr_paste_input").performTextInput(qrJson)
                composeRule.onNodeWithTag("qr_paste_connect_btn").performClick()

                if (isUnreachableRound) {
                    composeRule.waitUntilExactlyOneExists(
                        hasText("Connection Failed"),
                        timeoutMillis = 12_000
                    )
                    composeRule.onNodeWithText("Back").performClick()
                } else {
                    // 4. Handle TOFU PairingVerifyDialog if host wasn't already trusted
                    composeRule.waitUntil(timeoutMillis = 15_000) {
                        val verifyVisible = composeRule
                            .onAllNodesWithTag("pairing_accept_button")
                            .fetchSemanticsNodes()
                            .isNotEmpty()
                        val canvasVisible = composeRule
                            .onAllNodesWithTag("draggable_telemetry_pill")
                            .fetchSemanticsNodes()
                            .isNotEmpty()
                        verifyVisible || canvasVisible
                    }

                    if (composeRule.onAllNodesWithTag("pairing_accept_button").fetchSemanticsNodes().isNotEmpty()) {
                        composeRule.onNodeWithTag("pairing_accept_button").performClick()
                    }

                    composeRule.waitUntilExactlyOneExists(
                        hasTestTag("draggable_telemetry_pill"),
                        timeoutMillis = 15_000
                    )
                    composeRule.onNodeWithTag("draggable_telemetry_pill").assertIsDisplayed()
                    Log.i("QrStressTest", "ROUND $round telemetry pill displayed")

                    // Verify UI responsiveness briefly while connected on DisplayCanvasScreen
                    SystemClock.sleep(300L)

                    // 5. Open edge dock and tap Disconnect
                    composeRule.onNodeWithTag("edge_dock_handle").performClick()
                    Log.i("QrStressTest", "ROUND $round clicked edge_dock_handle")
                    composeRule.waitUntilExactlyOneExists(
                        hasText("Disconnect"),
                        timeoutMillis = 5_000
                    )
                    runCatching { composeRule.onNodeWithText("Disconnect").performScrollTo() }
                    composeRule.onNodeWithText("Disconnect").performClick()
                    Log.i("QrStressTest", "ROUND $round clicked Disconnect")
                }

                // 6. Confirm clean return to ConnectScreen ready for next QR cycle
                composeRule.waitUntil(timeoutMillis = 10_000) {
                    composeRule.onAllNodesWithTag("scan_host_qr_button").fetchSemanticsNodes().isNotEmpty()
                }
                Log.i("QrStressTest", "ROUND $round DONE")
                assertTrue(
                    "Expected scan_host_qr_button back on screen after round $round",
                    composeRule.onAllNodesWithTag("scan_host_qr_button").fetchSemanticsNodes().isNotEmpty()
                )
            } finally {
                server?.close()
            }
        }
    }
}
