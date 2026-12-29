package com.pildefteri.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.pildefteri.app.core.NightReport
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PeriodKind
import com.pildefteri.app.core.PowerState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private val CZ_LOCALE = Locale.US

internal data class CzStateTime(
    val state: PowerState,
    val label: String,
    val ms: Long,
    val color: Color,
)

internal data class CzBarPiece(
    val label: String,
    val valueText: String,
    val fraction: Float,
    val color: Color,
)

internal data class CzBrief(
    val headline: AnnotatedString,
    val support: String?,
    val bars: List<CzBarPiece>,
    val footnote: String?,
)

internal data class CzRange(
    val start: String,
    val end: String,
    val elapsed: String,
)

internal data class CzTracePoint(val timeMs: Long, val level: Int)

internal val czStateOrder = listOf(PowerState.SCREEN_ON, PowerState.AWAKE_SCREEN_OFF, PowerState.DEEP_SLEEP)

internal fun czStateLabel(state: PowerState): String = when (state) {
    PowerState.SCREEN_ON -> "Screen on"
    PowerState.AWAKE_SCREEN_OFF -> "Awake off"
    PowerState.DEEP_SLEEP -> "Deep sleep"
}

internal fun czStateColor(state: PowerState): Color = when (state) {
    PowerState.SCREEN_ON -> CzColors.StateScreen
    PowerState.AWAKE_SCREEN_OFF -> CzColors.StateAwake
    PowerState.DEEP_SLEEP -> CzColors.StateDeep
}

internal fun czMajorityPhrase(state: PowerState): String = when (state) {
    PowerState.SCREEN_ON -> "screen use"
    PowerState.AWAKE_SCREEN_OFF -> "awake background use"
    PowerState.DEEP_SLEEP -> "deep sleep drain"
}

internal fun czPeriodLabel(kind: PeriodKind): String = when (kind) {
    PeriodKind.UNPLUGGED -> "Since unplugged"
    PeriodKind.FULL_CHARGE -> "Full charge"
    PeriodKind.CUSTOM -> "Custom period"
}

internal fun czClock(ms: Long): String =
    DateTimeFormatter.ofPattern("HH:mm", CZ_LOCALE)
        .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

internal fun czDateTimeShort(ms: Long): String =
    DateTimeFormatter.ofPattern("MMM d, HH:mm", CZ_LOCALE)
        .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

internal fun czDateTimeRange(startMs: Long, endMs: Long): String {
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(startMs).atZone(zone)
    val end = Instant.ofEpochMilli(endMs).atZone(zone)
    val s = DateTimeFormatter.ofPattern("MMM d, HH:mm", CZ_LOCALE).format(start)
    val e = if (start.toLocalDate() == end.toLocalDate()) {
        DateTimeFormatter.ofPattern("HH:mm", CZ_LOCALE).format(end)
    } else {
        DateTimeFormatter.ofPattern("MMM d, HH:mm", CZ_LOCALE).format(end)
    }
    return "$s to $e"
}

internal fun czDuration(ms: Long): String {
    if (ms <= 0L) return "0m"
    if (ms < 60_000L) return "<1m"
    val totalMinutes = ms / 60_000L
    val days = totalMinutes / (24L * 60L)
    val hours = (totalMinutes % (24L * 60L)) / 60L
    val minutes = totalMinutes % 60L
    return when {
        days > 0 -> if (hours > 0) "${days}d ${hours}h" else "${days}d"
        hours > 0 -> if (minutes > 0) "${hours}h ${minutes}m" else "${hours}h"
        else -> "${minutes}m"
    }
}

internal fun czRange(analysis: PeriodAnalysis?): CzRange? {
    val start = analysis?.startMs ?: return null
    val end = analysis?.endMs ?: return null
    if (end < start) return null
    val zone = ZoneId.systemDefault()
    val s = Instant.ofEpochMilli(start).atZone(zone)
    val e = Instant.ofEpochMilli(end).atZone(zone)
    val sameDay = s.toLocalDate() == e.toLocalDate()
    val startText = if (sameDay) {
        DateTimeFormatter.ofPattern("HH:mm", CZ_LOCALE).format(s)
    } else {
        DateTimeFormatter.ofPattern("MMM d HH:mm", CZ_LOCALE).format(s)
    }
    val endText = if (sameDay) {
        DateTimeFormatter.ofPattern("HH:mm", CZ_LOCALE).format(e)
    } else {
        DateTimeFormatter.ofPattern("MMM d HH:mm", CZ_LOCALE).format(e)
    }
    return CzRange(startText, endText, czDuration(end - start))
}

internal fun czStateTimes(analysis: PeriodAnalysis?): List<CzStateTime> {
    if (analysis == null) return emptyList()
    val out = ArrayList<CzStateTime>(3)
    analysis.screenOnMs?.let { out.add(CzStateTime(PowerState.SCREEN_ON, czStateLabel(PowerState.SCREEN_ON), it, czStateColor(PowerState.SCREEN_ON))) }
    analysis.awakeScreenOffMs?.let { out.add(CzStateTime(PowerState.AWAKE_SCREEN_OFF, czStateLabel(PowerState.AWAKE_SCREEN_OFF), it, czStateColor(PowerState.AWAKE_SCREEN_OFF))) }
    analysis.deepSleepMs?.let { out.add(CzStateTime(PowerState.DEEP_SLEEP, czStateLabel(PowerState.DEEP_SLEEP), it, czStateColor(PowerState.DEEP_SLEEP))) }
    return out.filter { it.ms >= 0L }
}

internal fun czTimeBars(times: List<CzStateTime>): List<CzBarPiece> {
    val total = times.sumOf { it.ms }
    if (total <= 0L) return emptyList()
    return times.map { t ->
        CzBarPiece(
            label = t.label,
            valueText = czDuration(t.ms),
            fraction = (t.ms.toDouble() / total).toFloat().coerceIn(0f, 1f),
            color = t.color,
        )
    }
}

internal fun czDropShares(analysis: PeriodAnalysis?): List<CzBarPiece> {
    if (analysis == null) return emptyList()
    val raw = listOfNotNull(
        analysis.screenOnBatteryPct?.let { PowerState.SCREEN_ON to it },
        analysis.awakeScreenOffBatteryPct?.let { PowerState.AWAKE_SCREEN_OFF to it },
        analysis.deepSleepBatteryPct?.let { PowerState.DEEP_SLEEP to it },
    ).filter { it.second > 0 }
    val total = raw.sumOf { it.second }
    if (total <= 0) return emptyList()
    return raw.map { (state, pct) ->
        CzBarPiece(
            label = czStateLabel(state),
            valueText = "$pct%",
            fraction = (pct.toDouble() / total).toFloat().coerceIn(0f, 1f),
            color = czStateColor(state),
        )
    }
}

internal fun czBrief(analysis: PeriodAnalysis?, effective: PeriodAnalysis?): CzBrief {
    val base = effective ?: analysis
    if (base == null) {
        return CzBrief(buildAnnotatedString { append("Reading battery data.") }, null, emptyList(), null)
    }
    val start = base.startMs
    val end = base.endMs
    val drop = base.dropPct
    if (start == null || end == null || drop == null) {
        return CzBrief(
            headline = buildAnnotatedString { append("Battery drop is unavailable for this period.") },
            support = analysis?.note,
            bars = emptyList(),
            footnote = null,
        )
    }
    val elapsed = czDuration((end - start).coerceAtLeast(0L))
    val shares = czDropShares(analysis)
    val times = czStateTimes(analysis)
    val timeBars = czTimeBars(times)
    val totalStateMs = times.sumOf { it.ms }
    val screenMs = times.firstOrNull { it.state == PowerState.SCREEN_ON }?.ms

    if (shares.isNotEmpty()) {
        val top = shares.maxByOrNull { it.fraction }
        val majority = analysis?.majorityDrainState
        val second = if (majority != null) {
            "Mostly ${czMajorityPhrase(majority)}."
        } else {
            "Cause not clear for this period."
        }
        return CzBrief(
            headline = buildAnnotatedString {
                withStyle(SpanStyle(color = CzColors.AccentText)) { append("$drop%") }
                append(" used in $elapsed.\n")
                append(second)
            },
            support = top?.let { "${it.valueText} of the estimated drop." },
            bars = shares,
            footnote = null,
        )
    }

    val second = if (screenMs != null && screenMs > 0L) {
        "Screen on for ${czDuration(screenMs)}."
    } else {
        null
    }
    val support = if (screenMs != null && totalStateMs > 0L) {
        val pct = (screenMs.toDouble() / totalStateMs * 100.0).roundToInt().coerceIn(0, 100)
        "That's $pct% of the recorded time."
    } else null
    return CzBrief(
        headline = buildAnnotatedString {
            withStyle(SpanStyle(color = CzColors.AccentText)) { append("$drop%") }
            append(" used in $elapsed.")
            if (second != null) {
                append("\n")
                append(second)
            }
        },
        support = support,
        bars = timeBars,
        footnote = if (timeBars.isNotEmpty()) "Drop split unavailable · not enough unbroken data." else null,
    )
}

internal fun czTracePoints(analysis: PeriodAnalysis?): List<CzTracePoint> {
    if (analysis == null) return emptyList()
    val start = analysis.startMs ?: return emptyList()
    val end = analysis.endMs ?: return emptyList()
    if (end <= start) return emptyList()
    val inRange = analysis.levelSeries
        .filter { it.timeMs in start..end }
        .sortedBy { it.timeMs }
        .map { CzTracePoint(it.timeMs, it.level) }
    val out = ArrayList<CzTracePoint>()
    val startLevel = analysis.startLevel
    if (startLevel != null && (inRange.isEmpty() || inRange.first().timeMs > start)) {
        out.add(CzTracePoint(start, startLevel))
    }
    out.addAll(inRange)
    val endLevel = analysis.endLevel
    if (endLevel != null && (out.isEmpty() || out.last().timeMs < end)) {
        out.add(CzTracePoint(end, endLevel))
    }
    return if (out.size >= 2) out else {
        if (startLevel != null && endLevel != null) {
            listOf(CzTracePoint(start, startLevel), CzTracePoint(end, endLevel))
        } else emptyList()
    }
}

internal fun czSleepRange(startMs: Long, endMs: Long): String {
    val zone = ZoneId.systemDefault()
    val s = Instant.ofEpochMilli(startMs).atZone(zone)
    val e = Instant.ofEpochMilli(endMs).atZone(zone)
    val clock = DateTimeFormatter.ofPattern("HH:mm", CZ_LOCALE)
    return if (s.toLocalDate() == e.toLocalDate()) {
        "${clock.format(s)}–${clock.format(e)}"
    } else {
        val day = DateTimeFormatter.ofPattern("MMM d HH:mm", CZ_LOCALE)
        "${day.format(s)}–${clock.format(e)}"
    }
}

internal fun czSleepLossLine(report: NightReport): String =
    if (report.chargedWhileSlept) {
        "Charged while you slept"
    } else {
        val perHour = String.format(CZ_LOCALE, "%.1f", report.pctPerHour)
        "${report.lostPct}% lost · $perHour%/h"
    }

internal fun czLevelBounds(points: List<CzTracePoint>): Pair<Int, Int> {
    if (points.isEmpty()) return 0 to 100
    val lo = points.minOf { it.level }
    val hi = points.maxOf { it.level }
    val pad = max(2, ((hi - lo) * 0.30).roundToInt())
    return (lo - pad).coerceAtLeast(0) to (hi + pad).coerceAtMost(100)
}
