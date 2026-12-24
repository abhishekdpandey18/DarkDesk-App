package com.example.services

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.PowerManager
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.AppVersion
import com.example.MainActivity
import com.example.R
import com.example.data.NotificationDeckConfig
import com.example.data.NotificationDeckLiveState
import com.example.data.NotificationDeckRepository
import com.example.data.ShadeActionCatalog
import com.example.data.ShadeActionSpec
import com.example.data.ShadeButtonShape
import com.example.data.ShadeLockGuard
import com.example.data.ShadeSlotFeedback
import com.example.data.ShadeTintMode
import com.example.data.UnifiedMacro

/**
 * In-process bridge linking notification shade receivers/trampoline to the active ViewModel.
 * Falls back cleanly to starting [DarkDeskConnectionService] on cold start.
 */
object NotificationDeckBridge {
    @Volatile var onExecuteAction: ((actionId: String, slotKey: String, confirmed: Boolean) -> Unit)? = null
    @Volatile var onToggleLock: (() -> Unit)? = null
    @Volatile var onRefreshRequested: (() -> Unit)? = null
    @Volatile var onCycleHostRequested: (() -> Unit)? = null
    @Volatile var onExtendScreenRequested: (() -> Unit)? = null
    @Volatile var onScreenLockChanged: ((isLocked: Boolean) -> Unit)? = null

    @Volatile var latestLiveState: NotificationDeckLiveState = NotificationDeckLiveState()
    @Volatile var latestMacros: List<UnifiedMacro> = emptyList()
    @Volatile var latestAccentColorHex: String = "#00E5FF"
    @Volatile var armedSlotKey: String? = null
    @Volatile var armedAtMs: Long = 0L
}

/**
 * Builds and posts the dual-state (`46dp` collapsed / `<= 177dp` expanded) RemoteViews
 * Control Deck notification using [NotificationCompat.DecoratedCustomViewStyle].
 */
object NotificationShadeRenderer {
    const val CHANNEL_ID = "darkdesk_control_deck_v20"
    const val NOTIFICATION_ID = 2001

    const val ACTION_SLOT_TAP = "com.darkdesk.NOTIF_DECK_ACTION"
    const val ACTION_TOGGLE_LOCK = "com.darkdesk.NOTIF_DECK_TOGGLE_LOCK"
    const val ACTION_REFRESH = "com.darkdesk.NOTIF_DECK_REFRESH"
    const val ACTION_CYCLE_HOST = "com.darkdesk.NOTIF_DECK_CYCLE_HOST"
    const val ACTION_EXTEND_SCREEN = "com.darkdesk.NOTIF_DECK_EXTEND_SCREEN"

    const val EXTRA_ACTION_ID = "extra_action_id"
    const val EXTRA_SLOT_KEY = "extra_slot_key"
    const val EXTRA_CONFIRMED = "extra_confirmed"

    const val REQ_OPEN_APP = 1200
    const val REQ_TOGGLE_LOCK = 1201
    const val REQ_REFRESH = 1202
    const val REQ_CYCLE_HOST = 1203
    const val REQ_EXTEND_SCREEN = 1204

    const val MIN_UPDATE_INTERVAL_MS = 1_000L

    private val COLLAPSED_CONTAINER_IDS = intArrayOf(R.id.nd_c_btn_0, R.id.nd_c_btn_1, R.id.nd_c_btn_2)
    private val COLLAPSED_ICON_IDS = intArrayOf(R.id.nd_c_icon_0, R.id.nd_c_icon_1, R.id.nd_c_icon_2)
    private val COLLAPSED_BADGE_IDS = intArrayOf(R.id.nd_c_badge_0, R.id.nd_c_badge_1, R.id.nd_c_badge_2)

    private val EXPANDED_STAT_IDS = intArrayOf(R.id.nd_stat_0, R.id.nd_stat_1, R.id.nd_stat_2, R.id.nd_stat_3)
    private val EXPANDED_BTN_IDS = intArrayOf(
        R.id.nd_btn_0, R.id.nd_btn_1, R.id.nd_btn_2, R.id.nd_btn_3,
        R.id.nd_btn_4, R.id.nd_btn_5, R.id.nd_btn_6, R.id.nd_btn_7,
        R.id.nd_btn_8, R.id.nd_btn_9, R.id.nd_btn_10, R.id.nd_btn_11
    )
    private val EXPANDED_ICON_IDS = intArrayOf(
        R.id.nd_icon_0, R.id.nd_icon_1, R.id.nd_icon_2, R.id.nd_icon_3,
        R.id.nd_icon_4, R.id.nd_icon_5, R.id.nd_icon_6, R.id.nd_icon_7,
        R.id.nd_icon_8, R.id.nd_icon_9, R.id.nd_icon_10, R.id.nd_icon_11
    )
    private val EXPANDED_LABEL_IDS = intArrayOf(
        R.id.nd_label_0, R.id.nd_label_1, R.id.nd_label_2, R.id.nd_label_3,
        R.id.nd_label_4, R.id.nd_label_5, R.id.nd_label_6, R.id.nd_label_7,
        R.id.nd_label_8, R.id.nd_label_9, R.id.nd_label_10, R.id.nd_label_11
    )
    private val EXPANDED_BADGE_IDS = intArrayOf(
        R.id.nd_badge_0, R.id.nd_badge_1, R.id.nd_badge_2, R.id.nd_badge_3,
        R.id.nd_badge_4, R.id.nd_badge_5, R.id.nd_badge_6, R.id.nd_badge_7,
        R.id.nd_badge_8, R.id.nd_badge_9, R.id.nd_badge_10, R.id.nd_badge_11
    )

    @Volatile private var lastPostedAtMs: Long = 0L

    fun requestCodeForSlot(isCollapsed: Boolean, index: Int): Int =
        if (isCollapsed) 1100 + index else 1000 + index

    fun shapeDrawableFor(shape: ShadeButtonShape): Int = when (shape) {
        ShadeButtonShape.SQUIRCLE -> R.drawable.bg_notif_btn_squircle
        ShadeButtonShape.PILL -> R.drawable.bg_notif_btn_pill
        ShadeButtonShape.ROUNDED -> R.drawable.bg_notif_btn_rounded
    }

    fun iconResForKey(iconKey: String): Int = when (iconKey.lowercase()) {
        "lock" -> R.drawable.ic_nd_lock
        "unlock" -> R.drawable.ic_nd_unlock
        "power" -> R.drawable.ic_nd_power
        "sleep" -> R.drawable.ic_nd_sleep
        "shield" -> R.drawable.ic_nd_shield
        "play" -> R.drawable.ic_nd_play
        "next" -> R.drawable.ic_nd_next
        "prev" -> R.drawable.ic_nd_prev
        "vol_up" -> R.drawable.ic_nd_vol_up
        "vol_down" -> R.drawable.ic_nd_vol_down
        "mute" -> R.drawable.ic_nd_mute
        "mic_off" -> R.drawable.ic_nd_mic_off
        "display" -> R.drawable.ic_nd_display
        "camera" -> R.drawable.ic_nd_camera
        "record" -> R.drawable.ic_nd_record
        "screenshot" -> R.drawable.ic_nd_screenshot
        "window" -> R.drawable.ic_nd_window
        "clipboard" -> R.drawable.ic_nd_clipboard
        "focus" -> R.drawable.ic_nd_focus
        "refresh" -> R.drawable.ic_nd_refresh
        "terminal" -> R.drawable.ic_nd_terminal
        else -> R.drawable.ic_nd_bolt
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_deck_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_deck_channel_desc)
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    fun isDeviceKeyguardLocked(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    fun notifyThrottled(
        context: Context,
        config: NotificationDeckConfig,
        liveState: NotificationDeckLiveState,
        macros: List<UnifiedMacro>,
        force: Boolean = false
    ): Boolean {
        NotificationDeckBridge.latestLiveState = liveState
        NotificationDeckBridge.latestMacros = macros
        NotificationDeckRepository.writeFastSnapshot(context, config)

        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!config.enabled || ShadeLockGuard.shouldHideEntireDeck(config, liveState.isKeyguardLocked)) {
            nm.cancel(NOTIFICATION_ID)
            return false
        }
        if (!canPostNotifications(context)) return false

        val pm = context.getSystemService(PowerManager::class.java)
        if (!force && pm != null && !pm.isInteractive) {
            return false
        }

        val now = System.currentTimeMillis()
        val minGap = maxOf(MIN_UPDATE_INTERVAL_MS, config.refreshIntervalSec * 1_000L)
        if (!force && (now - lastPostedAtMs) < minGap) {
            return false
        }

        ensureChannel(context)
        val notification = buildNotification(
            context = context,
            config = config,
            liveState = liveState,
            macros = macros,
            accentHex = NotificationDeckBridge.latestAccentColorHex
        )
        lastPostedAtMs = now
        return runCatching {
            nm.notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    fun buildNotification(
        context: Context,
        config: NotificationDeckConfig,
        liveState: NotificationDeckLiveState,
        macros: List<UnifiedMacro>,
        accentHex: String = "#00E5FF"
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            context,
            REQ_OPEN_APP,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val collapsedViews = buildCollapsedRemoteViews(context, config, liveState, macros, accentHex)
        val expandedViews = buildExpandedRemoteViews(context, config, liveState, macros, accentHex)

        val visibility = when {
            ShadeLockGuard.shouldHideEntireDeck(config, liveState.isKeyguardLocked) -> NotificationCompat.VISIBILITY_SECRET
            config.lockScreenPolicy == com.example.data.ShadeLockScreenPolicy.SHOW_FULL -> NotificationCompat.VISIBILITY_PUBLIC
            else -> NotificationCompat.VISIBILITY_PRIVATE
        }

        val subtitle = buildSubtitle(liveState, config)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_darkdesk_notification)
            .setContentTitle(AppVersion.APP_FULL_TITLE)
            .setContentText(subtitle)
            .setSubText(AppVersion.APP_FULL_TITLE)
            .setOngoing(config.persistent)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(visibility)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(collapsedViews)
            .setCustomBigContentView(expandedViews)
            .setContentIntent(openIntent)
            .build()
    }

    private fun buildCollapsedRemoteViews(
        context: Context,
        config: NotificationDeckConfig,
        liveState: NotificationDeckLiveState,
        macros: List<UnifiedMacro>,
        accentHex: String
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.notif_deck_collapsed)
        val locked = ShadeLockGuard.isEffectivelyLocked(config)
        val statsOnly = ShadeLockGuard.isStatsOnlyMode(config, liveState.isKeyguardLocked)

        val dotRes = when {
            locked -> R.drawable.bg_notif_dot_locked
            liveState.isConnected -> R.drawable.bg_notif_dot_online
            else -> R.drawable.bg_notif_dot_offline
        }
        rv.setImageViewResource(R.id.nd_collapsed_dot, dotRes)

        val hostTitle = when {
            liveState.isConnected && liveState.hostName.isNotBlank() -> {
                val ping = liveState.pingMs?.let { " · ${it}ms" }.orEmpty()
                "${liveState.hostName}$ping"
            }
            else -> AppVersion.APP_FULL_TITLE
        }
        rv.setTextViewText(R.id.nd_collapsed_title, hostTitle)
        rv.setTextViewText(R.id.nd_collapsed_subtitle, buildSubtitle(liveState, config))

        val shapeRes = shapeDrawableFor(config.buttonShape)
        val slots = if (statsOnly) emptyList() else config.effectiveCollapsedSlots()
        for (i in 0 until 3) {
            val containerId = COLLAPSED_CONTAINER_IDS[i]
            if (i >= slots.size) {
                rv.setViewVisibility(containerId, View.GONE)
                continue
            }
            val action = ShadeActionCatalog.resolve(slots[i], macros)
            val restricted = ShadeLockGuard.isActionRestrictedOnLockScreen(config, liveState.isKeyguardLocked, action)
            val slotKey = "c_$i"
            rv.setViewVisibility(containerId, View.VISIBLE)
            rv.setInt(containerId, "setBackgroundResource", shapeRes)
            rv.setImageViewResource(
                COLLAPSED_ICON_IDS[i],
                if (restricted) R.drawable.ic_nd_lock else iconResForKey(action.iconKey)
            )
            val tint = resolveIconTint(context, config.tintMode, action, accentHex, restricted)
            rv.setInt(COLLAPSED_ICON_IDS[i], "setColorFilter", tint)

            val badgeText = badgeForSlot(liveState, slotKey, locked || restricted)
            if (badgeText.isNotEmpty()) {
                rv.setTextViewText(COLLAPSED_BADGE_IDS[i], badgeText)
                rv.setViewVisibility(COLLAPSED_BADGE_IDS[i], View.VISIBLE)
            } else {
                rv.setViewVisibility(COLLAPSED_BADGE_IDS[i], View.GONE)
            }
            rv.setOnClickPendingIntent(
                containerId,
                slotPendingIntent(context, isCollapsed = true, index = i, actionId = action.id, slotKey = slotKey)
            )
        }
        return rv
    }

    private fun buildExpandedRemoteViews(
        context: Context,
        config: NotificationDeckConfig,
        liveState: NotificationDeckLiveState,
        macros: List<UnifiedMacro>,
        accentHex: String
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.notif_deck_expanded)
        val locked = ShadeLockGuard.isEffectivelyLocked(config)
        val statsOnly = ShadeLockGuard.isStatsOnlyMode(config, liveState.isKeyguardLocked)

        // Row 1: Telemetry strip
        val showStats = config.showStatsRow && config.statMetrics.isNotEmpty()
        rv.setViewVisibility(R.id.nd_stats_row, if (showStats) View.VISIBLE else View.GONE)
        if (showStats) {
            for (i in 0 until 4) {
                val statId = EXPANDED_STAT_IDS[i]
                if (i < config.statMetrics.size) {
                    rv.setViewVisibility(statId, View.VISIBLE)
                    rv.setTextViewText(statId, liveState.formatStat(config.statMetrics[i]))
                } else {
                    rv.setViewVisibility(statId, View.GONE)
                }
            }
        }

        // Redacted banner when locked to Stats Only
        rv.setViewVisibility(R.id.nd_redacted_banner, if (statsOnly) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.nd_grid_row_0, if (statsOnly) View.GONE else View.VISIBLE)

        val cols = config.gridLayout.cols
        val rows = config.gridLayout.rows
        rv.setViewVisibility(
            R.id.nd_grid_row_1,
            if (!statsOnly && rows > 1) View.VISIBLE else View.GONE
        )
        rv.setViewVisibility(
            R.id.nd_grid_row_2,
            if (!statsOnly && rows > 2) View.VISIBLE else View.GONE
        )

        val shapeRes = shapeDrawableFor(config.buttonShape)
        val slots = config.effectiveExpandedSlots()
        val labelTextSizeSp = when (config.buttonDensity) {
            com.example.data.ShadeButtonDensity.COMPACT -> 9f
            com.example.data.ShadeButtonDensity.STANDARD -> 10f
            com.example.data.ShadeButtonDensity.LARGE -> 11f
        }

        if (!statsOnly) {
            for (r in 0 until 3) {
                for (c in 0 until 4) {
                    val xmlIndex = r * 4 + c
                    val containerId = EXPANDED_BTN_IDS[xmlIndex]
                    if (r >= rows || c >= cols) {
                        rv.setViewVisibility(containerId, View.GONE)
                        continue
                    }
                    val logicalIndex = r * cols + c
                    if (logicalIndex >= slots.size) {
                        rv.setViewVisibility(containerId, View.GONE)
                        continue
                    }
                    val action = ShadeActionCatalog.resolve(slots[logicalIndex], macros)
                    val restricted = ShadeLockGuard.isActionRestrictedOnLockScreen(config, liveState.isKeyguardLocked, action)
                    val slotKey = "e_$logicalIndex"

                    rv.setViewVisibility(containerId, View.VISIBLE)
                    rv.setInt(containerId, "setBackgroundResource", shapeRes)
                    rv.setImageViewResource(
                        EXPANDED_ICON_IDS[xmlIndex],
                        if (restricted) R.drawable.ic_nd_lock else iconResForKey(action.iconKey)
                    )
                    val tint = resolveIconTint(context, config.tintMode, action, accentHex, restricted)
                    rv.setInt(EXPANDED_ICON_IDS[xmlIndex], "setColorFilter", tint)

                    if (config.showLabels) {
                        rv.setViewVisibility(EXPANDED_LABEL_IDS[xmlIndex], View.VISIBLE)
                        rv.setTextViewTextSize(EXPANDED_LABEL_IDS[xmlIndex], android.util.TypedValue.COMPLEX_UNIT_SP, labelTextSizeSp)
                        rv.setTextViewText(
                            EXPANDED_LABEL_IDS[xmlIndex],
                            if (restricted) "Locked" else action.shortLabel
                        )
                    } else {
                        rv.setViewVisibility(EXPANDED_LABEL_IDS[xmlIndex], View.GONE)
                    }

                    val badgeText = badgeForSlot(liveState, slotKey, locked || restricted)
                    if (badgeText.isNotEmpty()) {
                        rv.setTextViewText(EXPANDED_BADGE_IDS[xmlIndex], badgeText)
                        rv.setViewVisibility(EXPANDED_BADGE_IDS[xmlIndex], View.VISIBLE)
                    } else {
                        rv.setViewVisibility(EXPANDED_BADGE_IDS[xmlIndex], View.GONE)
                    }

                    rv.setOnClickPendingIntent(
                        containerId,
                        slotPendingIntent(context, isCollapsed = false, index = logicalIndex, actionId = action.id, slotKey = slotKey)
                    )
                }
            }
        }

        // Footer bar
        val footerDot = when {
            locked -> R.drawable.bg_notif_dot_locked
            liveState.isConnected -> R.drawable.bg_notif_dot_online
            else -> R.drawable.bg_notif_dot_offline
        }
        rv.setImageViewResource(R.id.nd_footer_dot, footerDot)
        val hostLabel = if (liveState.hostName.isNotBlank()) {
            val modeSuffix = if (liveState.transportLabel.isNotBlank()) " · ${liveState.transportLabel}" else ""
            val cycleSuffix = if (liveState.pairedHostCount > 1) " ▾" else ""
            "${liveState.hostName}$modeSuffix$cycleSuffix"
        } else {
            AppVersion.APP_FULL_TITLE
        }
        rv.setTextViewText(R.id.nd_footer_host_label, hostLabel)
        rv.setOnClickPendingIntent(R.id.nd_footer_host, footerPendingIntent(context, ACTION_CYCLE_HOST, REQ_CYCLE_HOST))

        rv.setInt(
            R.id.nd_footer_screen_icon,
            "setColorFilter",
            ContextCompat.getColor(
                context,
                if (liveState.isDisplayActive) R.color.notif_deck_accent_content else R.color.notif_deck_text_primary
            )
        )
        rv.setTextViewText(
            R.id.nd_footer_screen_text,
            if (liveState.isDisplayActive) "Live" else "Screen"
        )
        rv.setOnClickPendingIntent(R.id.nd_footer_screen, footerPendingIntent(context, ACTION_EXTEND_SCREEN, REQ_EXTEND_SCREEN))

        rv.setImageViewResource(
            R.id.nd_footer_lock_icon,
            if (locked) R.drawable.ic_nd_lock else R.drawable.ic_nd_unlock
        )
        rv.setInt(
            R.id.nd_footer_lock_icon,
            "setColorFilter",
            ContextCompat.getColor(
                context,
                if (locked) R.color.notif_deck_locked else R.color.notif_deck_text_primary
            )
        )
        rv.setTextViewText(R.id.nd_footer_lock_text, if (locked) "Locked" else "Lock")
        rv.setOnClickPendingIntent(R.id.nd_footer_lock, footerPendingIntent(context, ACTION_TOGGLE_LOCK, REQ_TOGGLE_LOCK))

        rv.setInt(
            R.id.nd_footer_refresh_icon,
            "setColorFilter",
            ContextCompat.getColor(context, R.color.notif_deck_text_primary)
        )
        rv.setOnClickPendingIntent(R.id.nd_footer_refresh, footerPendingIntent(context, ACTION_REFRESH, REQ_REFRESH))

        return rv
    }

    private fun slotPendingIntent(
        context: Context,
        isCollapsed: Boolean,
        index: Int,
        actionId: String,
        slotKey: String
    ): PendingIntent {
        val intent = Intent(ACTION_SLOT_TAP).apply {
            component = ComponentName(context, NotificationDeckActionReceiver::class.java)
            putExtra(EXTRA_ACTION_ID, actionId)
            putExtra(EXTRA_SLOT_KEY, slotKey)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCodeForSlot(isCollapsed, index),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun footerPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(action).apply {
            component = ComponentName(context, NotificationDeckActionReceiver::class.java)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun resolveIconTint(
        context: Context,
        tintMode: ShadeTintMode,
        action: ShadeActionSpec,
        accentHex: String,
        restricted: Boolean
    ): Int {
        if (restricted) return ContextCompat.getColor(context, R.color.notif_deck_locked)
        val isNight = (context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        return when (tintMode) {
            ShadeTintMode.MONOCHROME -> ContextCompat.getColor(context, R.color.notif_deck_text_primary)
            ShadeTintMode.APP_ACCENT -> {
                if (!isNight) ContextCompat.getColor(context, R.color.notif_deck_accent_content)
                else parseHexSafe(accentHex, ContextCompat.getColor(context, R.color.notif_deck_accent_content))
            }
            ShadeTintMode.PER_BUTTON -> {
                val base = parseHexSafe(action.colorHex, ContextCompat.getColor(context, R.color.notif_deck_accent_content))
                if (!isNight) darkenForLightSurface(base) else base
            }
        }
    }

    private fun darkenForLightSurface(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        if (hsv[2] > 0.65f) hsv[2] = 0.58f
        if (hsv[1] > 0.25f) hsv[1] = (hsv[1] * 1.15f).coerceAtMost(1f)
        return Color.HSVToColor(hsv)
    }

    private fun parseHexSafe(raw: String, fallback: Int): Int =
        runCatching { Color.parseColor(raw) }.getOrDefault(fallback)

    private fun badgeForSlot(liveState: NotificationDeckLiveState, slotKey: String, showLockHint: Boolean): String {
        val fb = liveState.slotFeedback[slotKey]
        if (fb != null && fb != ShadeSlotFeedback.IDLE) return fb.badgeText()
        if (ShadeLockGuard.isArmed(liveState.armedSlotKey, liveState.armedAtMs, slotKey)) return "?"
        return if (showLockHint) "•" else ""
    }

    private fun buildSubtitle(liveState: NotificationDeckLiveState, config: NotificationDeckConfig): String {
        if (ShadeLockGuard.isEffectivelyLocked(config)) return "Locked · ${config.lockMode.label}"
        if (!liveState.isConnected) return "Offline · ${AppVersion.APP_FULL_TITLE}"
        val parts = buildList {
            liveState.cpuPercent?.let { add("CPU $it%") }
            liveState.ramPercent?.let { add("RAM $it%") }
            liveState.pingMs?.let { add("${it}ms") }
        }
        return if (parts.isNotEmpty()) parts.joinToString(" · ") else "Connected · ${AppVersion.APP_FULL_TITLE}"
    }
}
