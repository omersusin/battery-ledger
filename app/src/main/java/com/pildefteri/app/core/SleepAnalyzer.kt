package com.pildefteri.app.core

import kotlin.math.max

data class SleepCause(
    val label: String,
    val rawReasons: List<String>,
    val count: Int,
    val awakeMs: Long,
)

data class SleepAnalysis(
    val deepSleepMs: Long?,
    val awakeScreenOffMs: Long?,
    val screenOnMs: Long?,
    val wakeCount: Int,
    val causes: List<SleepCause>,
    val note: String? = null,
    val screenOnCauses: List<SleepCause> = emptyList(),
)

private enum class SleepIntervalKind { CHARGING, SCREEN_ON, AWAKE_OFF, DEEP }

object SleepAnalyzer {

    fun analyze(snapshot: DeviceSnapshot, startMs: Long?, endMs: Long?): SleepAnalysis {
        if (startMs == null || endMs == null || endMs <= startMs) {
            return SleepAnalysis(null, null, null, 0, emptyList(), "No sleep data for this period.")
        }
        val points = snapshot.history.statePoints
        if (points.isEmpty()) {
            return SleepAnalysis(null, null, null, 0, emptyList(), "Sleep history is unknown for this period.")
        }
        if (startMs < points.first().timeMs - 3_000L) {
            return SleepAnalysis(null, null, null, 0, emptyList(), "Sleep history is unknown for this period.")
        }
        val effectiveStart = max(startMs, points.first().timeMs)
        var currentPoint = points.first()
        for (p in points) {
            if (p.timeMs <= effectiveStart) currentPoint = p else break
        }
        var cursor = effectiveStart
        val intervals = ArrayList<Triple<Long, Long, SleepIntervalKind>>()
        for (p in points) {
            if (p.timeMs <= effectiveStart) continue
            if (p.timeMs >= endMs) break
            if (p.timeMs > cursor) {
                intervals.add(Triple(cursor, p.timeMs, kindOf(currentPoint)))
            }
            currentPoint = p
            cursor = p.timeMs
        }
        if (endMs > cursor) {
            intervals.add(Triple(cursor, endMs, kindOf(currentPoint)))
        }

        var deepMs = 0L
        var awakeOffMs = 0L
        var screenOnMs = 0L
        var prevKind: SleepIntervalKind? = null
        var episodeStart: Long? = null
        var episodeDuration = 0L
        var episodeOffMs = 0L
        var episodeOnMs = 0L
        var episodeRaw: String? = null
        val episodes = ArrayList<Episode>()

        fun finishEpisode() {
            if (episodeStart != null && episodeDuration > 0L) {
                episodes.add(Episode(episodeOffMs, episodeOnMs, episodeRaw))
            }
            episodeStart = null
            episodeDuration = 0L
            episodeOffMs = 0L
            episodeOnMs = 0L
            episodeRaw = null
        }

        fun handleAwake(start: Long, duration: Long, screenOn: Boolean) {
            if (episodeStart == null) {
                if (prevKind == SleepIntervalKind.DEEP) {
                    episodeStart = start
                    episodeDuration = duration
                    episodeOffMs = if (screenOn) 0L else duration
                    episodeOnMs = if (screenOn) duration else 0L
                    episodeRaw = findWakeCause(snapshot.history.wakeEvents, start, screenOn)
                }
            } else {
                episodeDuration += duration
                if (screenOn) episodeOnMs += duration else episodeOffMs += duration
            }
        }

        for ((start, end, kind) in intervals) {
            val duration = end - start
            when (kind) {
                SleepIntervalKind.DEEP -> {
                    deepMs += duration
                    finishEpisode()
                }
                SleepIntervalKind.AWAKE_OFF -> {
                    awakeOffMs += duration
                    handleAwake(start, duration, screenOn = false)
                }
                SleepIntervalKind.SCREEN_ON -> {
                    screenOnMs += duration
                    handleAwake(start, duration, screenOn = true)
                }
                SleepIntervalKind.CHARGING -> {
                    finishEpisode()
                }
            }
            prevKind = kind
        }
        finishEpisode()

        fun groupCauses(list: List<Pair<Long, String?>>): List<SleepCause> {
            val grouped = LinkedHashMap<String, MutableList<Pair<Long, String?>>>()
            for ((duration, raw) in list) {
                val label = wakeLabel(raw)
                grouped.getOrPut(label) { ArrayList() }.add(duration to raw)
            }
            return grouped.map { (label, values) ->
                SleepCause(
                    label = label,
                    rawReasons = values.mapNotNull { it.second }.filter { it.isNotBlank() }.distinct(),
                    count = values.size,
                    awakeMs = values.sumOf { it.first },
                )
            }.sortedWith(
                compareByDescending<SleepCause> { it.awakeMs }
                    .thenByDescending { it.count }
                    .thenBy { it.label }
            )
        }

        val backgroundEpisodes = episodes.filter { it.offMs > 0L }.map { it.offMs to it.raw }
        val screenOnEpisodes = episodes.filter { it.onMs > 0L }.map { it.onMs to it.raw }
        val causes = groupCauses(backgroundEpisodes)
        val screenOnCauses = groupCauses(screenOnEpisodes)

        return SleepAnalysis(
            deepSleepMs = deepMs,
            awakeScreenOffMs = awakeOffMs,
            screenOnMs = screenOnMs,
            wakeCount = episodes.size,
            causes = causes,
            note = null,
            screenOnCauses = screenOnCauses,
        )
    }

    private data class Episode(
        val offMs: Long,
        val onMs: Long,
        val raw: String?,
    )

    fun wakeLabel(raw: String?): String = WakeReasonMapper.label(raw)

    private fun kindOf(p: HistoryStatePoint): SleepIntervalKind = when {
        p.charging -> SleepIntervalKind.CHARGING
        p.screenOn -> SleepIntervalKind.SCREEN_ON
        p.running -> SleepIntervalKind.AWAKE_OFF
        else -> SleepIntervalKind.DEEP
    }

    private fun findWakeCause(
        events: List<HistoryWakeEvent>,
        transitionMs: Long,
        screenOn: Boolean,
    ): String? {
        val from = transitionMs - 3_000L
        val to = transitionMs + 1_000L
        var lo = 0
        var hi = events.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (events[mid].timeMs < from) lo = mid + 1 else hi = mid
        }
        var lastAny: String? = null
        var lastMatching: String? = null
        var i = lo
        while (i < events.size) {
            val e = events[i]
            if (e.timeMs > to) break
            lastAny = e.reason
            if (e.fromScreenWake == screenOn) lastMatching = e.reason
            i++
        }
        return lastMatching ?: lastAny
    }
}
