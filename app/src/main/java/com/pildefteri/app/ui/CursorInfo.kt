package com.pildefteri.app.ui

import android.content.Context
import com.pildefteri.app.core.HistoryData
import com.pildefteri.app.core.HistoryLevelPoint
import com.pildefteri.app.core.HistoryStatePoint
import com.pildefteri.app.core.HistoryTopEvent
import com.pildefteri.app.core.WakeReasonMapper
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val CURSOR_LOCALE = Locale.US
private val CURSOR_TIME_SHORT = DateTimeFormatter.ofPattern("HH:mm:ss", CURSOR_LOCALE)
private val CURSOR_TIME_LONG = DateTimeFormatter.ofPattern("MMM d, HH:mm:ss", CURSOR_LOCALE)
private const val WAKE_REASON_WINDOW_MS = 60_000L

internal enum class CursorState(val label: String) {
    CHARGING("Charging"),
    SCREEN_ON("Screen on"),
    AWAKE("Awake"),
    DEEP_SLEEP("Deep sleep"),
}

internal data class CursorInfo(
    val timeText: String,
    val levelText: String?,
    val state: CursorState?,
    val appText: String?,
    val wakeText: String?,
) {
    val stateText: String? get() = state?.label

    /** Second readout line: "Screen on · Instagram", "Awake · Alarm", "Deep sleep". Null when unknown. */
    val stateLine: String?
        get() {
            val base = state?.label ?: return null
            val detail = when (state) {
                CursorState.SCREEN_ON -> appText
                CursorState.AWAKE -> wakeText
                else -> null
            }
            return if (detail.isNullOrBlank()) base else "$base · $detail"
        }
}

/**
 * Pure decision for the graph cursor: what the recorded history says at [timeMs].
 * No Context, no Android calls; [appLabel] resolves the foreground app name.
 * Missing parts stay null so callers leave them out instead of printing "Unknown".
 */
internal fun cursorStateAt(history: HistoryData, timeMs: Long): CursorState? {
    val point = stateAtHistory(history.statePoints, timeMs) ?: return null
    return when {
        point.charging -> CursorState.CHARGING
        point.screenOn -> CursorState.SCREEN_ON
        point.running -> CursorState.AWAKE
        else -> CursorState.DEEP_SLEEP
    }
}

internal fun cursorInfoAt(
    history: HistoryData,
    timeMs: Long,
    appLabel: (uid: Int, packageName: String) -> String? = { _, _ -> null },
): CursorInfo {
    val state = cursorStateAt(history, timeMs)
    val appText = if (state == CursorState.SCREEN_ON) {
        val event = activeTopApp(history.topEvents, timeMs)
        if (event == null) {
            null
        } else {
            appLabel(event.uid, event.packageName)?.takeUnless { it.isUnknownLabel() }
        }
    } else {
        null
    }
    val wakeText = if (state == CursorState.AWAKE) wakeReasonAt(history, timeMs) else null
    return CursorInfo(
        timeText = formatCursorTime(timeMs, history),
        levelText = levelAtHistory(history.levelPoints, timeMs)?.let { "$it%" },
        state = state,
        appText = appText,
        wakeText = wakeText,
    )
}

internal fun buildCursorInfo(context: Context, history: HistoryData, timeMs: Long): CursorInfo =
    cursorInfoAt(history, timeMs) { uid, packageName -> appLabelForEvent(context, uid, packageName) }

private fun String.isUnknownLabel(): Boolean =
    isBlank() || equals("Unknown app", ignoreCase = true) || equals("Unknown", ignoreCase = true)

internal fun levelAtHistory(points: List<HistoryLevelPoint>, timeMs: Long): Int? {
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

internal fun stateAtHistory(points: List<HistoryStatePoint>, timeMs: Long): HistoryStatePoint? {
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

internal fun activeTopApp(events: List<HistoryTopEvent>, timeMs: Long): HistoryTopEvent? {
    if (events.isEmpty()) return null
    var current: HistoryTopEvent? = null
    for (e in events) {
        if (e.timeMs > timeMs) break
        if (e.top) {
            current = e
        } else if (current != null && current.uid == e.uid && current.packageName == e.packageName) {
            current = null
        }
    }
    return current
}

private val appLabelCache = LinkedHashMap<String, String?>()

internal fun appLabelForEvent(context: Context, uid: Int, packageName: String): String? {
    val key = "$uid|$packageName"
    if (appLabelCache.containsKey(key)) return appLabelCache[key]
    val resolved = resolveAppLabel(context, uid, packageName)
    if (appLabelCache.size >= 128) appLabelCache.clear()
    appLabelCache[key] = resolved
    return resolved
}

private fun resolveAppLabel(context: Context, uid: Int, packageName: String): String? {
    if (packageName.isNotBlank()) {
        val pm = context.packageManager
        runCatching {
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString().trim()
        }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
    }
    return appLabel(context, uid)
}

/**
 * Nearest wake event within 60 s of [timeMs], mapped by [WakeReasonMapper].
 * Unknown reasons stay null so the readout omits the reason.
 */
internal fun wakeReasonAt(history: HistoryData, timeMs: Long): String? {
    val candidates = history.wakeEvents
        .filter { abs(it.timeMs - timeMs) <= WAKE_REASON_WINDOW_MS }
        .mapNotNull { event ->
            val label = WakeReasonMapper.label(event.reason)
            if (label == "Unknown") null else WakeCandidate(
                distanceMs = abs(event.timeMs - timeMs),
                fromScreenWake = event.fromScreenWake,
                label = label,
            )
        }
    return candidates.minWithOrNull(
        compareBy<WakeCandidate>({ it.distanceMs }, { if (it.fromScreenWake) 0 else 1 })
    )?.label
}

private data class WakeCandidate(val distanceMs: Long, val fromScreenWake: Boolean, val label: String)

internal fun formatCursorTime(timeMs: Long, history: HistoryData): String {
    val zdt = Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault())
    val first = history.statePoints.firstOrNull()?.timeMs
    val span = if (first != null) timeMs - first else 0L
    val fmt = if (span > 20L * 3600L * 1000L) CURSOR_TIME_LONG else CURSOR_TIME_SHORT
    return fmt.format(zdt)
}
