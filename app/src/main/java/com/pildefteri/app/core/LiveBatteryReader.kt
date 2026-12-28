package com.pildefteri.app.core

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlin.math.abs

object LiveBatteryReader {

    fun readStatusFromIntent(intent: Intent?, atMs: Long = System.currentTimeMillis()): LiveBatteryStatus? {
        if (intent == null) return null
        return LiveBatteryStatusParser.fromValues(
            levelRaw = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
            status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1),
            plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
            atMs = atMs,
        )
    }

    fun readStatus(context: Context): LiveBatteryStatus? {
        val sticky = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        return readStatusFromIntent(sticky)
    }

    fun read(context: Context, snapshot: DeviceSnapshot, intent: Intent? = null): LiveBattery {
        val fallback = LiveBatteryAnalyzer.analyze(snapshot)
        val batteryManager = context.applicationContext.getSystemService(BatteryManager::class.java)
        val currentUa = runCatching {
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        }.getOrNull()
        val sticky = intent ?: runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val voltageMv = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        val tempTenths = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = if (sticky != null) {
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL ||
                plugged != 0
        } else fallback.charging
        return fromValues(
            tempTenthsC = tempTenths?.takeIf { it != Int.MIN_VALUE && it > -400 },
            voltageMv = voltageMv?.takeIf { it > 0 },
            currentUa = currentUa,
            charging = charging,
            fallback = fallback,
        )
    }

    fun fromValues(
        tempTenthsC: Int?,
        voltageMv: Int?,
        currentUa: Int?,
        charging: Boolean,
        fallback: LiveBattery,
    ): LiveBattery {
        val currentMa = currentUa
            ?.takeIf { it != Int.MIN_VALUE && it != 0 }
            ?.let { abs(it) / 1000.0 }
            ?: fallback.currentMa
        val voltageV = voltageMv?.let { it / 1000.0 } ?: fallback.voltageV
        val tempC = tempTenthsC?.let { it / 10.0 } ?: fallback.temperatureC
        val powerMw = if (currentMa != null && voltageV != null && voltageV > 0.0) {
            currentMa * voltageV
        } else null
        return LiveBattery(
            temperatureC = tempC,
            voltageV = voltageV,
            currentMa = currentMa,
            powerMw = powerMw,
            charging = charging,
        )
    }
}
