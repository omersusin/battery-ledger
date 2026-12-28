package com.pildefteri.app.core

import kotlin.math.max
import kotlin.math.min

data class HeatSummary(
    val batteryNowC: Double?,
    val warmestNowName: String?,
    val warmestNowC: Double?,
    val thermalStatus: Int?,
    val periodMinC: Double?,
    val periodAvgC: Double?,
    val periodMaxC: Double?,
    val timeAbove40Ms: Long?,
    val sampleCount: Int,
)

object HeatAnalyzer {

    private const val HOT_THRESHOLD_TENTHS = 400

    fun analyze(snapshot: DeviceSnapshot, startMs: Long?, endMs: Long?): HeatSummary {
        val readings = snapshot.thermal.readings
        val batteryNowC = readings.firstOrNull { it.name.equals("battery", ignoreCase = true) }?.valueC
            ?: snapshot.battery.temperatureTenthsC?.let { it / 10.0 }
            ?: snapshot.history.temperaturePoints.lastOrNull { it.timeMs <= snapshot.readAtMs }?.let { it.tempTenthsC / 10.0 }
        val warmest = readings
            .filter { it.type in setOf(0, 1, 2, 9) && it.valueC > 0.0 }
            .maxByOrNull { it.valueC }

        var minC: Double? = null
        var avgC: Double? = null
        var maxC: Double? = null
        var timeAbove40: Long? = null
        var sampleCount = 0

        if (startMs != null && endMs != null && endMs > startMs) {
            val allPoints = snapshot.history.temperaturePoints
            val inRange = allPoints.filter { it.timeMs in startMs..endMs }
            sampleCount = inRange.size
            if (inRange.isNotEmpty()) {
                val minTenths = inRange.minOf { it.tempTenthsC }
                val maxTenths = inRange.maxOf { it.tempTenthsC }
                val avgTenths = inRange.sumOf { it.tempTenthsC.toDouble() } / inRange.size
                minC = minTenths / 10.0
                maxC = maxTenths / 10.0
                avgC = avgTenths / 10.0

                val samples = ArrayList<HistoryTempPoint>()
                val before = allPoints.lastOrNull { it.timeMs <= startMs }
                if (before != null) samples.add(before)
                for (p in allPoints) {
                    if (p.timeMs > startMs && p.timeMs < endMs) {
                        if (samples.isEmpty() || samples.last().timeMs != p.timeMs) samples.add(p)
                    }
                }
                val lastAtOrBeforeEnd = allPoints.lastOrNull { it.timeMs <= endMs }
                if (lastAtOrBeforeEnd != null && (samples.isEmpty() || samples.last().timeMs != lastAtOrBeforeEnd.timeMs)) {
                    samples.add(lastAtOrBeforeEnd)
                }
                if (samples.isNotEmpty()) {
                    var hotMs = 0L
                    for (i in 0 until samples.size - 1) {
                        val a = samples[i]
                        val b = samples[i + 1]
                        if (a.tempTenthsC >= HOT_THRESHOLD_TENTHS) {
                            val from = max(startMs, a.timeMs)
                            val to = min(endMs, b.timeMs)
                            if (to > from) hotMs += (to - from)
                        }
                    }
                    val last = samples.last()
                    if (last.timeMs < endMs && last.tempTenthsC >= HOT_THRESHOLD_TENTHS) {
                        val from = max(startMs, last.timeMs)
                        if (endMs > from) hotMs += (endMs - from)
                    }
                    timeAbove40 = hotMs
                }
            }
        }

        return HeatSummary(
            batteryNowC = batteryNowC,
            warmestNowName = warmest?.name,
            warmestNowC = warmest?.valueC,
            thermalStatus = snapshot.thermal.status,
            periodMinC = minC,
            periodAvgC = avgC,
            periodMaxC = maxC,
            timeAbove40Ms = timeAbove40,
            sampleCount = sampleCount,
        )
    }

    fun thermalStatusLabel(status: Int?): String = when (status) {
        0 -> "None"
        1 -> "Light"
        2 -> "Moderate"
        3 -> "Severe"
        4 -> "Critical"
        5 -> "Emergency"
        6 -> "Shutdown"
        else -> "Unknown"
    }
}
