package com.pildefteri.app.core

import java.time.Instant
import java.time.ZoneId
import kotlin.math.max

data class NightReport(
    val startMs: Long,
    val endMs: Long,
    val lostPct: Int,
    val likelyCause: String,
    val text: String,
)

object NightReportAnalyzer {
    fun analyze(snapshot: DeviceSnapshot, nowMs: Long): NightReport? {
        val zone = ZoneId.systemDefault()
        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        val today = now.toLocalDate()
        val yesterday = today.minusDays(1)
        val sixAm = today.atTime(6, 0).atZone(zone).toInstant().toEpochMilli()
        val nightStart = yesterday.atTime(22, 0).atZone(zone).toInstant().toEpochMilli()
        val nightEnd = sixAm
        if (nowMs < sixAm) return null
        if (nightEnd - nightStart < 60L * 60_000L) return null
        val history = snapshot.history
        val points = history.levelPoints
        if (points.isEmpty()) return null
        if (nightStart < points.first().timeMs - 3_000L) return null
        val startLevel = levelAt(points, nightStart) ?: return null
        val endLevel = levelAt(points, nightEnd) ?: return null
        val lost = nonChargingDrops(history, nightStart, nightEnd, startLevel, endLevel)
        if (lost < 2) return null
        val analysis = PeriodAnalyzer.analyze(
            snapshot = snapshot,
            selection = PeriodSelection(PeriodKind.CUSTOM, nightStart, nightEnd),
            latestUnplug = null,
            customStartSnapshot = null,
            customEndSnapshot = null,
            nowMs = nowMs,
        )
        val screenDrain = analysis.screenOnDrainMah
        val awakeDrain = analysis.awakeScreenOffDrainMah
        val deepDrain = analysis.deepSleepDrainMah
        val likelyCause = when {
            screenDrain == null || awakeDrain == null || deepDrain == null -> "Unknown"
            screenDrain >= awakeDrain + deepDrain && screenDrain > 0.0 -> "screen use"
            deepDrain >= awakeDrain && deepDrain > 0.0 -> "sleep drain"
            awakeDrain > 0.0 -> "awake background use"
            else -> "Unknown"
        }
        val text = "Last night the battery lost $lost% while unplugged. Likely cause: $likelyCause."
        return NightReport(nightStart, nightEnd, lost, likelyCause, text)
    }

    private fun nonChargingDrops(
        history: HistoryData,
        startMs: Long,
        endMs: Long,
        startLevel: Int,
        endLevel: Int,
    ): Int {
        val points = history.levelPoints
        val statePoints = history.statePoints
        var prevTime = startMs
        var prevLevel = startLevel
        var lost = 0
        for (p in points) {
            if (p.timeMs <= startMs) continue
            if (p.timeMs >= endMs) break
            if (p.level < prevLevel) {
                val mid = prevTime + (p.timeMs - prevTime) / 2
                if (!chargingAt(statePoints, mid)) lost += prevLevel - p.level
            }
            prevTime = p.timeMs
            prevLevel = p.level
        }
        if (endLevel < prevLevel) {
            val mid = prevTime + (endMs - prevTime) / 2
            if (!chargingAt(statePoints, mid)) lost += prevLevel - endLevel
        }
        return lost
    }

    private fun chargingAt(points: List<HistoryStatePoint>, timeMs: Long): Boolean {
        var lo = 0
        var hi = points.size - 1
        var found: HistoryStatePoint? = null
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (points[mid].timeMs <= timeMs) {
                found = points[mid]
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found?.charging == true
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
