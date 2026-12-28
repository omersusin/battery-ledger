package com.pildefteri.app.core

import kotlin.math.roundToLong

data class TimeLeftSummary(
    val charging: Boolean,
    val minutes: Long?,
    val detail: String?,
    val isFull: Boolean = false,
)

object TimeLeftAnalyzer {

    fun analyze(snapshot: DeviceSnapshot, analysis: PeriodAnalysis?): TimeLeftSummary {
        if (analysis == null || analysis.startMs == null || analysis.endMs == null) {
            return TimeLeftSummary(
                charging = analysis?.isCharging == true,
                minutes = null,
                detail = "No period data.",
            )
        }
        val endMs = analysis.endMs
        if (!analysis.isCharging) {
            val estimate = analysis.estimatedEmptyAtMs
            if (estimate != null && estimate > endMs) {
                val pastPeriod = endMs < snapshot.readAtMs - 120_000L
                return TimeLeftSummary(
                    charging = false,
                    minutes = (estimate - endMs) / 60_000L,
                    detail = if (pastPeriod) {
                        "Estimated time left at the end of the selected period, based on battery drop while not charging."
                    } else {
                        "Based on battery drop while not charging in the selected period."
                    },
                )
            }
            return TimeLeftSummary(
                charging = false,
                minutes = null,
                detail = "Not enough unplugged data in this period for an estimate.",
            )
        }

        val statePoints = snapshot.history.statePoints
        if (statePoints.isEmpty()) {
            return TimeLeftSummary(
                charging = true,
                minutes = null,
                detail = "Charging history is unknown.",
            )
        }
        val now = snapshot.readAtMs
        var sessionStart: Long? = null
        var prevCharging = statePoints.first().charging
        for (i in 1 until statePoints.size) {
            val p = statePoints[i]
            if (p.timeMs > now) break
            if (p.charging && !prevCharging) {
                sessionStart = p.timeMs
            } else if (!p.charging) {
                sessionStart = null
            }
            prevCharging = p.charging
        }
        if (!prevCharging || sessionStart == null) {
            return TimeLeftSummary(
                charging = true,
                minutes = null,
                detail = "Charging start was not found in battery history.",
            )
        }
        val start = sessionStart
        if (start >= now) {
            return TimeLeftSummary(
                charging = true,
                minutes = null,
                detail = "Not enough charging data yet for an estimate.",
            )
        }
        val levelPoints = snapshot.history.levelPoints
        if (levelPoints.isEmpty() || start < levelPoints.first().timeMs - 3_000L) {
            return TimeLeftSummary(
                charging = true,
                minutes = null,
                detail = "Charging start level is unknown.",
            )
        }
        val startLevel = levelAt(levelPoints, start)
        val endLevel = snapshot.battery.level
            ?: levelAt(levelPoints, now)
            ?: snapshot.history.levelPoints.lastOrNull()?.level
        if (startLevel == null || endLevel == null) {
            return TimeLeftSummary(
                charging = true,
                minutes = null,
                detail = "Battery level is unknown.",
            )
        }
        if (endLevel >= 100) {
            return TimeLeftSummary(
                charging = true,
                minutes = 0L,
                detail = "Battery is full.",
                isFull = true,
            )
        }
        val elapsed = now - start
        val gain = endLevel - startLevel
        if (elapsed < 10L * 60_000L || gain < 2) {
            return TimeLeftSummary(
                charging = true,
                minutes = null,
                detail = "Not enough charging data yet for an estimate.",
            )
        }
        val ratePctPerHour = gain.toDouble() / (elapsed / 3_600_000.0)
        if (ratePctPerHour <= 0.0) {
            return TimeLeftSummary(
                charging = true,
                minutes = null,
                detail = "Not enough charging data yet for an estimate.",
            )
        }
        val minutes = ((100 - endLevel) / ratePctPerHour * 60.0).roundToLong()
        if (minutes <= 0L) {
            return TimeLeftSummary(
                charging = true,
                minutes = null,
                detail = "Not enough charging data yet for an estimate.",
            )
        }
        return TimeLeftSummary(
            charging = true,
            minutes = minutes,
            detail = "Based on charging speed in the current charging session. Charging slows near full, so this is approximate.",
        )
    }

    private fun levelAt(points: List<HistoryLevelPoint>, timeMs: Long): Int? {
        var lo = 0
        var hi = points.size - 1
        var found: HistoryLevelPoint? = null
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (points[mid].timeMs <= timeMs) {
                found = points[mid]
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found?.level
    }
}
