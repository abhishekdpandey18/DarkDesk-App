package com.example.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Detects an active USB wired tunnel forwarded via:
 * `adb reverse tcp:5900 tcp:5900 && adb reverse tcp:5901 tcp:5901`
 * by probing the loopback video port non-destructively.
 */
class UsbTunnelDetector(
    private val port: Int = DarkDeskProtocol.DEFAULT_VIDEO_PORT,
    private val controlPort: Int = DarkDeskProtocol.DEFAULT_CONTROL_PORT,
    private val connectTimeoutMs: Int = 250
) {
    private val _isTunnelDetected = MutableStateFlow(false)
    val isTunnelDetected: StateFlow<Boolean> = _isTunnelDetected.asStateFlow()

    private val _lastCheckedMillis = MutableStateFlow<Long?>(null)
    val lastCheckedMillis: StateFlow<Long?> = _lastCheckedMillis.asStateFlow()

    suspend fun probeOnce(): Boolean = withContext(Dispatchers.IO) {
        val reachable = try {
            Socket().use { socket ->
                socket.connect(
                    InetSocketAddress(DarkDeskProtocol.USB_LOOPBACK_HOST, port),
                    connectTimeoutMs
                )
                true
            }
        } catch (_: Exception) {
            false
        }
        _isTunnelDetected.value = reachable
        _lastCheckedMillis.value = System.currentTimeMillis()
        reachable
    }

    suspend fun monitorLoop(intervalMs: Long = 2_500L) {
        while (currentCoroutineContext().isActive) {
            probeOnce()
            delay(intervalMs)
        }
    }

    fun buildUsbHost(): DiscoveredHost = DiscoveredHost(
        id = "usb_loopback_$port",
        name = "USB Wired Linux Host",
        ipAddress = DarkDeskProtocol.USB_LOOPBACK_HOST,
        videoPort = port,
        controlPort = controlPort,
        resolution = "Match Device",
        distroHint = "USB ADB Tunnel",
        connectionMode = ConnectionMode.USB
    )
}
