package com.pildefteri.app.core

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.pildefteri.app.MainActivity
import com.pildefteri.app.R
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class BatteryWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val snapshot = runCatching { SnapshotCache.load(context) }.getOrNull()
        for (id in appWidgetIds) {
            updateWidget(context, appWidgetManager, id, snapshot)
        }
    }

    companion object {
        private const val PREFS = "widget_stats"
        private const val KEY_TIME_LEFT_MS = "time_left_ms"
        private const val KEY_TIME_LEFT_SET_AT = "time_left_set_at_ms"

        fun storeAnalysis(context: Context, snapshot: DeviceSnapshot, analysis: PeriodAnalysis) {
            val app = context.applicationContext
            val endMs = analysis.endMs
            val remaining = if (endMs == null) {
                null
            } else {
                analysis.estimatedEmptyAtMs?.takeIf { it > endMs }?.let { it - endMs }
            }
            val valid = remaining != null &&
                !analysis.isCharging &&
                endMs != null &&
                endMs >= snapshot.readAtMs - 120_000L
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_TIME_LEFT_MS, if (valid) remaining ?: -1L else -1L)
                .putLong(KEY_TIME_LEFT_SET_AT, if (valid) System.currentTimeMillis() else -1L)
                .apply()
            updateAll(app, snapshot)
        }

        fun updateAll(context: Context, snapshot: DeviceSnapshot? = null) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app) ?: return
            val ids = try {
                manager.getAppWidgetIds(ComponentName(app, BatteryWidgetProvider::class.java))
            } catch (_: Throwable) {
                return
            }
            if (ids.isEmpty()) return
            val snap = snapshot ?: runCatching { SnapshotCache.load(app) }.getOrNull()
            for (id in ids) {
                updateWidget(app, manager, id, snap)
            }
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            snapshot: DeviceSnapshot?,
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_battery)
            val level = snapshot?.battery?.level
                ?: snapshot?.history?.levelPoints?.lastOrNull()?.level
            views.setTextViewText(R.id.widget_level, level?.let { "$it%" } ?: "--")
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val timeLeftMs = prefs.getLong(KEY_TIME_LEFT_MS, -1L)
            val prefsSetAt = prefs.getLong(KEY_TIME_LEFT_SET_AT, -1L)
            val now = System.currentTimeMillis()
            val timeLeftValid = timeLeftMs >= 0L &&
                prefsSetAt > 0L &&
                snapshot != null &&
                now - snapshot.readAtMs <= 30L * 60_000L
            val screenOnMs = snapshot?.let { screenOnTodayMs(it) }
            val metrics = "Screen on ${if (screenOnMs != null) formatDuration(screenOnMs) else "Unknown"} | " +
                "Time left ${if (timeLeftValid) "${formatDuration(timeLeftMs)} (est.)" else "Unknown"}"
            views.setTextViewText(R.id.widget_metrics, metrics)
            val status = when {
                snapshot == null -> "Open app to load data"
                PeriodAnalyzer.isCurrentlyCharging(snapshot) -> {
                    "Charging, data ${dataAge(now, snapshot.readAtMs)}"
                }
                else -> {
                    "On battery, data ${dataAge(now, snapshot.readAtMs)}"
                }
            }
            views.setTextViewText(R.id.widget_status, status)
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            manager.updateAppWidget(widgetId, views)
        }

        private fun dataAge(nowMs: Long, dataMs: Long): String {
            val minutes = (nowMs - dataMs).coerceAtLeast(0L) / 60_000L
            return when {
                minutes < 1L -> "just now"
                minutes == 1L -> "1m old"
                else -> "${minutes}m old"
            }
        }

        internal fun screenOnTodayMs(snapshot: DeviceSnapshot): Long? {
            val points = snapshot.history.statePoints
            if (points.isEmpty()) return null
            val zone = ZoneId.systemDefault()
            val readAt = snapshot.readAtMs
            val start = Instant.ofEpochMilli(readAt).atZone(zone).toLocalDate()
                .atStartOfDay(zone).toInstant().toEpochMilli()
            if (start < points.first().timeMs - 3_000L || readAt <= start) return null
            var screenOn = false
            var cursor = start
            var total = 0L
            var initialized = false
            for (p in points) {
                if (p.timeMs <= start) {
                    screenOn = p.screenOn
                    initialized = true
                    continue
                }
                if (p.timeMs >= readAt) break
                if (!initialized) {
                    screenOn = p.screenOn
                    initialized = true
                    cursor = p.timeMs
                    continue
                }
                if (p.screenOn != screenOn) {
                    if (screenOn && p.timeMs > cursor) total += (p.timeMs - cursor)
                    cursor = p.timeMs
                    screenOn = p.screenOn
                }
            }
            if (screenOn && readAt > cursor) total += (readAt - cursor)
            return total
        }

        private fun formatDuration(ms: Long): String {
            val totalMinutes = ms / 60_000L
            val days = totalMinutes / (24L * 60L)
            val hours = (totalMinutes % (24L * 60L)) / 60L
            val minutes = totalMinutes % 60L
            return when {
                days > 0 -> "${days}d ${hours}h"
                hours > 0 -> "${hours}h ${minutes}m"
                else -> "${minutes}m"
            }
        }
    }
}
