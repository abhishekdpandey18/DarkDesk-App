package com.example.services

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Base64
import android.util.Log
import com.example.data.EcosystemServiceBridge
import com.example.network.NotificationPayload
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Bidirectional notification sync listener (Protocol v1.6 packets 0x11–0x13).
 * Respects per-app muted packages and supports inline RemoteInput reply & action triggers.
 */
class DarkDeskNotificationListener : NotificationListenerService() {

    private val activeNotificationsMap = ConcurrentHashMap<String, StatusBarNotification>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        EcosystemServiceBridge.onRemoteDismissRequest = { notifId ->
            runCatching {
                val sbn = activeNotificationsMap[notifId]
                if (sbn != null) {
                    cancelNotification(sbn.key)
                } else {
                    cancelNotification(notifId)
                }
            }.onFailure { Log.w(TAG, "Dismiss failed: ${it.message}") }
        }
        EcosystemServiceBridge.onRemoteActionRequest = { notifId, actionIndex, replyText ->
            executeRemoteAction(notifId, actionIndex, replyText)
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        EcosystemServiceBridge.onRemoteDismissRequest = null
        EcosystemServiceBridge.onRemoteActionRequest = null
        activeNotificationsMap.clear()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        if (sbn.isOngoing && (sbn.notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return
        if (EcosystemServiceBridge.notificationsEnabledProvider?.invoke() == false) return
        val muted = EcosystemServiceBridge.mutedPackagesProvider?.invoke().orEmpty()
        if (pkg in muted) return

        val notif = sbn.notification ?: return
        val extras = notif.extras ?: Bundle.EMPTY
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))

        val actions = notif.actions?.take(4).orEmpty()
        val actionLabels = actions.mapNotNull { it.title?.toString()?.trim()?.takeIf(String::isNotEmpty) }
        val canReply = actions.any { !it.remoteInputs.isNullOrEmpty() }

        val iconB64 = runCatching {
            val drawable = notif.smallIcon?.loadDrawable(this)
                ?: packageManager.getApplicationIcon(pkg)
            drawableToTinyBase64Png(drawable)
        }.getOrNull()

        activeNotificationsMap[sbn.key] = sbn
        val payload = NotificationPayload(
            id = sbn.key,
            appName = appLabel,
            packageName = pkg,
            title = title.take(120),
            text = text.take(400),
            priority = notif.priority,
            iconBase64 = iconB64,
            actions = actionLabels,
            canReply = canReply,
            timestampMs = sbn.postTime
        )
        EcosystemServiceBridge.onNotificationPosted?.invoke(payload, notif)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        activeNotificationsMap.remove(sbn.key)
        if (sbn.packageName == packageName) return
        EcosystemServiceBridge.onNotificationDismissed?.invoke(sbn.key)
    }

    private fun executeRemoteAction(notifId: String, actionIndex: Int, replyText: String) {
        val sbn = activeNotificationsMap[notifId] ?: return
        val actions = sbn.notification?.actions ?: return
        val target = when {
            replyText.isNotBlank() -> actions.firstOrNull { !it.remoteInputs.isNullOrEmpty() }
                ?: actions.getOrNull(actionIndex)
            else -> actions.getOrNull(actionIndex)
        } ?: return
        val pendingIntent: PendingIntent = target.actionIntent ?: return
        runCatching {
            val remoteInputs = target.remoteInputs
            if (!remoteInputs.isNullOrEmpty() && replyText.isNotBlank()) {
                val intent = Intent()
                val bundle = Bundle()
                for (ri in remoteInputs) {
                    bundle.putCharSequence(ri.resultKey, replyText)
                }
                RemoteInput.addResultsToIntent(remoteInputs, intent, bundle)
                pendingIntent.send(this, 0, intent)
            } else {
                pendingIntent.send()
            }
        }.onFailure { Log.w(TAG, "Action send failed: ${it.message}") }
    }

    private fun drawableToTinyBase64Png(drawable: Drawable): String? {
        val size = 32
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 80, out)
        bmp.recycle()
        val bytes = out.toByteArray()
        return if (bytes.size > 4096) null else Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    companion object {
        private const val TAG = "DarkDeskNotifListener"
    }
}
