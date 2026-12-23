package com.example.data

import androidx.compose.runtime.Immutable

/**
 * Modular, per-device toggleable DarkDesk v1.6 ecosystem plugins.
 */
enum class DarkDeskPlugin(
    val id: String,
    val label: String,
    val permissionHint: String = ""
) {
    DISPLAY("display", "Display"),
    NOTIFICATIONS("notifications", "Notifications", "Notification Access"),
    CLIPBOARD("clipboard", "Clipboard"),
    SHARE("share", "Share & URLs"),
    MEDIA("media", "Media Control"),
    PRESENTER("presenter", "Presenter"),
    FIND_PHONE("find_phone", "Find Phone"),
    PING("ping", "Ping"),
    SFTP("sftp", "SAF Bridge", "Folder Access"),
    REMOTE_FS("remote_fs", "Browse Host"),
    SMS("sms", "SMS Sync", "SMS"),
    CALLS("calls", "Call Alerts", "Phone"),
    DESKTOP_LOCK("desktop_lock", "Lock & Unlock", "Biometrics"),
    WEBCAM("webcam", "Webcam", "Camera"),
    MIC("mic", "Microphone", "Microphone"),
    SENSORS("sensors", "Air Mouse & Lux"),
    TERMINAL("terminal", "Terminal"),
    DEVOPS("devops", "DevOps"),
    HEALTH("health", "Health Alerts"),
    SMART_HOME("smart_home", "Smart Home"),
    SYNC("sync", "Folder Sync", "Folder Access"),
    VAULT("vault", "Vault", "Biometrics"),
    SECURITY("security", "Security Guard"),
    PRODUCTIVITY("productivity", "Focus & Tasks"),
    TV_REMOTE("tv_remote", "Couch Remote");

    companion object {
        fun fromId(id: String): DarkDeskPlugin? = entries.firstOrNull { it.id == id }
        fun defaultIds(): Set<String> = setOf(
            DISPLAY.id,
            CLIPBOARD.id,
            SHARE.id,
            MEDIA.id,
            PRESENTER.id,
            FIND_PHONE.id,
            PING.id,
            REMOTE_FS.id,
            DESKTOP_LOCK.id,
            SENSORS.id,
            HEALTH.id,
            SECURITY.id,
            PRODUCTIVITY.id,
            TV_REMOTE.id
        )
    }
}

@Immutable
data class PairingVerificationRequest(
    val hostId: String,
    val hostName: String,
    val ipAddress: String,
    val verificationCode: String,
    val sha256Fingerprint: String,
    val onDecision: (accepted: Boolean) -> Unit
)

@Immutable
data class RemoteFsEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedEpochMs: Long = 0L
)

@Immutable
data class SmsThreadItem(
    val threadId: String,
    val address: String,
    val displayName: String,
    val snippet: String,
    val timestampMs: Long,
    val unreadCount: Int = 0
)

@Immutable
data class SmsMessageItem(
    val id: String,
    val threadId: String,
    val address: String,
    val body: String,
    val timestampMs: Long,
    val isIncoming: Boolean
)

@Immutable
data class CommandOutputEntry(
    val actionId: String,
    val isOk: Boolean,
    val output: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Immutable
data class AppNotificationFilterItem(
    val packageName: String,
    val label: String,
    val muted: Boolean
)

@Immutable
data class PhoneBatterySnapshot(
    val percent: Int = 0,
    val charging: Boolean = false
)

@Immutable
data class SharedIncomingItem(
    val kind: String, // "url", "text", "files"
    val text: String = "",
    val fileUris: List<String> = emptyList(),
    val displayLabel: String = ""
)

@Immutable
data class EcosystemPermissionStatus(
    val notificationListenerGranted: Boolean = false,
    val smsGranted: Boolean = false,
    val phoneStateGranted: Boolean = false,
    val postNotificationsGranted: Boolean = false,
    val safFolderSelected: Boolean = false,
    val biometricAvailable: Boolean = false
)

@Immutable
data class ActiveCallAlert(
    val state: String,
    val number: String,
    val displayName: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * In-process bridge linking Android system services (NotificationListener, MediaSession,
 * Connection foreground service) with the active ViewModel without holding Activity refs.
 */
object EcosystemServiceBridge {
    @Volatile
    var onNotificationPosted: ((com.example.network.NotificationPayload, android.app.Notification?) -> Unit)? = null

    @Volatile
    var onNotificationDismissed: ((String) -> Unit)? = null

    @Volatile
    var onRemoteDismissRequest: ((String) -> Unit)? = null

    @Volatile
    var onRemoteActionRequest: ((String, Int, String) -> Unit)? = null

    @Volatile
    var onMediaSessionCommand: ((Byte, Long?) -> Unit)? = null

    @Volatile
    var onStopFindPhoneRequest: (() -> Unit)? = null

    @Volatile
    var mutedPackagesProvider: (() -> Set<String>)? = null

    @Volatile
    var notificationsEnabledProvider: (() -> Boolean)? = null
}
