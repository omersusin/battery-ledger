package com.pildefteri.app.core

data class UnusualUseSummary(
    val overallRatePctPerHour: Double?,
    val screenOnRatePctPerHour: Double?,
    val screenOffRatePctPerHour: Double?,
    val topScreenOffUid: Int?,
    val topScreenOffMah: Double?,
    val highScreenOffRate: Boolean,
    val enoughData: Boolean,
)

object UnusualUseAnalyzer {

    fun analyze(analysis: PeriodAnalysis?): UnusualUseSummary {
        if (analysis == null || analysis.startMs == null || analysis.endMs == null) {
            return UnusualUseSummary(null, null, null, null, null, false, false)
        }
        val nonChargingMs = listOfNotNull(
            analysis.screenOnMs,
            analysis.awakeScreenOffMs,
            analysis.deepSleepMs,
        ).sum()
        val drop = analysis.dropPct
        val enough = drop != null && drop >= 5 && nonChargingMs >= 30L * 60_000L
        val overallRate = if (enough && drop != null && nonChargingMs > 0L) {
            drop / (nonChargingMs / 3_600_000.0)
        } else null

        val screenOnMs = analysis.screenOnMs
        val awakeMs = analysis.awakeScreenOffMs
        val deepMs = analysis.deepSleepMs
        val screenOffMs = if (awakeMs != null && deepMs != null) awakeMs + deepMs else null
        val screenOnRate = if (enough && drop != null && screenOnMs != null && screenOnMs >= 60_000L && analysis.screenOnBatteryPct != null) {
            (drop * analysis.screenOnBatteryPct / 100.0) / (screenOnMs / 3_600_000.0)
        } else null
        val screenOffPct = if (analysis.awakeScreenOffBatteryPct != null && analysis.deepSleepBatteryPct != null) {
            analysis.awakeScreenOffBatteryPct + analysis.deepSleepBatteryPct
        } else null
        val screenOffRate = if (enough && drop != null && screenOffMs != null && screenOffMs >= 60_000L && screenOffPct != null) {
            (drop * screenOffPct / 100.0) / (screenOffMs / 3_600_000.0)
        } else null
        val highScreenOff = screenOnRate != null && screenOffRate != null && screenOnRate > 0.0 &&
            screenOffRate > screenOnRate * 1.05
        val topOff = if (analysis.appsKnown) {
            analysis.allApps.maxByOrNull { it.screenOffMah }?.takeIf { it.screenOffMah >= 0.005 }
        } else null
        return UnusualUseSummary(
            overallRatePctPerHour = overallRate,
            screenOnRatePctPerHour = screenOnRate,
            screenOffRatePctPerHour = screenOffRate,
            topScreenOffUid = topOff?.uid,
            topScreenOffMah = topOff?.screenOffMah,
            highScreenOffRate = highScreenOff,
            enoughData = enough,
        )
    }
}
