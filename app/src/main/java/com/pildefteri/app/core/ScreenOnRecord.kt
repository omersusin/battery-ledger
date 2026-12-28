package com.pildefteri.app.core

data class ScreenOnRecord(
    val startMs: Long,
    val endMs: Long,
    val screenOnMs: Long,
    val ongoing: Boolean,
)

object ScreenOnRecordAnalyzer {
    fun findHighest(snapshot: DeviceSnapshot): ScreenOnRecord? {
        val points = snapshot.history.statePoints
        if (points.size < 2) return null
        var screen = points.first().screenOn
        var charging = points.first().charging
        var sessionStart: Long? = if (!charging) points.first().timeMs else null
        var screenMs = 0L
        var best: ScreenOnRecord? = null
        var prev = points.first().timeMs

        fun finalize(endMs: Long, ongoing: Boolean) {
            val start = sessionStart ?: return
            val current = best
            if (screenMs > 0L && (current == null || screenMs > current.screenOnMs)) {
                best = ScreenOnRecord(start, endMs, screenMs, ongoing)
            }
            sessionStart = null
            screenMs = 0L
        }

        for (i in 1 until points.size) {
            val p = points[i]
            val dt = p.timeMs - prev
            if (dt > 0L && !charging && screen) screenMs += dt
            if (!charging && p.charging) {
                finalize(p.timeMs, ongoing = false)
            } else if (charging && !p.charging) {
                sessionStart = p.timeMs
                screenMs = 0L
            }
            screen = p.screenOn
            charging = p.charging
            prev = p.timeMs
        }
        if (!charging && sessionStart != null) {
            val dt = snapshot.readAtMs - prev
            if (dt > 0L && screen) screenMs += dt
            finalize(snapshot.readAtMs, ongoing = true)
        }
        return best
    }
}
