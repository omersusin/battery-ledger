package com.pildefteri.app.core

import android.content.Context

data class ChargeAlertSettings(
    val chargeLevelEnabled: Boolean = true,
    val chargeLevelPct: Int = 80,
    val tempEnabled: Boolean = true,
    val tempThresholdC: Int = 45,
)

object ChargeAlertStore {
    private const val PREFS = "charge_alerts"
    private const val KEY_LEVEL_ENABLED = "level_enabled"
    private const val KEY_LEVEL_PCT = "level_pct"
    private const val KEY_TEMP_ENABLED = "temp_enabled"
    private const val KEY_TEMP_C = "temp_c"

    fun load(context: Context): ChargeAlertSettings {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return ChargeAlertSettings(
            chargeLevelEnabled = prefs.getBoolean(KEY_LEVEL_ENABLED, true),
            chargeLevelPct = prefs.getInt(KEY_LEVEL_PCT, 80).coerceIn(50, 100),
            tempEnabled = prefs.getBoolean(KEY_TEMP_ENABLED, true),
            tempThresholdC = prefs.getInt(KEY_TEMP_C, 45).coerceIn(35, 60),
        )
    }

    fun save(context: Context, settings: ChargeAlertSettings) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LEVEL_ENABLED, settings.chargeLevelEnabled)
            .putInt(KEY_LEVEL_PCT, settings.chargeLevelPct.coerceIn(50, 100))
            .putBoolean(KEY_TEMP_ENABLED, settings.tempEnabled)
            .putInt(KEY_TEMP_C, settings.tempThresholdC.coerceIn(35, 60))
            .apply()
    }
}

object ChargeAlertEvaluator {
    fun shouldNotifyChargeLevel(
        levelPct: Int?,
        charging: Boolean,
        settings: ChargeAlertSettings,
        alreadySent: Boolean,
    ): Boolean = charging &&
        !alreadySent &&
        settings.chargeLevelEnabled &&
        levelPct != null &&
        levelPct >= settings.chargeLevelPct

    fun shouldNotifyHighTemp(
        tempC: Double?,
        charging: Boolean,
        settings: ChargeAlertSettings,
        alreadySent: Boolean,
    ): Boolean = charging &&
        !alreadySent &&
        settings.tempEnabled &&
        tempC != null &&
        tempC >= settings.tempThresholdC
}
