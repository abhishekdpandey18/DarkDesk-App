package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.HapticProfile
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.darkDeskDataStore: DataStore<Preferences> by preferencesDataStore(name = "darkdesk_prefs_v13")

/**
 * Local DataStore repository storing DarkDesk v1.6 settings, trusted hosts/TLS pins/plugins,
 * muted notification packages, edge macros, pinned Companion tiles, and action buttons.
 */
class DarkDeskDataStore(private val context: Context) {

    private object Keys {
        val RESOLUTION = stringPreferencesKey("resolution_preset")
        val CUSTOM_WIDTH = intPreferencesKey("custom_width")
        val CUSTOM_HEIGHT = intPreferencesKey("custom_height")
        val REFRESH_RATE = intPreferencesKey("refresh_rate_hz")
        val VIDEO_CODEC = stringPreferencesKey("video_codec")
        val BITRATE_MBPS = intPreferencesKey("bitrate_mbps")
        val ADAPTIVE_BITRATE = booleanPreferencesKey("adaptive_bitrate")
        val AUDIO_ENABLED = booleanPreferencesKey("audio_receiver_enabled")
        val AUDIO_VOLUME = floatPreferencesKey("audio_volume")
        val DEFAULT_INPUT = stringPreferencesKey("default_input_mode")
        val PRESSURE_CURVE = stringPreferencesKey("pressure_curve")
        val PALM_REJECTION = booleanPreferencesKey("palm_rejection")
        val HAPTICS = booleanPreferencesKey("haptic_feedback")
        val AUTO_CLIPBOARD = booleanPreferencesKey("auto_sync_clipboard")
        val KEEP_AWAKE = booleanPreferencesKey("keep_screen_awake")
        val OLED_BURN_IN = booleanPreferencesKey("oled_burn_in_protection")
        val EDGE_BAR_LEFT = booleanPreferencesKey("edge_bar_on_left")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val SHOW_TELEMETRY = booleanPreferencesKey("show_telemetry_overlay")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val USB_AUTO_CONNECT = booleanPreferencesKey("auto_connect_usb")
        val MACROS_JSON = stringPreferencesKey("macros_json")
        val TRUSTED_HOSTS_JSON = stringPreferencesKey("trusted_hosts_json")
        val MANUAL_LAST_IP = stringPreferencesKey("manual_last_ip")
        val MANUAL_LAST_PORT = intPreferencesKey("manual_last_port")
        val PINNED_STAT_TILES = stringPreferencesKey("pinned_stat_tiles")
        val COMPANION_ACTIONS_JSON = stringPreferencesKey("companion_actions_json")
        val TLS_PREFERRED = booleanPreferencesKey("tls_preferred")
        val CLIPBOARD_PAUSED = booleanPreferencesKey("clipboard_paused")
        val PING_TONE_URI = stringPreferencesKey("ping_tone_uri")
        val SAF_TREE_URI = stringPreferencesKey("saf_tree_uri")
        val MUTED_PACKAGES = stringPreferencesKey("muted_notification_packages")
        // v1.7 keys
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CUSTOM_ACCENT_HEX = stringPreferencesKey("custom_accent_hex")
        val HAPTIC_PROFILE = stringPreferencesKey("haptic_profile")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val GAME_MODE = booleanPreferencesKey("game_mode")
        val NIGHT_FILTER = booleanPreferencesKey("night_filter")
        val NIGHT_WARMTH = floatPreferencesKey("night_warmth")
        val AUTO_ROTATE_RES = booleanPreferencesKey("auto_rotate_res")
        val KRITA_PROFILE = booleanPreferencesKey("krita_profile")
        val INACTIVITY_MIN = intPreferencesKey("inactivity_min")
        val KEY_ROTATION_DAYS = intPreferencesKey("key_rotation_days")
        val REQUIRE_VPN = booleanPreferencesKey("require_vpn")
        val BIO_COMPANION = booleanPreferencesKey("bio_companion")
        val APP_LOCK = booleanPreferencesKey("app_lock")
        val CRASH_REPORTING = booleanPreferencesKey("crash_reporting")
        val PHOTO_BACKUP = booleanPreferencesKey("photo_backup")
        val FOLDER_SYNC = booleanPreferencesKey("folder_sync")
        val DND_SYNC = booleanPreferencesKey("dnd_sync")
        val HA_ENDPOINT = stringPreferencesKey("ha_endpoint")
        val DOCK_ORDER = stringPreferencesKey("dock_order")
        val THRESH_CPU = intPreferencesKey("thresh_cpu")
        val THRESH_RAM = intPreferencesKey("thresh_ram")
        val THRESH_GPU = intPreferencesKey("thresh_gpu")
        val THRESH_DISK = intPreferencesKey("thresh_disk")
        val CLIPBOARD_HISTORY = stringPreferencesKey("clipboard_history_json")
        val TEXT_SNIPPETS = stringPreferencesKey("text_snippets_json")
        val WOL_DEVICES = stringPreferencesKey("wol_devices_json")
        val TASKS_JSON = stringPreferencesKey("tasks_json")
        val NOTES_JSON = stringPreferencesKey("notes_json")
        val REMINDERS_JSON = stringPreferencesKey("reminders_json")
        val AUDIT_LOG_JSON = stringPreferencesKey("audit_log_json")
        val SSH_KEYS_JSON = stringPreferencesKey("ssh_keys_json")
        val PORT_FORWARDS_JSON = stringPreferencesKey("port_forwards_json")
        // v1.9 Two-Way Macro Studio & Quick Settings keys
        val UNIFIED_MACROS_JSON = stringPreferencesKey("unified_macros_v19_json")
        val MACRO_SYNC_QUEUE_JSON = stringPreferencesKey("macro_sync_queue_v19_json")
        // v2.0 Customizable Notification Shade Control Deck key
        val NOTIF_DECK_CONFIG_JSON = stringPreferencesKey("notif_deck_config_v20_json")
    }

    val settingsFlow: Flow<DarkDeskSettings> = context.darkDeskDataStore.data.map { prefs ->
        readSettings(prefs)
    }

    val macrosFlow: Flow<List<MacroShortcut>> = context.darkDeskDataStore.data.map { prefs ->
        MacroJsonSerializer.decode(prefs[Keys.MACROS_JSON])
    }

    val unifiedMacrosFlow: Flow<List<UnifiedMacro>> = context.darkDeskDataStore.data.map { prefs ->
        UnifiedMacroSerializer.decodeList(prefs[Keys.UNIFIED_MACROS_JSON], fallbackToDefaults = true)
    }

    val macroSyncQueueFlow: Flow<List<MacroSyncQueueEntry>> = context.darkDeskDataStore.data.map { prefs ->
        UnifiedMacroSerializer.decodeQueue(prefs[Keys.MACRO_SYNC_QUEUE_JSON])
    }

    val notificationDeckConfigFlow: Flow<NotificationDeckConfig> = context.darkDeskDataStore.data.map { prefs ->
        NotificationDeckCodec.decode(prefs[Keys.NOTIF_DECK_CONFIG_JSON])
    }

    val trustedHostsFlow: Flow<List<TrustedHost>> = context.darkDeskDataStore.data.map { prefs ->
        TrustedHostJsonSerializer.decode(prefs[Keys.TRUSTED_HOSTS_JSON])
    }

    val lastManualIpFlow: Flow<String> = context.darkDeskDataStore.data.map { prefs ->
        prefs[Keys.MANUAL_LAST_IP] ?: ""
    }

    val lastManualPortFlow: Flow<Int> = context.darkDeskDataStore.data.map { prefs ->
        prefs[Keys.MANUAL_LAST_PORT] ?: 5900
    }

    val pinnedStatTilesFlow: Flow<List<StatTileId>> = context.darkDeskDataStore.data.map { prefs ->
        val raw = prefs[Keys.PINNED_STAT_TILES].orEmpty()
        if (raw.isBlank()) emptyList()
        else raw.split(",").mapNotNull { StatTileId.fromId(it.trim()) }.distinct()
    }

    val companionActionsFlow: Flow<List<CompanionActionButton>> = context.darkDeskDataStore.data.map { prefs ->
        CompanionActionJsonSerializer.decode(prefs[Keys.COMPANION_ACTIONS_JSON])
    }

    val mutedNotificationPackagesFlow: Flow<Set<String>> = context.darkDeskDataStore.data.map { prefs ->
        prefs[Keys.MUTED_PACKAGES].orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    val clipboardHistoryFlow: Flow<List<ClipboardHistoryEntry>> = context.darkDeskDataStore.data.map { prefs ->
        V17JsonCodec.decodeClipboard(prefs[Keys.CLIPBOARD_HISTORY])
    }
    val textSnippetsFlow: Flow<List<TextSnippet>> = context.darkDeskDataStore.data.map { prefs ->
        V17JsonCodec.decodeSnippets(prefs[Keys.TEXT_SNIPPETS])
    }
    val wolDevicesFlow: Flow<List<WolDevice>> = context.darkDeskDataStore.data.map { prefs ->
        V17JsonCodec.decodeWol(prefs[Keys.WOL_DEVICES])
    }
    val tasksFlow: Flow<List<TaskItem>> = context.darkDeskDataStore.data.map { prefs ->
        V17JsonCodec.decodeTasks(prefs[Keys.TASKS_JSON])
    }
    val notesFlow: Flow<List<QuickNoteItem>> = context.darkDeskDataStore.data.map { prefs ->
        V17JsonCodec.decodeNotes(prefs[Keys.NOTES_JSON])
    }
    val remindersFlow: Flow<List<ReminderItem>> = context.darkDeskDataStore.data.map { prefs ->
        V17JsonCodec.decodeReminders(prefs[Keys.REMINDERS_JSON])
    }
    val auditLogFlow: Flow<List<AuditLogEntry>> = context.darkDeskDataStore.data.map { prefs ->
        V17JsonCodec.decodeAudit(prefs[Keys.AUDIT_LOG_JSON])
    }
    val sshKeysFlow: Flow<List<SshKeyEntry>> = context.darkDeskDataStore.data.map { prefs ->
        V17JsonCodec.decodeSshKeys(prefs[Keys.SSH_KEYS_JSON])
    }
    val portForwardsFlow: Flow<List<PortForwardRule>> = context.darkDeskDataStore.data.map { prefs ->
        V17JsonCodec.decodePortForwards(prefs[Keys.PORT_FORWARDS_JSON])
    }

    suspend fun updateSettings(transform: (DarkDeskSettings) -> DarkDeskSettings) {
        context.darkDeskDataStore.edit { prefs ->
            val next = transform(readSettings(prefs))
            prefs[Keys.RESOLUTION] = next.resolutionPreset.id
            prefs[Keys.CUSTOM_WIDTH] = next.customWidth.coerceIn(640, 3840)
            prefs[Keys.CUSTOM_HEIGHT] = next.customHeight.coerceIn(480, 2400)
            prefs[Keys.REFRESH_RATE] = next.refreshRateHz
            prefs[Keys.VIDEO_CODEC] = next.videoCodec.id
            prefs[Keys.BITRATE_MBPS] = next.bitrateMbps.coerceIn(4, 40)
            prefs[Keys.ADAPTIVE_BITRATE] = next.adaptiveBitrate
            prefs[Keys.AUDIO_ENABLED] = next.audioReceiverEnabled
            prefs[Keys.AUDIO_VOLUME] = next.audioVolume.coerceIn(0f, 1f)
            prefs[Keys.DEFAULT_INPUT] = next.defaultInputMode.id
            prefs[Keys.PRESSURE_CURVE] = next.pressureCurve.id
            prefs[Keys.PALM_REJECTION] = next.palmRejection
            prefs[Keys.HAPTICS] = next.hapticFeedback
            prefs[Keys.AUTO_CLIPBOARD] = next.autoSyncClipboard
            prefs[Keys.KEEP_AWAKE] = next.keepScreenAwake
            prefs[Keys.OLED_BURN_IN] = next.oledBurnInProtection
            prefs[Keys.EDGE_BAR_LEFT] = next.edgeBarOnLeft
            prefs[Keys.ACCENT_PRESET] = next.accentPreset.id
            prefs[Keys.SHOW_TELEMETRY] = next.showTelemetryOverlay
            prefs[Keys.AUTO_RECONNECT] = next.autoReconnect
            prefs[Keys.USB_AUTO_CONNECT] = next.autoConnectOnUsbPlugIn
            prefs[Keys.TLS_PREFERRED] = next.tlsPreferred
            prefs[Keys.CLIPBOARD_PAUSED] = next.clipboardPaused
            prefs[Keys.PING_TONE_URI] = next.pingToneUri
            prefs[Keys.SAF_TREE_URI] = next.safTreeUri
            prefs[Keys.THEME_MODE] = next.themeMode.id
            prefs[Keys.CUSTOM_ACCENT_HEX] = next.customAccentHex
            prefs[Keys.HAPTIC_PROFILE] = next.hapticProfile.id
            prefs[Keys.ONBOARDING_DONE] = next.onboardingCompleted
            prefs[Keys.GAME_MODE] = next.gameModeEnabled
            prefs[Keys.NIGHT_FILTER] = next.nightFilterEnabled
            prefs[Keys.NIGHT_WARMTH] = next.nightFilterWarmth.coerceIn(0f, 0.7f)
            prefs[Keys.AUTO_ROTATE_RES] = next.autoRotateResolution
            prefs[Keys.KRITA_PROFILE] = next.kritaProfileEnabled
            prefs[Keys.INACTIVITY_MIN] = next.inactivityTimeoutMin
            prefs[Keys.KEY_ROTATION_DAYS] = next.keyRotationDays
            prefs[Keys.REQUIRE_VPN] = next.requireVpnOnPublicWifi
            prefs[Keys.BIO_COMPANION] = next.biometricCompanionGate
            prefs[Keys.APP_LOCK] = next.appLockEnabled
            prefs[Keys.CRASH_REPORTING] = next.crashReportingEnabled
            prefs[Keys.PHOTO_BACKUP] = next.photoBackupEnabled
            prefs[Keys.FOLDER_SYNC] = next.folderSyncEnabled
            prefs[Keys.DND_SYNC] = next.dndSyncEnabled
            prefs[Keys.HA_ENDPOINT] = next.haEndpoint
            prefs[Keys.DOCK_ORDER] = next.dockOrder
            prefs[Keys.THRESH_CPU] = next.alertThresholds.cpuTempC
            prefs[Keys.THRESH_RAM] = next.alertThresholds.ramPercent
            prefs[Keys.THRESH_GPU] = next.alertThresholds.gpuTempC
            prefs[Keys.THRESH_DISK] = next.alertThresholds.diskFreePercent
        }
    }

    suspend fun saveMacros(macros: List<MacroShortcut>) {
        context.darkDeskDataStore.edit { prefs ->
            prefs[Keys.MACROS_JSON] = MacroJsonSerializer.encode(macros)
        }
    }

    suspend fun upsertTrustedHost(host: TrustedHost) {
        context.darkDeskDataStore.edit { prefs ->
            val existing = TrustedHostJsonSerializer.decode(prefs[Keys.TRUSTED_HOSTS_JSON])
                .filterNot { it.ipAddress == host.ipAddress && it.videoPort == host.videoPort }
            val updated = (listOf(host) + existing).take(12)
            prefs[Keys.TRUSTED_HOSTS_JSON] = TrustedHostJsonSerializer.encode(updated)
        }
    }

    suspend fun removeTrustedHost(id: String) {
        context.darkDeskDataStore.edit { prefs ->
            val updated = TrustedHostJsonSerializer.decode(prefs[Keys.TRUSTED_HOSTS_JSON])
                .filterNot { it.id == id }
            prefs[Keys.TRUSTED_HOSTS_JSON] = TrustedHostJsonSerializer.encode(updated)
        }
    }

    suspend fun clearTrustedHosts() {
        context.darkDeskDataStore.edit { prefs ->
            prefs[Keys.TRUSTED_HOSTS_JSON] = "[]"
        }
    }

    suspend fun saveLastManualTarget(ip: String, port: Int) {
        context.darkDeskDataStore.edit { prefs ->
            prefs[Keys.MANUAL_LAST_IP] = ip
            prefs[Keys.MANUAL_LAST_PORT] = port
        }
    }

    suspend fun togglePinnedStatTile(tileId: StatTileId) {
        context.darkDeskDataStore.edit { prefs ->
            val current = prefs[Keys.PINNED_STAT_TILES].orEmpty()
                .split(",")
                .mapNotNull { StatTileId.fromId(it.trim()) }
                .toMutableList()
            if (current.contains(tileId)) {
                current.remove(tileId)
            } else {
                current.add(0, tileId)
            }
            prefs[Keys.PINNED_STAT_TILES] = current.distinct().joinToString(",") { it.id }
        }
    }

    suspend fun saveCompanionActions(buttons: List<CompanionActionButton>) {
        context.darkDeskDataStore.edit { prefs ->
            prefs[Keys.COMPANION_ACTIONS_JSON] = CompanionActionJsonSerializer.encode(buttons)
        }
    }

    suspend fun toggleMutedPackage(packageName: String) {
        context.darkDeskDataStore.edit { prefs ->
            val current = prefs[Keys.MUTED_PACKAGES].orEmpty()
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toMutableSet()
            if (!current.add(packageName)) {
                current.remove(packageName)
            }
            prefs[Keys.MUTED_PACKAGES] = current.sorted().joinToString(",")
        }
    }

    suspend fun updateHostPlugins(hostId: String, plugins: Set<String>) {
        context.darkDeskDataStore.edit { prefs ->
            val updated = TrustedHostJsonSerializer.decode(prefs[Keys.TRUSTED_HOSTS_JSON]).map { host ->
                if (host.id == hostId) host.copy(enabledPlugins = plugins) else host
            }
            prefs[Keys.TRUSTED_HOSTS_JSON] = TrustedHostJsonSerializer.encode(updated)
        }
    }

    suspend fun updateHostRole(hostId: String, role: AccessRole) {
        context.darkDeskDataStore.edit { prefs ->
            val updated = TrustedHostJsonSerializer.decode(prefs[Keys.TRUSTED_HOSTS_JSON]).map { host ->
                if (host.id == hostId) host.copy(accessRole = role) else host
            }
            prefs[Keys.TRUSTED_HOSTS_JSON] = TrustedHostJsonSerializer.encode(updated)
        }
    }

    suspend fun saveClipboardHistory(items: List<ClipboardHistoryEntry>) {
        context.darkDeskDataStore.edit { it[Keys.CLIPBOARD_HISTORY] = V17JsonCodec.encodeClipboard(items) }
    }

    suspend fun saveTextSnippets(items: List<TextSnippet>) {
        context.darkDeskDataStore.edit { it[Keys.TEXT_SNIPPETS] = V17JsonCodec.encodeSnippets(items) }
    }

    suspend fun saveWolDevices(items: List<WolDevice>) {
        context.darkDeskDataStore.edit { it[Keys.WOL_DEVICES] = V17JsonCodec.encodeWol(items) }
    }

    suspend fun saveTasks(items: List<TaskItem>) {
        context.darkDeskDataStore.edit { it[Keys.TASKS_JSON] = V17JsonCodec.encodeTasks(items) }
    }

    suspend fun saveNotes(items: List<QuickNoteItem>) {
        context.darkDeskDataStore.edit { it[Keys.NOTES_JSON] = V17JsonCodec.encodeNotes(items) }
    }

    suspend fun saveReminders(items: List<ReminderItem>) {
        context.darkDeskDataStore.edit { it[Keys.REMINDERS_JSON] = V17JsonCodec.encodeReminders(items) }
    }

    suspend fun saveAuditLog(items: List<AuditLogEntry>) {
        context.darkDeskDataStore.edit { it[Keys.AUDIT_LOG_JSON] = V17JsonCodec.encodeAudit(items) }
    }

    suspend fun saveSshKeys(items: List<SshKeyEntry>) {
        context.darkDeskDataStore.edit { it[Keys.SSH_KEYS_JSON] = V17JsonCodec.encodeSshKeys(items) }
    }

    suspend fun savePortForwards(items: List<PortForwardRule>) {
        context.darkDeskDataStore.edit { it[Keys.PORT_FORWARDS_JSON] = V17JsonCodec.encodePortForwards(items) }
    }

    suspend fun saveUnifiedMacros(items: List<UnifiedMacro>) {
        context.darkDeskDataStore.edit {
            it[Keys.UNIFIED_MACROS_JSON] = UnifiedMacroSerializer.encodeList(items)
            it[Keys.MACROS_JSON] = MacroJsonSerializer.encode(
                items.filter { m -> m.showInEdgeBar }.map { m -> m.toLegacyShortcut() }
            )
        }
    }

    suspend fun saveMacroSyncQueue(items: List<MacroSyncQueueEntry>) {
        context.darkDeskDataStore.edit {
            it[Keys.MACRO_SYNC_QUEUE_JSON] = UnifiedMacroSerializer.encodeQueue(items)
        }
    }

    suspend fun saveNotificationDeckConfig(config: NotificationDeckConfig) {
        context.darkDeskDataStore.edit {
            it[Keys.NOTIF_DECK_CONFIG_JSON] = NotificationDeckCodec.encode(config)
        }
    }

    private fun readSettings(prefs: Preferences): DarkDeskSettings = DarkDeskSettings(
        resolutionPreset = ResolutionPreset.fromId(prefs[Keys.RESOLUTION]),
        customWidth = prefs[Keys.CUSTOM_WIDTH] ?: 1920,
        customHeight = prefs[Keys.CUSTOM_HEIGHT] ?: 1200,
        refreshRateHz = prefs[Keys.REFRESH_RATE] ?: 60,
        videoCodec = VideoCodecOption.fromId(prefs[Keys.VIDEO_CODEC]),
        bitrateMbps = (prefs[Keys.BITRATE_MBPS] ?: 16).coerceIn(4, 40),
        adaptiveBitrate = prefs[Keys.ADAPTIVE_BITRATE] ?: true,
        audioReceiverEnabled = prefs[Keys.AUDIO_ENABLED] ?: true,
        audioVolume = (prefs[Keys.AUDIO_VOLUME] ?: 0.85f).coerceIn(0f, 1f),
        defaultInputMode = InputMode.fromId(prefs[Keys.DEFAULT_INPUT]),
        pressureCurve = PressureCurve.fromId(prefs[Keys.PRESSURE_CURVE]),
        palmRejection = prefs[Keys.PALM_REJECTION] ?: true,
        hapticFeedback = prefs[Keys.HAPTICS] ?: true,
        autoSyncClipboard = prefs[Keys.AUTO_CLIPBOARD] ?: true,
        keepScreenAwake = prefs[Keys.KEEP_AWAKE] ?: true,
        oledBurnInProtection = prefs[Keys.OLED_BURN_IN] ?: true,
        edgeBarOnLeft = prefs[Keys.EDGE_BAR_LEFT] ?: true,
        accentPreset = AccentPreset.fromId(prefs[Keys.ACCENT_PRESET]),
        showTelemetryOverlay = prefs[Keys.SHOW_TELEMETRY] ?: true,
        autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
        autoConnectOnUsbPlugIn = prefs[Keys.USB_AUTO_CONNECT] ?: true,
        tlsPreferred = prefs[Keys.TLS_PREFERRED] ?: true,
        clipboardPaused = prefs[Keys.CLIPBOARD_PAUSED] ?: false,
        pingToneUri = prefs[Keys.PING_TONE_URI] ?: "",
        safTreeUri = prefs[Keys.SAF_TREE_URI] ?: "",
        themeMode = ThemeMode.fromId(prefs[Keys.THEME_MODE]),
        customAccentHex = prefs[Keys.CUSTOM_ACCENT_HEX] ?: "",
        hapticProfile = HapticProfile.fromId(prefs[Keys.HAPTIC_PROFILE]),
        onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
        gameModeEnabled = prefs[Keys.GAME_MODE] ?: false,
        nightFilterEnabled = prefs[Keys.NIGHT_FILTER] ?: false,
        nightFilterWarmth = prefs[Keys.NIGHT_WARMTH] ?: 0.25f,
        autoRotateResolution = prefs[Keys.AUTO_ROTATE_RES] ?: true,
        kritaProfileEnabled = prefs[Keys.KRITA_PROFILE] ?: false,
        inactivityTimeoutMin = prefs[Keys.INACTIVITY_MIN] ?: 15,
        keyRotationDays = prefs[Keys.KEY_ROTATION_DAYS] ?: 30,
        requireVpnOnPublicWifi = prefs[Keys.REQUIRE_VPN] ?: false,
        biometricCompanionGate = prefs[Keys.BIO_COMPANION] ?: false,
        appLockEnabled = prefs[Keys.APP_LOCK] ?: false,
        crashReportingEnabled = prefs[Keys.CRASH_REPORTING] ?: false,
        photoBackupEnabled = prefs[Keys.PHOTO_BACKUP] ?: false,
        folderSyncEnabled = prefs[Keys.FOLDER_SYNC] ?: false,
        dndSyncEnabled = prefs[Keys.DND_SYNC] ?: false,
        haEndpoint = prefs[Keys.HA_ENDPOINT] ?: "",
        dockOrder = prefs[Keys.DOCK_ORDER] ?: "display,presenter,terminal,devops,sensors,focus,remote,vault,security,panic",
        alertThresholds = AlertThresholds(
            cpuTempC = prefs[Keys.THRESH_CPU] ?: 90,
            ramPercent = prefs[Keys.THRESH_RAM] ?: 90,
            gpuTempC = prefs[Keys.THRESH_GPU] ?: 88,
            diskFreePercent = prefs[Keys.THRESH_DISK] ?: 10
        )
    )
}
