package com.pildefteri.app.core

import android.content.Context

data class DisconnectAlertState(
    val unplugTimes: List<Long> = emptyList(),
    val lastWarningAtMs: Long? = null,
)

data class DisconnectDecision(
    val warn: Boolean,
    val next: DisconnectAlertState,
)

object DisconnectAlertPolicy {
    const val REPEAT_WINDOW_MS = 10L * 60_000L

    fun onConfirmedUnplug(state: DisconnectAlertState, nowMs: Long): DisconnectDecision {
        val recent = state.unplugTimes
            .filter { nowMs - it in 0..REPEAT_WINDOW_MS }
            .plus(nowMs)
            .takeLast(10)
        val warnedRecently = state.lastWarningAtMs?.let { nowMs - it in 0..REPEAT_WINDOW_MS } == true
        val warn = recent.size >= 2 && !warnedRecently
        val next = DisconnectAlertState(
            unplugTimes = recent,
            lastWarningAtMs = if (warn) nowMs else state.lastWarningAtMs,
        )
        return DisconnectDecision(warn, next)
    }
}

object DisconnectAlertStore {
    private const val PREFS = "disconnect_alerts"
    private const val KEY_TIMES = "unplug_times"
    private const val KEY_LAST_WARN = "last_warning_ms"

    fun load(context: Context): DisconnectAlertState {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val times = prefs.getString(KEY_TIMES, "")
            .orEmpty()
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
        val lastWarn = prefs.getLong(KEY_LAST_WARN, -1L).takeIf { it > 0L }
        return DisconnectAlertState(times, lastWarn)
    }

    fun save(context: Context, state: DisconnectAlertState) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TIMES, state.unplugTimes.joinToString(","))
            .putLong(KEY_LAST_WARN, state.lastWarningAtMs ?: -1L)
            .apply()
    }
}
