package com.example.data

enum class ShadeTapDecision {
    ALLOW_DIRECT,
    ARM_2TAP,
    REQUIRE_BIOMETRIC,
    BLOCKED_LOCKSCREEN
}

/**
 * Pure security and accidental-tap policy guard for the Notification Shade Control Deck.
 * Handles 2-Tap 3-second confirmation window, biometric gating, auto-lock timer, and
 * Android lock-screen redaction policies.
 */
object ShadeLockGuard {
    const val TWO_TAP_WINDOW_MS = 3_000L

    fun shouldHideEntireDeck(config: NotificationDeckConfig, isKeyguardLocked: Boolean): Boolean =
        isKeyguardLocked && config.lockScreenPolicy == ShadeLockScreenPolicy.HIDDEN

    fun isStatsOnlyMode(config: NotificationDeckConfig, isKeyguardLocked: Boolean): Boolean =
        isKeyguardLocked && config.lockScreenPolicy == ShadeLockScreenPolicy.STATS_ONLY

    fun isActionRestrictedOnLockScreen(
        config: NotificationDeckConfig,
        isKeyguardLocked: Boolean,
        action: ShadeActionSpec
    ): Boolean {
        if (!isKeyguardLocked) return false
        return when (config.lockScreenPolicy) {
            ShadeLockScreenPolicy.SHOW_FULL -> false
            ShadeLockScreenPolicy.HIDE_SENSITIVE -> action.isSensitive
            ShadeLockScreenPolicy.STATS_ONLY -> true
            ShadeLockScreenPolicy.HIDDEN -> true
        }
    }

    fun isEffectivelyLocked(config: NotificationDeckConfig, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (config.lockMode == ShadeLockMode.OFF) return false
        if (config.isShadeLocked) return true
        val autoMin = config.autoLockMinutes
        if (autoMin > 0 && config.lastUnlockedAtMs > 0L) {
            return (nowMs - config.lastUnlockedAtMs) >= autoMin * 60_000L
        }
        return false
    }

    fun isArmed(
        armedSlotKey: String?,
        armedAtMs: Long,
        slotKey: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (armedSlotKey != slotKey) return false
        return (nowMs - armedAtMs) in 0L..TWO_TAP_WINDOW_MS
    }

    fun evaluateTap(
        config: NotificationDeckConfig,
        action: ShadeActionSpec,
        isKeyguardLocked: Boolean,
        slotKey: String,
        armedSlotKey: String?,
        armedAtMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): ShadeTapDecision {
        if (isActionRestrictedOnLockScreen(config, isKeyguardLocked, action)) {
            return ShadeTapDecision.BLOCKED_LOCKSCREEN
        }
        if (config.lockMode == ShadeLockMode.BIOMETRIC && (action.isSensitive || isEffectivelyLocked(config, nowMs))) {
            return ShadeTapDecision.REQUIRE_BIOMETRIC
        }
        val locked = isEffectivelyLocked(config, nowMs)
        if (locked && config.lockMode == ShadeLockMode.TWO_TAP) {
            return if (isArmed(armedSlotKey, armedAtMs, slotKey, nowMs)) {
                ShadeTapDecision.ALLOW_DIRECT
            } else {
                ShadeTapDecision.ARM_2TAP
            }
        }
        if (action.isSensitive && config.lockMode == ShadeLockMode.TWO_TAP && isKeyguardLocked) {
            return if (isArmed(armedSlotKey, armedAtMs, slotKey, nowMs)) {
                ShadeTapDecision.ALLOW_DIRECT
            } else {
                ShadeTapDecision.ARM_2TAP
            }
        }
        return ShadeTapDecision.ALLOW_DIRECT
    }
}
