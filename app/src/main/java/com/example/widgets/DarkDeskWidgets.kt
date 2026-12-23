package com.example.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.AppVersion
import com.example.MainActivity
import com.example.R
import com.example.services.V17ServiceBridge

object DarkDeskWidgetUpdater {
    private const val PREFS = "darkdesk_widget_cache"

    fun saveAndPush(context: Context, status: String, cpuPercent: Int?, ramPercent: Int?, batteryPercent: Int?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putString("status", status)
            .putInt("cpu", cpuPercent ?: -1)
            .putInt("ram", ramPercent ?: -1)
            .putInt("bat", batteryPercent ?: -1)
            .apply()
        runCatching {
            val mgr = AppWidgetManager.getInstance(context) ?: return
            val largeIds = mgr.getAppWidgetIds(ComponentName(context, DarkDeskWidgetProvider::class.java))
            if (largeIds.isNotEmpty()) DarkDeskWidgetProvider.updateAll(context, mgr, largeIds)
            val smallIds = mgr.getAppWidgetIds(ComponentName(context, DarkDeskWidgetCompactProvider::class.java))
            if (smallIds.isNotEmpty()) DarkDeskWidgetCompactProvider.updateAll(context, mgr, smallIds)
        }
    }

    fun readSummary(context: Context): Triple<String, String, String> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val status = prefs.getString("status", "Offline").orEmpty()
        val cpu = prefs.getInt("cpu", -1).let { if (it >= 0) "$it%" else "—" }
        val ram = prefs.getInt("ram", -1).let { if (it >= 0) "$it%" else "—" }
        val bat = prefs.getInt("bat", -1).let { if (it >= 0) "$it%" else "—" }
        return Triple(status, "CPU $cpu  ·  RAM $ram  ·  BAT $bat", "CPU $cpu  ·  BAT $bat")
    }

    fun widgetActionIntent(context: Context, actionKey: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, DarkDeskWidgetProvider::class.java).apply {
            action = DarkDeskWidgetProvider.ACTION_WIDGET
            putExtra("widget_action", actionKey)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun openAppIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}

class DarkDeskWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context, manager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET) {
            val key = intent.getStringExtra("widget_action").orEmpty()
            if (key == "panic") {
                V17ServiceBridge.onPanicLock?.invoke("widget")
            } else if (key.isNotEmpty()) {
                V17ServiceBridge.onWidgetAction?.invoke(key)
            }
        }
    }

    companion object {
        const val ACTION_WIDGET = "com.darkdesk.WIDGET_ACTION"

        fun updateAll(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val (status, statsLine, _) = DarkDeskWidgetUpdater.readSummary(context)
            ids.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_darkdesk)
                views.setTextViewText(R.id.widget_title, AppVersion.APP_FULL_TITLE)
                views.setTextViewText(R.id.widget_status, status)
                views.setTextViewText(R.id.widget_stats, statsLine)
                views.setOnClickPendingIntent(R.id.widget_root, DarkDeskWidgetUpdater.openAppIntent(context))
                views.setOnClickPendingIntent(R.id.widget_btn_lock, DarkDeskWidgetUpdater.widgetActionIntent(context, "lock", 1))
                views.setOnClickPendingIntent(R.id.widget_btn_mute, DarkDeskWidgetUpdater.widgetActionIntent(context, "mute", 2))
                views.setOnClickPendingIntent(R.id.widget_btn_focus, DarkDeskWidgetUpdater.widgetActionIntent(context, "focus", 3))
                views.setOnClickPendingIntent(R.id.widget_btn_panic, DarkDeskWidgetUpdater.widgetActionIntent(context, "panic", 4))
                manager.updateAppWidget(id, views)
            }
        }
    }
}

class DarkDeskWidgetCompactProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context, manager, appWidgetIds)
    }

    companion object {
        fun updateAll(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val (_, _, compactLine) = DarkDeskWidgetUpdater.readSummary(context)
            ids.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_darkdesk_compact)
                views.setTextViewText(R.id.widget_compact_title, AppVersion.APP_FULL_TITLE)
                views.setTextViewText(R.id.widget_compact_stats, compactLine)
                views.setOnClickPendingIntent(R.id.widget_compact_root, DarkDeskWidgetUpdater.openAppIntent(context))
                views.setOnClickPendingIntent(R.id.widget_compact_panic, DarkDeskWidgetUpdater.widgetActionIntent(context, "panic", 5))
                manager.updateAppWidget(id, views)
            }
        }
    }
}
