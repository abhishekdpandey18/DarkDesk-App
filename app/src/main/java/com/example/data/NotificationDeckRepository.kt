package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow

/**
 * Coordinates DataStore persistence and a synchronous SharedPreferences mirror so
 * cold-start BroadcastReceivers and ScreenLockStateReceiver can read NotificationDeckConfig
 * in under 1ms without blocking the main thread.
 */
class NotificationDeckRepository(
    private val context: Context,
    private val dataStore: DarkDeskDataStore
) {
    private val fastPrefs = context.getSharedPreferences(FAST_PREFS_NAME, Context.MODE_PRIVATE)

    val configFlow: Flow<NotificationDeckConfig> = dataStore.notificationDeckConfigFlow

    suspend fun save(config: NotificationDeckConfig) {
        val json = NotificationDeckCodec.encode(config)
        fastPrefs.edit().putString(KEY_CONFIG_JSON, json).apply()
        dataStore.saveNotificationDeckConfig(config)
    }

    suspend fun applyPreset(current: NotificationDeckConfig, preset: ShadePreset): NotificationDeckConfig {
        val updated = current.copy(
            gridLayout = preset.gridLayout,
            collapsedCount = preset.collapsedSlots.size.coerceIn(0, 3),
            collapsedSlots = preset.collapsedSlots,
            expandedSlots = preset.expandedSlots,
            statMetrics = preset.statMetrics,
            activePresetId = preset.id
        )
        save(updated)
        return updated
    }

    suspend fun assignExpandedSlot(
        current: NotificationDeckConfig,
        index: Int,
        actionId: String
    ): NotificationDeckConfig {
        val list = current.effectiveExpandedSlots().toMutableList()
        if (index in list.indices) {
            list[index] = actionId
        }
        val updated = current.copy(expandedSlots = list, activePresetId = "custom")
        save(updated)
        return updated
    }

    suspend fun assignCollapsedSlot(
        current: NotificationDeckConfig,
        index: Int,
        actionId: String
    ): NotificationDeckConfig {
        val list = current.collapsedSlots.toMutableList()
        while (list.size <= index && list.size < 3) {
            list.add("lock_pc")
        }
        if (index in list.indices) {
            list[index] = actionId
        }
        val updated = current.copy(collapsedSlots = list.take(3), activePresetId = "custom")
        save(updated)
        return updated
    }

    suspend fun swapExpandedSlots(
        current: NotificationDeckConfig,
        fromIndex: Int,
        toIndex: Int
    ): NotificationDeckConfig {
        val list = current.effectiveExpandedSlots().toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return current
        val tmp = list[fromIndex]
        list[fromIndex] = list[toIndex]
        list[toIndex] = tmp
        val updated = current.copy(expandedSlots = list, activePresetId = "custom")
        save(updated)
        return updated
    }

    suspend fun swapStatMetrics(
        current: NotificationDeckConfig,
        fromIndex: Int,
        toIndex: Int
    ): NotificationDeckConfig {
        val list = current.statMetrics.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return current
        val tmp = list[fromIndex]
        list[fromIndex] = list[toIndex]
        list[toIndex] = tmp
        val updated = current.copy(statMetrics = list)
        save(updated)
        return updated
    }

    suspend fun toggleStatMetric(
        current: NotificationDeckConfig,
        metric: ShadeStatMetric
    ): NotificationDeckConfig {
        val list = current.statMetrics.toMutableList()
        if (metric in list) {
            list.remove(metric)
        } else if (list.size < 4) {
            list.add(metric)
        }
        val updated = current.copy(statMetrics = list)
        save(updated)
        return updated
    }

    fun writeFastMirror(config: NotificationDeckConfig) {
        fastPrefs.edit().putString(KEY_CONFIG_JSON, NotificationDeckCodec.encode(config)).apply()
    }

    companion object {
        private const val FAST_PREFS_NAME = "darkdesk_notif_deck_fast"
        private const val KEY_CONFIG_JSON = "config_json"

        fun readFastSnapshot(context: Context): NotificationDeckConfig {
            val prefs = context.getSharedPreferences(FAST_PREFS_NAME, Context.MODE_PRIVATE)
            return NotificationDeckCodec.decode(prefs.getString(KEY_CONFIG_JSON, null))
        }

        fun writeFastSnapshot(context: Context, config: NotificationDeckConfig) {
            context.getSharedPreferences(FAST_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CONFIG_JSON, NotificationDeckCodec.encode(config))
                .apply()
        }
    }
}
