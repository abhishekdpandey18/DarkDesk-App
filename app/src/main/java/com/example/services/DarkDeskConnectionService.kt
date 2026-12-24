package com.example.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.AppVersion
import com.example.MainActivity
import com.example.R
import com.example.data.NotificationDeckRepository
import com.example.data.ShadeActionCatalog
import com.example.data.ShadeSlotFeedback
import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Connected-device foreground service keeping DarkDesk v2.3.1 TLS links responsive
 * while the screen is off or another app is in front, handling cold-start
 * Mega Notification Shade Deck button execution and on-demand 0x57 display toggles.
 */
class DarkDeskConnectionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lockReceiver: ScreenLockStateReceiver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        registerLockReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val title = intent?.getStringExtra(EXTRA_TITLE) ?: AppVersion.APP_FULL_TITLE
        val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE) ?: "Connected"
        val notification = buildNotification(title, subtitle)
        val startedForeground = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.onFailure { e ->
            Log.w("DarkDeskConnService", "Unable to start foreground service: ${e.message}")
        }.getOrDefault(false)

        if (!startedForeground) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_DECK_EXECUTE -> {
                val actionId = intent.getStringExtra(EXTRA_DECK_ACTION_ID).orEmpty()
                val slotKey = intent.getStringExtra(EXTRA_DECK_SLOT_KEY).orEmpty().ifBlank { "e_0" }
                if (actionId.isNotBlank()) {
                    executeColdStartDeckAction(actionId, slotKey)
                }
            }
            ACTION_DISPLAY_CONTROL -> {
                val displayAction = intent.getStringExtra(EXTRA_DISPLAY_ACTION)
                    ?.takeIf { it in DarkDeskProtocol.VALID_DISPLAY_ACTIONS }
                    ?: DarkDeskProtocol.DISPLAY_ACTION_START_EXTEND
                executeDisplayControl(displayAction)
            }
        }
        return START_STICKY
    }

    private fun executeDisplayControl(displayAction: String) {
        scope.launch {
            val cb = NotificationDeckBridge.onExtendScreenRequested
            if (cb != null && displayAction != DarkDeskProtocol.DISPLAY_ACTION_STOP) {
                cb()
                return@launch
            }
            runCatching {
                Socket().use { sock ->
                    sock.connect(InetSocketAddress(DarkDeskProtocol.USB_LOOPBACK_HOST, AppVersion.CONTROL_PORT), 900)
                    val pkt = ControlPacket.DisplaySessionControl(action = displayAction)
                    val bytes = DarkDeskProtocol.encodeControlPacket(pkt)
                    DataOutputStream(sock.getOutputStream()).use { dos ->
                        dos.write(bytes)
                        dos.flush()
                    }
                }
            }
        }
    }

    private fun executeColdStartDeckAction(actionId: String, slotKey: String) {
        scope.launch {
            val config = NotificationDeckRepository.readFastSnapshot(applicationContext)
            val macros = NotificationDeckBridge.latestMacros
            val spec = ShadeActionCatalog.resolve(actionId, macros)
            val packet = buildPacketForSpec(spec)
            val ok = try {
                val cb = NotificationDeckBridge.onExecuteAction
                if (cb != null) {
                    cb(actionId, slotKey, true)
                    true
                } else {
                    // Cold-start loopback USB tunnel attempt on control port 5901
                    Socket().use { sock ->
                        sock.connect(InetSocketAddress("127.0.0.1", AppVersion.CONTROL_PORT), 900)
                        val bytes = DarkDeskProtocol.encodeControlPacket(packet)
                        DataOutputStream(sock.getOutputStream()).use { dos ->
                            dos.write(bytes)
                            dos.flush()
                        }
                    }
                    true
                }
            } catch (_: Exception) {
                false
            }
            val next = NotificationDeckBridge.latestLiveState.copy(
                slotFeedback = NotificationDeckBridge.latestLiveState.slotFeedback + (
                    slotKey to if (ok) ShadeSlotFeedback.SUCCESS else ShadeSlotFeedback.ERROR
                    ),
                lastFeedbackAtMs = System.currentTimeMillis()
            )
            NotificationShadeRenderer.notifyThrottled(
                applicationContext, config, next, macros, force = true
            )
        }
    }

    private fun buildPacketForSpec(spec: com.example.data.ShadeActionSpec): ControlPacket =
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
                val vol = when (spec.commandPayload) {
                    "volume_up" -> 0.85f
                    "volume_down" -> 0.35f
                    else -> null
                }
                ControlPacket.MediaCommand(cmdId = cmdId, volume = vol)
            }
            DarkDeskProtocol.TYPE_PANIC_LOCK -> ControlPacket.PanicLock(reason = "notif_shade")
            DarkDeskProtocol.TYPE_HOST_RECORD -> ControlPacket.HostRecord(active = true, elapsedSeconds = 0L)
            DarkDeskProtocol.TYPE_HOST_SCREENSHOT -> ControlPacket.HostScreenshot(saveToHost = true, label = "shade")
            DarkDeskProtocol.TYPE_DESKTOP_LOCK -> ControlPacket.DesktopLock(action = spec.commandPayload, biometricVerified = true)
            DarkDeskProtocol.TYPE_MACRO_COMMAND_EXECUTE -> ControlPacket.MacroCommandExecute(
                macroId = spec.commandPayload,
                confirmed = true,
                sourceSurface = "overlay_deck"
            )
            DarkDeskProtocol.TYPE_CLIPBOARD -> ControlPacket.Clipboard("")
            else -> ControlPacket.ActionTrigger(actionId = spec.commandPayload, confirmed = true)
        }

    private fun registerLockReceiver() {
        if (lockReceiver != null) return
        val rx = ScreenLockStateReceiver()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, rx, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        lockReceiver = rx
    }

    override fun onDestroy() {
        lockReceiver?.let { runCatching { unregisterReceiver(it) } }
        lockReceiver = null
        scope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(title: String, subtitle: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_darkdesk_notification)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openIntent)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Device Link",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "darkdesk_connection_v16"
        private const val NOTIFICATION_ID = 1601
        private const val ACTION_STOP = "com.example.darkdesk.STOP_CONNECTION_SERVICE"
        private const val ACTION_DECK_EXECUTE = "com.example.darkdesk.DECK_EXECUTE"
        private const val ACTION_DISPLAY_CONTROL = "com.example.darkdesk.DISPLAY_CONTROL"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_SUBTITLE = "extra_subtitle"
        private const val EXTRA_DECK_ACTION_ID = "extra_deck_action_id"
        private const val EXTRA_DECK_SLOT_KEY = "extra_deck_slot_key"
        private const val EXTRA_DISPLAY_ACTION = "extra_display_action"

        fun start(context: Context, subtitle: String) {
            val intent = Intent(context, DarkDeskConnectionService::class.java).apply {
                putExtra(EXTRA_TITLE, AppVersion.APP_FULL_TITLE)
                putExtra(EXTRA_SUBTITLE, subtitle)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun startForDeckAction(context: Context, actionId: String, slotKey: String) {
            val intent = Intent(context, DarkDeskConnectionService::class.java).apply {
                action = ACTION_DECK_EXECUTE
                putExtra(EXTRA_TITLE, AppVersion.APP_FULL_TITLE)
                putExtra(EXTRA_SUBTITLE, "Running action")
                putExtra(EXTRA_DECK_ACTION_ID, actionId)
                putExtra(EXTRA_DECK_SLOT_KEY, slotKey)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun startForDisplayControl(context: Context, displayAction: String) {
            val intent = Intent(context, DarkDeskConnectionService::class.java).apply {
                action = ACTION_DISPLAY_CONTROL
                putExtra(EXTRA_TITLE, AppVersion.APP_FULL_TITLE)
                putExtra(
                    EXTRA_SUBTITLE,
                    if (displayAction == DarkDeskProtocol.DISPLAY_ACTION_STOP) "Control Ready" else "Display Live"
                )
                putExtra(EXTRA_DISPLAY_ACTION, displayAction)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, DarkDeskConnectionService::class.java).apply { action = ACTION_STOP }
                )
            }
        }
    }
}
