package com.pildefteri.app.core

data class AppActivity(
    val foregroundMs: Long,
    val openCount: Int,
)

object AppActivityAnalyzer {

    fun analyze(
        snapshot: DeviceSnapshot,
        startMs: Long?,
        endMs: Long?,
        periodKind: PeriodKind? = null,
    ): Map<Int, AppActivity> {
        if (startMs == null || endMs == null || endMs <= startMs) return emptyMap()
        val statePoints = snapshot.history.statePoints
        val topEvents = snapshot.history.topEvents
        if (statePoints.isEmpty() || topEvents.isEmpty()) return emptyMap()

        val screenSegments = buildScreenOnSegments(statePoints, startMs, endMs)
        val sortedEvents = topEvents.sortedBy { it.timeMs }
        val foregroundMs = LinkedHashMap<Int, Long>()
        val opens = LinkedHashMap<Int, Int>()
        val active = LinkedHashMap<Int, Long>()
        val intervals = ArrayList<Triple<Int, Long, Long>>()

        for (e in sortedEvents) {
            if (e.top) {
                if (!active.containsKey(e.uid)) {
                    active[e.uid] = e.timeMs
                    if (e.timeMs in startMs..endMs && screenOnAt(statePoints, e.timeMs)) {
                        opens[e.uid] = (opens[e.uid] ?: 0) + 1
                    }
                }
            } else {
                val started = active.remove(e.uid)
                if (started != null && e.timeMs > started) {
                    intervals.add(Triple(e.uid, started, e.timeMs))
                }
            }
        }
        val closeTime = snapshot.readAtMs.coerceAtLeast(endMs)
        for ((uid, started) in active) {
            if (closeTime > started) intervals.add(Triple(uid, started, closeTime))
        }

        for ((uid, start, end) in intervals) {
            val clippedStart = maxOf(start, startMs)
            val clippedEnd = minOf(end, endMs)
            if (clippedEnd <= clippedStart) continue
            var total = 0L
            for ((segStart, segEnd) in screenSegments) {
                val a = maxOf(clippedStart, segStart)
                val b = minOf(clippedEnd, segEnd)
                if (b > a) total += (b - a)
            }
            if (total > 0L) {
                foregroundMs[uid] = (foregroundMs[uid] ?: 0L) + total
            }
        }

        val uids = LinkedHashSet<Int>()
        uids.addAll(foregroundMs.keys)
        uids.addAll(opens.keys)
        val out = LinkedHashMap<Int, AppActivity>()
        for (uid in uids) {
            out[uid] = AppActivity(
                foregroundMs = foregroundMs[uid] ?: 0L,
                openCount = opens[uid] ?: 0,
            )
        }
        return out
    }

    private fun buildScreenOnSegments(
        points: List<HistoryStatePoint>,
        startMs: Long,
        endMs: Long,
    ): List<Pair<Long, Long>> {
        if (points.isEmpty()) return emptyList()
        var screenOn = stateAt(points, startMs)?.screenOn ?: false
        var cursor = startMs
        val out = ArrayList<Pair<Long, Long>>()
        for (p in points) {
            if (p.timeMs <= startMs) continue
            if (p.timeMs >= endMs) break
            if (p.screenOn != screenOn) {
                if (screenOn && p.timeMs > cursor) out.add(cursor to p.timeMs)
                cursor = p.timeMs
                screenOn = p.screenOn
            }
        }
        if (screenOn && endMs > cursor) out.add(cursor to endMs)
        return out
    }

    private fun screenOnAt(points: List<HistoryStatePoint>, timeMs: Long): Boolean =
        stateAt(points, timeMs)?.screenOn == true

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
}
