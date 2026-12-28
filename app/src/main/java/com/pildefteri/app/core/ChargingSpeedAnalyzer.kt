package com.pildefteri.app.core

data class ChargingSession(
    val startMs: Long,
    val endMs: Long,
    val startLevel: Int?,
    val endLevel: Int?,
    val gainPct: Int?,
    val durationMs: Long,
    val ratePctPerHour: Double?,
    val addedMah: Double?,
    val ongoing: Boolean,
    val disconnectCount: Int = 0,
)

data class ChargingSpeedSummary(
    val sessions: List<ChargingSession>,
    val note: String? = null,
)

object ChargingSpeedAnalyzer {

    private const val MIN_SESSION_MS = 5L * 60_000L

    fun analyze(snapshot: DeviceSnapshot, maxSessions: Int = 3): ChargingSpeedSummary {
        val points = snapshot.history.statePoints
        if (points.isEmpty()) return ChargingSpeedSummary(emptyList(), "Charging history is unknown.")
        val raw = ArrayList<Pair<Long, Long?>>()
        var start: Long? = if (points.first().charging) points.first().timeMs else null
        var prev = points.first().charging
        for (i in 1 until points.size) {
            val p = points[i]
            if (p.charging && !prev) {
                start = p.timeMs
            } else if (!p.charging && prev) {
                val s = start
                if (s != null && p.timeMs > s) raw.add(s to p.timeMs)
                start = null
            }
            prev = p.charging
        }
        if (prev && start != null) {
            val s = start
            if (snapshot.readAtMs > s) raw.add(s to null)
        }
        val capacity = snapshot.summary.capacityMah
        val levels = snapshot.history.levelPoints
        val sessions = raw.mapIndexedNotNull { index, (s, e) ->
            val end = e ?: snapshot.readAtMs
            val dur = end - s
            if (dur < MIN_SESSION_MS && e != null) return@mapIndexedNotNull null
            val disconnectCount = raw.take(index).count { (_, priorEnd) ->
                priorEnd != null && (s - priorEnd) in 0..10L * 60_000L
            }
            val startLevel = levelAt(levels, s)
            val endLevel = if (e == null) {
                snapshot.battery.level ?: levelAt(levels, end) ?: levels.lastOrNull()?.level
            } else {
                levelAt(levels, end) ?: levels.lastOrNull()?.level
            }
            val gain = if (startLevel != null && endLevel != null) endLevel - startLevel else null
            val hours = dur / 3_600_000.0
            val rate = if (gain != null && gain > 0 && hours > 0.0) gain / hours else null
            val added = if (gain != null && gain > 0 && capacity != null) capacity * gain / 100.0 else null
            ChargingSession(
                startMs = s,
                endMs = end,
                startLevel = startLevel,
                endLevel = endLevel,
                gainPct = gain,
                durationMs = dur,
                ratePctPerHour = rate,
                addedMah = added,
                ongoing = e == null,
                disconnectCount = disconnectCount,
            )
        }.sortedByDescending { it.startMs }.take(maxSessions)
        return ChargingSpeedSummary(
            sessions = sessions,
            note = if (sessions.isEmpty()) {
                "No charging session of at least 5 minutes was found in battery history."
            } else {
                "Speed is estimated from battery level change while charging in battery history. Short sessions can be noisy, and charging slows near full. Disconnect count counts earlier charging starts within 10 minutes before a session."
            },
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
