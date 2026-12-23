package com.example.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * In-process bridge for Tasker intents and Home Screen AppWidgets to trigger ViewModel actions.
 */
object V17ServiceBridge {
    @Volatile var onActionTrigger: ((String) -> Unit)? = null
    @Volatile var onConnectHost: ((String) -> Unit)? = null
    @Volatile var onPanicLock: ((String) -> Unit)? = null
    @Volatile var onWidgetAction: ((String) -> Unit)? = null
}

/**
 * Exported BroadcastReceiver enabling Tasker / Automate / MacroDroid automation:
 * - `com.darkdesk.ACTION_TRIGGER` (extra: `action_id`)
 * - `com.darkdesk.CONNECT_HOST` (extra: `host_id` or `ip`)
 * - `com.darkdesk.PANIC_LOCK`
 */
class DarkDeskAutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TRIGGER -> {
                val id = intent.getStringExtra("action_id").orEmpty().trim()
                if (id.isNotEmpty()) V17ServiceBridge.onActionTrigger?.invoke(id)
            }
            ACTION_CONNECT -> {
                val host = intent.getStringExtra("host_id") ?: intent.getStringExtra("ip").orEmpty()
                if (host.isNotBlank()) V17ServiceBridge.onConnectHost?.invoke(host.trim())
            }
            ACTION_PANIC -> {
                V17ServiceBridge.onPanicLock?.invoke("intent")
            }
        }
    }

    companion object {
        const val ACTION_TRIGGER = "com.darkdesk.ACTION_TRIGGER"
        const val ACTION_CONNECT = "com.darkdesk.CONNECT_HOST"
        const val ACTION_PANIC = "com.darkdesk.PANIC_LOCK"
    }
}
