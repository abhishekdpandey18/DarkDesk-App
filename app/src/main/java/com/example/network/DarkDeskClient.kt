package com.example.network

import android.util.Log
import com.example.core.perf.ReconnectBackoff
import com.example.media.NalRingBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

/**
 * DarkDesk v1.6 multi-channel low-latency client:
 * - Mutual-auth TLS 1.3 / 1.2 default for v1.6+ hosts with automatic plaintext fallback
 *   for legacy v1.3–v1.5 daemons.
 * - Video (5900), Control (5901, packets 0x01–0x1D), Audio (5902, optional).
 * - 15-second graceful auto-reconnect window keeping the last decoded frame mounted.
 */
class DarkDeskClient(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val onVerifyTlsCert: ((host: DiscoveredHost, fingerprintHex: String, sixDigitCode: String) -> Boolean)? = null,
    private val onTlsPinConfirmed: ((host: DiscoveredHost, fingerprintHex: String) -> Unit)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    val videoRingBuffer = NalRingBuffer(capacity = 8)

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _telemetry = MutableStateFlow(TelemetrySnapshot())
    val telemetry: StateFlow<TelemetrySnapshot> = _telemetry.asStateFlow()

    private val _isTlsActive = MutableStateFlow(false)
    val isTlsActive: StateFlow<Boolean> = _isTlsActive.asStateFlow()

    private val _incomingClipboard = MutableSharedFlow<String>(
        replay = 0, extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingClipboard: SharedFlow<String> = _incomingClipboard.asSharedFlow()

    private val _incomingFileChunks = MutableSharedFlow<ControlPacket.FileChunk>(
        replay = 0, extraBufferCapacity = 32, onBufferOverflow = BufferOverflow.SUSPEND
    )
    val incomingFileChunks: SharedFlow<ControlPacket.FileChunk> = _incomingFileChunks.asSharedFlow()

    private val _audioFrames = MutableSharedFlow<ByteArray>(
        replay = 0, extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val audioFrames: SharedFlow<ByteArray> = _audioFrames.asSharedFlow()

    private val _incomingSystemStats = MutableSharedFlow<SystemStatsPayload>(
        replay = 0, extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingSystemStats: SharedFlow<SystemStatsPayload> = _incomingSystemStats.asSharedFlow()

    private val _incomingBattery = MutableSharedFlow<BatteryPayload>(
        replay = 0, extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingBattery: SharedFlow<BatteryPayload> = _incomingBattery.asSharedFlow()

    private val _incomingMediaState = MutableSharedFlow<MediaStatePayload>(
        replay = 0, extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingMediaState: SharedFlow<MediaStatePayload> = _incomingMediaState.asSharedFlow()

    private val _incomingActionResults = MutableSharedFlow<ControlPacket.ActionResult>(
        replay = 0, extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingActionResults: SharedFlow<ControlPacket.ActionResult> = _incomingActionResults.asSharedFlow()

    private val _heartbeatRttMs = MutableSharedFlow<Int>(
        replay = 0, extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val heartbeatRttMs: SharedFlow<Int> = _heartbeatRttMs.asSharedFlow()

    // v1.6 Ecosystem incoming flows
    private val _incomingNotificationDismiss = MutableSharedFlow<String>(
        replay = 0, extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingNotificationDismiss: SharedFlow<String> = _incomingNotificationDismiss.asSharedFlow()

    private val _incomingNotificationAction = MutableSharedFlow<ControlPacket.NotificationAction>(
        replay = 0, extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingNotificationAction: SharedFlow<ControlPacket.NotificationAction> = _incomingNotificationAction.asSharedFlow()

    private val _incomingShareContent = MutableSharedFlow<ControlPacket.ShareContent>(
        replay = 0, extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingShareContent: SharedFlow<ControlPacket.ShareContent> = _incomingShareContent.asSharedFlow()

    private val _incomingFindPhone = MutableSharedFlow<Boolean>(
        replay = 0, extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingFindPhone: SharedFlow<Boolean> = _incomingFindPhone.asSharedFlow()

    private val _incomingPing = MutableSharedFlow<String>(
        replay = 0, extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingPing: SharedFlow<String> = _incomingPing.asSharedFlow()

    private val _incomingRemoteFs = MutableSharedFlow<ControlPacket.RemoteFs>(
        replay = 0, extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingRemoteFs: SharedFlow<ControlPacket.RemoteFs> = _incomingRemoteFs.asSharedFlow()

    private val _incomingSmsSyncRequest = MutableSharedFlow<ControlPacket.SmsSync>(
        replay = 0, extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingSmsSyncRequest: SharedFlow<ControlPacket.SmsSync> = _incomingSmsSyncRequest.asSharedFlow()

    private val _incomingSmsSend = MutableSharedFlow<ControlPacket.SmsSend>(
        replay = 0, extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingSmsSend: SharedFlow<ControlPacket.SmsSend> = _incomingSmsSend.asSharedFlow()

    private val _incomingCallEvent = MutableSharedFlow<ControlPacket.CallEvent>(
        replay = 0, extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingCallEvent: SharedFlow<ControlPacket.CallEvent> = _incomingCallEvent.asSharedFlow()

    // v1.7 Ultimate Suite packets (0x20–0x4C)
    private val _incomingV17Packets = MutableSharedFlow<ControlPacket>(
        replay = 0, extraBufferCapacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingV17Packets: SharedFlow<ControlPacket> = _incomingV17Packets.asSharedFlow()

    private val _handshakeInfo = MutableStateFlow<HandshakeInfo?>(null)
    val handshakeInfo: StateFlow<HandshakeInfo?> = _handshakeInfo.asStateFlow()

    private var videoSocket: Socket? = null
    private var controlSocket: Socket? = null
    private var audioSocket: Socket? = null
    private var controlOutput: BufferedOutputStream? = null
    private val controlWriteMutex = Mutex()

    @Volatile
    private var activeSessionJob: Job? = null
    @Volatile
    private var cleanupJob: Job? = null
    @Volatile
    private var userRequestedDisconnect = false

    private val framesInWindow = AtomicInteger(0)
    private val bytesInWindow = AtomicLong(0L)
    private val latestLatencyMs = AtomicInteger(0)
    private val previousLatencyMs = AtomicInteger(0)
    private val latestJitterMs = AtomicInteger(0)

    fun connect(
        host: DiscoveredHost,
        codecLabel: String = "H.264",
        baseBitrateMbps: Int = 16,
        adaptiveBitrate: Boolean = true,
        audioEnabled: Boolean = true,
        autoReconnect: Boolean = true,
        preferTls: Boolean = true,
        enabledPlugins: List<String> = emptyList(),
        localDeviceName: String = "Android"
    ) {
        userRequestedDisconnect = false
        val previousJob = activeSessionJob
        val previousCleanup = cleanupJob
        previousJob?.cancel()

        activeSessionJob = scope.launch(ioDispatcher) {
            previousCleanup?.join()
            previousJob?.cancel()
            unblockActiveSockets()
            previousJob?.cancelAndJoin()
            closeSockets()
            videoRingBuffer.clear()

            var hadActiveConnection = false
            var reconnectDeadlineMs = 0L
            val reconnectBackoff = ReconnectBackoff(
                initialDelayMs = 1_000L,
                maxDelayMs = 30_000L
            )

            while (isActive && !userRequestedDisconnect) {
                if (!hadActiveConnection) {
                    _connectionState.value = ConnectionState.Connecting(host)
                } else {
                    val remaining = ((reconnectDeadlineMs - System.currentTimeMillis()) / 1000L)
                        .toInt().coerceAtLeast(1)
                    _connectionState.value = ConnectionState.Reconnecting(host, remaining)
                }

                val connected = openSockets(host, codecLabel, baseBitrateMbps, audioEnabled, preferTls)
                if (!connected) {
                    if (!autoReconnect || userRequestedDisconnect || !hadActiveConnection) {
                        _connectionState.value = ConnectionState.Error(
                            message = "Unreachable ${host.ipAddress}:${host.videoPort}",
                            lastHost = host
                        )
                        break
                    }
                    val remainingMs = reconnectDeadlineMs - System.currentTimeMillis()
                    if (remainingMs <= 0L) {
                        _connectionState.value = ConnectionState.Error(
                            message = "Reconnect timeout",
                            lastHost = host
                        )
                        break
                    }
                    delay(reconnectBackoff.nextDelayMs().coerceAtMost(remainingMs))
                    continue
                }

                hadActiveConnection = true
                reconnectBackoff.reset()
                runActiveSessionLoops(
                    host = host,
                    codecLabel = codecLabel,
                    baseBitrateMbps = baseBitrateMbps,
                    adaptiveBitrate = adaptiveBitrate,
                    audioEnabled = audioEnabled,
                    enabledPlugins = enabledPlugins,
                    localDeviceName = localDeviceName
                )
                closeSockets()

                if (!autoReconnect || userRequestedDisconnect) {
                    if (_connectionState.value !is ConnectionState.Error) {
                        _connectionState.value = ConnectionState.Disconnected
                    }
                    break
                }
                reconnectDeadlineMs = System.currentTimeMillis() + RECONNECT_GRACE_MS
                delay(reconnectBackoff.nextDelayMs().coerceAtMost(RECONNECT_GRACE_MS))
            }
        }
    }

    fun disconnect() {
        userRequestedDisconnect = true
        val previousJob = activeSessionJob
        val previousCleanup = cleanupJob
        previousJob?.cancel()
        activeSessionJob = null
        videoRingBuffer.clear()
        cleanupJob = scope.launch(ioDispatcher) {
            previousCleanup?.join()
            previousJob?.cancel()
            unblockActiveSockets()
            previousJob?.cancelAndJoin()
            closeSockets()
        }
        _connectionState.value = ConnectionState.Disconnected
        _isTlsActive.value = false
        _handshakeInfo.value = null
        _telemetry.value = TelemetrySnapshot()
    }

    fun enterLocalTestMode(codecLabel: String = "LOCAL") {
        userRequestedDisconnect = true
        val previousJob = activeSessionJob
        val previousCleanup = cleanupJob
        previousJob?.cancel()
        activeSessionJob = null
        videoRingBuffer.clear()
        cleanupJob = scope.launch(ioDispatcher) {
            previousCleanup?.join()
            previousJob?.cancel()
            unblockActiveSockets()
            previousJob?.cancelAndJoin()
            closeSockets()
        }
        _isTlsActive.value = false
        _connectionState.value = ConnectionState.LocalTestMode
        _telemetry.value = TelemetrySnapshot(
            fps = 120,
            bitrateMbps = 0f,
            latencyMs = 1,
            jitterMs = 0,
            droppedFrames = 0,
            connectionMode = ConnectionMode.LOCAL_TEST,
            codec = codecLabel,
            resolution = "Canvas"
        )
    }

    fun sendPointer(xNorm: Float, yNorm: Float, action: Byte, pointerId: Byte = 0) =
        enqueueControl(ControlPacket.Pointer(xNorm, yNorm, action, pointerId))

    fun sendStylus(xNorm: Float, yNorm: Float, pressure: Float, tilt: Float, action: Byte) =
        enqueueControl(ControlPacket.Stylus(xNorm, yNorm, pressure, tilt, action))

    fun sendKey(keycode: Int, modifiers: Byte = DarkDeskProtocol.MOD_NONE, isDown: Boolean = true) =
        enqueueControl(ControlPacket.Key(keycode, modifiers, isDown))

    fun sendKeyCombo(keycode: Int, modifiers: Byte) {
        scope.launch(ioDispatcher) {
            sendControlImmediate(ControlPacket.Key(keycode, modifiers, isDown = true))
            delay(18L)
            sendControlImmediate(ControlPacket.Key(keycode, modifiers, isDown = false))
        }
    }

    fun sendClipboard(text: String) {
        if (text.isNotEmpty()) enqueueControl(ControlPacket.Clipboard(text))
    }

    fun sendMediaCommand(
        cmdId: Byte,
        volume: Float? = null,
        positionMs: Long? = null,
        playerName: String? = null
    ) = enqueueControl(ControlPacket.MediaCommand(cmdId, volume, positionMs, playerName))

    fun sendActionTrigger(actionId: String, confirmed: Boolean = false) {
        if (DarkDeskProtocol.isValidActionId(actionId)) {
            enqueueControl(ControlPacket.ActionTrigger(actionId = actionId.trim(), confirmed = confirmed))
        }
    }

    fun sendPowerProfileSet(profileName: String, confirmed: Boolean) {
        if (confirmed && profileName.isNotBlank()) {
            enqueueControl(ControlPacket.PowerProfileSet(profileName = profileName.trim(), confirmed = true))
        }
    }

    // v1.6 Ecosystem senders
    fun sendNotificationPost(payload: NotificationPayload) =
        enqueueControl(ControlPacket.NotificationPost(payload))

    fun sendNotificationDismiss(id: String) =
        enqueueControl(ControlPacket.NotificationDismiss(id))

    fun sendShareContent(kind: String, content: String) {
        if (kind == "url" && !DarkDeskProtocol.isAllowedWebUrl(content)) return
        enqueueControl(ControlPacket.ShareContent(kind, content))
    }

    fun sendPresenterEvent(cmd: String, xNorm: Float = 0.5f, yNorm: Float = 0.5f) =
        enqueueControl(ControlPacket.PresenterEvent(cmd, xNorm, yNorm))

    fun sendFindPhone(active: Boolean) =
        enqueueControl(ControlPacket.FindPhone(active))

    fun sendPing(message: String = "Ping from phone") =
        enqueueControl(ControlPacket.Ping(message))

    fun sendSftpInfo(port: Int, user: String, token: String, rootPath: String) =
        enqueueControl(ControlPacket.SftpInfo(port, user, token, rootPath))

    fun sendRemoteFs(op: String, path: String, payload: String = "") {
        val safePath = DarkDeskProtocol.sanitizeRemotePath(path) ?: return
        enqueueControl(ControlPacket.RemoteFs(op, safePath, payload))
    }

    fun sendSmsSync(op: String, threadId: String = "", itemsJson: String = "[]") =
        enqueueControl(ControlPacket.SmsSync(op, threadId, itemsJson))

    fun sendCallEvent(state: String, number: String = "", name: String = "", muteCmd: Boolean = false) =
        enqueueControl(ControlPacket.CallEvent(state, number, name, muteCmd))

    fun sendDesktopLock(action: String, biometricVerified: Boolean = false) {
        if (action == "unlock" && !biometricVerified) return
        enqueueControl(ControlPacket.DesktopLock(action, biometricVerified))
    }

    fun sendV17Packet(packet: ControlPacket) {
        enqueueControl(packet)
    }

    suspend fun sendFileBytes(filename: String, bytes: ByteArray): Boolean {
        val safeName = DarkDeskProtocol.sanitizeFilename(filename)
        val chunkSize = 32_000
        val totalChunks = ((bytes.size + chunkSize - 1) / chunkSize).coerceAtLeast(1)
        for (i in 0 until totalChunks) {
            val start = i * chunkSize
            val end = (start + chunkSize).coerceAtMost(bytes.size)
            val slice = if (bytes.isEmpty()) ByteArray(0) else bytes.copyOfRange(start, end)
            val ok = sendControlImmediate(ControlPacket.FileChunk(safeName, i, totalChunks, slice))
            if (!ok) return false
        }
        return true
    }

    suspend fun measureTcpLatencyMs(ip: String, port: Int, timeoutMs: Int = 350): Int? =
        withContext(ioDispatcher) {
            val start = System.nanoTime()
            runCatching {
                Socket().use { s ->
                    s.connect(InetSocketAddress(ip, port), timeoutMs)
                }
                ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
            }.getOrNull()
        }

    private suspend fun openSockets(
        host: DiscoveredHost,
        codecLabel: String,
        baseBitrateMbps: Int,
        audioEnabled: Boolean,
        preferTls: Boolean
    ): Boolean = withContext(ioDispatcher) {
        var cSocket: Socket? = null
        var vSocket: Socket? = null
        var aSocket: Socket? = null
        try {
            var tlsActive = false
            var peerPinHex = host.sha256Pin
            var rejectedByUser = false

            val openedControl: Socket = if (preferTls && host.tlsSupported) {
                try {
                    val (ssl, fp) = TlsManager.connectTlsSocket(
                        host = host.ipAddress,
                        port = host.controlPort,
                        expectedFingerprint = host.sha256Pin,
                        connectTimeoutMs = 2_800,
                        onVerifyUnknownCert = { fingerprint, sixDigits ->
                            val accepted = onVerifyTlsCert?.invoke(host, fingerprint, sixDigits) ?: true
                            if (!accepted) rejectedByUser = true
                            accepted
                        }
                    )
                    tlsActive = true
                    peerPinHex = fp
                    if (fp.isNotBlank() && fp != host.sha256Pin) {
                        onTlsPinConfirmed?.invoke(host, fp)
                    }
                    ssl
                } catch (e: Exception) {
                    if (rejectedByUser) {
                        safeLogW("TLS pairing rejected by user for ${host.ipAddress}")
                        return@withContext false
                    }
                    safeLogW("TLS unavailable for ${host.ipAddress}, falling back to plaintext: ${e.message}")
                    Socket().apply {
                        tcpNoDelay = true
                        connect(InetSocketAddress(host.ipAddress, host.controlPort), 2_800)
                    }
                }
            } else {
                Socket().apply {
                    tcpNoDelay = true
                    connect(InetSocketAddress(host.ipAddress, host.controlPort), 2_800)
                }
            }
            cSocket = openedControl

            val openedVideo: Socket = if (tlsActive) {
                runCatching {
                    TlsManager.connectTlsSocket(
                        host = host.ipAddress,
                        port = host.videoPort,
                        expectedFingerprint = peerPinHex,
                        connectTimeoutMs = 2_800,
                        handshakeTimeoutMs = 1_500,
                        onVerifyUnknownCert = { fp, _ -> peerPinHex.isBlank() || fp.equals(peerPinHex, ignoreCase = true) }
                    ).first.apply { receiveBufferSize = 512 * 1024 }
                }.getOrElse {
                    Socket().apply {
                        tcpNoDelay = true
                        receiveBufferSize = 512 * 1024
                        connect(InetSocketAddress(host.ipAddress, host.videoPort), 2_800)
                    }
                }
            } else {
                Socket().apply {
                    tcpNoDelay = true
                    receiveBufferSize = 512 * 1024
                    connect(InetSocketAddress(host.ipAddress, host.videoPort), 2_800)
                }
            }
            vSocket = openedVideo

            aSocket = if (audioEnabled) {
                runCatching {
                    Socket().apply {
                        tcpNoDelay = true
                        connect(InetSocketAddress(host.ipAddress, host.audioPort), 1_000)
                    }
                }.getOrNull()
            } else null

            videoSocket = vSocket
            controlSocket = cSocket
            audioSocket = aSocket
            controlOutput = BufferedOutputStream(cSocket.getOutputStream())
            _isTlsActive.value = tlsActive
            framesInWindow.set(0)
            bytesInWindow.set(0L)
            val effectiveMode = if (host.connectionMode == ConnectionMode.USB) {
                ConnectionMode.USB
            } else if (tlsActive) {
                ConnectionMode.TLS
            } else {
                host.connectionMode
            }
            _telemetry.value = TelemetrySnapshot(
                connectionMode = effectiveMode,
                codec = codecLabel,
                resolution = host.resolution,
                adaptiveTargetMbps = baseBitrateMbps
            )
            _handshakeInfo.value = HandshakeInfo(
                hostVersion = host.hostVersion.removePrefix("v"),
                protocolVersion = host.hostVersion.removePrefix("v"),
                capabilities = if (DarkDeskProtocol.isVersionAtLeast(host.hostVersion, 1, 4)) {
                    listOf("stats", "battery", "media", "actions", "heartbeat", "power_profile")
                } else emptyList(),
                sha256Pin = peerPinHex,
                tlsEnabled = tlsActive
            )
            _connectionState.value = ConnectionState.Connected(
                host = host.copy(sha256Pin = peerPinHex, tlsSupported = tlsActive),
                isTlsActive = tlsActive
            )
            true
        } catch (ce: CancellationException) {
            runCatching { aSocket?.close() }
            runCatching { vSocket?.close() }
            runCatching { cSocket?.close() }
            closeSockets()
            throw ce
        } catch (e: Exception) {
            safeLogW("Socket connect failed for ${host.ipAddress}: ${e.message}")
            runCatching { aSocket?.close() }
            runCatching { vSocket?.close() }
            runCatching { cSocket?.close() }
            closeSockets()
            false
        }
    }

    private suspend fun runActiveSessionLoops(
        host: DiscoveredHost,
        codecLabel: String,
        baseBitrateMbps: Int,
        adaptiveBitrate: Boolean,
        audioEnabled: Boolean,
        enabledPlugins: List<String>,
        localDeviceName: String
    ) = coroutineScope {
        val vSocket = videoSocket ?: return@coroutineScope
        val cSocket = controlSocket ?: return@coroutineScope
        var currentTargetMbps = baseBitrateMbps

        val videoJob = launch(ioDispatcher) {
            try {
                val input = DataInputStream(BufferedInputStream(vSocket.getInputStream(), 64 * 1024))
                while (isActive) {
                    val frame = DarkDeskProtocol.readVideoFrame(input) ?: break
                    framesInWindow.incrementAndGet()
                    bytesInWindow.addAndGet(frame.size.toLong())
                    videoRingBuffer.offer(frame)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                safeLogW("Video loop ended: ${e.message}")
            }
        }

        val controlReadJob = launch(ioDispatcher) {
            try {
                val input = DataInputStream(BufferedInputStream(cSocket.getInputStream()))
                while (isActive) {
                    val packet = try {
                        DarkDeskProtocol.readControlPacket(input) ?: break
                    } catch (iae: IllegalArgumentException) {
                        safeLogW("Skipping unsupported/malformed control packet: ${iae.message}")
                        continue
                    }
                    when (packet) {
                        is ControlPacket.PingPong -> {
                            val rtt = ((System.nanoTime() - packet.timestampNanos) / 1_000_000L)
                                .coerceIn(0L, 9_999L).toInt()
                            val prev = previousLatencyMs.getAndSet(rtt)
                            latestJitterMs.set(abs(rtt - prev))
                            latestLatencyMs.set(rtt)
                        }
                        is ControlPacket.Clipboard -> _incomingClipboard.tryEmit(packet.text)
                        is ControlPacket.FileChunk -> _incomingFileChunks.emit(packet)
                        is ControlPacket.SystemStats -> _incomingSystemStats.tryEmit(packet.stats)
                        is ControlPacket.Battery -> _incomingBattery.tryEmit(packet.state)
                        is ControlPacket.MediaState -> _incomingMediaState.tryEmit(packet.state)
                        is ControlPacket.ActionResult -> _incomingActionResults.tryEmit(packet)
                        is ControlPacket.Heartbeat -> {
                            val nowMs = System.currentTimeMillis()
                            val rtt = (nowMs - packet.timestampMs).coerceIn(0L, 9_999L).toInt()
                            _heartbeatRttMs.tryEmit(rtt)
                            latestLatencyMs.set(rtt)
                        }
                        is ControlPacket.Handshake -> {
                            DarkDeskProtocol.parseHandshakeResponse(packet.jsonPayload)?.let { info ->
                                _handshakeInfo.value = info.copy(tlsEnabled = info.tlsEnabled || _isTlsActive.value)
                            }
                        }
                        is ControlPacket.NotificationDismiss -> _incomingNotificationDismiss.tryEmit(packet.id)
                        is ControlPacket.NotificationAction -> _incomingNotificationAction.tryEmit(packet)
                        is ControlPacket.ShareContent -> _incomingShareContent.tryEmit(packet)
                        is ControlPacket.FindPhone -> _incomingFindPhone.tryEmit(packet.active)
                        is ControlPacket.Ping -> _incomingPing.tryEmit(packet.message)
                        is ControlPacket.RemoteFs -> _incomingRemoteFs.tryEmit(packet)
                        is ControlPacket.SmsSync -> _incomingSmsSyncRequest.tryEmit(packet)
                        is ControlPacket.SmsSend -> _incomingSmsSend.tryEmit(packet)
                        is ControlPacket.CallEvent -> _incomingCallEvent.tryEmit(packet)
                        else -> _incomingV17Packets.tryEmit(packet)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                safeLogW("Control loop ended: ${e.message}")
            }
        }

        val audioJob = if (audioEnabled && audioSocket != null) {
            val aSocket = audioSocket!!
            launch(ioDispatcher) {
                try {
                    val input = DataInputStream(BufferedInputStream(aSocket.getInputStream(), 32 * 1024))
                    while (isActive) {
                        val pcm = DarkDeskProtocol.readAudioFrame(input) ?: break
                        _audioFrames.tryEmit(pcm)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    safeLogW("Audio loop ended: ${e.message}")
                }
            }
        } else null

        // Send v1.6 handshake request with local TLS identity fingerprint & enabled plugins
        launch(ioDispatcher) {
            val id = TlsManager.ensureIdentity()
            sendControlImmediate(
                ControlPacket.Handshake(
                    DarkDeskProtocol.buildHandshakeRequestJson(
                        sha256Pin = id?.verificationCode.orEmpty(),
                        deviceId = id?.fingerprintHex?.take(16).orEmpty(),
                        deviceName = localDeviceName,
                        enabledPlugins = enabledPlugins,
                        tlsEnabled = _isTlsActive.value
                    )
                )
            )
        }

        val pingAndAbrJob = launch(ioDispatcher) {
            while (isActive) {
                sendControlImmediate(ControlPacket.PingPong(System.nanoTime()))
                sendControlImmediate(ControlPacket.Heartbeat(System.currentTimeMillis()))
                delay(1_000L)

                val fps = framesInWindow.getAndSet(0)
                val bytes = bytesInWindow.getAndSet(0L)
                val dropped = videoRingBuffer.drainDroppedCount()
                val mbps = (bytes * 8f) / 1_000_000f
                val rtt = latestLatencyMs.get()
                val jitter = latestJitterMs.get()

                if (adaptiveBitrate) {
                    currentTargetMbps = when {
                        dropped >= 3 || rtt > 80 -> (currentTargetMbps - 2).coerceAtLeast(4)
                        dropped == 0 && rtt < 25 && currentTargetMbps < baseBitrateMbps ->
                            (currentTargetMbps + 1).coerceAtMost(baseBitrateMbps)
                        else -> currentTargetMbps
                    }
                    val abrJson = DarkDeskProtocol.buildAbrFeedbackJson(
                        targetBitrateMbps = currentTargetMbps,
                        rttMs = rtt,
                        jitterMs = jitter,
                        droppedFrames = dropped,
                        fps = fps
                    )
                    sendControlImmediate(ControlPacket.StreamConfigFeedback(abrJson))
                }

                val effectiveMode = if (host.connectionMode == ConnectionMode.USB) {
                    ConnectionMode.USB
                } else if (_isTlsActive.value) {
                    ConnectionMode.TLS
                } else {
                    host.connectionMode
                }

                _telemetry.value = TelemetrySnapshot(
                    fps = fps,
                    bitrateMbps = mbps,
                    latencyMs = rtt,
                    jitterMs = jitter,
                    droppedFrames = dropped,
                    connectionMode = effectiveMode,
                    codec = codecLabel,
                    resolution = host.resolution,
                    adaptiveTargetMbps = currentTargetMbps
                )
            }
        }

        videoJob.join()
        controlReadJob.cancel()
        audioJob?.cancel()
        pingAndAbrJob.cancel()
    }

    private fun enqueueControl(packet: ControlPacket) {
        if (controlOutput == null) return
        scope.launch(ioDispatcher) { sendControlImmediate(packet) }
    }

    private suspend fun sendControlImmediate(packet: ControlPacket): Boolean = withContext(ioDispatcher) {
        val output = controlOutput ?: return@withContext false
        runCatching {
            val encoded = DarkDeskProtocol.encodeControlPacket(packet)
            controlWriteMutex.withLock {
                output.write(encoded)
                output.flush()
            }
            true
        }.getOrDefault(false)
    }

    private fun unblockActiveSockets() {
        runCatching { audioSocket?.close() }
        runCatching { controlSocket?.close() }
        runCatching { videoSocket?.close() }
    }

    private suspend fun closeSockets() = withContext(ioDispatcher) {
        controlWriteMutex.withLock {
            runCatching { controlOutput?.close() }
            controlOutput = null
        }
        runCatching { audioSocket?.close() }
        audioSocket = null
        runCatching { controlSocket?.close() }
        controlSocket = null
        runCatching { videoSocket?.close() }
        videoSocket = null
    }

    private fun safeLogW(msg: String) {
        runCatching { Log.w(TAG, msg) }
    }

    companion object {
        private const val TAG = "DarkDeskClient"
        private const val RECONNECT_GRACE_MS = 15_000L
    }
}
