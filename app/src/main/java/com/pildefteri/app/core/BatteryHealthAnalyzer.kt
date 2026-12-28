package com.pildefteri.app.core

import java.util.Locale
import kotlin.math.roundToInt

data class BatteryHealthSummary(
    val statusText: String?,
    val learnedCapacityMah: Double?,
    val designCapacityMah: Double?,
    val healthPct: Int?,
    val cycleCount: Int?,
    val note: String?,
)

object BatteryHealthAnalyzer {

    fun analyze(snapshot: DeviceSnapshot): BatteryHealthSummary {
        val statusText = healthLabel(snapshot.battery.healthText ?: snapshot.history.healthStatus)
            ?: snapshot.battery.health?.let { healthLabel(it.toString()) }
        val learned = snapshot.summary.capacityMah ?: snapshot.battery.maxCapacityMah
        val design = snapshot.battery.designCapacityMah
        val healthPct = if (learned != null && design != null && design > 0.0) {
            (learned / design * 100.0).roundToInt().coerceIn(0, 100)
        } else null
        val cycleCount = snapshot.battery.cycleCount
        val missing = buildList {
            if (design == null) add("design capacity")
            if (cycleCount == null) add("cycle count")
        }
        val note = if (missing.isNotEmpty()) {
            "Not available in direct mode: ${missing.joinToString(" and ")}."
        } else null
        return BatteryHealthSummary(
            statusText = statusText,
            learnedCapacityMah = learned,
            designCapacityMah = design,
            healthPct = healthPct,
            cycleCount = cycleCount,
            note = note,
        )
    }

    private fun healthLabel(raw: String?): String? {
        val value = raw?.trim()?.lowercase(Locale.US) ?: return null
        if (value.isEmpty()) return null
        return when (value) {
            "good", "2" -> "Good"
            "overheat", "3" -> "Overheat"
            "dead", "4" -> "Dead"
            "over voltage", "over_voltage", "5" -> "Over voltage"
            "unspecified failure", "unspecified_failure", "6" -> "Unspecified failure"
            "cold", "7" -> "Cold"
            "unknown", "1" -> "Unknown"
            else -> value.replaceFirstChar { it.uppercase(Locale.US) }
        }
    }
}
