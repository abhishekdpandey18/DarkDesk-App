package com.example.services

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.NotificationDeckConfig
import com.example.data.NotificationDeckRepository
import com.example.data.ShadeActionCatalog
import com.example.data.ShadeLockGuard
import com.example.data.ShadeSlotFeedback
import com.example.data.ShadeTapDecision

/**
 * Handles direct taps, lock toggles, host cycling, and refreshes from the
 * Notification Shade Control Deck even when MainActivity is closed.
 */
class NotificationDeckActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val config = NotificationDeckRepository.readFastSnapshot(context)
        val kmLocked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        val live = NotificationDeckBridge.latestLiveState.copy(isKeyguardLocked = kmLocked)

        when (action) {
            NotificationShadeRenderer.ACTION_TOGGLE_LOCK -> {
                val cb = NotificationDeckBridge.onToggleLock
                if (cb != null) {
                    cb()
                } else {
                    val now = System.currentTimeMillis()
                    val nextLocked = !config.isShadeLocked
                    val updated = config.copy(
                        isShadeLocked = nextLocked,
                        lastUnlockedAtMs = if (!nextLocked) now else config.lastUnlockedAtMs
                    )
                    NotificationDeckRepository.writeFastSnapshot(context, updated)
                    NotificationDeckBridge.armedSlotKey = null
                    NotificationShadeRenderer.notifyThrottled(
                        context,
                        updated,
                        live.copy(armedSlotKey = null),
                        NotificationDeckBridge.latestMacros,
                        force = true
                    )
                }
            }

            NotificationShadeRenderer.ACTION_REFRESH -> {
                val cb = NotificationDeckBridge.onRefreshRequested
                if (cb != null) {
                    cb()
                } else {
                    NotificationShadeRenderer.notifyThrottled(
                        context,
                        config,
                        live,
                        NotificationDeckBridge.latestMacros,
                        force = true
                    )
                }
            }

            NotificationShadeRenderer.ACTION_CYCLE_HOST -> {
                NotificationDeckBridge.onCycleHostRequested?.invoke()
                NotificationShadeRenderer.notifyThrottled(
                    context,
                    config,
                    live,
                    NotificationDeckBridge.latestMacros,
                    force = true
                )
            }

            NotificationShadeRenderer.ACTION_EXTEND_SCREEN -> {
                val cb = NotificationDeckBridge.onExtendScreenRequested
                if (cb != null) {
                    cb()
                } else {
                    DarkDeskConnectionService.startForDisplayControl(
                        context,
                        com.example.network.DarkDeskProtocol.DISPLAY_ACTION_START_EXTEND
                    )
                }
            }

            NotificationShadeRenderer.ACTION_SLOT_TAP -> {
                val actionId = intent.getStringExtra(NotificationShadeRenderer.EXTRA_ACTION_ID) ?: return
                val slotKey = intent.getStringExtra(NotificationShadeRenderer.EXTRA_SLOT_KEY) ?: "e_0"
                val macros = NotificationDeckBridge.latestMacros
                val spec = ShadeActionCatalog.resolve(actionId, macros)
                val now = System.currentTimeMillis()

                when (
                    ShadeLockGuard.evaluateTap(
                        config = config,
                        action = spec,
                        isKeyguardLocked = kmLocked,
                        slotKey = slotKey,
                        armedSlotKey = NotificationDeckBridge.armedSlotKey,
                        armedAtMs = NotificationDeckBridge.armedAtMs,
                        nowMs = now
                    )
                ) {
                    ShadeTapDecision.BLOCKED_LOCKSCREEN -> {
                        flashSlot(context, config, live, slotKey, ShadeSlotFeedback.ERROR)
                    }

                    ShadeTapDecision.ARM_2TAP -> {
                        NotificationDeckBridge.armedSlotKey = slotKey
                        NotificationDeckBridge.armedAtMs = now
                        val armedLive = live.copy(
                            armedSlotKey = slotKey,
                            armedAtMs = now,
                            slotFeedback = live.slotFeedback + (slotKey to ShadeSlotFeedback.ARMED_2TAP)
                        )
                        NotificationShadeRenderer.notifyThrottled(
                            context, config, armedLive, macros, force = true
                        )
                    }

                    ShadeTapDecision.REQUIRE_BIOMETRIC -> {
                        val confirmIntent = Intent(context, NotificationActionConfirmActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            putExtra(NotificationShadeRenderer.EXTRA_ACTION_ID, actionId)
                            putExtra(NotificationShadeRenderer.EXTRA_SLOT_KEY, slotKey)
                        }
                        runCatching { context.startActivity(confirmIntent) }
                    }

                    ShadeTapDecision.ALLOW_DIRECT -> {
                        NotificationDeckBridge.armedSlotKey = null
                        dispatchOrWakeService(context, config, live, actionId, slotKey, confirmed = true)
                    }
                }
            }
        }
    }

    private fun dispatchOrWakeService(
        context: Context,
        config: NotificationDeckConfig,
        live: com.example.data.NotificationDeckLiveState,
        actionId: String,
        slotKey: String,
        confirmed: Boolean
    ) {
        val cb = NotificationDeckBridge.onExecuteAction
        if (cb != null) {
            cb(actionId, slotKey, confirmed)
        } else {
            // Cold start wake: start connected-device foreground service with action payload
            flashSlot(context, config, live, slotKey, ShadeSlotFeedback.RUNNING)
            DarkDeskConnectionService.startForDeckAction(context, actionId, slotKey)
        }
    }

    private fun flashSlot(
        context: Context,
        config: NotificationDeckConfig,
        live: com.example.data.NotificationDeckLiveState,
        slotKey: String,
        feedback: ShadeSlotFeedback
    ) {
        val next = live.copy(
            slotFeedback = live.slotFeedback + (slotKey to feedback),
            lastFeedbackAtMs = System.currentTimeMillis()
        )
        NotificationShadeRenderer.notifyThrottled(
            context, config, next, NotificationDeckBridge.latestMacros, force = true
        )
    }
}

/**
 * Updates shade privacy redaction immediately when the phone locks or unlocks,
 * and pauses stat redraws when the screen turns off.
 */
class ScreenLockStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val kmLocked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        val locked = when (action) {
            Intent.ACTION_SCREEN_OFF -> true
            Intent.ACTION_USER_PRESENT -> false
            else -> kmLocked
        }
        val config = NotificationDeckRepository.readFastSnapshot(context)
        val live = NotificationDeckBridge.latestLiveState.copy(isKeyguardLocked = locked)
        NotificationDeckBridge.onScreenLockChanged?.invoke(locked)
        if (action == Intent.ACTION_SCREEN_OFF || action == Intent.ACTION_USER_PRESENT || action == Intent.ACTION_SCREEN_ON) {
            NotificationShadeRenderer.notifyThrottled(
                context,
                config,
                live,
                NotificationDeckBridge.latestMacros,
                force = true
            )
        }
    }
}
