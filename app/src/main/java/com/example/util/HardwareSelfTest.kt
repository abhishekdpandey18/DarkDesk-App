package com.example.util

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaFormat
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.AppVersion
import com.example.core.protocol.DualWireFrame
import com.example.core.protocol.DualWireFrameCodec
import com.example.core.transport.LanUdpTcpLinkProvider
import com.example.media.MediaCodecVideoDecoder
import com.example.network.DarkDeskProtocol
import com.example.network.SessionTransportGuard
import com.example.network.TlsManager
import com.example.network.UsbTunnelDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

enum class DiagnosticStatus(val label: String) {
    PASS("PASS"),
    WARN("WARN"),
    FAIL("FAIL")
}

data class HardwareDiagnosticItem(
    val id: String,
    val title: String,
    val detail: String,
    val status: DiagnosticStatus
)

data class HardwareDiagnosticReport(
    val items: List<HardwareDiagnosticItem> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis()
) {
    val passCount: Int get() = items.count { it.status == DiagnosticStatus.PASS }
    val warnCount: Int get() = items.count { it.status == DiagnosticStatus.WARN }
    val failCount: Int get() = items.count { it.status == DiagnosticStatus.FAIL }

    val summaryLine: String
        get() = if (items.isEmpty()) "Not run"
        else "$passCount pass · $warnCount warn · $failCount fail"

    /**
     * Produces a sanitized plain-text report suitable for sharing in GitHub issues (no secrets or IPs).
     */
    fun toShareableText(): String = buildString {
        appendLine("${AppVersion.APP_FULL_TITLE} (${AppVersion.CLIENT_VERSION_NUMBER}) Diagnostics")
        appendLine("Protocol: v${AppVersion.PROTOCOL_VERSION} · Android API ${Build.VERSION.SDK_INT} (${Build.MODEL})")
        appendLine("Summary: $summaryLine")
        appendLine("---")
        items.forEach { item ->
            appendLine("[${item.status.label}] ${item.title}: ${item.detail}")
        }
    }.trimEnd()
}

/**
 * Runs real on-device hardware, permission, codec, TLS, and transport checks with zero simulated results.
 */
object HardwareSelfTest {

    suspend fun runAll(
        context: Context,
        transportGuard: SessionTransportGuard = SessionTransportGuard(context),
        usbDetector: UsbTunnelDetector = UsbTunnelDetector()
    ): HardwareDiagnosticReport = withContext(Dispatchers.IO) {
        val items = buildList {
            // 1. Video decoders
            val hevc = MediaCodecVideoDecoder.findBestDecoder(MediaFormat.MIMETYPE_VIDEO_HEVC)
            add(
                if (hevc != null && hevc.isHardwareAccelerated) {
                    HardwareDiagnosticItem("hevc", "H.265 Decoder", hevc.summaryLabel, DiagnosticStatus.PASS)
                } else if (hevc != null) {
                    HardwareDiagnosticItem("hevc", "H.265 Decoder", hevc.summaryLabel, DiagnosticStatus.WARN)
                } else {
                    HardwareDiagnosticItem("hevc", "H.265 Decoder", "Fallback to H.264", DiagnosticStatus.WARN)
                }
            )

            val avc = MediaCodecVideoDecoder.findBestDecoder(MediaFormat.MIMETYPE_VIDEO_AVC)
            add(
                when {
                    avc == null -> HardwareDiagnosticItem("avc", "H.264 Decoder", "Unavailable", DiagnosticStatus.FAIL)
                    avc.isHardwareAccelerated -> HardwareDiagnosticItem("avc", "H.264 Decoder", avc.summaryLabel, DiagnosticStatus.PASS)
                    else -> HardwareDiagnosticItem("avc", "H.264 Decoder", avc.summaryLabel, DiagnosticStatus.WARN)
                }
            )

            // 2. Mutual-auth TLS Keystore identity
            val tlsId = runCatching { TlsManager.ensureIdentity() }.getOrNull()
            add(
                if (tlsId != null) {
                    HardwareDiagnosticItem(
                        "tls",
                        "TLS Keystore",
                        "EC P-256 · ${TlsManager.shortDisplayCode(tlsId.verificationCode)}",
                        DiagnosticStatus.PASS
                    )
                } else {
                    HardwareDiagnosticItem("tls", "TLS Keystore", "Unavailable", DiagnosticStatus.WARN)
                }
            )

            // 3. Active network transport
            val transport = transportGuard.inspectTransport()
            add(
                when {
                    !transport.hasWifi && !transport.hasEthernet && !transport.hasVpn && !transport.hasCellular ->
                        HardwareDiagnosticItem("net", "Network Link", "Offline", DiagnosticStatus.FAIL)
                    transport.hasVpn ->
                        HardwareDiagnosticItem("net", "Network Link", "${transport.transportLabel} · Encrypted", DiagnosticStatus.PASS)
                    transport.hasEthernet || transport.hasWifi ->
                        HardwareDiagnosticItem(
                            "net",
                            "Network Link",
                            if (transport.isWifiLockHeld) "${transport.transportLabel} · Low-Lat" else transport.transportLabel,
                            DiagnosticStatus.PASS
                        )
                    else ->
                        HardwareDiagnosticItem("net", "Network Link", "Cellular (use VPN)", DiagnosticStatus.WARN)
                }
            )

            // 4. USB ADB tunnel probe
            val usbOk = usbDetector.probeOnce()
            add(
                if (usbOk) {
                    HardwareDiagnosticItem("usb", "USB Tunnel", "Loopback ready", DiagnosticStatus.PASS)
                } else {
                    HardwareDiagnosticItem("usb", "USB Tunnel", "Not attached", DiagnosticStatus.WARN)
                }
            )

            // 5. AudioTrack PCM low-latency buffer readiness
            val audioBuf = runCatching {
                AudioTrack.getMinBufferSize(
                    48_000,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
            }.getOrDefault(AudioTrack.ERROR)
            add(
                if (audioBuf > 0) {
                    HardwareDiagnosticItem("audio", "Audio Output", "48 kHz · $audioBuf B", DiagnosticStatus.PASS)
                } else {
                    HardwareDiagnosticItem("audio", "Audio Output", "Init failed", DiagnosticStatus.FAIL)
                }
            )

            // 6. Camera & Microphone readiness
            val pm = context.packageManager
            val hasCam = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
            val camGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            val hasMic = pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
            val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            val mediaDetail = buildString {
                append(if (!hasCam) "No cam" else if (camGranted) "Cam OK" else "Cam denied")
                append(" · ")
                append(if (!hasMic) "No mic" else if (micGranted) "Mic OK" else "Mic denied")
            }
            add(
                HardwareDiagnosticItem(
                    "cam_mic",
                    "Camera & Mic",
                    mediaDetail,
                    if (camGranted && micGranted) DiagnosticStatus.PASS else DiagnosticStatus.WARN
                )
            )

            // 7. Hardware sensors (Gyroscope / Ambient Light)
            val sm = context.getSystemService(SensorManager::class.java)
            val hasGyro = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null
            val hasLux = sm?.getDefaultSensor(Sensor.TYPE_LIGHT) != null
            add(
                HardwareDiagnosticItem(
                    "sensors",
                    "Motion Sensors",
                    listOfNotNull(if (hasGyro) "Gyro" else null, if (hasLux) "Light" else null)
                        .joinToString(" · ").ifBlank { "None" },
                    if (hasGyro) DiagnosticStatus.PASS else DiagnosticStatus.WARN
                )
            )

            // 8. Notification permission & listener
            val postGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            val listenerEnabled = runCatching {
                val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                flat?.contains(context.packageName) == true
            }.getOrDefault(false)
            add(
                HardwareDiagnosticItem(
                    "notif",
                    "Notifications",
                    "${if (postGranted) "Post OK" else "Post off"} · ${if (listenerEnabled) "Sync OK" else "Sync off"}",
                    if (postGranted && listenerEnabled) DiagnosticStatus.PASS else DiagnosticStatus.WARN
                )
            )

            // 9. DND policy access
            val nm = context.getSystemService(NotificationManager::class.java)
            val dndOk = nm?.isNotificationPolicyAccessGranted == true
            add(
                HardwareDiagnosticItem(
                    "dnd",
                    "DND Policy",
                    if (dndOk) "Granted" else "Not granted",
                    if (dndOk) DiagnosticStatus.PASS else DiagnosticStatus.WARN
                )
            )

            // 10. Binary protocol handshake check
            val handshakeOk = runCatching {
                val req = DarkDeskProtocol.buildHandshakeRequestJson()
                req.contains(AppVersion.CLIENT_VERSION_NUMBER) && req.contains(AppVersion.PROTOCOL_VERSION)
            }.getOrDefault(false)
            add(
                HardwareDiagnosticItem(
                    "protocol",
                    "Protocol v${AppVersion.PROTOCOL_VERSION}",
                    if (handshakeOk) "Handshake OK" else "Mismatch",
                    if (handshakeOk) DiagnosticStatus.PASS else DiagnosticStatus.FAIL
                )
            )

            // 11. Stateless UDP 5901 loopback identity beacon check
            val udpLoopbackOk = LanUdpTcpLinkProvider.runLoopbackSelfTest()
            add(
                HardwareDiagnosticItem(
                    "udp_5901",
                    "UDP ${AppVersion.UDP_DISCOVERY_PORT} Loopback",
                    if (udpLoopbackOk) "Beacon OK" else "Blocked",
                    if (udpLoopbackOk) DiagnosticStatus.PASS else DiagnosticStatus.WARN
                )
            )

            // 12. Dual-wire frame codec round-trip (binary + KDE JSON NetworkPacket)
            val dualWireOk = runCatching {
                val binBytes = DualWireFrameCodec.encodeBinary(
                    0x00.toByte(),
                    """{"ok":true}""".toByteArray(StandardCharsets.UTF_8)
                )
                val binDecoded = DualWireFrameCodec.readFrame(ByteArrayInputStream(binBytes)) as? DualWireFrame.Binary
                val jsonBytes = DualWireFrameCodec.encodeJsonNetworkPacket(
                    DualWireFrame.JsonNetworkPacket(
                        id = 1L,
                        type = "darkdesk.ping",
                        bodyJson = """{"v":"${AppVersion.PROTOCOL_VERSION}"}"""
                    )
                )
                val jsonDecoded = DualWireFrameCodec.readFrame(ByteArrayInputStream(jsonBytes)) as? DualWireFrame.JsonNetworkPacket
                binDecoded?.opcode == 0x00.toByte() && jsonDecoded?.type == "darkdesk.ping"
            }.getOrDefault(false)
            add(
                HardwareDiagnosticItem(
                    "dual_wire",
                    "Dual-Wire Frame",
                    if (dualWireOk) "Binary + JSON OK" else "Codec error",
                    if (dualWireOk) DiagnosticStatus.PASS else DiagnosticStatus.FAIL
                )
            )
        }
        HardwareDiagnosticReport(items = items)
    }
}
