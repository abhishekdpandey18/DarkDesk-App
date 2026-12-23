package com.example.services

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.example.data.NotificationDeckRepository
import com.example.data.ShadeActionCatalog
import com.example.data.ShadeSlotFeedback

/**
 * Translucent, no-history trampoline activity hosting native [BiometricAuthHelper]
 * (with PIN/Keyguard fallback) for sensitive Notification Shade Control Deck buttons.
 */
class NotificationActionConfirmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val actionId = intent.getStringExtra(NotificationShadeRenderer.EXTRA_ACTION_ID)
        val slotKey = intent.getStringExtra(NotificationShadeRenderer.EXTRA_SLOT_KEY) ?: "e_0"

        if (actionId.isNullOrBlank()) {
            finish()
            return
        }

        val spec = ShadeActionCatalog.resolve(actionId, NotificationDeckBridge.latestMacros)
        BiometricAuthHelper.authenticate(
            activity = this,
            title = "Confirm ${spec.fullLabel}",
            onSuccess = {
                NotificationDeckBridge.armedSlotKey = null
                val cb = NotificationDeckBridge.onExecuteAction
                if (cb != null) {
                    cb(actionId, slotKey, true)
                } else {
                    DarkDeskConnectionService.startForDeckAction(this, actionId, slotKey)
                }
                finish()
            },
            onError = { message ->
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                val cfg = NotificationDeckRepository.readFastSnapshot(this)
                val live = NotificationDeckBridge.latestLiveState.copy(
                    slotFeedback = NotificationDeckBridge.latestLiveState.slotFeedback + (slotKey to ShadeSlotFeedback.ERROR)
                )
                NotificationShadeRenderer.notifyThrottled(
                    this, cfg, live, NotificationDeckBridge.latestMacros, force = true
                )
                finish()
            }
        )
    }
}
