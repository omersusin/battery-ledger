package com.pildefteri.app.core

import kotlin.math.abs

data class LiveBattery(
    val temperatureC: Double?,
    val voltageV: Double?,
    val currentMa: Double?,
    val powerMw: Double?,
    val charging: Boolean,
)

object LiveBatteryAnalyzer {

    fun analyze(snapshot: DeviceSnapshot): LiveBattery {
        val readings = snapshot.thermal.readings
        val temperatureC = readings.firstOrNull { it.name.equals("battery", ignoreCase = true) }?.valueC
            ?: snapshot.battery.temperatureTenthsC?.let { it / 10.0 }
            ?: snapshot.history.temperaturePoints.lastOrNull { it.timeMs <= snapshot.readAtMs }?.let { it.tempTenthsC / 10.0 }
        val voltageV = readings.firstOrNull { it.name.equals("vbat", ignoreCase = true) || it.type == 6 }?.valueC
            ?: snapshot.battery.voltageMv?.let { it / 1000.0 }
        val rawCurrent = readings.firstOrNull { it.name.equals("ibat", ignoreCase = true) || it.type == 7 }?.valueC
        val currentMa = rawCurrent?.let { raw ->
            val ma = if (abs(raw) < 20.0) raw * 1000.0 else raw
            abs(ma)
        }
        val powerMw = if (currentMa != null && voltageV != null && voltageV > 0.0) {
            currentMa * voltageV
        } else null
        return LiveBattery(
            temperatureC = temperatureC,
            voltageV = voltageV,
            currentMa = currentMa,
            powerMw = powerMw,
            charging = PeriodAnalyzer.isCurrentlyCharging(snapshot),
        )
    }
}
