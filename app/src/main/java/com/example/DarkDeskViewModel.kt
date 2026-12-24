package com.example

import android.Manifest
import android.app.Application
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Base64
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.perf.ControlBatcher
import com.example.core.perf.PowerStatusHelper
import com.example.core.transport.LanUdpIdentityPacket
import com.example.core.transport.LanUdpTcpLinkProvider
import com.darkdesk.commanddeck.MacroButtonController
import com.darkdesk.commanddeck.MacroButtonUiState
import com.darkdesk.protocol.CommandExecutionStatus
import com.darkdesk.protocol.CommandHistoryEntry
import com.darkdesk.protocol.newExecId
import com.darkdesk.transport.CachedTrustedHost
import com.darkdesk.transport.FastPathTrustConnect
import com.darkdesk.transport.TrustedHostCache
import com.example.data.AccessRole
import com.example.data.ActionFeedbackBanner
import com.example.data.ActiveCallAlert
import com.example.data.AppNotificationFilterItem
import com.example.data.AuditLogEntry
import com.example.data.ClipboardHistoryEntry
import com.example.data.CommandOutputEntry
import com.example.data.CompanionActionButton
import com.example.data.CompanionPresets
import com.example.data.CompanionRepository
import com.example.data.DarkDeskDataStore
import com.example.data.DarkDeskPlugin
import com.example.data.DarkDeskSettings
import com.example.data.EcosystemPermissionStatus
import com.example.data.EcosystemServiceBridge
import com.example.data.FileDropRepository
import com.example.data.FileTransferProgress
import com.example.data.GitStatusState
import com.example.data.HostStatusSnapshot
import com.example.data.LinuxKeyCodes
import com.example.data.MacroActionType
import com.example.data.MacroExecutionState
import com.example.data.MacroOutputMode
import com.example.data.MacroShortcut
import com.example.data.MacroSyncQueueEntry
import com.example.data.MacroSyncRepository
import com.example.data.PairingVerificationRequest
import com.example.data.PhoneBatterySnapshot
import com.example.data.PomodoroState
import com.example.data.PortForwardRule
import com.example.data.PowerProfileOption
import com.example.data.QuickNoteItem
import com.example.data.ReceivedFileItem
import com.example.data.ReminderItem
import com.example.data.RemoteFsEntry
import com.example.data.SharedIncomingItem
import com.example.data.SmsMessageItem
import com.example.data.SmsThreadItem
import com.example.data.SshKeyEntry
import com.example.data.StatHistorySeries
import com.example.data.StatTileId
import com.example.data.TaskItem
import com.example.data.TextSnippet
import com.example.data.TrustedHost
import com.example.data.UnifiedMacro
import com.example.data.UnifiedMacroPresets
import com.example.data.V17JsonCodec
import com.example.data.V17LiveState
import com.example.data.WeeklyUsageSummary
import com.example.data.WolDevice
import com.example.media.LowLatencyAudioPlayer
import com.example.media.MediaCodecVideoDecoder
import com.example.media.NalRingBuffer
import com.example.network.BatteryPayload
import com.example.network.ConnectionMode
import com.example.network.ConnectionState
import com.example.network.ControlPacket
import com.example.network.DarkDeskClient
import com.example.network.DarkDeskProtocol
import com.example.network.DiscoveredHost
import com.example.network.HandshakeInfo
import com.example.network.MediaStatePayload
import com.example.network.NsdDiscoveryManager
import com.example.network.QrPairingPayload
import com.example.network.SessionTransportGuard
import com.example.network.SessionTransportMode
import com.example.network.SystemStatsPayload
import com.example.network.TelemetrySnapshot
import com.example.network.TlsManager
import com.example.network.UnifiedAutoConnector
import com.example.network.UsbTunnelDetector
import com.example.security.EncryptedVaultManager
import com.example.security.VaultFileEntry
import com.example.sensors.DarkDeskSensorHub
import com.example.services.BiometricAuthHelper
import com.example.services.CallMonitor
import com.example.services.DarkDeskConnectionService
import com.example.services.DarkDeskMediaService
import com.example.services.DarkDeskNotificationListener
import com.example.services.FindPhonePlayer
import com.example.services.PhoneBatteryMonitor
import com.example.data.NotificationDeckConfig
import com.example.data.NotificationDeckLiveState
import com.example.data.NotificationDeckRepository
import com.example.data.ShadeActionCatalog
import com.example.data.ShadePreset
import com.example.data.ShadeSlotFeedback
import com.example.data.ShadeStatMetric
import com.example.services.NotificationDeckBridge
import com.example.services.NotificationShadeRenderer
import com.example.services.QsTileBridge
import com.example.services.QsTileHelper
import com.example.services.SafFileBridgeServer
import com.example.services.SmsHelper
import com.example.services.V17ServiceBridge
import com.example.util.ClipboardSyncHelper
import com.example.util.HardwareDiagnosticReport
import com.example.util.HardwareSelfTest
import com.example.util.V17SystemHelpers
import com.example.widgets.DarkDeskWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared DarkDesk v1.6 ViewModel coordinating multi-device TLS sessions, discovery,
 * USB plug-and-play, QR/PIN/SHA-256 pairing, video/audio, file drop, Companion Mode,
 * and all modular KDE Connect-class ecosystem plugins.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DarkDeskViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val dataStore = DarkDeskDataStore(application)
    private val companionRepo = CompanionRepository(viewModelScope, dataStore)
    private val fileRepo = FileDropRepository(application)
    private val nsdDiscovery = NsdDiscoveryManager(application)
    private val usbDetector = UsbTunnelDetector()
    private val audioPlayer = LowLatencyAudioPlayer(appContext)
    private val findPhonePlayer = FindPhonePlayer(appContext)
    private val phoneBatteryMonitor = PhoneBatteryMonitor(appContext)
    private val callMonitor = CallMonitor(appContext)
    private val safBridge = SafFileBridgeServer(appContext)
    private val sensorHub = DarkDeskSensorHub(appContext)
    private val vaultManager = EncryptedVaultManager(appContext)
    private val transportGuard = SessionTransportGuard(appContext)
    private val macroSyncRepo = MacroSyncRepository(
        dataStore = dataStore,
        onSendPacket = { pkt ->
            if (connectionState.value is ConnectionState.Connected) {
                client.sendV17Packet(pkt)
                true
            } else {
                false
            }
        },
        onRefreshTiles = { QsTileHelper.requestRefreshAll(appContext) }
    )
    private val notificationDeckRepo = NotificationDeckRepository(appContext, dataStore)
    private val csvBuffer = V17StatsCsvBuffer()
    @Volatile private var lastUserActivityMs: Long = System.currentTimeMillis()
    @Volatile private var lastAlertEpochMs: Long = 0L

    var onRequestBiometricUnlock: ((onVerified: () -> Unit, onError: (String) -> Unit) -> Unit)? = null
    var onRequestPipMode: (() -> Unit)? = null

    private val sessionClients = ConcurrentHashMap<String, DarkDeskClient>()
    private val observedClientIds = ConcurrentHashMap.newKeySet<String>()
    private val _activeClient = MutableStateFlow(createClient())
    private val client: DarkDeskClient get() = _activeClient.value

    private val _activeHosts = MutableStateFlow<Map<String, DiscoveredHost>>(emptyMap())
    val activeHosts: StateFlow<Map<String, DiscoveredHost>> = _activeHosts.asStateFlow()

    private val _activeHostId = MutableStateFlow<String?>(null)
    val activeHostId: StateFlow<String?> = _activeHostId.asStateFlow()

    val videoRingBuffer: NalRingBuffer get() = client.videoRingBuffer

    private val clipboardHelper = ClipboardSyncHelper(application) { text ->
        if (settings.value.autoSyncClipboard &&
            !settings.value.clipboardPaused &&
            isPluginEnabled(DarkDeskPlugin.CLIPBOARD) &&
            connectionState.value is ConnectionState.Connected
        ) {
            client.sendClipboard(text)
            appendClipboardHistory(text)
        }
    }

    val settings: StateFlow<DarkDeskSettings> = dataStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DarkDeskSettings()
    )

    val macros: StateFlow<List<MacroShortcut>> = dataStore.macrosFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LinuxKeyCodes.defaultMacros()
    )

    val unifiedMacros: StateFlow<List<UnifiedMacro>> = dataStore.unifiedMacrosFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UnifiedMacroPresets.defaultCatalog()
    )

    val macroSyncQueue: StateFlow<List<MacroSyncQueueEntry>> = dataStore.macroSyncQueueFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val macroExecutionStates: StateFlow<Map<String, MacroExecutionState>> = macroSyncRepo.executionStates
    val macroLastSyncMs: StateFlow<Long?> = macroSyncRepo.lastSyncEpochMs
    val macroRevisionHash: StateFlow<String> = macroSyncRepo.activeRevisionHash

    // v2.7 Deterministic one-click button controller, L1 Fast-Path cache, PTY sheet & History
    private val macroButtonController = MacroButtonController(viewModelScope)
    val macroButtonStates: StateFlow<Map<String, MacroButtonUiState>> = macroButtonController.states
    private val trustedHostCache = TrustedHostCache(java.io.File(appContext.filesDir, "trusted_host_l1_cache.tsv"))
    private val _commandHistory = MutableStateFlow<List<CommandHistoryEntry>>(emptyList())
    val commandHistory: StateFlow<List<CommandHistoryEntry>> = _commandHistory.asStateFlow()
    private val _activePtyEntry = MutableStateFlow<CommandHistoryEntry?>(null)
    val activePtyEntry: StateFlow<CommandHistoryEntry?> = _activePtyEntry.asStateFlow()
    private val execIdToMacroId = java.util.concurrent.ConcurrentHashMap<String, String>()

    val notificationDeckConfig: StateFlow<NotificationDeckConfig> = notificationDeckRepo.configFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = NotificationDeckRepository.readFastSnapshot(appContext)
    )
    private val _notificationDeckLiveState = MutableStateFlow(
        NotificationDeckLiveState(isKeyguardLocked = NotificationShadeRenderer.isDeviceKeyguardLocked(appContext))
    )
    val notificationDeckLiveState: StateFlow<NotificationDeckLiveState> = _notificationDeckLiveState.asStateFlow()
    private val _isNotificationStudioOpen = MutableStateFlow(false)
    val isNotificationStudioOpen: StateFlow<Boolean> = _isNotificationStudioOpen.asStateFlow()

    val trustedHosts: StateFlow<List<TrustedHost>> = dataStore.trustedHostsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val mutedPackages: StateFlow<Set<String>> = dataStore.mutedNotificationPackagesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptySet()
    )

    val lastManualIp: StateFlow<String> = dataStore.lastManualIpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ""
    )

    val lastManualPort: StateFlow<Int> = dataStore.lastManualPortFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DarkDeskProtocol.DEFAULT_VIDEO_PORT
    )

    val discoveredHosts: StateFlow<List<DiscoveredHost>> = nsdDiscovery.hosts
    val isScanning: StateFlow<Boolean> = nsdDiscovery.isScanning
    val nsdError: StateFlow<String?> = nsdDiscovery.errorMessage
    val isUsbTunnelReady: StateFlow<Boolean> = usbDetector.isTunnelDetected
    val receivedFiles: StateFlow<List<ReceivedFileItem>> = fileRepo.files
    val activeFileTransfer: StateFlow<FileTransferProgress?> = fileRepo.activeTransfer
    val phoneBattery: StateFlow<PhoneBatterySnapshot> = phoneBatteryMonitor.battery

    val connectionState: StateFlow<ConnectionState> = _activeClient
        .flatMapLatest { it.connectionState }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ConnectionState.Disconnected)

    val telemetry: StateFlow<TelemetrySnapshot> = _activeClient
        .flatMapLatest { it.telemetry }
        .stateIn(viewModelScope, SharingStarted.Eagerly, TelemetrySnapshot())

    val isTlsActive: StateFlow<Boolean> = _activeClient
        .flatMapLatest { it.isTlsActive }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // Companion Mode StateFlows
    val systemStats: StateFlow<SystemStatsPayload?> = companionRepo.systemStats
    val statHistories: StateFlow<Map<StatTileId, StatHistorySeries>> = companionRepo.statHistories
    val batteryState: StateFlow<BatteryPayload?> = companionRepo.battery
    val mediaState: StateFlow<MediaStatePayload?> = companionRepo.mediaState
    val hostStatus: StateFlow<HostStatusSnapshot> = companionRepo.hostStatus
    val handshakeInfo: StateFlow<HandshakeInfo?> = companionRepo.handshakeInfo
    val actionFeedback: StateFlow<ActionFeedbackBanner?> = companionRepo.latestActionFeedback
    val pinnedStatTiles: StateFlow<List<StatTileId>> = companionRepo.pinnedStatTiles
    val companionActions: StateFlow<List<CompanionActionButton>> = companionRepo.actionButtons

    // v1.6 Ecosystem StateFlows
    private val _pendingPairing = MutableStateFlow<PairingVerificationRequest?>(null)
    val pendingPairing: StateFlow<PairingVerificationRequest?> = _pendingPairing.asStateFlow()

    private val _findPhoneActive = MutableStateFlow(false)
    val findPhoneActive: StateFlow<Boolean> = _findPhoneActive.asStateFlow()

    private val _commandOutput = MutableStateFlow<CommandOutputEntry?>(null)
    val commandOutput: StateFlow<CommandOutputEntry?> = _commandOutput.asStateFlow()

    private val _remoteFsPath = MutableStateFlow("/")
    val remoteFsPath: StateFlow<String> = _remoteFsPath.asStateFlow()

    private val _remoteFsEntries = MutableStateFlow<List<RemoteFsEntry>>(emptyList())
    val remoteFsEntries: StateFlow<List<RemoteFsEntry>> = _remoteFsEntries.asStateFlow()

    private val _remoteFsLoading = MutableStateFlow(false)
    val remoteFsLoading: StateFlow<Boolean> = _remoteFsLoading.asStateFlow()

    private val _smsThreads = MutableStateFlow<List<SmsThreadItem>>(emptyList())
    val smsThreads: StateFlow<List<SmsThreadItem>> = _smsThreads.asStateFlow()

    private val _smsMessages = MutableStateFlow<List<SmsMessageItem>>(emptyList())
    val smsMessages: StateFlow<List<SmsMessageItem>> = _smsMessages.asStateFlow()

    private val _installedApps = MutableStateFlow<List<AppNotificationFilterItem>>(emptyList())
    val installedApps: StateFlow<List<AppNotificationFilterItem>> = _installedApps.asStateFlow()

    private val _pendingShareItem = MutableStateFlow<SharedIncomingItem?>(null)
    val pendingShareItem: StateFlow<SharedIncomingItem?> = _pendingShareItem.asStateFlow()

    private val _activeCallAlert = MutableStateFlow<ActiveCallAlert?>(null)
    val activeCallAlert: StateFlow<ActiveCallAlert?> = _activeCallAlert.asStateFlow()

    private val _isPresenterOpen = MutableStateFlow(false)
    val isPresenterOpen: StateFlow<Boolean> = _isPresenterOpen.asStateFlow()

    private val _permissionStatus = MutableStateFlow(EcosystemPermissionStatus())
    val permissionStatus: StateFlow<EcosystemPermissionStatus> = _permissionStatus.asStateFlow()

    private val _hostLatencies = MutableStateFlow<Map<String, Int>>(emptyMap())
    val hostLatencies: StateFlow<Map<String, Int>> = _hostLatencies.asStateFlow()

    private val _isCanvasOpen = MutableStateFlow(false)
    val isCanvasOpen: StateFlow<Boolean> = _isCanvasOpen.asStateFlow()

    // v2.3.1 Command-First Auto-Connect & On-Demand Display state
    private val _sessionTransportMode = MutableStateFlow(SessionTransportMode.OFFLINE)
    val sessionTransportMode: StateFlow<SessionTransportMode> = _sessionTransportMode.asStateFlow()

    private val _isDisplayActive = MutableStateFlow(false)
    val isDisplayActive: StateFlow<Boolean> = _isDisplayActive.asStateFlow()

    private val _isHostSheetOpen = MutableStateFlow(false)
    val isHostSheetOpen: StateFlow<Boolean> = _isHostSheetOpen.asStateFlow()

    private val _autoConnectOnLaunch = MutableStateFlow(true)
    val autoConnectOnLaunch: StateFlow<Boolean> = _autoConnectOnLaunch.asStateFlow()

    private val _quickRunExecutionState = MutableStateFlow<MacroExecutionState?>(null)
    val quickRunExecutionState: StateFlow<MacroExecutionState?> = _quickRunExecutionState.asStateFlow()

    private val _activeTransportLabel = MutableStateFlow("")
    val activeTransportLabel: StateFlow<String> = _activeTransportLabel.asStateFlow()

    private val _lastMacroFeedback = MutableStateFlow<String?>(null)
    val lastMacroFeedback: StateFlow<String?> = _lastMacroFeedback.asStateFlow()

    private val _decoderSummary = MutableStateFlow(
        MediaCodecVideoDecoder.queryPreferredHardwareDecoder("video/avc")
    )
    val decoderSummary: StateFlow<String> = _decoderSummary.asStateFlow()

    // v1.7 Ultimate Suite StateFlows
    private val _v17State = MutableStateFlow(V17LiveState())
    val v17State: StateFlow<V17LiveState> = _v17State.asStateFlow()

    private val _activeHubSheet = MutableStateFlow<V17HubSheet?>(null)
    val activeHubSheet: StateFlow<V17HubSheet?> = _activeHubSheet.asStateFlow()

    private val _diagnosticReport = MutableStateFlow<HardwareDiagnosticReport?>(null)
    val diagnosticReport: StateFlow<HardwareDiagnosticReport?> = _diagnosticReport.asStateFlow()

    private val _isDiagnosticsRunning = MutableStateFlow(false)
    val isDiagnosticsRunning: StateFlow<Boolean> = _isDiagnosticsRunning.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _pendingTabSwitch = MutableStateFlow<Int?>(null)
    val pendingTabSwitch: StateFlow<Int?> = _pendingTabSwitch.asStateFlow()

    private val _vaultEntries = MutableStateFlow<List<VaultFileEntry>>(emptyList())
    val vaultEntries: StateFlow<List<VaultFileEntry>> = _vaultEntries.asStateFlow()

    val clipboardHistory: StateFlow<List<ClipboardHistoryEntry>> = dataStore.clipboardHistoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val textSnippets: StateFlow<List<TextSnippet>> = dataStore.textSnippetsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), V17JsonCodec.defaultSnippets())

    val wolDevices: StateFlow<List<WolDevice>> = dataStore.wolDevicesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tasks: StateFlow<List<TaskItem>> = dataStore.tasksFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val notes: StateFlow<List<QuickNoteItem>> = dataStore.notesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val reminders: StateFlow<List<ReminderItem>> = dataStore.remindersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val auditLog: StateFlow<List<AuditLogEntry>> = dataStore.auditLogFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val sshKeys: StateFlow<List<SshKeyEntry>> = dataStore.sshKeysFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val portForwards: StateFlow<List<PortForwardRule>> = dataStore.portForwardsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @Volatile
    private var didAutoUsbConnect = false
    private val audioVolumeBatcher = ControlBatcher<Float>(
        scope = viewModelScope,
        windowMs = 50L
    ) { clamped ->
        updateSettings { it.copy(audioVolume = clamped) }
    }

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            viewModelScope.launch {
                val ready = usbDetector.probeOnce()
                if (ready && settings.value.autoConnectOnUsbPlugIn &&
                    connectionState.value is ConnectionState.Disconnected
                ) {
                    connectUsb()
                }
            }
        }
    }

    // ── v2.0 Customizable Notification Shade Control Deck APIs ──
    fun openNotificationStudio() {
        _isNotificationStudioOpen.value = true
    }

    fun closeNotificationStudio() {
        _isNotificationStudioOpen.value = false
    }

    private fun startNotificationDeckObserver() {
        viewModelScope.launch {
            notificationDeckConfig.collect { cfg ->
                notificationDeckRepo.writeFastMirror(cfg)
                if (cfg.enabled) {
                    NotificationShadeRenderer.notifyThrottled(
                        appContext,
                        cfg,
                        _notificationDeckLiveState.value,
                        unifiedMacros.value,
                        force = true
                    )
                } else {
                    NotificationShadeRenderer.cancel(appContext)
                }
            }
        }
        viewModelScope.launch {
            systemStats.collect { st ->
                val prev = _notificationDeckLiveState.value
                val bat = batteryState.value
                val media = mediaState.value
                val connected = connectionState.value is ConnectionState.Connected
                val host = activeHosts.value[activeHostId.value]?.name
                    ?: trustedHosts.value.firstOrNull { it.id == activeHostId.value }?.name
                    ?: ""
                val next = prev.copy(
                    isConnected = connected,
                    hostName = host,
                    pingMs = telemetry.value.latencyMs.takeIf { it > 0 }?.toLong(),
                    cpuPercent = st?.cpu?.toInt(),
                    cpuTempC = st?.cpuTemp?.toInt(),
                    ramPercent = st?.ramPercent?.toInt(),
                    gpuPercent = st?.gpuUtil?.toInt(),
                    hostBatteryPercent = bat?.percent,
                    netDownKbps = st?.let { (it.netDownMbps * 1024f).toInt() },
                    netUpKbps = st?.let { (it.netUpMbps * 1024f).toInt() },
                    mediaTrack = media?.title.orEmpty(),
                    pairedHostCount = trustedHosts.value.size,
                    transportLabel = _activeTransportLabel.value,
                    isDisplayActive = _isDisplayActive.value
                )
                _notificationDeckLiveState.value = next
                val cfg = notificationDeckConfig.value
                if (cfg.enabled && (cfg.autoShowOnConnect || connected)) {
                    NotificationShadeRenderer.notifyThrottled(
                        appContext, cfg, next, unifiedMacros.value, force = false
                    )
                }
            }
        }
    }

    fun updateNotificationDeckConfig(transform: (NotificationDeckConfig) -> NotificationDeckConfig) {
        val next = transform(notificationDeckConfig.value)
        viewModelScope.launch {
            notificationDeckRepo.save(next)
        }
    }

    fun applyNotificationPreset(preset: ShadePreset) {
        viewModelScope.launch {
            notificationDeckRepo.applyPreset(notificationDeckConfig.value, preset)
        }
    }

    fun assignNotificationExpandedSlot(index: Int, actionId: String) {
        viewModelScope.launch {
            notificationDeckRepo.assignExpandedSlot(notificationDeckConfig.value, index, actionId)
        }
    }

    fun assignNotificationCollapsedSlot(index: Int, actionId: String) {
        viewModelScope.launch {
            notificationDeckRepo.assignCollapsedSlot(notificationDeckConfig.value, index, actionId)
        }
    }

    fun swapNotificationExpandedSlots(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            notificationDeckRepo.swapExpandedSlots(notificationDeckConfig.value, fromIndex, toIndex)
        }
    }

    fun toggleNotificationStatMetric(metric: ShadeStatMetric) {
        viewModelScope.launch {
            notificationDeckRepo.toggleStatMetric(notificationDeckConfig.value, metric)
        }
    }

    fun toggleShadeLock(locked: Boolean? = null) {
        val cfg = notificationDeckConfig.value
        val nextLocked = locked ?: !cfg.isShadeLocked
        val now = System.currentTimeMillis()
        NotificationDeckBridge.armedSlotKey = null
        _notificationDeckLiveState.value = _notificationDeckLiveState.value.copy(
            armedSlotKey = null,
            slotFeedback = emptyMap()
        )
        updateNotificationDeckConfig {
            it.copy(
                isShadeLocked = nextLocked,
                lastUnlockedAtMs = if (!nextLocked) now else it.lastUnlockedAtMs
            )
        }
    }

    fun pushNotificationDeckNow(force: Boolean = true): Boolean {
        val cfg = notificationDeckConfig.value
        val live = _notificationDeckLiveState.value.copy(
            isConnected = connectionState.value is ConnectionState.Connected,
            isKeyguardLocked = NotificationShadeRenderer.isDeviceKeyguardLocked(appContext),
            pairedHostCount = trustedHosts.value.size
        )
        _notificationDeckLiveState.value = live
        return NotificationShadeRenderer.notifyThrottled(
            appContext, cfg, live, unifiedMacros.value, force = force
        )
    }

    private fun cycleNotificationDeckHost() {
        val hosts = trustedHosts.value
        if (hosts.size < 2) return
        val currentIdx = hosts.indexOfFirst { it.id == activeHostId.value }.coerceAtLeast(0)
        val nextHost = hosts[(currentIdx + 1) % hosts.size]
        _notificationDeckLiveState.value = _notificationDeckLiveState.value.copy(
            hostName = nextHost.name,
            activeHostIndex = (currentIdx + 1) % hosts.size,
            pairedHostCount = hosts.size
        )
        pushNotificationDeckNow(force = true)
    }

    fun executeNotificationDeckAction(actionId: String, slotKey: String, confirmed: Boolean = false) {
        val spec = ShadeActionCatalog.resolve(actionId, unifiedMacros.value)
        if (spec.isMacroRef) {
            val macroId = actionId.removePrefix(ShadeActionCatalog.MACRO_PREFIX)
            val macro = unifiedMacros.value.firstOrNull { it.id == macroId }
            if (macro != null) {
                executeUnifiedMacro(macro, confirmed = confirmed, sourceSurface = "overlay_deck")
                flashDeckSlot(slotKey, ShadeSlotFeedback.SUCCESS)
                return
            }
        }
        val online = connectionState.value is ConnectionState.Connected ||
            connectionState.value is ConnectionState.LocalTestMode
        if (!online) {
            flashDeckSlot(slotKey, ShadeSlotFeedback.ERROR)
            return
        }
        when (spec.opcodeByte) {
            DarkDeskProtocol.TYPE_MEDIA_COMMAND -> {
                val cmdId = when (spec.commandPayload) {
                    "play_pause" -> DarkDeskProtocol.MEDIA_CMD_PLAY_PAUSE
                    "next" -> DarkDeskProtocol.MEDIA_CMD_NEXT
                    "prev" -> DarkDeskProtocol.MEDIA_CMD_PREV
                    "mute" -> DarkDeskProtocol.MEDIA_CMD_MUTE_TOGGLE
                    "volume_up", "volume_down" -> DarkDeskProtocol.MEDIA_CMD_VOLUME_SET
                    else -> DarkDeskProtocol.MEDIA_CMD_PLAY_PAUSE
                }
                val curVol = mediaState.value?.volume ?: 0.5f
                val targetVol = when (spec.commandPayload) {
                    "volume_up" -> (curVol + 0.1f).coerceIn(0f, 1f)
                    "volume_down" -> (curVol - 0.1f).coerceIn(0f, 1f)
                    else -> null
                }
                client.sendMediaCommand(cmdId = cmdId, volume = targetVol)
            }
            DarkDeskProtocol.TYPE_PANIC_LOCK -> triggerPanicLock("notif_shade")
            DarkDeskProtocol.TYPE_HOST_RECORD -> toggleHostRecording()
            DarkDeskProtocol.TYPE_HOST_SCREENSHOT -> requestHostScreenshot()
            DarkDeskProtocol.TYPE_CLIPBOARD -> {
                client.sendClipboard(clipboardHelper.readCurrentText().orEmpty())
            }
            DarkDeskProtocol.TYPE_DESKTOP_LOCK -> {
                client.sendV17Packet(ControlPacket.DesktopLock(spec.commandPayload, biometricVerified = confirmed))
            }
            DarkDeskProtocol.TYPE_KEY -> {
                client.sendKeyCombo(LinuxKeyCodes.keyCodeForName(spec.commandPayload), DarkDeskProtocol.MOD_CTRL)
            }
            DarkDeskProtocol.TYPE_MACRO_COMMAND_EXECUTE -> {
                client.sendV17Packet(ControlPacket.MacroCommandExecute(spec.commandPayload, confirmed = confirmed, sourceSurface = "overlay_deck"))
            }
            else -> {
                client.sendActionTrigger(spec.commandPayload, confirmed = confirmed)
            }
        }
        flashDeckSlot(slotKey, ShadeSlotFeedback.SUCCESS)
    }

    private fun flashDeckSlot(slotKey: String, feedback: ShadeSlotFeedback) {
        val prev = _notificationDeckLiveState.value
        val updated = prev.copy(
            slotFeedback = prev.slotFeedback + (slotKey to feedback),
            armedSlotKey = null,
            lastFeedbackAtMs = System.currentTimeMillis()
        )
        _notificationDeckLiveState.value = updated
        NotificationShadeRenderer.notifyThrottled(
            appContext, notificationDeckConfig.value, updated, unifiedMacros.value, force = true
        )
        viewModelScope.launch {
            delay(1_800L)
            val cur = _notificationDeckLiveState.value
            if (cur.slotFeedback[slotKey] == feedback) {
                val cleared = cur.copy(slotFeedback = cur.slotFeedback - slotKey)
                _notificationDeckLiveState.value = cleared
                NotificationShadeRenderer.notifyThrottled(
                    appContext, notificationDeckConfig.value, cleared, unifiedMacros.value, force = true
                )
            }
        }
    }

    init {
        attachClientCollectors(_activeClient.value, isPrimaryInit = true)
        nsdDiscovery.startDiscovery()
        clipboardHelper.start()
        phoneBatteryMonitor.start()
        registerUsbReceiver()
        bindEcosystemBridge()
        refreshPermissionStatus()
        startCallMonitorIfPermitted()
        bindV17AutomationBridge()
        refreshCalendarEvents()
        refreshVaultEntries()

        viewModelScope.launch { usbDetector.monitorLoop() }

        // Periodic v1.7 ticker: Pomodoro, Meeting timer, Recording timer, inactivity lock, widget refresh
        viewModelScope.launch {
            var tickCount = 0
            while (isActive) {
                delay(1_000L)
                tickCount++
                val s = _v17State.value
                var updated = s
                if (s.pomodoro.running) {
                    val nextRem = s.pomodoro.remainingSeconds - 1
                    updated = if (nextRem <= 0) {
                        val nextPhase = if (s.pomodoro.phase == "focus") "break" else "focus"
                        val nextCycles = if (s.pomodoro.phase == "focus") s.pomodoro.completedCycles + 1 else s.pomodoro.completedCycles
                        val nextDuration = if (nextPhase == "focus") 25 * 60 else 5 * 60
                        updated.copy(pomodoro = PomodoroState(nextPhase, false, nextDuration, nextCycles))
                    } else {
                        updated.copy(pomodoro = s.pomodoro.copy(remainingSeconds = nextRem))
                    }
                    if (nextRem <= 0 && connectionState.value is ConnectionState.Connected) {
                        val p = updated.pomodoro
                        client.sendV17Packet(ControlPacket.PomodoroSync(p.phase, p.running, p.remainingSeconds, p.completedCycles))
                    }
                }
                if (s.recordingActive) {
                    updated = updated.copy(recordingElapsedSec = s.recordingElapsedSec + 1L)
                }
                if (s.meetingActive) {
                    updated = updated.copy(meetingElapsedSec = s.meetingElapsedSec + 1L)
                }
                if (updated !== s) _v17State.value = updated

                // Inactivity lock check every 10s
                if (tickCount % 10 == 0) {
                    val prefs = settings.value
                    val idleMin = (System.currentTimeMillis() - lastUserActivityMs) / 60_000L
                    if (prefs.appLockEnabled && prefs.inactivityTimeoutMin > 0 && idleMin >= prefs.inactivityTimeoutMin) {
                        _v17State.value = _v17State.value.copy(appLocked = true)
                    }
                    val unprotected = V17SystemHelpers.isUnprotectedWifi(appContext)
                    if (unprotected != _v17State.value.publicWifiWarning) {
                        _v17State.value = _v17State.value.copy(publicWifiWarning = unprotected)
                    }
                }
            }
        }

        // Pre-connect TCP latency pings for discovered mDNS hosts
        viewModelScope.launch {
            nsdDiscovery.hosts.collect { hosts ->
                hosts.forEach { host ->
                    launch {
                        val ms = client.measureTcpLatencyMs(host.ipAddress, host.videoPort)
                        if (ms != null) {
                            _hostLatencies.value = _hostLatencies.value + (host.id to ms)
                        }
                    }
                }
            }
        }

        // Refresh decoder info & audio volume when settings change
        viewModelScope.launch {
            settings.collect { s ->
                audioPlayer.setVolume(if (s.audioReceiverEnabled) s.audioVolume else 0f)
                _decoderSummary.value = MediaCodecVideoDecoder.queryPreferredHardwareDecoder(s.videoCodec.mimeType)
                refreshPermissionStatus()
                if (s.appLockEnabled && !_v17State.value.appLocked && (System.currentTimeMillis() - lastUserActivityMs) > s.inactivityTimeoutMin * 60_000L) {
                    _v17State.value = _v17State.value.copy(appLocked = true)
                }
            }
        }

        // Mirror active connection state into Companion health & foreground service
        viewModelScope.launch {
            combine(connectionState, isTlsActive, _activeHosts) { state, tls, hosts ->
                Triple(state, tls, hosts.size)
            }.collect { (state, tls, count) ->
                when (state) {
                    is ConnectionState.Connected -> {
                        transportGuard.acquireLowLatencyLock()
                        companionRepo.markHostSeen()
                        val mode = if (tls) "TLS" else state.host.connectionMode.label
                        val label = if (count > 1) "$count hosts · $mode" else "${state.host.name} · $mode"
                        DarkDeskConnectionService.start(appContext, label)
                        QsTileHelper.requestRefreshAll(appContext)
                        if (settings.value.audioReceiverEnabled) {
                            val vol = settings.value.audioVolume
                            viewModelScope.launch(Dispatchers.IO) { audioPlayer.start(vol) }
                        }
                        viewModelScope.launch(Dispatchers.IO) { macroSyncRepo.flushOfflineQueue() }
                        val safUri = settings.value.safTreeUri
                        if (safUri.isNotBlank() && isPluginEnabled(DarkDeskPlugin.SFTP)) {
                            viewModelScope.launch(Dispatchers.IO) { startSafBridgeAndAdvertise(safUri) }
                        }
                    }
                    is ConnectionState.Disconnected, is ConnectionState.Error -> {
                        companionRepo.markHostDisconnected()
                        QsTileHelper.requestRefreshAll(appContext)
                        val anyAlive = sessionClients.values.any {
                            val s = it.connectionState.value
                            s is ConnectionState.Connected || s is ConnectionState.Connecting || s is ConnectionState.Reconnecting
                        }
                        if (!anyAlive) {
                            transportGuard.releaseLowLatencyLock()
                            viewModelScope.launch(Dispatchers.IO) { audioPlayer.stop() }
                            DarkDeskConnectionService.stop(appContext)
                            DarkDeskMediaService.stop(appContext)
                            safBridge.stop()
                        }
                    }
                    else -> Unit
                }
            }
        }

        // Periodic host staleness monitor (adapts cadence under Battery Saver / low battery / low-RAM)
        viewModelScope.launch {
            while (isActive) {
                companionRepo.evaluateHostHealth(isConnected = connectionState.value is ConnectionState.Connected)
                delay(PowerStatusHelper.recommendedStatsIntervalMs(appContext))
            }
        }

        // USB auto-connect on launch if enabled and tunnel detected (never hijack active/manual session)
        viewModelScope.launch {
            val prefs = dataStore.settingsFlow.first()
            if (prefs.autoConnectOnUsbPlugIn &&
                !didAutoUsbConnect &&
                _activeHostId.value == null &&
                connectionState.value is ConnectionState.Disconnected &&
                usbDetector.probeOnce() &&
                !didAutoUsbConnect &&
                _activeHostId.value == null &&
                connectionState.value is ConnectionState.Disconnected
            ) {
                didAutoUsbConnect = true
                connectUsb()
            }
        }
    }

    private fun createClient(): DarkDeskClient = DarkDeskClient(
        scope = viewModelScope,
        onVerifyTlsCert = { host, fingerprintHex, sixDigits ->
            if (Looper.myLooper() == Looper.getMainLooper()) {
                return@DarkDeskClient false
            }
            val latch = CountDownLatch(1)
            val accepted = AtomicBoolean(false)
            lateinit var req: PairingVerificationRequest
            req = PairingVerificationRequest(
                hostId = host.id,
                hostName = host.name,
                ipAddress = host.ipAddress,
                verificationCode = TlsManager.shortDisplayCode(sixDigits),
                sha256Fingerprint = fingerprintHex.take(24).uppercase(),
                onDecision = { ok ->
                    accepted.set(ok)
                    _pendingPairing.compareAndSet(req, null)
                    latch.countDown()
                }
            )
            _pendingPairing.value = req
            try {
                val completed = runCatching { latch.await(45, TimeUnit.SECONDS) }.getOrDefault(false)
                completed && accepted.get()
            } finally {
                _pendingPairing.compareAndSet(req, null)
            }
        },
        onTlsPinConfirmed = { host, fingerprintHex ->
            viewModelScope.launch {
                val existing = trustedHosts.value.firstOrNull { it.id == host.id || it.ipAddress == host.ipAddress }
                dataStore.upsertTrustedHost(
                    TrustedHost(
                        id = existing?.id ?: host.id,
                        name = host.name,
                        ipAddress = host.ipAddress,
                        videoPort = host.videoPort,
                        controlPort = host.controlPort,
                        audioPort = host.audioPort,
                        pin = existing?.pin.orEmpty(),
                        lastConnectedMillis = System.currentTimeMillis(),
                        sha256Pin = fingerprintHex,
                        enabledPlugins = existing?.enabledPlugins ?: DarkDeskPlugin.defaultIds(),
                        tlsEnabled = true
                    )
                )
            }
        }
    )

    private fun attachClientCollectors(target: DarkDeskClient, isPrimaryInit: Boolean = false) {
        val key = System.identityHashCode(target).toString()
        if (!isPrimaryInit && !observedClientIds.add(key)) return
        if (isPrimaryInit) observedClientIds.add(key)

        viewModelScope.launch {
            target.incomingClipboard.collect { remoteText ->
                if (target === _activeClient.value &&
                    settings.value.autoSyncClipboard &&
                    !settings.value.clipboardPaused &&
                    isPluginEnabled(DarkDeskPlugin.CLIPBOARD)
                ) {
                    clipboardHelper.applyRemoteText(remoteText)
                    appendClipboardHistory(remoteText)
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            target.incomingFileChunks.collect { chunk ->
                val saved = fileRepo.handleIncomingChunk(chunk)
                if (saved != null) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(appContext, "Received ${saved.name}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            target.audioFrames.collect { frame ->
                if (target === _activeClient.value && settings.value.audioReceiverEnabled) {
                    audioPlayer.writePcmFrame(frame)
                }
            }
        }
        viewModelScope.launch {
            target.incomingSystemStats.collect { stats ->
                if (target === _activeClient.value) {
                    companionRepo.onSystemStats(stats)
                    val cpuInt = stats.cpu.toInt()
                    val ramInt = stats.ramPercent.toInt()
                    val rtt = telemetry.value.latencyMs
                    csvBuffer.append(cpuInt, ramInt, rtt)
                    DarkDeskWidgetUpdater.saveAndPush(
                        context = appContext,
                        status = if (connectionState.value is ConnectionState.Connected) "Connected" else "Offline",
                        cpuPercent = cpuInt,
                        ramPercent = ramInt,
                        batteryPercent = batteryState.value?.percent
                    )
                    evaluateHealthThresholds(stats)
                }
            }
        }
        viewModelScope.launch {
            target.incomingBattery.collect { bat ->
                if (target === _activeClient.value) {
                    companionRepo.onBattery(bat)
                    DarkDeskWidgetUpdater.saveAndPush(
                        context = appContext,
                        status = if (connectionState.value is ConnectionState.Connected) "Connected" else "Offline",
                        cpuPercent = systemStats.value?.cpu?.toInt(),
                        ramPercent = systemStats.value?.ramPercent?.toInt(),
                        batteryPercent = bat.percent
                    )
                }
            }
        }
        viewModelScope.launch {
            target.incomingMediaState.collect { media ->
                if (target === _activeClient.value) {
                    companionRepo.onMediaState(media)
                    if (isPluginEnabled(DarkDeskPlugin.MEDIA) && media.title.isNotBlank()) {
                        DarkDeskMediaService.update(
                            context = appContext,
                            title = media.title,
                            artist = media.artist,
                            album = media.album,
                            playing = media.playing,
                            posMs = media.positionMs,
                            durMs = media.durationMs,
                            artB64 = media.artBase64Jpeg
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            target.incomingActionResults.collect { result ->
                if (target === _activeClient.value) {
                    companionRepo.onActionResult(result)
                    if (result.message.isNotBlank()) {
                        _commandOutput.value = CommandOutputEntry(
                            actionId = result.actionId,
                            isOk = result.isOk,
                            output = result.message
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            target.heartbeatRttMs.collect { rtt ->
                if (target === _activeClient.value) companionRepo.markHostSeen(rttMs = rtt)
            }
        }
        viewModelScope.launch {
            target.handshakeInfo.collect { info ->
                if (target === _activeClient.value) {
                    if (info != null) companionRepo.onHandshake(info)
                    else companionRepo.clearHandshake()
                }
            }
        }
        // v1.6 Ecosystem incoming packet handlers
        viewModelScope.launch {
            target.incomingNotificationDismiss.collect { id ->
                if (isPluginEnabled(DarkDeskPlugin.NOTIFICATIONS)) {
                    EcosystemServiceBridge.onRemoteDismissRequest?.invoke(id)
                }
            }
        }
        viewModelScope.launch {
            target.incomingNotificationAction.collect { action ->
                if (isPluginEnabled(DarkDeskPlugin.NOTIFICATIONS)) {
                    EcosystemServiceBridge.onRemoteActionRequest?.invoke(
                        action.id,
                        action.actionIndex,
                        action.replyText
                    )
                }
            }
        }
        viewModelScope.launch {
            target.incomingShareContent.collect { shared ->
                if (!isPluginEnabled(DarkDeskPlugin.SHARE)) return@collect
                when (shared.kind) {
                    "url" -> if (DarkDeskProtocol.isAllowedWebUrl(shared.content)) {
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(shared.content))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            appContext.startActivity(intent)
                        }.onFailure {
                            Toast.makeText(appContext, "Cannot open URL", Toast.LENGTH_SHORT).show()
                        }
                    }
                    "text" -> {
                        clipboardHelper.applyRemoteText(shared.content)
                        Toast.makeText(appContext, "Received text", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        viewModelScope.launch {
            target.incomingFindPhone.collect { active ->
                if (!isPluginEnabled(DarkDeskPlugin.FIND_PHONE)) return@collect
                _findPhoneActive.value = active
                if (active) findPhonePlayer.startRinging(settings.value.pingToneUri)
                else findPhonePlayer.stop()
            }
        }
        viewModelScope.launch {
            target.incomingPing.collect { msg ->
                if (!isPluginEnabled(DarkDeskPlugin.PING)) return@collect
                findPhonePlayer.playPingChime(settings.value.pingToneUri)
                Toast.makeText(appContext, msg.ifBlank { "Ping received" }, Toast.LENGTH_SHORT).show()
            }
        }
        viewModelScope.launch {
            target.incomingRemoteFs.collect { packet ->
                handleIncomingRemoteFs(packet)
            }
        }
        viewModelScope.launch {
            target.incomingSmsSyncRequest.collect { req ->
                if (!isPluginEnabled(DarkDeskPlugin.SMS)) return@collect
                viewModelScope.launch(Dispatchers.IO) {
                    when (req.op) {
                        "threads", "list" -> pushSmsThreadsToHost(target)
                        "messages" -> pushSmsMessagesToHost(target, req.threadId)
                    }
                }
            }
        }
        viewModelScope.launch {
            target.incomingSmsSend.collect { sms ->
                if (!isPluginEnabled(DarkDeskPlugin.SMS)) return@collect
                val sent = SmsHelper.sendSms(appContext, sms.address, sms.body)
                Toast.makeText(appContext, if (sent) "SMS sent" else "SMS failed", Toast.LENGTH_SHORT).show()
            }
        }
        viewModelScope.launch {
            target.incomingCallEvent.collect { call ->
                if (!isPluginEnabled(DarkDeskPlugin.CALLS)) return@collect
                if (call.muteCmd) {
                    callMonitor.silenceRinger()
                    Toast.makeText(appContext, "Call silenced", Toast.LENGTH_SHORT).show()
                }
            }
        }
        // v1.7 Ultimate Suite incoming packet router (0x20-0x4C)
        viewModelScope.launch {
            target.incomingV17Packets.collect { packet ->
                if (target === _activeClient.value) handleIncomingV17(packet)
            }
        }
    }

    private fun bindEcosystemBridge() {
        EcosystemServiceBridge.mutedPackagesProvider = { mutedPackages.value }
        EcosystemServiceBridge.notificationsEnabledProvider = {
            isPluginEnabled(DarkDeskPlugin.NOTIFICATIONS)
        }
        EcosystemServiceBridge.onNotificationPosted = { payload, _ ->
            sessionClients.values.forEach { it.sendNotificationPost(payload) }
        }
        EcosystemServiceBridge.onNotificationDismissed = { id ->
            sessionClients.values.forEach { it.sendNotificationDismiss(id) }
        }
        EcosystemServiceBridge.onMediaSessionCommand = { cmd, posMs ->
            if (connectionState.value is ConnectionState.Connected) {
                client.sendMediaCommand(cmdId = cmd, positionMs = posMs)
            }
        }
        EcosystemServiceBridge.onStopFindPhoneRequest = {
            stopFindPhone()
        }
        QsTileBridge.isHostConnected = { connectionState.value is ConnectionState.Connected }
        QsTileBridge.executionStateFor = { id -> macroSyncRepo.executionStates.value[id] }
        QsTileBridge.onExecuteMacro = { macro, confirmed, sourceSurface ->
            executeUnifiedMacro(macro, confirmed = confirmed, sourceSurface = sourceSurface)
        }
        NotificationDeckBridge.onExecuteAction = { actionId, slotKey, confirmed ->
            executeNotificationDeckAction(actionId, slotKey, confirmed)
        }
        NotificationDeckBridge.onToggleLock = { toggleShadeLock() }
        NotificationDeckBridge.onRefreshRequested = { pushNotificationDeckNow(force = true) }
        NotificationDeckBridge.onCycleHostRequested = { cycleNotificationDeckHost() }
        NotificationDeckBridge.onExtendScreenRequested = {
            toggleDisplaySession(DarkDeskProtocol.DISPLAY_ACTION_START_EXTEND)
        }
        NotificationDeckBridge.onScreenLockChanged = { isLocked ->
            _notificationDeckLiveState.value = _notificationDeckLiveState.value.copy(isKeyguardLocked = isLocked)
        }
        startNotificationDeckObserver()
        if (_autoConnectOnLaunch.value) {
            runUnifiedAutoConnect()
        }
    }

    private fun registerUsbReceiver() {
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_ACCESSORY_ATTACHED)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appContext.registerReceiver(usbReceiver, filter)
            }
        }
    }

    fun startCallMonitorIfPermitted() {
        callMonitor.stop()
        callMonitor.start { alert ->
            _activeCallAlert.value = if (alert.state == "idle") null else alert
            if (isPluginEnabled(DarkDeskPlugin.CALLS)) {
                sessionClients.values.forEach {
                    it.sendCallEvent(state = alert.state, number = alert.number, name = alert.displayName)
                }
            }
        }
    }

    fun refreshPermissionStatus() {
        val flat = Settings.Secure.getString(appContext.contentResolver, "enabled_notification_listeners").orEmpty()
        val myComponent = ComponentName(appContext, DarkDeskNotificationListener::class.java).flattenToString()
        val notifListenerOk = flat.contains(myComponent) || flat.contains(DarkDeskNotificationListener::class.java.simpleName)
        val postNotifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        val phoneOk = ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        _permissionStatus.value = EcosystemPermissionStatus(
            notificationListenerGranted = notifListenerOk,
            smsGranted = SmsHelper.hasReadPermission(appContext) && SmsHelper.hasSendPermission(appContext),
            phoneStateGranted = phoneOk,
            postNotificationsGranted = postNotifOk,
            safFolderSelected = settings.value.safTreeUri.isNotBlank(),
            biometricAvailable = BiometricAuthHelper.isAvailable(appContext)
        )
    }

    fun openNotificationListenerSettings() {
        runCatching {
            appContext.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val pm = appContext.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(intent, 0)
            val muted = mutedPackages.value
            val items = resolved
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == appContext.packageName) return@mapNotNull null
                    val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
                    AppNotificationFilterItem(pkg, label, pkg in muted)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
            _installedApps.value = items
        }
    }

    fun toggleMutedPackage(packageName: String) {
        viewModelScope.launch {
            dataStore.toggleMutedPackage(packageName)
            val nextMuted = mutedPackages.value
            _installedApps.value = _installedApps.value.map {
                if (it.packageName == packageName) it.copy(muted = packageName !in nextMuted || !it.muted) else it
            }
            loadInstalledApps()
        }
    }

    fun isPluginEnabled(plugin: DarkDeskPlugin): Boolean {
        val activeId = _activeHostId.value
        val host = trustedHosts.value.firstOrNull { it.id == activeId }
        return host?.enabledPlugins?.contains(plugin.id) ?: (plugin.id in DarkDeskPlugin.defaultIds())
    }

    fun toggleHostPlugin(hostId: String, plugin: DarkDeskPlugin) {
        val host = trustedHosts.value.firstOrNull { it.id == hostId } ?: return
        val next = host.enabledPlugins.toMutableSet()
        if (!next.add(plugin.id)) next.remove(plugin.id)
        viewModelScope.launch {
            dataStore.updateHostPlugins(hostId, next)
        }
    }

    fun setSafTreeUri(uri: Uri) {
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        val uriString = uri.toString()
        updateSettings { it.copy(safTreeUri = uriString) }
        if (connectionState.value is ConnectionState.Connected) {
            startSafBridgeAndAdvertise(uriString)
        }
        refreshPermissionStatus()
    }

    private fun startSafBridgeAndAdvertise(treeUriString: String) {
        val token = safBridge.start(treeUriString, DarkDeskProtocol.DEFAULT_SFTP_PORT) ?: return
        sessionClients.values.forEach {
            it.sendSftpInfo(
                port = DarkDeskProtocol.DEFAULT_SFTP_PORT,
                user = "darkdesk",
                token = token,
                rootPath = "/shared"
            )
        }
    }

    fun toggleDiscovery() {
        if (isScanning.value) nsdDiscovery.stopDiscovery() else nsdDiscovery.restartDiscovery()
    }

    fun refreshDiscoveryAndUsb() {
        nsdDiscovery.restartDiscovery()
        viewModelScope.launch { usbDetector.probeOnce() }
    }

    fun connectUsb() = connectHost(usbDetector.buildUsbHost())

    fun connectTrustedHost(trusted: TrustedHost) {
        val host = DiscoveredHost(
            id = trusted.id,
            name = trusted.name,
            ipAddress = trusted.ipAddress,
            videoPort = trusted.videoPort,
            controlPort = trusted.controlPort,
            audioPort = trusted.audioPort,
            resolution = settings.value.resolvedResolutionLabel,
            distroHint = "Trusted Host",
            connectionMode = if (trusted.ipAddress == DarkDeskProtocol.USB_LOOPBACK_HOST) {
                ConnectionMode.USB
            } else if (trusted.tlsEnabled) {
                ConnectionMode.TLS
            } else {
                ConnectionMode.WIFI
            },
            hostVersion = if (trusted.tlsEnabled) AppVersion.APP_VERSION else "",
            tlsSupported = trusted.tlsEnabled,
            sha256Pin = trusted.sha256Pin
        )
        connectHost(host, pin = trusted.pin)
    }

    fun connectFromQr(payload: QrPairingPayload) {
        val host = DiscoveredHost(
            id = payload.deviceId.ifBlank { "qr_${payload.ip}_${payload.videoPort}" },
            name = payload.hostName,
            ipAddress = payload.ip,
            videoPort = payload.videoPort,
            controlPort = payload.ctrlPort,
            audioPort = payload.audioPort,
            resolution = settings.value.resolvedResolutionLabel,
            distroHint = "QR Paired (${payload.version})",
            connectionMode = if (payload.ip == DarkDeskProtocol.USB_LOOPBACK_HOST) {
                ConnectionMode.USB
            } else if (payload.tls) {
                ConnectionMode.TLS
            } else {
                ConnectionMode.WIFI
            },
            pinRequired = payload.pin.isNotEmpty(),
            hostVersion = payload.version,
            tlsSupported = payload.tls,
            sha256Pin = payload.sha256Pin,
            deviceId = payload.deviceId
        )
        connectHost(host, pin = payload.pin)
    }

    fun connectHost(host: DiscoveredHost, pin: String = "", openCanvas: Boolean = true) {
        didAutoUsbConnect = true
        val current = settings.value
        val existingTrusted = trustedHosts.value.firstOrNull {
            it.id == host.id || (it.ipAddress == host.ipAddress && it.videoPort == host.videoPort)
        }
        val targetPlugins = existingTrusted?.enabledPlugins ?: DarkDeskPlugin.defaultIds()
        val resolvedHost = host.copy(
            sha256Pin = host.sha256Pin.ifBlank { existingTrusted?.sha256Pin.orEmpty() }
        )

        val targetClient = sessionClients.getOrPut(resolvedHost.id) {
            createClient().also { attachClientCollectors(it) }
        }
        _activeClient.value = targetClient
        _activeHostId.value = resolvedHost.id
        _activeHosts.value = _activeHosts.value + (resolvedHost.id to resolvedHost)

        targetClient.connect(
            host = resolvedHost,
            codecLabel = current.videoCodec.label.substringBefore(" "),
            baseBitrateMbps = current.bitrateMbps,
            adaptiveBitrate = current.adaptiveBitrate,
            audioEnabled = current.audioReceiverEnabled,
            autoReconnect = current.autoReconnect,
            preferTls = current.tlsPreferred && resolvedHost.tlsSupported,
            enabledPlugins = targetPlugins.toList(),
            localDeviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        )
        viewModelScope.launch {
            dataStore.upsertTrustedHost(
                TrustedHost(
                    id = resolvedHost.id,
                    name = resolvedHost.name,
                    ipAddress = resolvedHost.ipAddress,
                    videoPort = resolvedHost.videoPort,
                    controlPort = resolvedHost.controlPort,
                    audioPort = resolvedHost.audioPort,
                    pin = pin.ifBlank { existingTrusted?.pin.orEmpty() },
                    lastConnectedMillis = System.currentTimeMillis(),
                    sha256Pin = resolvedHost.sha256Pin,
                    enabledPlugins = targetPlugins,
                    tlsEnabled = resolvedHost.tlsSupported
                )
            )
        }
        if (openCanvas) {
            _isCanvasOpen.value = true
        }
    }

    fun switchActiveHost(hostId: String) {
        val target = sessionClients[hostId] ?: return
        _activeHostId.value = hostId
        _activeClient.value = target
        _remoteFsEntries.value = emptyList()
        _remoteFsPath.value = "/"
    }

    fun retryActiveHost() {
        val activeId = _activeHostId.value ?: return
        val host = _activeHosts.value[activeId] ?: return
        connectHost(host, openCanvas = true)
    }

    fun disconnectHost(hostId: String) {
        val removed = sessionClients.remove(hostId)
        removed?.disconnect()
        _activeHosts.value = _activeHosts.value - hostId
        if (_activeHostId.value == hostId) {
            val next = _activeHosts.value.keys.firstOrNull()
            _activeHostId.value = next
            if (next != null && sessionClients[next] != null) {
                _activeClient.value = sessionClients[next]!!
            } else {
                _isCanvasOpen.value = false
                viewModelScope.launch(Dispatchers.IO) { audioPlayer.stop() }
                DarkDeskConnectionService.stop(appContext)
                DarkDeskMediaService.stop(appContext)
            }
        }
        resetMacroButtonGlows()
    }

    fun connectManual(ip: String, videoPort: Int, resolution: String, pin: String = "") {
        val trimmedIp = ip.trim()
        val safePort = videoPort.coerceIn(1, 65533)
        viewModelScope.launch { dataStore.saveLastManualTarget(trimmedIp, safePort) }
        val manualHost = DiscoveredHost(
            id = "manual_${trimmedIp}_$safePort",
            name = trimmedIp,
            ipAddress = trimmedIp,
            videoPort = safePort,
            controlPort = safePort + 1,
            audioPort = safePort + 2,
            resolution = resolution.ifBlank { settings.value.resolvedResolutionLabel },
            distroHint = "Manual TCP",
            connectionMode = if (trimmedIp == DarkDeskProtocol.USB_LOOPBACK_HOST) {
                ConnectionMode.USB
            } else if (settings.value.tlsPreferred) {
                ConnectionMode.TLS
            } else {
                ConnectionMode.WIFI
            },
            tlsSupported = settings.value.tlsPreferred
        )
        connectHost(manualHost, pin = pin)
    }

    fun launchLocalTestCanvas() {
        client.enterLocalTestMode(settings.value.videoCodec.label.substringBefore(" "))
        _isCanvasOpen.value = true
    }

    fun closeCanvasAndDisconnect() {
        _isCanvasOpen.value = false
        viewModelScope.launch(Dispatchers.IO) { audioPlayer.stop() }
        val activeId = _activeHostId.value
        if (activeId != null) {
            disconnectHost(activeId)
        } else {
            client.disconnect()
        }
    }

    fun minimizeCanvas() {
        _isCanvasOpen.value = false
        if (_isDisplayActive.value) {
            _isDisplayActive.value = false
            client.sendV17Packet(
                ControlPacket.DisplaySessionControl(action = DarkDeskProtocol.DISPLAY_ACTION_STOP)
            )
            if (connectionState.value is ConnectionState.Connected) {
                _sessionTransportMode.value = SessionTransportMode.CONTROL_ACTIVE
            } else {
                _sessionTransportMode.value = SessionTransportMode.OFFLINE
            }
            pushNotificationDeckNow(force = true)
        }
    }

    // ── v2.3.1 Command-First Auto-Connect, Host Sheet & On-Demand Display APIs ──
    fun openHostSheet() {
        _isHostSheetOpen.value = true
    }

    fun closeHostSheet() {
        _isHostSheetOpen.value = false
    }

    fun setAutoConnectOnLaunch(enabled: Boolean) {
        _autoConnectOnLaunch.value = enabled
        if (enabled && connectionState.value is ConnectionState.Disconnected) {
            runUnifiedAutoConnect()
        }
    }

    fun runUnifiedAutoConnect() {
        if (connectionState.value is ConnectionState.Connected ||
            connectionState.value is ConnectionState.Connecting
        ) return
        viewModelScope.launch {
            _sessionTransportMode.value = SessionTransportMode.CONNECTING
            val usbCandidate = if (usbDetector.isTunnelDetected.value) usbDetector.buildUsbHost() else null
            val mdnsCandidates = discoveredHosts.value
            val trustedCandidates = trustedHosts.value.map { t ->
                DiscoveredHost(
                    id = t.id,
                    name = t.name,
                    ipAddress = t.ipAddress,
                    videoPort = t.videoPort,
                    controlPort = t.controlPort,
                    audioPort = t.audioPort,
                    tlsSupported = t.tlsEnabled,
                    sha256Pin = t.sha256Pin
                )
            }
            val candidates = UnifiedAutoConnector.buildCandidates(
                usbHost = usbCandidate,
                mdnsHosts = mdnsCandidates,
                trustedHosts = trustedCandidates
            )
            val wifiNetwork = UnifiedAutoConnector.findActiveWifiNetwork(getApplication())
            // v2.7 Parallel Happy Eyeballs fast-path race for cached trusted PCs
            val cachedEntries = trustedHostCache.listMostRecent()
                .ifEmpty {
                    trustedHosts.value.map { t ->
                        CachedTrustedHost(
                            deviceId = t.id,
                            hostName = t.name,
                            spkiPin = t.sha256Pin,
                            lastIp = t.ipAddress,
                            lastPort = t.controlPort
                        )
                    }
                }
            val fastCandidates = FastPathTrustConnect.buildCandidates(
                cachedHosts = cachedEntries,
                includeUsbLoopback = usbDetector.isTunnelDetected.value
            )
            val fastWinner = if (fastCandidates.isNotEmpty()) {
                FastPathTrustConnect.raceHappyEyeballs(
                    candidates = fastCandidates,
                    onFireUdpWake = { _ ->
                        val androidId = runCatching {
                            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
                        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "android-local"
                        val identity = LanUdpIdentityPacket(
                            deviceId = "dd_$androidId",
                            deviceName = Build.MODEL?.takeIf { it.isNotBlank() } ?: AppVersion.APP_NAME,
                            protocolVersion = AppVersion.PROTOCOL_VERSION,
                            tcpPort = AppVersion.CONTROL_PORT
                        )
                        LanUdpTcpLinkProvider().broadcastIdentity(appContext, identity)
                    },
                    probe = { cand -> FastPathTrustConnect.probeTcpConnect(cand, wifiNetwork = wifiNetwork) }
                )
            } else {
                null
            }
            val fastHost = fastWinner?.let { fw ->
                DiscoveredHost(
                    id = fw.candidate.expectedDeviceId.ifBlank { "fast_${fw.candidate.ip}" },
                    name = fw.candidate.hostName.ifBlank { fw.candidate.lane.label },
                    ipAddress = fw.candidate.ip,
                    controlPort = fw.candidate.port,
                    connectionMode = if (fw.candidate.lane == com.darkdesk.transport.FastPathLane.USB_LOOPBACK)
                        ConnectionMode.USB else ConnectionMode.WIFI,
                    sha256Pin = fw.candidate.spkiPin,
                    latencyMs = fw.rttMs
                )
            }
            val winner = if (fastHost != null && fastWinner != null) {
                com.example.network.AutoConnectResult(
                    host = fastHost,
                    transportLabel = fastWinner.candidate.lane.label,
                    rttMs = fastWinner.rttMs
                )
            } else {
                UnifiedAutoConnector.raceTransports(candidates, wifiNetwork = wifiNetwork)
            }
            if (winner != null) {
                _activeTransportLabel.value = winner.transportLabel
                trustedHostCache.upsert(
                    CachedTrustedHost(
                        deviceId = winner.host.id,
                        hostName = winner.host.name,
                        spkiPin = winner.host.sha256Pin,
                        lastIp = winner.host.ipAddress,
                        lastPort = winner.host.controlPort,
                        lastSeenMs = System.currentTimeMillis(),
                        avgRttMs = winner.rttMs
                    )
                )
                connectHost(winner.host, openCanvas = false)
                _sessionTransportMode.value = SessionTransportMode.CONTROL_ACTIVE
                kotlinx.coroutines.delay(200L)
                macroSyncRepo.flushOfflineQueue()
                client.sendV17Packet(ControlPacket.TelemetrySnapshotRequest)
                pushNotificationDeckNow(force = true)
            } else {
                _sessionTransportMode.value = if (connectionState.value is ConnectionState.Connected) {
                    SessionTransportMode.CONTROL_ACTIVE
                } else {
                    SessionTransportMode.OFFLINE
                }
            }
        }
    }

    fun broadcastUdpDiscovery() {
        viewModelScope.launch {
            val androidId = runCatching {
                Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "android-local"
            val deviceName = Build.MODEL?.takeIf { it.isNotBlank() } ?: AppVersion.APP_NAME
            val identity = LanUdpIdentityPacket(
                deviceId = "dd_$androidId",
                deviceName = deviceName,
                protocolVersion = AppVersion.PROTOCOL_VERSION,
                tcpPort = AppVersion.CONTROL_PORT
            )
            val sent = LanUdpTcpLinkProvider().broadcastIdentity(appContext, identity)
            if (sent > 0) {
                refreshDiscoveryAndUsb()
                Toast.makeText(
                    appContext,
                    "UDP ${AppVersion.UDP_DISCOVERY_PORT} broadcast sent ($sent)",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(appContext, "No LAN interface", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun toggleDisplaySession(mode: String = DarkDeskProtocol.DISPLAY_ACTION_START_EXTEND) {
        val currentlyActive = _isDisplayActive.value || _isCanvasOpen.value
        if (currentlyActive) {
            minimizeCanvas()
            return
        }
        val state = connectionState.value
        if (state is ConnectionState.Connected || state is ConnectionState.LocalTestMode) {
            val safeMode = if (mode in DarkDeskProtocol.VALID_DISPLAY_ACTIONS) mode
            else DarkDeskProtocol.DISPLAY_ACTION_START_EXTEND
            client.sendV17Packet(ControlPacket.DisplaySessionControl(action = safeMode))
            _isDisplayActive.value = true
            _sessionTransportMode.value = SessionTransportMode.DISPLAY_ACTIVE
            _isCanvasOpen.value = true
            pushNotificationDeckNow(force = true)
        } else {
            _isHostSheetOpen.value = true
            Toast.makeText(appContext, "Connect a host first", Toast.LENGTH_SHORT).show()
        }
    }

    fun runQuickCommand(rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return
        val quickId = "quick_cmd_${System.currentTimeMillis()}"
        val execId = newExecId("pty")
        if (connectionState.value !is ConnectionState.Connected && connectionState.value !is ConnectionState.LocalTestMode) {
            _quickRunExecutionState.value = MacroExecutionState(
                macroId = quickId,
                phase = com.example.data.MacroRunPhase.ERROR,
                exitCode = -1,
                stderr = "Host offline. Connect first."
            )
            return
        }
        val entry = CommandHistoryEntry(
            execId = execId,
            macroId = quickId,
            command = cmd,
            label = cmd,
            status = CommandExecutionStatus.RUNNING
        )
        recordHistoryEntry(entry)
        _activePtyEntry.value = entry
        _quickRunExecutionState.value = MacroExecutionState(
            macroId = quickId,
            phase = com.example.data.MacroRunPhase.RUNNING
        )
        client.sendV17Packet(
            ControlPacket.MacroCommandExecute(
                macroId = cmd,
                confirmed = true,
                sourceSurface = "command_deck_quick_run",
                execId = execId
            )
        )
        if (connectionState.value is ConnectionState.LocalTestMode) {
            val doneEntry = entry.copy(
                status = CommandExecutionStatus.SUCCESS,
                exitCode = 0,
                durationMs = 12L,
                output = "\u001B[36m$ $cmd\u001B[0m\n\u001B[32m(local test mode)\u001B[0m"
            )
            updateHistoryEntry(doneEntry)
            _activePtyEntry.value = doneEntry
            _quickRunExecutionState.value = MacroExecutionState(
                macroId = quickId,
                phase = com.example.data.MacroRunPhase.SUCCESS,
                exitCode = 0,
                stdout = "$ $cmd\n(local test mode)",
                durationMs = 12L
            )
        }
    }

    fun reopenCanvas() {
        val state = connectionState.value
        if (state is ConnectionState.Connected ||
            state is ConnectionState.Reconnecting ||
            state is ConnectionState.LocalTestMode ||
            state is ConnectionState.Connecting
        ) {
            _isCanvasOpen.value = true
        }
    }

    // Ecosystem quick actions
    fun toggleClipboardPaused() {
        updateSettings { it.copy(clipboardPaused = !it.clipboardPaused) }
    }

    fun sendCurrentClipboard() {
        val text = clipboardHelper.readCurrentText().orEmpty()
        if (text.isBlank()) {
            Toast.makeText(appContext, "Clipboard empty", Toast.LENGTH_SHORT).show()
            return
        }
        client.sendClipboard(text)
        appendClipboardHistory(text)
        Toast.makeText(appContext, "Clipboard sent", Toast.LENGTH_SHORT).show()
    }

    fun sendPingToHost(hostId: String? = null) {
        val target = if (hostId != null) sessionClients[hostId] else client
        target?.sendPing("Ping from ${Build.MODEL}")
        Toast.makeText(appContext, "Ping sent", Toast.LENGTH_SHORT).show()
    }

    fun triggerFindPhoneRemote(active: Boolean) {
        client.sendFindPhone(active)
        Toast.makeText(appContext, if (active) "Ringing host" else "Stopped", Toast.LENGTH_SHORT).show()
    }

    fun stopFindPhone() {
        _findPhoneActive.value = false
        findPhonePlayer.stop()
    }

    fun openPresenterMode() {
        _isPresenterOpen.value = true
    }

    fun closePresenterMode() {
        _isPresenterOpen.value = false
    }

    fun sendPresenterEvent(cmd: String, xNorm: Float = 0.5f, yNorm: Float = 0.5f) {
        if (connectionState.value is ConnectionState.Connected) {
            client.sendPresenterEvent(cmd, xNorm, yNorm)
        }
    }

    fun lockDesktop() {
        if (connectionState.value !is ConnectionState.Connected) return
        client.sendDesktopLock("lock", biometricVerified = false)
        Toast.makeText(appContext, "Desktop locked", Toast.LENGTH_SHORT).show()
    }

    fun requestUnlockDesktop() {
        if (connectionState.value !is ConnectionState.Connected) return
        val requester = onRequestBiometricUnlock
        if (requester == null) {
            Toast.makeText(appContext, "Biometrics unavailable", Toast.LENGTH_SHORT).show()
            return
        }
        requester(
            {
                client.sendDesktopLock("unlock", biometricVerified = true)
                Toast.makeText(appContext, "Desktop unlocked", Toast.LENGTH_SHORT).show()
            },
            { err ->
                Toast.makeText(appContext, err, Toast.LENGTH_SHORT).show()
            }
        )
    }

    fun clearCommandOutput() {
        _commandOutput.value = null
    }

    // Remote FS Browser (`0x19`)
    fun browseRemotePath(path: String) {
        val safePath = DarkDeskProtocol.sanitizeRemotePath(path) ?: return
        _remoteFsPath.value = safePath
        _remoteFsLoading.value = true
        client.sendRemoteFs("list", safePath)
    }

    fun downloadRemoteFile(entry: RemoteFsEntry) {
        if (entry.isDirectory) {
            browseRemotePath(entry.path)
            return
        }
        _remoteFsLoading.value = true
        client.sendRemoteFs("get", entry.path)
    }

    fun openRemoteFileOnHost(entry: RemoteFsEntry) {
        client.sendRemoteFs("open", entry.path)
    }

    fun uploadUriToHost(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val name = queryDisplayName(uri) ?: "upload_${System.currentTimeMillis()}"
            val bytes = runCatching {
                appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull() ?: return@launch
            if (bytes.size > 20 * 1024 * 1024) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, "File exceeds 20 MB", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            val ok = client.sendFileBytes(name, bytes)
            withContext(Dispatchers.Main) {
                Toast.makeText(appContext, if (ok) "Sent $name" else "Send failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun handleIncomingRemoteFs(packet: ControlPacket.RemoteFs) {
        _remoteFsLoading.value = false
        when (packet.op) {
            "list_result" -> {
                val entries = parseRemoteFsEntries(packet.payload)
                _remoteFsEntries.value = entries
                _remoteFsPath.value = packet.path
            }
            "file_data" -> {
                runCatching {
                    val obj = JSONObject(packet.payload)
                    val filename = DarkDeskProtocol.sanitizeFilename(obj.optString("name", "remote_file"))
                    val bytes = Base64.decode(obj.optString("data_b64", ""), Base64.DEFAULT)
                    val saved = fileRepo.saveCompletedFile(filename, bytes)
                    if (saved != null) {
                        Toast.makeText(appContext, "Saved ${saved.name}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            "error" -> {
                Toast.makeText(appContext, packet.payload.ifBlank { "Remote error" }, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun parseRemoteFsEntries(json: String): List<RemoteFsEntry> = runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                add(
                    RemoteFsEntry(
                        name = obj.optString("name", ""),
                        path = obj.optString("path", "/"),
                        isDirectory = obj.optBoolean("is_dir", false),
                        sizeBytes = obj.optLong("size", 0L),
                        modifiedEpochMs = obj.optLong("mtime", 0L)
                    )
                )
            }
        }.sortedWith(compareByDescending<RemoteFsEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }.getOrDefault(emptyList())

    // SMS Sync (`0x1A`–`0x1B`)
    fun loadSmsThreads(query: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            val threads = SmsHelper.loadThreads(appContext, query)
            _smsThreads.value = threads
        }
    }

    fun loadSmsMessages(threadId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _smsMessages.value = SmsHelper.loadMessages(appContext, threadId)
        }
    }

    fun sendSmsMessage(address: String, body: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = SmsHelper.sendSms(appContext, address, body)
            withContext(Dispatchers.Main) {
                Toast.makeText(appContext, if (ok) "SMS sent" else "Grant SMS permission", Toast.LENGTH_SHORT).show()
            }
            if (ok) loadSmsThreads()
        }
    }

    private fun pushSmsThreadsToHost(target: DarkDeskClient) {
        val threads = SmsHelper.loadThreads(appContext)
        val arr = JSONArray()
        threads.forEach { t ->
            arr.put(
                JSONObject()
                    .put("thread_id", t.threadId)
                    .put("address", t.address)
                    .put("snippet", t.snippet)
                    .put("timestamp_ms", t.timestampMs)
            )
        }
        target.sendSmsSync("threads", "", arr.toString())
    }

    private fun pushSmsMessagesToHost(target: DarkDeskClient, threadId: String) {
        val msgs = SmsHelper.loadMessages(appContext, threadId)
        val arr = JSONArray()
        msgs.forEach { m ->
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("address", m.address)
                    .put("body", m.body)
                    .put("timestamp_ms", m.timestampMs)
                    .put("incoming", m.isIncoming)
            )
        }
        target.sendSmsSync("messages", threadId, arr.toString())
    }

    // Android Share Sheet integration (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`)
    fun handleIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val type = intent.type.orEmpty()
                val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().trim()
                val stream = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                when {
                    stream != null -> {
                        val label = queryDisplayName(stream) ?: "Shared File"
                        _pendingShareItem.value = SharedIncomingItem(
                            kind = "files",
                            fileUris = listOf(stream.toString()),
                            displayLabel = label
                        )
                    }
                    text.isNotEmpty() && type.startsWith("text/") -> {
                        val isUrl = DarkDeskProtocol.isAllowedWebUrl(text)
                        _pendingShareItem.value = SharedIncomingItem(
                            kind = if (isUrl) "url" else "text",
                            text = text,
                            displayLabel = if (isUrl) text.take(48) else text.take(40)
                        )
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                }
                if (uris.isNotEmpty()) {
                    _pendingShareItem.value = SharedIncomingItem(
                        kind = "files",
                        fileUris = uris.map { it.toString() },
                        displayLabel = "${uris.size} files"
                    )
                }
            }
        }
    }

    fun dismissPendingShare() {
        _pendingShareItem.value = null
    }

    fun dispatchSharedItemToHost(hostId: String, item: SharedIncomingItem) {
        _pendingShareItem.value = null
        val target = sessionClients[hostId] ?: run {
            val trusted = trustedHosts.value.firstOrNull { it.id == hostId } ?: return
            connectTrustedHost(trusted)
            _activeClient.value
        }
        when (item.kind) {
            "url", "text" -> {
                target.sendShareContent(item.kind, item.text)
                Toast.makeText(appContext, "Shared to host", Toast.LENGTH_SHORT).show()
            }
            "files" -> {
                viewModelScope.launch(Dispatchers.IO) {
                    var sent = 0
                    item.fileUris.forEach { raw ->
                        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return@forEach
                        val name = queryDisplayName(uri) ?: "shared_$sent"
                        val bytes = runCatching {
                            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        }.getOrNull() ?: return@forEach
                        if (target.sendFileBytes(name, bytes)) sent++
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(appContext, "Sent $sent file(s)", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    fun setAudioVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        audioPlayer.setVolume(clamped)
        audioVolumeBatcher.submit(clamped)
    }

    fun sendPointer(xNorm: Float, yNorm: Float, action: Byte, pointerId: Byte = 0) {
        if (connectionState.value is ConnectionState.Connected) {
            client.sendPointer(xNorm, yNorm, action, pointerId)
        }
    }

    fun sendStylus(xNorm: Float, yNorm: Float, pressure: Float, tilt: Float, action: Byte) {
        val mapped = settings.value.pressureCurve.mapPressure(pressure)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendStylus(xNorm, yNorm, mapped, tilt, action)
        }
    }

    fun triggerMacro(macro: MacroShortcut, showToastIfDisconnected: Boolean = false) {
        _lastMacroFeedback.value = "${macro.label} (${macro.comboDisplay})"
        if (connectionState.value is ConnectionState.Connected) {
            client.sendKeyCombo(macro.keycode, macro.modifiers)
        } else if (showToastIfDisconnected) {
            Toast.makeText(appContext, "Test macro: ${macro.comboDisplay}", Toast.LENGTH_SHORT).show()
        }
    }

    fun clearMacroFeedback() { _lastMacroFeedback.value = null }

    fun updateSettings(transform: (DarkDeskSettings) -> DarkDeskSettings) {
        viewModelScope.launch { dataStore.updateSettings(transform) }
    }

    fun addOrUpdateMacro(macro: MacroShortcut) {
        viewModelScope.launch {
            val current = macros.value.toMutableList()
            val idx = current.indexOfFirst { it.id == macro.id }
            if (idx >= 0) current[idx] = macro else current.add(macro)
            dataStore.saveMacros(current)
        }
    }

    fun deleteMacro(id: String) {
        viewModelScope.launch { dataStore.saveMacros(macros.value.filterNot { it.id == id }) }
    }

    fun moveMacro(index: Int, delta: Int) {
        val list = macros.value.toMutableList()
        val target = index + delta
        if (index !in list.indices || target !in list.indices) return
        val item = list.removeAt(index)
        list.add(target, item)
        viewModelScope.launch { dataStore.saveMacros(list) }
    }

    fun resetMacrosToDefault() {
        viewModelScope.launch { dataStore.saveMacros(LinuxKeyCodes.defaultMacros()) }
    }

    fun removeTrustedHost(id: String) {
        disconnectHost(id)
        viewModelScope.launch { dataStore.removeTrustedHost(id) }
    }

    fun clearTrustedHosts() {
        sessionClients.keys.toList().forEach { disconnectHost(it) }
        viewModelScope.launch { dataStore.clearTrustedHosts() }
    }

    // Companion Mode commands & customization
    fun togglePinStatTile(tileId: StatTileId) {
        viewModelScope.launch { dataStore.togglePinnedStatTile(tileId) }
    }

    fun sendMediaCommand(
        cmdId: Byte,
        volume: Float? = null,
        positionMs: Long? = null,
        playerName: String? = null
    ) {
        if (connectionState.value !is ConnectionState.Connected) return
        if (handshakeInfo.value?.supportsCompanion == false) return
        client.sendMediaCommand(cmdId, volume, positionMs, playerName)
    }

    fun triggerCompanionAction(button: CompanionActionButton, confirmed: Boolean = false): Boolean {
        if (connectionState.value !is ConnectionState.Connected) return false
        if (handshakeInfo.value?.supportsCompanion == false) return false
        if (button.isDestructive && !confirmed) return false
        if (!companionRepo.canTriggerAction(button.actionId)) return false
        client.sendActionTrigger(button.actionId, confirmed = confirmed)
        return true
    }

    fun setHostPowerProfile(profile: PowerProfileOption, confirmed: Boolean) {
        if (!confirmed) return
        if (connectionState.value !is ConnectionState.Connected) return
        if (handshakeInfo.value?.supportsCompanion == false) return
        client.sendPowerProfileSet(profile.id, confirmed = true)
    }

    fun clearActionFeedback() { companionRepo.clearActionFeedback() }

    fun addOrUpdateCompanionAction(button: CompanionActionButton) {
        val safeId = DarkDeskProtocol.sanitizeActionId(button.actionId)
        if (!DarkDeskProtocol.isValidActionId(safeId)) return
        val normalized = button.copy(
            actionId = safeId,
            isDestructive = button.isDestructive || safeId in CompanionPresets.destructiveActionIds
        )
        viewModelScope.launch {
            val current = companionActions.value.toMutableList()
            val idx = current.indexOfFirst { it.id == normalized.id }
            if (idx >= 0) current[idx] = normalized else current.add(normalized)
            dataStore.saveCompanionActions(current)
        }
    }

    fun deleteCompanionAction(id: String) {
        viewModelScope.launch { dataStore.saveCompanionActions(companionActions.value.filterNot { it.id == id }) }
    }

    fun moveCompanionAction(index: Int, delta: Int) {
        val list = companionActions.value.toMutableList()
        val target = index + delta
        if (index !in list.indices || target !in list.indices) return
        val item = list.removeAt(index)
        list.add(target, item)
        viewModelScope.launch { dataStore.saveCompanionActions(list) }
    }

    fun resetCompanionActionsToDefault() {
        viewModelScope.launch { dataStore.saveCompanionActions(CompanionPresets.defaultButtons()) }
    }

    fun refreshFiles() { fileRepo.refreshLocalFiles() }

    fun openFile(item: ReceivedFileItem) {
        runCatching { appContext.startActivity(fileRepo.createOpenIntent(item)) }
            .onFailure { Toast.makeText(appContext, "No app for ${item.name}", Toast.LENGTH_SHORT).show() }
    }

    fun shareFile(item: ReceivedFileItem) {
        runCatching { appContext.startActivity(fileRepo.createShareIntent(item)) }
    }

    fun deleteFile(item: ReceivedFileItem) { fileRepo.deleteFile(item) }

    fun copyTextToClipboard(label: String, text: String) {
        clipboardHelper.applyRemoteText(text)
        Toast.makeText(appContext, "Copied $label", Toast.LENGTH_SHORT).show()
    }

    // ── DarkDesk v1.7 MainActivity & Navigation Callbacks ──
    fun touchUserActivity() {
        lastUserActivityMs = System.currentTimeMillis()
    }

    fun requestPipMode() {
        if (connectionState.value is ConnectionState.Connected || connectionState.value is ConnectionState.LocalTestMode) {
            onRequestPipMode?.invoke()
        }
    }

    fun onOrientationChanged(isLandscape: Boolean) {
        if (connectionState.value is ConnectionState.Connected && settings.value.autoRotateResolution) {
            val label = if (isLandscape) "1920x1080" else "1080x1920"
            client.sendV17Packet(ControlPacket.WindowSelect(windowId = "", screenIndex = _v17State.value.screenIndex, pip = false, title = label))
        }
    }

    fun requestTabSwitch(tabIndex: Int) {
        _pendingTabSwitch.value = tabIndex.coerceIn(0, 4)
    }

    fun consumeTabSwitch() {
        _pendingTabSwitch.value = null
    }

    fun openHubSheet(sheet: V17HubSheet) {
        _activeHubSheet.value = sheet
        if (sheet == V17HubSheet.SECURITY_VAULT) refreshVaultEntries()
        if (sheet == V17HubSheet.SMART_HOME_REMOTE) refreshCalendarEvents()
        if (sheet == V17HubSheet.DEVOPS && connectionState.value is ConnectionState.Connected) {
            requestDevOpsRefresh()
        }
        if (sheet == V17HubSheet.HEALTH_REPORTS && connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.UptimeHistory("list"))
        }
    }

    fun closeHubSheet() {
        _activeHubSheet.value = null
    }

    fun unlockAppWithBiometrics() {
        val requester = onRequestBiometricUnlock
        if (requester == null) {
            _v17State.value = _v17State.value.copy(appLocked = false)
            touchUserActivity()
            return
        }
        requester(
            {
                _v17State.value = _v17State.value.copy(appLocked = false)
                touchUserActivity()
            },
            { err -> Toast.makeText(appContext, err, Toast.LENGTH_SHORT).show() }
        )
    }

    fun triggerPanicLock(reason: String = "manual") {
        val prevConnected = connectionState.value is ConnectionState.Connected
        if (prevConnected) {
            client.sendV17Packet(ControlPacket.PanicLock(reason = reason, wipeTokens = true, muteAudio = true, stopStreams = true))
            client.sendDesktopLock("lock", biometricVerified = false)
        }
        sensorHub.releaseAll()
        audioPlayer.stop()
        findPhonePlayer.stop()
        safBridge.stop()
        _isCanvasOpen.value = false
        _isPresenterOpen.value = false
        _activeHubSheet.value = null
        _v17State.value = _v17State.value.copy(
            webcamActive = false,
            micActive = false,
            airMouseActive = false,
            torchOn = false,
            screenLampOn = false,
            recordingActive = false,
            vaultLocked = true,
            appLocked = settings.value.appLockEnabled
        )
        sessionClients.keys.toList().forEach { disconnectHost(it) }
        recordAudit("security", "Panic Lock ($reason)", severity = "critical")
        Toast.makeText(appContext, "Panic Lock Engaged", Toast.LENGTH_LONG).show()
    }

    private fun bindV17AutomationBridge() {
        V17ServiceBridge.onPanicLock = { reason ->
            viewModelScope.launch(Dispatchers.Main) { triggerPanicLock(reason) }
        }
        V17ServiceBridge.onActionTrigger = { actionId ->
            viewModelScope.launch(Dispatchers.Main) {
                val safe = DarkDeskProtocol.sanitizeActionId(actionId)
                if (DarkDeskProtocol.isValidActionId(safe) && connectionState.value is ConnectionState.Connected) {
                    client.sendActionTrigger(safe, confirmed = false)
                    recordAudit("automation", "Triggered $safe")
                }
            }
        }
        V17ServiceBridge.onConnectHost = { hostIdOrIp ->
            viewModelScope.launch(Dispatchers.Main) {
                val trusted = trustedHosts.value.firstOrNull {
                    it.id == hostIdOrIp || it.ipAddress == hostIdOrIp
                }
                if (trusted != null) {
                    connectTrustedHost(trusted)
                } else if (hostIdOrIp.isNotBlank()) {
                    connectManual(hostIdOrIp, DarkDeskProtocol.DEFAULT_VIDEO_PORT, settings.value.resolvedResolutionLabel)
                }
            }
        }
        V17ServiceBridge.onWidgetAction = { key ->
            viewModelScope.launch(Dispatchers.Main) {
                when (key) {
                    "lock" -> lockDesktop()
                    "mute" -> sendMediaCommand(DarkDeskProtocol.MEDIA_CMD_MUTE_TOGGLE)
                    "focus" -> toggleFocusMode()
                }
            }
        }
    }

    private fun evaluateHealthThresholds(stats: SystemStatsPayload) {
        val now = System.currentTimeMillis()
        if (now - lastAlertEpochMs < 60_000L) return
        val t = settings.value.alertThresholds
        val msg = when {
            stats.cpuTemp != null && stats.cpuTemp >= t.cpuTempC -> "CPU ${stats.cpuTemp.toInt()}°C ≥ ${t.cpuTempC}°C"
            stats.ramPercent >= t.ramPercent -> "RAM ${stats.ramPercent.toInt()}% ≥ ${t.ramPercent}%"
            stats.gpuTemp != null && stats.gpuTemp >= t.gpuTempC -> "GPU ${stats.gpuTemp.toInt()}°C ≥ ${t.gpuTempC}°C"
            else -> null
        }
        if (msg != null) {
            lastAlertEpochMs = now
            recordAudit("health", msg, severity = "warning")
            Toast.makeText(appContext, "Host Alert: $msg", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleIncomingV17(packet: ControlPacket) {
        val cur = _v17State.value
        when (packet) {
            is ControlPacket.WindowSelect -> _v17State.value = cur.copy(
                activeWindowTitle = packet.title.ifBlank { "Full Desktop" },
                screenIndex = packet.screenIndex
            )
            is ControlPacket.HostRecord -> _v17State.value = cur.copy(
                recordingActive = packet.active,
                recordingElapsedSec = packet.elapsedSeconds
            )
            is ControlPacket.HostScreenshot -> {
                _v17State.value = cur.copy(lastScreenshotName = packet.label)
                Toast.makeText(appContext, "Screenshot: ${packet.label.ifBlank { "Saved" }}", Toast.LENGTH_SHORT).show()
            }
            is ControlPacket.CursorHighlight -> _v17State.value = cur.copy(cursorHighlightOn = packet.enabled)
            is ControlPacket.KeyboardLayout -> _v17State.value = cur.copy(keyboardLayout = packet.layout)
            is ControlPacket.PtyTerminal -> {
                if (packet.data.isNotEmpty()) {
                    val lines = (cur.terminalLines + packet.data.trimEnd().lines()).takeLast(200)
                    _v17State.value = cur.copy(terminalLines = lines)
                }
            }
            is ControlPacket.BuildAlert -> {
                val ok = packet.exitCode == 0
                recordAudit("build", "${packet.title} (${if (ok) "OK" else "FAIL"})", severity = if (ok) "info" else "warning")
                Toast.makeText(appContext, "${packet.title}: ${if (ok) "Passed" else "Failed (${packet.exitCode})"}", Toast.LENGTH_SHORT).show()
            }
            is ControlPacket.GitStatus -> _v17State.value = cur.copy(
                gitStatus = GitStatusState(packet.repo, packet.branch, packet.dirty, packet.ahead, packet.behind)
            )
            is ControlPacket.DockerControl -> if (packet.itemsJson.isNotBlank() && packet.itemsJson != "[]") {
                _v17State.value = cur.copy(dockerContainers = V17PacketParsers.parseDockerList(packet.itemsJson))
            }
            is ControlPacket.SystemdControl -> if (packet.itemsJson.isNotBlank() && packet.itemsJson != "[]") {
                _v17State.value = cur.copy(systemdServices = V17PacketParsers.parseSystemdList(packet.itemsJson))
            }
            is ControlPacket.LogStream -> if (!cur.logsPaused && packet.line.isNotBlank()) {
                _v17State.value = cur.copy(logLines = (cur.logLines + packet.line).takeLast(250))
            }
            is ControlPacket.ProcessControl -> if (packet.itemsJson.isNotBlank() && packet.itemsJson != "[]") {
                _v17State.value = cur.copy(processes = V17PacketParsers.parseProcessList(packet.itemsJson))
            }
            is ControlPacket.HealthAlert -> {
                recordAudit("health", packet.message.ifBlank { packet.kind }, severity = "warning")
                Toast.makeText(appContext, packet.message.ifBlank { "${packet.kind}: ${packet.value}" }, Toast.LENGTH_SHORT).show()
            }
            is ControlPacket.HostPingGraph -> _v17State.value = cur.copy(
                pingHistory = (cur.pingHistory + packet.rttMs).takeLast(40)
            )
            is ControlPacket.UptimeHistory -> _v17State.value = cur.copy(
                uptimeEntries = V17PacketParsers.parseUptimeList(packet.entriesJson)
            )
            is ControlPacket.WeeklyReport -> _v17State.value = cur.copy(
                weeklyReport = WeeklyUsageSummary(packet.extensionHours, packet.transferredMb, packet.commandsRun, packet.focusMinutes)
            )
            is ControlPacket.CalendarAgenda -> if (packet.eventsJson.isNotBlank()) {
                _v17State.value = cur.copy(calendarEvents = V17PacketParsers.parseCalendarEvents(packet.eventsJson))
            }
            is ControlPacket.FolderSync -> _v17State.value = cur.copy(folderSyncStatus = "${packet.op}: ${packet.relativePath}")
            is ControlPacket.PhotoBackup -> _v17State.value = cur.copy(photoBackupPending = packet.pendingCount)
            is ControlPacket.FileSearch -> _v17State.value = cur.copy(searchResults = V17PacketParsers.parseFileSearchResults(packet.resultsJson))
            is ControlPacket.GuestDropUrl -> _v17State.value = cur.copy(
                guestDropUrl = if (packet.active) packet.url else "",
                guestDropExpiresSec = if (packet.active) packet.expiresSeconds else 0
            )
            is ControlPacket.AuditLogSync -> {
                val incoming = V17PacketParsers.parseAuditEntries(packet.entriesJson)
                if (incoming.isNotEmpty()) {
                    viewModelScope.launch { dataStore.saveAuditLog((incoming + auditLog.value).take(200)) }
                }
            }
            is ControlPacket.AccessProfileSync -> {
                _v17State.value = cur.copy(activeRole = AccessRole.fromId(packet.role))
            }
            is ControlPacket.PanicLock -> triggerPanicLock("host:${packet.reason}")
            is ControlPacket.PomodoroSync -> _v17State.value = cur.copy(
                pomodoro = PomodoroState(packet.phase, packet.running, packet.remainingSeconds, packet.completedCycles)
            )
            is ControlPacket.FocusMode -> _v17State.value = cur.copy(focusModeOn = packet.enabled)
            is ControlPacket.DndSync -> {
                _v17State.value = cur.copy(dndEnabled = packet.enabled)
                if (settings.value.dndSyncEnabled) V17SystemHelpers.setDndEnabled(appContext, packet.enabled)
            }
            is ControlPacket.AppTimeStats -> _v17State.value = cur.copy(
                appTimeStats = V17PacketParsers.parseAppTimeStats(packet.itemsJson)
            )
            is ControlPacket.MeetingMode -> _v17State.value = cur.copy(
                meetingActive = packet.active,
                meetingElapsedSec = packet.elapsedSeconds
            )
            // v1.9 Two-Way Macro Studio & Quick Settings packets (0x50–0x54)
            is ControlPacket.MacroCatalogSync -> viewModelScope.launch {
                macroSyncRepo.handleIncomingCatalog(packet)
            }
            is ControlPacket.MacroUpsert -> viewModelScope.launch {
                macroSyncRepo.handleIncomingUpsert(packet)
            }
            is ControlPacket.MacroDelete -> viewModelScope.launch {
                macroSyncRepo.handleIncomingDelete(packet)
            }
            is ControlPacket.MacroCommandOutput -> {
                macroSyncRepo.handleIncomingOutput(packet)
                val status = CommandExecutionStatus.fromWire(packet.status, packet.exitCode)
                val chunk = listOf(packet.stdoutChunk, packet.stderrChunk).filter { it.isNotBlank() }.joinToString("\n")
                val resolvedExecId = packet.execId.ifBlank {
                    _commandHistory.value.firstOrNull { it.macroId == packet.macroId }?.execId.orEmpty()
                }
                if (resolvedExecId.isNotBlank()) {
                    val existing = _commandHistory.value.firstOrNull { it.execId == resolvedExecId }
                    if (existing != null) {
                        val mergedOutput = if (status == CommandExecutionStatus.RUNNING) {
                            existing.output + chunk
                        } else {
                            chunk.ifBlank { existing.output }
                        }
                        val updated = existing.copy(
                            status = status,
                            exitCode = packet.exitCode,
                            durationMs = packet.durationMs,
                            output = mergedOutput
                        )
                        updateHistoryEntry(updated)
                        if (_activePtyEntry.value?.execId == resolvedExecId) {
                            _activePtyEntry.value = updated
                        }
                    }
                    if (status != CommandExecutionStatus.RUNNING) {
                        macroButtonController.recordResult(
                            macroId = packet.macroId,
                            execId = resolvedExecId,
                            ok = status == CommandExecutionStatus.SUCCESS,
                            durationMs = packet.durationMs,
                            reason = packet.stderrChunk
                        )
                    }
                }
                val macro = unifiedMacros.value.firstOrNull { it.id == packet.macroId }
                if (macro?.outputMode == MacroOutputMode.TOAST_EXIT && packet.status != "running") {
                    val msg = if (packet.exitCode == 0) "${macro.label}: Done (${packet.durationMs}ms)"
                    else "${macro.label}: Exit ${packet.exitCode}"
                    Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()
                }
            }
            else -> Unit
        }
    }

    // ── v1.9 Two-Way Macro Studio APIs ──
    fun saveUnifiedMacro(macro: UnifiedMacro) {
        viewModelScope.launch {
            val saved = macroSyncRepo.upsertLocal(macro, isHostConnected = connectionState.value is ConnectionState.Connected)
            val msg = if (connectionState.value is ConnectionState.Connected) {
                if (saved.pendingHostApproval) "Synced · Pending approval" else "Synced ${saved.label}"
            } else {
                "Saved offline · queued"
            }
            Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()
        }
    }

    fun deleteUnifiedMacro(macroId: String) {
        viewModelScope.launch {
            macroSyncRepo.deleteLocal(macroId, isHostConnected = connectionState.value is ConnectionState.Connected)
        }
    }

    fun moveUnifiedMacro(index: Int, delta: Int) {
        viewModelScope.launch {
            macroSyncRepo.reorderLocal(index, delta, isHostConnected = connectionState.value is ConnectionState.Connected)
        }
    }

    fun syncMacrosNow() {
        viewModelScope.launch {
            if (connectionState.value !is ConnectionState.Connected) {
                Toast.makeText(appContext, "Host offline · queued", Toast.LENGTH_SHORT).show()
                return@launch
            }
            macroSyncRepo.flushOfflineQueue()
            Toast.makeText(appContext, "Macros synced", Toast.LENGTH_SHORT).show()
        }
    }

    fun resetUnifiedMacrosToDefault() {
        viewModelScope.launch {
            macroSyncRepo.resetToDefaults(isHostConnected = connectionState.value is ConnectionState.Connected)
            Toast.makeText(appContext, "Macros reset", Toast.LENGTH_SHORT).show()
        }
    }

    fun resetMacroButtonGlows() {
        macroButtonController.resetAllToIdle()
        macroSyncRepo.resetAllExecutionStates()
    }

    fun openPtySheet(entry: CommandHistoryEntry) {
        _activePtyEntry.value = entry
    }

    fun closePtySheet() {
        _activePtyEntry.value = null
    }

    fun clearCommandHistory() {
        _commandHistory.value = emptyList()
    }

    fun abortCommandExec(execId: String) {
        if (execId.isBlank()) return
        client.sendV17Packet(ControlPacket.CommandAbort(execId = execId, signal = "SIGINT"))
        val existing = _commandHistory.value.firstOrNull { it.execId == execId }
        if (existing != null) {
            val aborted = existing.copy(status = CommandExecutionStatus.ABORTED)
            updateHistoryEntry(aborted)
            if (_activePtyEntry.value?.execId == execId) {
                _activePtyEntry.value = aborted
            }
        }
        execIdToMacroId.remove(execId)?.let { macroButtonController.resetToIdle(it) }
        Toast.makeText(appContext, "Sent Ctrl+C", Toast.LENGTH_SHORT).show()
    }

    fun rerunHistoryEntry(entry: CommandHistoryEntry) {
        val macro = unifiedMacros.value.firstOrNull { it.id == entry.macroId }
        if (macro != null) {
            executeUnifiedMacro(macro, confirmed = true, sourceSurface = "history_tab")
        } else {
            runQuickCommand(entry.command)
        }
    }

    private fun recordHistoryEntry(entry: CommandHistoryEntry) {
        _commandHistory.value = (listOf(entry) + _commandHistory.value.filterNot { it.execId == entry.execId }).take(50)
    }

    private fun updateHistoryEntry(updated: CommandHistoryEntry) {
        _commandHistory.value = _commandHistory.value.map { if (it.execId == updated.execId) updated else it }
    }

    fun executeUnifiedMacro(
        macro: UnifiedMacro,
        confirmed: Boolean = false,
        sourceSurface: String = "macro_studio",
        biometricVerified: Boolean = false
    ) {
        if (connectionState.value !is ConnectionState.Connected && connectionState.value !is ConnectionState.LocalTestMode) {
            macroButtonController.recordResult(macro.id, newExecId("off"), ok = false, reason = "Host offline")
            Toast.makeText(appContext, "Connect to a host first", Toast.LENGTH_SHORT).show()
            return
        }
        // v2.7 Biometric elevation gate for Elevated / Sudo macros
        if (macro.requiresRoot && !biometricVerified) {
            val requester = onRequestBiometricUnlock
            if (requester != null) {
                requester(
                    {
                        executeUnifiedMacro(
                            macro = macro,
                            confirmed = true,
                            sourceSurface = sourceSurface,
                            biometricVerified = true
                        )
                    },
                    { err -> Toast.makeText(appContext, err, Toast.LENGTH_SHORT).show() }
                )
                return
            }
        }
        val started = System.currentTimeMillis()
        val trackLive = macro.outputMode == MacroOutputMode.LIVE_SHEET
        val execId = macroButtonController.triggerOneClick(
            macroId = macro.id,
            trackRemoteCompletion = trackLive,
            dispatchAction = { assignedExecId ->
                execIdToMacroId[assignedExecId] = macro.id
                when (macro.type) {
                    MacroActionType.KEY_CHORD -> {
                        client.sendKeyCombo(macro.keycode, macro.modifiers)
                        recordHistoryEntry(
                            CommandHistoryEntry(
                                execId = assignedExecId,
                                macroId = macro.id,
                                command = macro.keyChord,
                                label = macro.label,
                                status = CommandExecutionStatus.SUCCESS,
                                exitCode = 0,
                                durationMs = (System.currentTimeMillis() - started).coerceAtLeast(1L),
                                output = "Sent ${macro.keyChord}"
                            )
                        )
                        true
                    }
                    MacroActionType.HOST_COMMAND -> {
                        val entry = CommandHistoryEntry(
                            execId = assignedExecId,
                            macroId = macro.id,
                            command = macro.command.ifBlank { macro.scriptPath.ifBlank { macro.label } },
                            label = macro.label,
                            status = if (trackLive) CommandExecutionStatus.RUNNING else CommandExecutionStatus.FIRING,
                            requiresRoot = macro.requiresRoot
                        )
                        recordHistoryEntry(entry)
                        if (trackLive) {
                            _activePtyEntry.value = entry
                        }
                        client.sendV17Packet(
                            ControlPacket.MacroCommandExecute(
                                macroId = macro.id,
                                confirmed = confirmed,
                                sourceSurface = sourceSurface,
                                execId = assignedExecId,
                                biometricVerified = biometricVerified,
                                requiresRoot = macro.requiresRoot
                            )
                        )
                        if (connectionState.value is ConnectionState.LocalTestMode) {
                            val done = entry.copy(
                                status = CommandExecutionStatus.SUCCESS,
                                exitCode = 0,
                                durationMs = 12L,
                                output = "\u001B[32m[Local Test]\u001B[0m ${macro.detailSubtitle}"
                            )
                            updateHistoryEntry(done)
                            if (trackLive) _activePtyEntry.value = done
                        }
                        true
                    }
                }
            }
        )
        // Fire-and-forget button auto-resets via MacroButtonController's 250ms pulse & finally block.
        if (execId.isNotBlank() && !trackLive) {
            macroSyncRepo.clearExecutionState(macro.id)
        }
    }

    // ── Domain 1: Display & Window Controls ──
    fun toggleHostRecording() {
        val next = !_v17State.value.recordingActive
        _v17State.value = _v17State.value.copy(recordingActive = next, recordingElapsedSec = 0L)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.HostRecord(active = next, elapsedSeconds = 0L))
        }
        recordAudit("display", if (next) "Recording started" else "Recording stopped")
    }

    fun requestHostScreenshot() {
        val label = "shot_${System.currentTimeMillis()}"
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.HostScreenshot(saveToHost = true, label = label))
        }
        Toast.makeText(appContext, "Screenshot requested", Toast.LENGTH_SHORT).show()
    }

    fun toggleCursorHighlight() {
        val next = !_v17State.value.cursorHighlightOn
        _v17State.value = _v17State.value.copy(cursorHighlightOn = next)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.CursorHighlight(enabled = next, scale = 1.6f, spotlight = true, ripple = true))
        }
    }

    fun selectRemoteWindow(windowId: String, title: String, pip: Boolean = false) {
        _v17State.value = _v17State.value.copy(activeWindowTitle = title.ifBlank { "Full Desktop" })
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.WindowSelect(windowId = windowId, screenIndex = _v17State.value.screenIndex, pip = pip, title = title))
        }
    }

    // ── Domain 2: Input, Keyboard, Clipboard History & Snippets ──
    fun switchKeyboardLayout(layoutCode: String) {
        _v17State.value = _v17State.value.copy(keyboardLayout = layoutCode)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.KeyboardLayout(layout = layoutCode))
        }
    }

    fun injectRemoteText(text: String, kind: String = "unicode") {
        if (text.isEmpty()) return
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.TextInject(kind = kind, text = text))
        } else {
            clipboardHelper.applyRemoteText(text)
            Toast.makeText(appContext, "Copied locally", Toast.LENGTH_SHORT).show()
        }
    }

    fun snapActiveWindow(direction: String) {
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.WindowSnap(direction = direction))
        }
    }

    fun sendStickyKey(keycode: Int, modifiers: Byte) {
        if (connectionState.value is ConnectionState.Connected) {
            client.sendKeyCombo(keycode, modifiers)
        }
    }

    private fun appendClipboardHistory(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val existing = clipboardHistory.value.filterNot { it.text == text && !it.pinned }
            val updated = (listOf(ClipboardHistoryEntry(text = text.take(2000))) + existing).take(50)
            dataStore.saveClipboardHistory(updated)
        }
    }

    fun togglePinClipboardEntry(id: String) {
        viewModelScope.launch {
            val next = clipboardHistory.value.map { if (it.id == id) it.copy(pinned = !it.pinned) else it }
                .sortedWith(compareByDescending<ClipboardHistoryEntry> { it.pinned }.thenByDescending { it.timestampMs })
            dataStore.saveClipboardHistory(next)
        }
    }

    fun deleteClipboardEntry(id: String) {
        viewModelScope.launch { dataStore.saveClipboardHistory(clipboardHistory.value.filterNot { it.id == id }) }
    }

    fun addTextSnippet(trigger: String, expansion: String) {
        if (trigger.isBlank() || expansion.isBlank()) return
        viewModelScope.launch {
            dataStore.saveTextSnippets(textSnippets.value + TextSnippet(trigger = trigger.trim(), expansion = expansion))
        }
    }

    fun deleteTextSnippet(id: String) {
        viewModelScope.launch { dataStore.saveTextSnippets(textSnippets.value.filterNot { it.id == id }) }
    }

    // ── Domain 3: Sensors, Webcam, Mic, Torch & Screen Lamp ──
    fun toggleWebcam(active: Boolean = !_v17State.value.webcamActive, facing: String = _v17State.value.webcamFacing, preset: String = _v17State.value.webcamPreset, fps: Int = _v17State.value.webcamFps) {
        val (w, h) = when (preset) {
            "1080p" -> 1920 to 1080
            "480p" -> 854 to 480
            else -> 1280 to 720
        }
        _v17State.value = _v17State.value.copy(webcamActive = active, webcamFacing = facing, webcamPreset = preset, webcamFps = fps)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.WebcamConfig(active, facing, w, h, fps, preset))
        }
    }

    fun toggleMicUplink(active: Boolean = !_v17State.value.micActive) {
        if (active) {
            val started = sensorHub.startMicUplink { /* PCM frames ready for audio port 5902 uplink */ }
            if (!started) {
                Toast.makeText(appContext, "Grant Mic permission", Toast.LENGTH_SHORT).show()
                return
            }
        } else {
            sensorHub.stopMicUplink()
        }
        _v17State.value = _v17State.value.copy(micActive = active)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.MicConfig(active = active, muted = _v17State.value.micMuted))
        }
    }

    fun setCallAudioRoute(route: String) {
        _v17State.value = _v17State.value.copy(callAudioRoute = route)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.CallAudioRoute(route))
        }
    }

    fun toggleAirMouse(active: Boolean = !_v17State.value.airMouseActive) {
        if (active) {
            val ok = sensorHub.startAirMouse { dx, dy ->
                if (connectionState.value is ConnectionState.Connected) {
                    client.sendPointer(dx, dy, DarkDeskProtocol.ACTION_MOVE, pointerId = 9)
                }
            }
            if (!ok) {
                Toast.makeText(appContext, "No gyroscope sensor", Toast.LENGTH_SHORT).show()
                return
            }
        } else {
            sensorHub.stopAirMouse()
        }
        _v17State.value = _v17State.value.copy(airMouseActive = active)
    }

    fun toggleAmbientLuxSensor(enable: Boolean) {
        if (enable) {
            sensorHub.startAmbientLight { lux ->
                _v17State.value = _v17State.value.copy(ambientLux = lux)
                if (connectionState.value is ConnectionState.Connected) {
                    client.sendV17Packet(ControlPacket.AmbientLux(lux = lux, autoBrightness = true))
                }
            }
        } else {
            sensorHub.stopAmbientLight()
        }
    }

    fun toggleTorch() {
        val next = !_v17State.value.torchOn
        val ok = sensorHub.setTorchEnabled(next)
        if (ok) _v17State.value = _v17State.value.copy(torchOn = next)
        else Toast.makeText(appContext, "Flash unavailable", Toast.LENGTH_SHORT).show()
    }

    fun toggleScreenLamp(on: Boolean = !_v17State.value.screenLampOn) {
        _v17State.value = _v17State.value.copy(screenLampOn = on)
    }

    fun pushOcrText(text: String) {
        if (text.isBlank()) return
        clipboardHelper.applyRemoteText(text)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.OcrPush(text = text, pushClipboard = true))
        }
        Toast.makeText(appContext, "Text pushed to host", Toast.LENGTH_SHORT).show()
    }

    // ── Domain 4: Developer & DevOps ──
    fun sendTerminalInput(cmd: String) {
        if (cmd.isEmpty()) return
        _v17State.value = _v17State.value.copy(
            terminalLines = (_v17State.value.terminalLines + "$ $cmd").takeLast(200)
        )
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.PtyTerminal(op = "input", data = "$cmd\n"))
        }
        recordAudit("terminal", cmd.take(64))
    }

    fun sendTerminalControlKey(seq: String) {
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.PtyTerminal(op = "input", data = seq))
        }
    }

    fun clearTerminalOutput() {
        _v17State.value = _v17State.value.copy(terminalLines = listOf("${AppVersion.DISPLAY_TITLE} PTY Cleared"))
    }

    fun addSshKey(label: String, publicKey: String) {
        if (label.isBlank() || publicKey.isBlank()) return
        viewModelScope.launch {
            dataStore.saveSshKeys(sshKeys.value + SshKeyEntry(label = label.trim(), publicKey = publicKey.trim()))
        }
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.SshKeyAction("add", label.trim(), publicKey.trim()))
        }
    }

    fun removeSshKey(id: String) {
        val target = sshKeys.value.firstOrNull { it.id == id }
        viewModelScope.launch { dataStore.saveSshKeys(sshKeys.value.filterNot { it.id == id }) }
        if (target != null && connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.SshKeyAction("remove", target.label, target.publicKey))
        }
    }

    fun requestDevOpsRefresh() {
        if (connectionState.value !is ConnectionState.Connected) return
        client.sendV17Packet(ControlPacket.DockerControl("list"))
        client.sendV17Packet(ControlPacket.SystemdControl("list"))
        client.sendV17Packet(ControlPacket.ProcessControl("list"))
        client.sendV17Packet(ControlPacket.GitStatus("", ""))
    }

    fun controlDocker(op: String, containerId: String) {
        if (connectionState.value !is ConnectionState.Connected) return
        runCatching { client.sendV17Packet(ControlPacket.DockerControl(op, containerId)) }
            .onFailure { Toast.makeText(appContext, "Invalid container ID", Toast.LENGTH_SHORT).show() }
        recordAudit("devops", "Docker $op $containerId")
    }

    fun controlSystemd(op: String, unit: String, userScope: Boolean = true) {
        if (connectionState.value !is ConnectionState.Connected) return
        runCatching { client.sendV17Packet(ControlPacket.SystemdControl(op, unit, userScope)) }
            .onFailure { Toast.makeText(appContext, "Invalid unit name", Toast.LENGTH_SHORT).show() }
        recordAudit("devops", "systemd $op $unit")
    }

    fun toggleLogsPaused() {
        _v17State.value = _v17State.value.copy(logsPaused = !_v17State.value.logsPaused)
    }

    fun startLogStream(unit: String, query: String = "") {
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.LogStream("start", unit, query))
        }
    }

    fun addPortForward(label: String, localPort: Int, remotePort: Int) {
        viewModelScope.launch {
            dataStore.savePortForwards(portForwards.value + PortForwardRule(label = label.ifBlank { "Tunnel" }, localPort = localPort, remotePort = remotePort, active = true))
        }
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.PortForward("add", localPort, remotePort, label))
        }
    }

    fun removePortForward(id: String) {
        val target = portForwards.value.firstOrNull { it.id == id }
        viewModelScope.launch { dataStore.savePortForwards(portForwards.value.filterNot { it.id == id }) }
        if (target != null && connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.PortForward("remove", target.localPort, target.remotePort, target.label))
        }
    }

    fun killProcess(pid: Int, forceKill: Boolean) {
        if (connectionState.value !is ConnectionState.Connected) return
        client.sendV17Packet(ControlPacket.ProcessControl(if (forceKill) "sigkill" else "sigterm", pid = pid, confirmed = true))
        recordAudit("devops", "${if (forceKill) "SIGKILL" else "SIGTERM"} PID $pid", severity = "warning")
    }

    // ── Domain 5: Smart Home, WoL, Calendar & Couch Remote ──
    fun addWolDevice(name: String, mac: String, broadcastIp: String = "255.255.255.255") {
        viewModelScope.launch {
            dataStore.saveWolDevices(wolDevices.value + WolDevice(name = name.ifBlank { "Workstation" }, macAddress = mac.trim().uppercase(), broadcastIp = broadcastIp.ifBlank { "255.255.255.255" }))
        }
    }

    fun removeWolDevice(id: String) {
        viewModelScope.launch { dataStore.saveWolDevices(wolDevices.value.filterNot { it.id == id }) }
    }

    fun sendWolPacket(device: WolDevice) {
        viewModelScope.launch {
            val ok = V17SystemHelpers.sendWakeOnLan(device.macAddress, device.broadcastIp)
            if (connectionState.value is ConnectionState.Connected) {
                runCatching { client.sendV17Packet(ControlPacket.WolRequest(device.macAddress, device.broadcastIp, device.name)) }
            }
            Toast.makeText(appContext, if (ok) "WoL sent to ${device.name}" else "Invalid MAC", Toast.LENGTH_SHORT).show()
        }
    }

    fun sendHomeAssistantToggle(entityId: String, isSmartPlug: Boolean = false) {
        if (connectionState.value !is ConnectionState.Connected) return
        runCatching { client.sendV17Packet(ControlPacket.HomeAssistantCmd(entityId, "toggle", "", isSmartPlug)) }
            .onFailure { Toast.makeText(appContext, "Invalid entity ID", Toast.LENGTH_SHORT).show() }
    }

    fun refreshCalendarEvents() {
        viewModelScope.launch(Dispatchers.IO) {
            val events = V17SystemHelpers.readUpcomingCalendarEvents(appContext)
            if (events.isNotEmpty()) {
                _v17State.value = _v17State.value.copy(calendarEvents = events)
                if (connectionState.value is ConnectionState.Connected) {
                    client.sendV17Packet(ControlPacket.CalendarAgenda("sync", V17PacketParsers.encodeCalendarEvents(events)))
                }
            }
        }
    }

    fun addReminder(title: String, dueMs: Long) {
        if (title.isBlank()) return
        val item = ReminderItem(title = title.trim(), dueEpochMs = dueMs)
        viewModelScope.launch { dataStore.saveReminders(reminders.value + item) }
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.ReminderPush(item.id, item.title, item.dueEpochMs))
        }
    }

    fun toggleReminderDone(id: String) {
        viewModelScope.launch {
            dataStore.saveReminders(reminders.value.map { if (it.id == id) it.copy(done = !it.done) else it })
        }
    }

    // ── Domain 6: Sync, Search, Guest Drop & Encrypted Vault ──
    fun searchFilesEverywhere(query: String) {
        if (query.isBlank()) return
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.FileSearch(query.trim(), "both"))
        }
    }

    fun requestGuestDropUrl(active: Boolean) {
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.GuestDropUrl(active = active, expiresSeconds = if (active) 900 else 0))
        } else {
            _v17State.value = _v17State.value.copy(guestDropUrl = "", guestDropExpiresSec = 0)
        }
    }

    fun toggleFolderSync() {
        val next = !settings.value.folderSyncEnabled
        updateSettings { it.copy(folderSyncEnabled = next) }
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.FolderSync(if (next) "start" else "stop", "/"))
        }
    }

    fun togglePhotoBackup() {
        val next = !settings.value.photoBackupEnabled
        updateSettings { it.copy(photoBackupEnabled = next) }
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.PhotoBackup(if (next) "enable" else "disable", enabled = next))
        }
    }

    fun refreshVaultEntries() {
        viewModelScope.launch(Dispatchers.IO) {
            _vaultEntries.value = vaultManager.listEntries()
        }
    }

    fun unlockVault() {
        val requester = onRequestBiometricUnlock
        if (requester == null) {
            _v17State.value = _v17State.value.copy(vaultLocked = false)
            refreshVaultEntries()
            return
        }
        requester(
            {
                _v17State.value = _v17State.value.copy(vaultLocked = false)
                refreshVaultEntries()
            },
            { err -> Toast.makeText(appContext, err, Toast.LENGTH_SHORT).show() }
        )
    }

    fun lockVault() {
        _v17State.value = _v17State.value.copy(vaultLocked = true)
    }

    fun addVaultSecret(name: String, secretText: String) {
        if (name.isBlank() || secretText.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            vaultManager.storeEncrypted(name.trim(), secretText.toByteArray())
            _vaultEntries.value = vaultManager.listEntries()
            recordAudit("vault", "Stored secret: ${name.trim()}")
        }
    }

    fun copyVaultSecret(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val plain = vaultManager.readDecrypted(name)?.decodeToString()
            withContext(Dispatchers.Main) {
                if (plain != null) {
                    clipboardHelper.applyRemoteText(plain)
                    Toast.makeText(appContext, "Copied $name", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(appContext, "Decrypt failed", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun deleteVaultSecret(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            vaultManager.deleteEntry(name)
            _vaultEntries.value = vaultManager.listEntries()
        }
    }

    fun wipeVaultAll() {
        viewModelScope.launch(Dispatchers.IO) {
            val count = vaultManager.wipeAll()
            _vaultEntries.value = emptyList()
            recordAudit("vault", "Wiped $count vault items", severity = "warning")
        }
    }

    // ── Domain 7: Security, Roles, Audit & Reports ──
    fun updateHostRole(hostId: String, role: AccessRole) {
        viewModelScope.launch { dataStore.updateHostRole(hostId, role) }
        _v17State.value = _v17State.value.copy(activeRole = role)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.AccessProfileSync(role.id, hostId, guestMode = role == AccessRole.GUEST))
        }
        recordAudit("security", "Role set to ${role.label}")
    }

    fun rotateKeysNow() {
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.KeyPolicy(settings.value.keyRotationDays, settings.value.requireVpnOnPublicWifi, rotateNow = true))
        }
        recordAudit("security", "TLS key rotation requested")
        Toast.makeText(appContext, "Key rotation sent", Toast.LENGTH_SHORT).show()
    }

    fun recordAudit(category: String, summary: String, severity: String = "info") {
        viewModelScope.launch {
            val next = (listOf(AuditLogEntry(category = category, summary = summary, severity = severity)) + auditLog.value).take(200)
            dataStore.saveAuditLog(next)
        }
    }

    fun clearAuditLog() {
        viewModelScope.launch { dataStore.saveAuditLog(emptyList()) }
    }

    fun exportTelemetryCsv() {
        viewModelScope.launch(Dispatchers.IO) {
            val file = V17SystemHelpers.exportStatsCsv(appContext, csvBuffer.snapshot())
            withContext(Dispatchers.Main) {
                Toast.makeText(appContext, if (file != null) "Saved ${file.name}" else "Export failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ── Domain 8: Productivity, Pomodoro, Focus, Meeting, Tasks & Notes ──
    fun togglePomodoroRunning() {
        val next = _v17State.value.pomodoro.copy(running = !_v17State.value.pomodoro.running)
        _v17State.value = _v17State.value.copy(pomodoro = next)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.PomodoroSync(next.phase, next.running, next.remainingSeconds, next.completedCycles))
        }
    }

    fun resetPomodoro() {
        val next = PomodoroState("focus", false, 25 * 60, _v17State.value.pomodoro.completedCycles)
        _v17State.value = _v17State.value.copy(pomodoro = next)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.PomodoroSync(next.phase, next.running, next.remainingSeconds, next.completedCycles))
        }
    }

    fun toggleFocusMode() {
        val next = !_v17State.value.focusModeOn
        _v17State.value = _v17State.value.copy(focusModeOn = next, dndEnabled = next)
        if (settings.value.dndSyncEnabled) V17SystemHelpers.setDndEnabled(appContext, next)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.FocusMode(enabled = next, pauseStream = false, enableDnd = true))
            client.sendV17Packet(ControlPacket.DndSync(enabled = next, source = "android"))
        }
    }

    fun toggleMeetingMode() {
        val next = !_v17State.value.meetingActive
        _v17State.value = _v17State.value.copy(meetingActive = next, meetingElapsedSec = 0L, micMuted = next)
        if (connectionState.value is ConnectionState.Connected) {
            client.sendV17Packet(ControlPacket.MeetingMode(active = next, elapsedSeconds = 0L, muteMic = true, disableCam = true))
        }
    }

    fun addTask(title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val next = listOf(TaskItem(title = title.trim())) + tasks.value
            dataStore.saveTasks(next)
            if (connectionState.value is ConnectionState.Connected) {
                client.sendV17Packet(ControlPacket.TaskNoteSync("task", "sync", V17JsonCodec.encodeTasks(next)))
            }
        }
    }

    fun toggleTaskDone(id: String) {
        viewModelScope.launch {
            val next = tasks.value.map { if (it.id == id) it.copy(done = !it.done) else it }
            dataStore.saveTasks(next)
        }
    }

    fun deleteTask(id: String) {
        viewModelScope.launch { dataStore.saveTasks(tasks.value.filterNot { it.id == id }) }
    }

    fun addNote(title: String, body: String) {
        if (title.isBlank() && body.isBlank()) return
        viewModelScope.launch {
            val next = listOf(QuickNoteItem(title = title.ifBlank { "Note" }, body = body)) + notes.value
            dataStore.saveNotes(next)
            if (connectionState.value is ConnectionState.Connected) {
                client.sendV17Packet(ControlPacket.TaskNoteSync("note", "sync", V17JsonCodec.encodeNotes(next)))
            }
        }
    }

    fun deleteNote(id: String) {
        viewModelScope.launch { dataStore.saveNotes(notes.value.filterNot { it.id == id }) }
    }

    // ── Domain 9: Updater, Diagnostics, Onboarding & Crash Log ──
    fun checkForAppUpdate() {
        if (_isCheckingUpdate.value) return
        _activeHubSheet.value = V17HubSheet.UPDATER_CHANGELOG
        _isCheckingUpdate.value = true
        viewModelScope.launch {
            try {
                val res = V17SystemHelpers.checkLatestRelease()
                _v17State.value = _v17State.value.copy(latestUpdate = res)
            } finally {
                _isCheckingUpdate.value = false
            }
        }
    }

    fun runHardwareSelfTest() {
        _activeHubSheet.value = V17HubSheet.HARDWARE_DIAGNOSTICS
        if (_isDiagnosticsRunning.value) return
        _isDiagnosticsRunning.value = true
        viewModelScope.launch {
            try {
                val report = HardwareSelfTest.runAll(appContext, transportGuard, usbDetector)
                _diagnosticReport.value = report
            } finally {
                _isDiagnosticsRunning.value = false
            }
        }
    }

    fun completeOnboarding() {
        updateSettings { it.copy(onboardingCompleted = true) }
    }

    fun clearCrashLog() {
        _v17State.value = _v17State.value.copy(lastCrashLog = "")
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { appContext.unregisterReceiver(usbReceiver) }
        V17ServiceBridge.onPanicLock = null
        V17ServiceBridge.onActionTrigger = null
        V17ServiceBridge.onConnectHost = null
        V17ServiceBridge.onWidgetAction = null
        QsTileBridge.onExecuteMacro = null
        NotificationDeckBridge.onExecuteAction = null
        NotificationDeckBridge.onToggleLock = null
        NotificationDeckBridge.onRefreshRequested = null
        NotificationDeckBridge.onCycleHostRequested = null
        NotificationDeckBridge.onExtendScreenRequested = null
        NotificationDeckBridge.onScreenLockChanged = null
        transportGuard.releaseLowLatencyLock()
        sensorHub.releaseAll()
        clipboardHelper.stop()
        audioPlayer.stop()
        findPhonePlayer.stop()
        phoneBatteryMonitor.stop()
        callMonitor.stop()
        safBridge.stop()
        nsdDiscovery.release()
        DarkDeskConnectionService.stop(appContext)
        DarkDeskMediaService.stop(appContext)
        sessionClients.values.forEach { it.disconnect() }
        client.disconnect()
    }
}
