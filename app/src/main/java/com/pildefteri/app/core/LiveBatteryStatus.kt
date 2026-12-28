package com.pildefteri.app.core

data class LiveBatteryStatus(
    val levelPct: Int?,
    val charging: Boolean,
    val connected: Boolean,
    val atMs: Long,
)

object LiveBatteryStatusParser {
    private const val STATUS_CHARGING = 2
    private const val STATUS_FULL = 5

    fun fromValues(
        levelRaw: Int,
        scale: Int,
        status: Int,
        plugged: Int,
        atMs: Long,
    ): LiveBatteryStatus? {
        if (levelRaw < 0 && status < 0 && plugged == 0) return null
        val level = if (levelRaw >= 0 && scale > 0) {
            (levelRaw * 100 / scale).coerceIn(0, 100)
        } else {
            null
        }
        val charging = status == STATUS_CHARGING ||
            status == STATUS_FULL ||
            (status < 0 && plugged != 0)
        return LiveBatteryStatus(
            levelPct = level,
            charging = charging,
            connected = plugged != 0,
            atMs = atMs,
        )
    }
}

/**
 * Extends an ongoing, non-charging period with the live battery level while the app is
 * visible. This is only an overlay for the hero number and the curve endpoint; stored
 * history, state shares and app estimates are not changed here.
 */
object LivePeriodOverlay {
    private const val FRESH_MS = 15L * 60_000L
    private const val NEAR_NOW_MS = 120_000L

    fun withLiveTail(
        analysis: PeriodAnalysis?,
        snapshotReadAtMs: Long,
        live: LiveBatteryStatus?,
    ): PeriodAnalysis? {
        if (analysis == null || live == null) return analysis
        val end = analysis.endMs ?: return analysis
        analysis.startMs ?: return analysis
        val endLevel = analysis.endLevel ?: return analysis
        val level = live.levelPct ?: return analysis
        if (analysis.isCharging || analysis.endedAtPlugIn || live.charging) return analysis
        if (end < snapshotReadAtMs - NEAR_NOW_MS) return analysis
        if (live.atMs <= end) return analysis
        if (live.atMs - snapshotReadAtMs !in 0..FRESH_MS) return analysis
        if (live.atMs - end > FRESH_MS) return analysis
        if (level > endLevel) return analysis
        val delta = endLevel - level
        val newDrop = analysis.dropPct?.let { it + delta }
        val series = if (analysis.levelSeries.isEmpty()) {
            analysis.levelSeries
        } else {
            analysis.levelSeries + HistoryLevelPoint(live.atMs, level)
        }
        val segments = analysis.stateSegments + StateSegment(
            startMs = end,
            endMs = live.atMs,
            state = PowerState.SCREEN_ON,
        )
        return analysis.copy(
            endMs = live.atMs,
            endLevel = level,
            dropPct = newDrop,
            levelSeries = series,
            stateSegments = segments,
        )
    }
}
