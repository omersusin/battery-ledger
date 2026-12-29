package com.pildefteri.app.core

data class NightReport(
    val startMs: Long,
    val endMs: Long,
    val lostPct: Int,
    val pctPerHour: Double,
    val chargedWhileSlept: Boolean,
    val topWakeReason: String?,
)

object NightReportAnalyzer {
    private const val LOOKBACK_MS = 30L * 3_600_000L
    private const val MIN_SLEEP_MS = 3L * 3_600_000L
    private const val SHORT_BREAK_MS = 10L * 60_000L
    private const val FINISHED_AFTER_MS = 30L * 60_000L
    private const val LEVEL_START_TOLERANCE_MS = 3_000L

    private data class ScreenInterval(val startMs: Long, val endMs: Long, val screenOn: Boolean)

    private data class SleepStretch(val startMs: Long, val endMs: Long, val finished: Boolean)

    fun analyze(snapshot: DeviceSnapshot, nowMs: Long): NightReport? {
        val history = snapshot.history
        val statePoints = history.statePoints
        val levelPoints = history.levelPoints
        if (statePoints.isEmpty() || levelPoints.isEmpty()) return null

        val fromMs = nowMs - LOOKBACK_MS
        val firstPoint = statePoints.first()
        val effectiveFrom = maxOf(fromMs, firstPoint.timeMs)
        if (effectiveFrom >= nowMs) return null
        val screenOnAtStart = stateAt(statePoints, effectiveFrom)?.screenOn ?: firstPoint.screenOn

        val intervals = buildScreenIntervals(statePoints, effectiveFrom, nowMs, screenOnAtStart)
        val stretches = findSleepStretches(intervals, nowMs)
        val best = stretches
            .filter { it.finished && it.endMs - it.startMs >= MIN_SLEEP_MS }
            .maxByOrNull { it.endMs - it.startMs } ?: return null

        if (levelPoints.first().timeMs > best.startMs + LEVEL_START_TOLERANCE_MS) return null
        val startLevel = levelAt(levelPoints, best.startMs) ?: return null
        val endLevel = levelAt(levelPoints, best.endMs) ?: return null
        val charged = allChargingBetween(statePoints, best.startMs, best.endMs)
        val lost = if (charged) 0 else nonChargingDrops(history, best.startMs, best.endMs, startLevel, endLevel)
        val hours = (best.endMs - best.startMs).toDouble() / 3_600_000.0
        val pctPerHour = if (charged || hours <= 0.0) 0.0 else lost / hours
        return NightReport(
            startMs = best.startMs,
            endMs = best.endMs,
            lostPct = lost,
            pctPerHour = pctPerHour,
            chargedWhileSlept = charged,
            topWakeReason = topWakeReason(history.wakeEvents, best.startMs, best.endMs),
        )
    }

    private fun buildScreenIntervals(
        points: List<HistoryStatePoint>,
        fromMs: Long,
        endMs: Long,
        screenOnAtStart: Boolean,
    ): List<ScreenInterval> {
        val out = ArrayList<ScreenInterval>()
        var cursor = fromMs
        var currentOn = screenOnAtStart
        for (p in points) {
            if (p.timeMs <= fromMs) continue
            if (p.timeMs >= endMs) break
            if (p.screenOn != currentOn) {
                if (p.timeMs > cursor) out.add(ScreenInterval(cursor, p.timeMs, currentOn))
                cursor = p.timeMs
                currentOn = p.screenOn
            }
        }
        if (endMs > cursor) out.add(ScreenInterval(cursor, endMs, currentOn))
        return out
    }

    private fun findSleepStretches(intervals: List<ScreenInterval>, nowMs: Long): List<SleepStretch> {
        val out = ArrayList<SleepStretch>()
        var i = 0
        while (i < intervals.size) {
            if (intervals[i].screenOn) {
                i++
                continue
            }
            val start = intervals[i].startMs
            var end = intervals[i].endMs
            var finishedByUse = false
            var j = i
            while (j + 1 < intervals.size) {
                val next = intervals[j + 1]
                if (!next.screenOn) {
                    end = next.endMs
                    j++
                    continue
                }
                val onDuration = next.endMs - next.startMs
                val after = intervals.getOrNull(j + 2)
                if (onDuration >= SHORT_BREAK_MS) {
                    finishedByUse = true
                    end = next.startMs
                    j++
                    break
                }
                if (after == null) {
                    end = next.startMs
                    j++
                    break
                }
                // Screen-on break shorter than 10 minutes does not split the sleep stretch.
                end = after.endMs
                j += 2
            }
            val finished = finishedByUse || (nowMs - end > FINISHED_AFTER_MS)
            out.add(SleepStretch(start, end, finished))
            i = j + 1
        }
        return out
    }

    private fun allChargingBetween(statePoints: List<HistoryStatePoint>, startMs: Long, endMs: Long): Boolean {
        val startPoint = stateAt(statePoints, startMs) ?: return false
        if (!startPoint.charging) return false
        for (p in statePoints) {
            if (p.timeMs <= startMs) continue
            if (p.timeMs >= endMs) break
            if (!p.charging) return false
        }
        return true
    }

    private fun topWakeReason(wakeEvents: List<HistoryWakeEvent>, startMs: Long, endMs: Long): String? {
        var lo = 0
        var hi = wakeEvents.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (wakeEvents[mid].timeMs < startMs) lo = mid + 1 else hi = mid
        }
        val counts = LinkedHashMap<String, Int>()
        var i = lo
        while (i < wakeEvents.size) {
            val e = wakeEvents[i]
            if (e.timeMs > endMs) break
            val label = WakeReasonMapper.label(e.reason)
            if (label != "Unknown") counts[label] = (counts[label] ?: 0) + 1
            i++
        }
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .firstOrNull()
            ?.key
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

    private fun chargingAt(points: List<HistoryStatePoint>, timeMs: Long): Boolean =
        stateAt(points, timeMs)?.charging == true

    private fun stateAt(points: List<HistoryStatePoint>, timeMs: Long): HistoryStatePoint? {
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
        return found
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
