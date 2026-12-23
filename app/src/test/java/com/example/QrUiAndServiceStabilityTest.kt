package com.example

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.example.network.ConnectionState
import com.example.network.DarkDeskProtocol
import com.example.network.QrPairingPayload
import com.example.services.DarkDeskConnectionService
import com.example.ui.components.QrPairingDialog
import com.example.ui.theme.DarkDeskTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.DataInputStream
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Robolectric lifecycle, manifest, foreground service, ViewModel, and Compose UI verification
 * testing the QR pairing -> connect -> disconnect flow 10 times without freezes or crashes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QrUiAndServiceStabilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `manifest declares foreground service prerequisites for connectedDevice`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val pkgInfo = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(perms.contains(Manifest.permission.FOREGROUND_SERVICE))
        assertTrue(perms.contains(Manifest.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE))
        assertTrue(perms.contains(Manifest.permission.CHANGE_NETWORK_STATE))
        assertTrue(perms.contains(Manifest.permission.CHANGE_WIFI_STATE))
        assertTrue(perms.contains(Manifest.permission.CAMERA))
    }

    @Test
    fun `connection service handles start and stop 10 times without SecurityException`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        for (i in 1..10) {
            val controller = Robolectric.buildService(DarkDeskConnectionService::class.java)
            val service = controller.create().get()
            val startIntent = Intent(app, DarkDeskConnectionService::class.java).apply {
                putExtra("extra_title", "DarkDesk v2.0")
                putExtra("extra_subtitle", "Host-$i · TLS")
            }
            service.onStartCommand(startIntent, 0, i)
            val stopIntent = Intent(app, DarkDeskConnectionService::class.java).apply {
                action = "com.example.darkdesk.STOP_CONNECTION_SERVICE"
            }
            service.onStartCommand(stopIntent, 0, i + 100)
            controller.destroy()
        }
    }

    @Test
    fun `viewmodel connectFromQr succeeds and cleans up across 10 cycles`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = DarkDeskViewModel(app)
        try {
            for (round in 1..10) {
                if (round % 3 == 0) {
                    // Unreachable target must emit ConnectionState.Error cleanly without freezing
                    val unreachablePort = ServerSocket(0).use { it.localPort }
                    val payload = QrPairingPayload(
                        ip = "127.0.0.1",
                        videoPort = unreachablePort,
                        ctrlPort = unreachablePort + 1,
                        audioPort = unreachablePort + 2,
                        pin = "1234",
                        hostName = "OfflineHost-$round",
                        version = "2.0",
                        tls = false
                    )
                    vm.connectFromQr(payload)
                    assertTrue(vm.isCanvasOpen.value)
                    val deadline = System.currentTimeMillis() + 5_000L
                    while (System.currentTimeMillis() < deadline &&
                        vm.connectionState.value !is ConnectionState.Error
                    ) {
                        Shadows.shadowOf(app.mainLooper).idle()
                        Thread.sleep(20)
                    }
                    assertTrue(
                        "Expected Error on unreachable host in round $round, got ${vm.connectionState.value}",
                        vm.connectionState.value is ConnectionState.Error
                    )
                    vm.closeCanvasAndDisconnect()
                    assertFalse(vm.isCanvasOpen.value)
                    assertNull(vm.pendingPairing.value)
                } else {
                    // Live local server target must reach Connected and disconnect cleanly
                    val ctrlSrv = ServerSocket(0)
                    val videoSrv = ServerSocket(0)
                    val stop = AtomicBoolean(false)
                    val ctrlThread = thread(isDaemon = true) {
                        runCatching {
                            val s = ctrlSrv.accept()
                            s.use { sock ->
                                val input = DataInputStream(sock.getInputStream())
                                while (!stop.get()) {
                                    runCatching { DarkDeskProtocol.readControlPacket(input) }.getOrNull() ?: break
                                }
                            }
                        }
                    }
                    val videoThread = thread(isDaemon = true) {
                        runCatching {
                            val s = videoSrv.accept()
                            s.use { sock ->
                                val out = sock.getOutputStream()
                                val nal = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1F)
                                DarkDeskProtocol.writeVideoFrame(out, nal)
                                while (!stop.get()) Thread.sleep(20)
                            }
                        }
                    }

                    val payload = QrPairingPayload(
                        ip = "127.0.0.1",
                        videoPort = videoSrv.localPort,
                        ctrlPort = ctrlSrv.localPort,
                        audioPort = videoSrv.localPort + 100,
                        pin = "4821",
                        hostName = "LiveHost-$round",
                        version = "1.5",
                        tls = false
                    )
                    vm.connectFromQr(payload)
                    assertTrue(vm.isCanvasOpen.value)

                    val deadline = System.currentTimeMillis() + 5_000L
                    while (System.currentTimeMillis() < deadline &&
                        vm.connectionState.value !is ConnectionState.Connected
                    ) {
                        Shadows.shadowOf(app.mainLooper).idle()
                        Thread.sleep(20)
                    }
                    assertTrue(
                        "Expected Connected in round $round, got ${vm.connectionState.value}",
                        vm.connectionState.value is ConnectionState.Connected
                    )

                    stop.set(true)
                    vm.closeCanvasAndDisconnect()
                    Shadows.shadowOf(app.mainLooper).idle()
                    assertFalse(vm.isCanvasOpen.value)
                    assertNull(vm.pendingPairing.value)
                    runCatching { ctrlSrv.close() }
                    runCatching { videoSrv.close() }
                    ctrlThread.join(1_000)
                    videoThread.join(1_000)
                }
            }
        } finally {
            // Invoke ViewModel.onCleared safely via reflection or Store cleanup
            val onCleared = vm.javaClass.getDeclaredMethod("onCleared")
            onCleared.isAccessible = true
            onCleared.invoke(vm)
        }
    }

    @Test
    fun `qr pairing dialog deduplicates submission and survives 10 open close cycles`() {
        var showDialog by mutableStateOf(false)
        val pairedCount = AtomicInteger(0)
        var lastPaired: QrPairingPayload? = null

        composeRule.setContent {
            DarkDeskTheme {
                if (showDialog) {
                    QrPairingDialog(
                        onDismiss = { showDialog = false },
                        onPaired = { payload ->
                            pairedCount.incrementAndGet()
                            lastPaired = payload
                            showDialog = false
                        }
                    )
                }
            }
        }

        for (round in 1..10) {
            pairedCount.set(0)
            lastPaired = null
            composeRule.runOnUiThread { showDialog = true }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("qr_mode_paste_btn").performClick()
            composeRule.onNodeWithTag("qr_paste_input").performTextInput("not-valid-json")
            composeRule.onNodeWithTag("qr_paste_connect_btn").performClick()
            assertEquals("Invalid JSON must not trigger onPaired", 0, pairedCount.get())

            composeRule.onNodeWithTag("qr_mode_camera_btn").performClick()
            composeRule.onNodeWithTag("qr_mode_paste_btn").performClick()
            // Replace invalid text by reopening clean state on next input check or typing valid JSON
            composeRule.runOnUiThread { showDialog = false }
            composeRule.waitForIdle()
            composeRule.runOnUiThread { showDialog = true }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("qr_mode_paste_btn").performClick()
            composeRule.onNodeWithTag("qr_paste_input")
                .performTextInput("""{"ip":"192.168.1.$round","video_port":5900,"ctrl_port":5901,"pin":"1234","host_name":"Host$round"}""")
            composeRule.onNodeWithTag("qr_paste_connect_btn").performClick()
            composeRule.waitForIdle()

            assertEquals(1, pairedCount.get())
            assertNotNull(lastPaired)
            assertEquals("192.168.1.$round", lastPaired?.ip)
            assertFalse(showDialog)
        }
    }

    @Test
    fun `app shell transitions from qr pairing to display canvas and back 10 times cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = DarkDeskViewModel(app)
        var showQr by mutableStateOf(false)

        composeRule.setContent {
            DarkDeskTheme {
                com.example.ui.DarkDeskAppShell(viewModel = vm)
                if (showQr) {
                    QrPairingDialog(
                        onDismiss = { showQr = false },
                        onPaired = { payload ->
                            showQr = false
                            vm.connectFromQr(payload)
                        }
                    )
                }
            }
        }

        try {
            vm.completeOnboarding()
            composeRule.waitForIdle()

            for (round in 1..10) {
                val ctrlSrv = ServerSocket(0)
                val videoSrv = ServerSocket(0)
                val stop = AtomicBoolean(false)
                val ctrlThread = thread(isDaemon = true) {
                    runCatching {
                        val s = ctrlSrv.accept()
                        s.use { sock ->
                            val input = DataInputStream(sock.getInputStream())
                            while (!stop.get()) {
                                runCatching { DarkDeskProtocol.readControlPacket(input) }.getOrNull() ?: break
                            }
                        }
                    }
                }
                val videoThread = thread(isDaemon = true) {
                    runCatching {
                        val s = videoSrv.accept()
                        s.use { sock ->
                            val out = sock.getOutputStream()
                            val nal = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1F)
                            DarkDeskProtocol.writeVideoFrame(out, nal)
                            while (!stop.get()) Thread.sleep(20)
                        }
                    }
                }

                composeRule.runOnUiThread { showQr = true }
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("qr_mode_paste_btn").performClick()
                composeRule.onNodeWithTag("qr_paste_input").performTextInput(
                    """{"ip":"127.0.0.1","video_port":${videoSrv.localPort},"ctrl_port":${ctrlSrv.localPort},"pin":"1234","host_name":"CanvasHost-$round","version":"1.5","tls":false}"""
                )
                composeRule.onNodeWithTag("qr_paste_connect_btn").performClick()
                composeRule.waitForIdle()

                val deadline = System.currentTimeMillis() + 5_000L
                while (System.currentTimeMillis() < deadline &&
                    vm.connectionState.value !is ConnectionState.Connected
                ) {
                    Shadows.shadowOf(app.mainLooper).idle()
                    Thread.sleep(20)
                }
                assertTrue(vm.isCanvasOpen.value)
                assertTrue(vm.connectionState.value is ConnectionState.Connected)
                composeRule.onNodeWithTag("draggable_telemetry_pill").assertIsDisplayed()

                stop.set(true)
                composeRule.runOnUiThread { vm.closeCanvasAndDisconnect() }
                composeRule.waitForIdle()
                assertFalse(vm.isCanvasOpen.value)

                runCatching { ctrlSrv.close() }
                runCatching { videoSrv.close() }
                ctrlThread.join(1_000)
                videoThread.join(1_000)
            }
        } finally {
            val onCleared = vm.javaClass.getDeclaredMethod("onCleared")
            onCleared.isAccessible = true
            onCleared.invoke(vm)
        }
    }
}
