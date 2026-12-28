package com.pildefteri.app.core

import java.io.File

data class ProbeSummary(
    val historyStart: String?,
    val historyMemory: String?,
    val uidGroups: Int,
    val capacityLine: String?,
    val alarmBytes: Long,
    val powerBytes: Long,
    val deviceIdleBytes: Long,
    val batteryBytes: Long,
    val settingsLines: List<String>,
)

fun summarizeProbe(file: File): ProbeSummary {
    var historyStart: String? = null
    var historyMemory: String? = null
    var uidGroups = 0
    var capacityLine: String? = null
    var section = "main"
    val sizes = mutableMapOf<String, Long>()
    val settings = mutableListOf<String>()
    file.bufferedReader().useLines { lines ->
        for (line in lines) {
            when (line) {
                AccessCoordinator.MARK_BATTERYSTATS -> section = "batterystats"
                AccessCoordinator.MARK_ALARM -> section = "alarm"
                AccessCoordinator.MARK_POWER -> section = "power"
                AccessCoordinator.MARK_DEVICEIDLE -> section = "deviceidle"
                AccessCoordinator.MARK_BATTERY -> section = "battery"
                AccessCoordinator.MARK_SETTINGS -> section = "settings"
                else -> {
                    sizes[section] = (sizes[section] ?: 0L) + line.length + 1L
                    if (section == "batterystats") {
                        if (historyMemory == null && line.startsWith("Battery History [Format:")) {
                            historyMemory = line
                        }
                        if (historyStart == null && historyMemory != null && line.contains("RESET:TIME:")) {
                            historyStart = line.trim()
                        }
                        if (line.matches(Regex("""^\s{2}UID (?:u0a\d+|\d+):.*"""))) {
                            uidGroups++
                        }
                        if (capacityLine == null && line.trim().startsWith("Capacity:") &&
                            line.contains("Computed drain:")
                        ) {
                            capacityLine = line.trim()
                        }
                    }
                    if (section == "settings" && line.isNotBlank()) {
                        settings.add(line.trim())
                    }
                }
            }
        }
    }
    return ProbeSummary(
        historyStart = historyStart,
        historyMemory = historyMemory,
        uidGroups = uidGroups,
        capacityLine = capacityLine,
        alarmBytes = sizes["alarm"] ?: 0L,
        powerBytes = sizes["power"] ?: 0L,
        deviceIdleBytes = sizes["deviceidle"] ?: 0L,
        batteryBytes = sizes["battery"] ?: 0L,
        settingsLines = settings,
    )
}
