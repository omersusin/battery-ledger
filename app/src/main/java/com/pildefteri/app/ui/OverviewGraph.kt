package com.pildefteri.app.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.HistoryAppEvent
import com.pildefteri.app.core.HistoryData
import com.pildefteri.app.core.HistoryFlagPoint
import com.pildefteri.app.core.HistoryLevelPoint
import com.pildefteri.app.core.HistoryStatePoint
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PowerState
import com.pildefteri.app.core.StateSegment
import com.pildefteri.app.core.TimeSegment
import com.pildefteri.app.core.WakeReasonMapper
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

private val enLocale = Locale.US
private const val MIN_ZOOM_SPAN_MS = 5L * 60_000L

@Composable
internal fun OverviewBatteryGraph(
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val periodStart = analysis?.startMs
    val periodEnd = analysis?.endMs
    val periodSpan = if (periodStart != null && periodEnd != null) periodEnd - periodStart else 0L
    val estimateEnd = analysis?.estimatedEmptyAtMs?.takeIf {
        periodEnd != null && it > periodEnd
    }
    val fullStart = periodStart ?: 0L
    val fullEnd = maxOf(periodEnd ?: 0L, estimateEnd ?: 0L)

    var viewStart by remember(analysis?.kind, periodStart) { mutableLongStateOf(fullStart) }
    var viewEnd by remember(analysis?.kind, periodStart) { mutableLongStateOf(fullEnd) }
    var zoomed by remember(analysis?.kind, periodStart) { mutableStateOf(false) }
    var cursorMs by remember(analysis?.kind, periodStart) { mutableStateOf<Long?>(null) }
    var showSignals by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(fullStart, fullEnd) {
        if (!zoomed) {
            viewStart = fullStart
            viewEnd = fullEnd
        } else {
            if (viewStart < fullStart) viewStart = fullStart
            if (viewEnd > fullEnd) viewEnd = fullEnd
            if (viewEnd <= viewStart) {
                viewStart = fullStart
                viewEnd = fullEnd
                zoomed = false
            }
        }
    }

    if (analysis == null || periodStart == null || periodEnd == null || periodEnd <= periodStart || fullEnd <= fullStart) {
        Column(modifier = modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PdDimens.graphHeight),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = if (analysis == null) "Loading battery data." else "No battery level data for this period.",
                    style = PdType.AxisLabel.copy(
                        color = PdColors.Secondary,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        }
        return
    }

    val series = analysis.levelSeries
    val visibleLevels = remember(series, viewStart, viewEnd, periodEnd) {
        val dataEnd = minOf(viewEnd, periodEnd)
        if (viewStart >= dataEnd) emptyList() else sliceLevelSeries(series, viewStart, dataEnd)
    }
    val estimateLineVisible = analysis.estimatedEmptyAtMs != null && analysis.endLevel != null &&
        analysis.estimatedEmptyAtMs > periodEnd && viewEnd > periodEnd && analysis.endLevel > 0
    val yAxis = remember(visibleLevels) {
        fitYAxis(visibleLevels.map { it.level })
    }
    val screenSegments = remember(analysis.stateSegments) {
        analysis.stateSegments.filter { it.state == PowerState.SCREEN_ON }
            .map { TimeSegment(it.startMs, it.endMs) }
    }
    val awakeSegments = remember(analysis.stateSegments) {
        analysis.stateSegments.filter { it.state == PowerState.AWAKE_SCREEN_OFF }
            .map { TimeSegment(it.startMs, it.endMs) }
    }
    val deepSegments = remember(analysis.stateSegments) {
        analysis.stateSegments.filter { it.state == PowerState.DEEP_SLEEP }
            .map { TimeSegment(it.startMs, it.endMs) }
    }
    val chargingSegments = analysis.chargingSegments
    val wifiSegments = remember(snapshot.history.wifiPoints, periodStart, periodEnd) {
        flagSegments(snapshot.history.wifiPoints, periodStart, periodEnd)
    }
    val mobileSegments = remember(snapshot.history.mobilePoints, periodStart, periodEnd) {
        flagSegments(snapshot.history.mobilePoints, periodStart, periodEnd)
    }
    val gpsSegments = remember(snapshot.history.gpsPoints, periodStart, periodEnd) {
        flagSegments(snapshot.history.gpsPoints, periodStart, periodEnd)
    }
    val hasSignalData = wifiSegments.isNotEmpty() || mobileSegments.isNotEmpty() || gpsSegments.isNotEmpty()

    val cursor = cursorMs
    val cursorInfo = remember(cursor, snapshot.history, context, viewStart, viewEnd) {
        cursor?.let { buildCursorInfo(context, snapshot.history, it) }
    }
    val graphDescription = "Battery level graph from ${formatGraphAxisTime(viewStart, viewEnd - viewStart)} to ${formatGraphAxisTime(viewEnd, viewEnd - viewStart)}."

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(PdDimens.graphHeight),
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .width(PdDimens.graphGutterWidth)
                        .fillMaxHeight(),
                ) {
                    BasicText(
                        text = "${yAxis.max}%",
                        style = PdType.AxisLabel.copy(color = PdColors.Secondary, textAlign = TextAlign.End),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 2.dp, end = 8.dp),
                    )
                    BasicText(
                        text = "${yAxis.mid}%",
                        style = PdType.AxisLabel.copy(color = PdColors.Secondary, textAlign = TextAlign.End),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 8.dp),
                    )
                    BasicText(
                        text = "${yAxis.min}%",
                        style = PdType.AxisLabel.copy(color = PdColors.Secondary, textAlign = TextAlign.End),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(bottom = 2.dp, end = 8.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    val currentStart by rememberUpdatedState(viewStart)
                    val currentEnd by rememberUpdatedState(viewEnd)
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .semantics { contentDescription = graphDescription }
                            .pointerInput(fullStart, fullEnd) {
                                val fullSpan = (fullEnd - fullStart).coerceAtLeast(1L)
                                val minSpan = minOf(fullSpan, MIN_ZOOM_SPAN_MS).coerceAtLeast(1L)
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val width = size.width.toFloat().coerceAtLeast(1f)
                                    var gestureStart = currentStart
                                    var gestureEnd = currentEnd
                                    fun timeAt(x: Float): Long {
                                        val frac = (x / width).coerceIn(0f, 1f)
                                        return gestureStart + (frac * (gestureEnd - gestureStart)).toLong()
                                    }
                                    cursorMs = timeAt(down.position.x)
                                    var zooming = false
                                    var lastDistance = 0f
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.isEmpty()) break
                                        if (pressed.size >= 2) {
                                            zooming = true
                                            val a = pressed[0].position
                                            val b = pressed[1].position
                                            val dx = (a.x - b.x).toDouble()
                                            val dy = (a.y - b.y).toDouble()
                                            val distance = hypot(dx, dy).toFloat()
                                            if (lastDistance > 0f && distance > 0f) {
                                                val factor = distance / lastDistance
                                                val centroidFrac = (((a.x + b.x) / 2f) / width).coerceIn(0f, 1f)
                                                val oldSpan = (gestureEnd - gestureStart).coerceAtLeast(1L)
                                                val newSpan = (oldSpan / factor).toLong()
                                                    .coerceIn(minSpan, fullSpan)
                                                val anchor = gestureStart + (centroidFrac * oldSpan).toLong()
                                                var newStart = anchor - (centroidFrac * newSpan).toLong()
                                                newStart = newStart.coerceIn(fullStart, fullEnd - newSpan)
                                                gestureStart = newStart
                                                gestureEnd = newStart + newSpan
                                                viewStart = gestureStart
                                                viewEnd = gestureEnd
                                                zoomed = newSpan < fullSpan
                                            }
                                            lastDistance = distance
                                            pressed[0].consume()
                                            pressed[1].consume()
                                        } else {
                                            lastDistance = 0f
                                            if (!zooming) {
                                                cursorMs = timeAt(pressed[0].position.x)
                                                pressed[0].consume()
                                            }
                                        }
                                    }
                                }
                            },
                    ) {
                        val topPad = 8.dp.toPx()
                        val bottomPad = 8.dp.toPx()
                        val plotHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                        val span = (viewEnd - viewStart).coerceAtLeast(1L).toFloat()
                        val ySpan = (yAxis.max - yAxis.min).coerceAtLeast(1)
                        fun xFor(t: Long): Float =
                            ((t - viewStart).toFloat() / span).coerceIn(-0.02f, 1.02f) * size.width
                        fun yFor(level: Int): Float =
                            topPad + ((yAxis.max - level).coerceIn(0, ySpan).toFloat() / ySpan) * plotHeight

                        drawLine(
                            color = PdColors.Grid,
                            start = Offset(0f, yFor(yAxis.max)),
                            end = Offset(size.width, yFor(yAxis.max)),
                            strokeWidth = 1.dp.toPx(),
                        )
                        drawLine(
                            color = PdColors.Grid,
                            start = Offset(0f, yFor(yAxis.mid)),
                            end = Offset(size.width, yFor(yAxis.mid)),
                            strokeWidth = 1.dp.toPx(),
                        )
                        drawLine(
                            color = PdColors.Grid,
                            start = Offset(0f, yFor(yAxis.min)),
                            end = Offset(size.width, yFor(yAxis.min)),
                            strokeWidth = 1.dp.toPx(),
                        )

                        val lineWidth = 2.dp.toPx()
                        for (i in 1 until visibleLevels.size) {
                            val a = visibleLevels[i - 1]
                            val b = visibleLevels[i]
                            if (b.timeMs <= a.timeMs) continue
                            val mid = a.timeMs + (b.timeMs - a.timeMs) / 2
                            val charging = chargingSegments.any { mid >= it.startMs && mid < it.endMs }
                            drawLine(
                                color = if (charging) PdColors.Charging else PdColors.Text,
                                start = Offset(xFor(a.timeMs), yFor(a.level)),
                                end = Offset(xFor(b.timeMs), yFor(b.level)),
                                strokeWidth = lineWidth,
                                cap = StrokeCap.Round,
                            )
                        }

                        val est = analysis.estimatedEmptyAtMs
                        val endLevel = analysis.endLevel
                        if (est != null && est > periodEnd && endLevel != null && viewEnd > periodEnd && endLevel > yAxis.min) {
                            val duration = (est - periodEnd).toDouble()
                            val visibleFraction = (endLevel - yAxis.min).toDouble() / endLevel.toDouble()
                            val clipTime = periodEnd + (duration * visibleFraction).toLong()
                            drawLine(
                                color = PdColors.Secondary,
                                start = Offset(xFor(periodEnd), yFor(endLevel)),
                                end = Offset(xFor(clipTime), yFor(yAxis.min)),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(6.dp.toPx(), 5.dp.toPx()),
                                    0f,
                                ),
                            )
                        }

                        cursorMs?.let { t ->
                            if (t in viewStart..viewEnd) {
                                val x = xFor(t)
                                drawLine(
                                    color = PdColors.Text,
                                    start = Offset(x, 0f),
                                    end = Offset(x, size.height),
                                    strokeWidth = 1.5.dp.toPx(),
                                )
                            }
                        }
                    }

                    if (estimateLineVisible) {
                        BasicText(
                            text = "estimated",
                            style = PdType.AxisLabel.copy(color = PdColors.Secondary, textAlign = TextAlign.End),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 2.dp, end = 2.dp),
                        )
                    }
                }
            }
        }

        StripRow(
            label = "Screen on",
            color = PdColors.ScreenOn,
            segments = screenSegments,
            viewStart = viewStart,
            viewEnd = viewEnd,
            cursorMs = cursorMs,
        )
        StripRow(
            label = "Awake",
            color = PdColors.AwakeOff,
            segments = awakeSegments,
            viewStart = viewStart,
            viewEnd = viewEnd,
            cursorMs = cursorMs,
        )
        StripRow(
            label = "Deep sleep",
            color = PdColors.DeepSleep,
            segments = deepSegments,
            viewStart = viewStart,
            viewEnd = viewEnd,
            cursorMs = cursorMs,
        )
        StripRow(
            label = "Charging",
            color = PdColors.Charging,
            segments = chargingSegments,
            viewStart = viewStart,
            viewEnd = viewEnd,
            cursorMs = cursorMs,
        )
        if (showSignals && hasSignalData) {
            if (wifiSegments.isNotEmpty()) {
                StripRow(
                    label = "Wi-Fi",
                    color = PdColors.Secondary,
                    segments = wifiSegments,
                    viewStart = viewStart,
                    viewEnd = viewEnd,
                    cursorMs = cursorMs,
                )
            }
            if (mobileSegments.isNotEmpty()) {
                StripRow(
                    label = "Mobile signal",
                    color = PdColors.Secondary,
                    segments = mobileSegments,
                    viewStart = viewStart,
                    viewEnd = viewEnd,
                    cursorMs = cursorMs,
                )
            }
            if (gpsSegments.isNotEmpty()) {
                StripRow(
                    label = "GPS",
                    color = PdColors.Secondary,
                    segments = gpsSegments,
                    viewStart = viewStart,
                    viewEnd = viewEnd,
                    cursorMs = cursorMs,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
        ) {
            Spacer(Modifier.width(PdDimens.graphGutterWidth))
            val span = viewEnd - viewStart
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    text = formatGraphAxisTime(viewStart, span),
                    style = PdType.AxisLabel.copy(color = PdColors.Secondary),
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    text = formatGraphAxisTime(viewStart + span / 2, span),
                    style = PdType.AxisLabel.copy(
                        color = PdColors.Secondary,
                        textAlign = TextAlign.Center,
                    ),
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    text = formatGraphAxisTime(viewEnd, span),
                    style = PdType.AxisLabel.copy(
                        color = PdColors.Secondary,
                        textAlign = TextAlign.End,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (hasSignalData) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(PdDimens.graphGutterWidth))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { showSignals = !showSignals },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicText(
                        text = if (showSignals) "Hide signals" else "Show signals",
                        style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                    )
                }
            }
        }

        if (zoomed) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) {
                            viewStart = fullStart
                            viewEnd = fullEnd
                            zoomed = false
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "Reset zoom",
                        style = PdType.ColumnPercent.copy(color = PdColors.Text),
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        if (cursorInfo != null) {
            BasicText(
                text = "${cursorInfo.timeText}, ${cursorInfo.levelText}, ${cursorInfo.stateText}",
                style = PdType.ColumnPercent.copy(color = PdColors.Text),
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = "App on screen: ${cursorInfo.appText}",
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = "Wake cause: ${cursorInfo.wakeText}",
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        } else {
            BasicText(
                text = "Tap or drag the graph to see time, level, app on screen and wake cause. Pinch to zoom.",
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        }
    }
}

private data class YAxis(val min: Int, val max: Int) {
    val mid: Int get() = (min + max) / 2
}

private fun fitYAxis(levels: List<Int>): YAxis {
    if (levels.isEmpty()) return YAxis(0, 100)
    val lo = levels.min()
    val hi = levels.max()
    if (hi - lo >= 70) return YAxis(0, 100)
    if (hi - lo < 10) {
        var yMin = (lo / 5) * 5
        var yMax = ((hi + 4) / 5) * 5
        if (yMax - yMin < 10) {
            if (yMin >= 5) yMin -= 5 else yMax += 5
            if (yMax - yMin < 10) yMax += 5
        }
        if (yMin < 0) {
            yMin = 0
            yMax = maxOf(yMax, 10)
        }
        if (yMax > 100) {
            yMax = 100
            yMin = minOf(yMin, 90)
        }
        while (yMin > lo) yMin--
        while (yMax < hi) yMax++
        return YAxis(yMin, yMax)
    }
    var yMin = (lo / 10) * 10
    var yMax = ((hi + 9) / 10) * 10
    if (yMax - yMin < 10) yMax = yMin + 10
    if (yMax > 100) {
        yMax = 100
        if (yMax - yMin < 10) yMin = 90
    }
    if (yMin < 0) yMin = 0
    if (yMin > lo) yMin = lo
    if (yMax < hi) yMax = hi
    return YAxis(yMin, yMax)
}

@Composable
private fun StripRow(
    label: String,
    color: Color,
    segments: List<TimeSegment>,
    viewStart: Long,
    viewEnd: Long,
    cursorMs: Long?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = PdType.AxisLabel.copy(color = PdColors.Secondary, textAlign = TextAlign.End),
            modifier = Modifier
                .width(PdDimens.graphGutterWidth)
                .padding(end = 8.dp),
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(PdDimens.stripHeight),
        ) {
            val span = (viewEnd - viewStart).coerceAtLeast(1L).toFloat()
            fun xFor(t: Long): Float = ((t - viewStart).toFloat() / span) * size.width
            for (seg in segments) {
                val a = maxOf(seg.startMs, viewStart)
                val b = minOf(seg.endMs, viewEnd)
                if (b <= a) continue
                val x1 = xFor(a).coerceIn(0f, size.width)
                val x2 = xFor(b).coerceIn(0f, size.width)
                if (x2 > x1) {
                    drawRect(
                        color = color,
                        topLeft = Offset(x1, 0f),
                        size = androidx.compose.ui.geometry.Size(x2 - x1, size.height),
                    )
                }
            }
            cursorMs?.let { t ->
                if (t in viewStart..viewEnd) {
                    val x = xFor(t).coerceIn(0f, size.width)
                    drawLine(
                        color = PdColors.Text,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1.5.dp.toPx(),
                    )
                }
            }
        }
    }
}

private data class CursorInfo(
    val timeText: String,
    val levelText: String,
    val stateText: String,
    val appText: String,
    val wakeText: String,
)

private fun buildCursorInfo(context: Context, history: HistoryData, timeMs: Long): CursorInfo {
    val level = levelAtHistory(history.levelPoints, timeMs)
    val point = stateAtHistory(history.statePoints, timeMs)
    val stateText = when {
        point == null -> "Unknown"
        point.charging -> "Charging"
        point.screenOn -> "Screen on"
        point.running -> "Awake, screen off"
        else -> "Deep sleep"
    }
    val screenOn = point?.screenOn == true
    val appText = if (screenOn) {
        val event = activeTopApp(history.topEvents, timeMs)
        if (event == null) "Unknown" else appLabelForEvent(context, event.uid, event.packageName)
    } else {
        "Screen off"
    }
    val wakeText = if (screenOn) {
        val raw = wakeReasonAt(history, timeMs)
        if (raw == null) "Unknown" else plainWakeReason(raw)
    } else {
        "Screen is off"
    }
    val timeText = formatCursorTime(timeMs, history)
    return CursorInfo(
        timeText = timeText,
        levelText = level?.let { "$it%" } ?: "Unknown",
        stateText = stateText,
        appText = appText,
        wakeText = wakeText,
    )
}

private fun levelAtHistory(points: List<HistoryLevelPoint>, timeMs: Long): Int? {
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

private fun stateAtHistory(points: List<HistoryStatePoint>, timeMs: Long): HistoryStatePoint? {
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

private fun activeTopApp(events: List<com.pildefteri.app.core.HistoryTopEvent>, timeMs: Long): com.pildefteri.app.core.HistoryTopEvent? {
    if (events.isEmpty()) return null
    var current: com.pildefteri.app.core.HistoryTopEvent? = null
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

private fun appLabelForEvent(context: Context, uid: Int, packageName: String): String {
    if (packageName.isNotBlank()) {
        val pm = context.packageManager
        runCatching {
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString().trim()
        }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
    }
    return appLabel(context, uid)
}

private fun wakeReasonAt(history: HistoryData, timeMs: Long): String? {
    val points = history.statePoints
    if (points.isEmpty()) return null
    var idx = -1
    var lo = 0
    var hi = points.size - 1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (points[mid].timeMs <= timeMs) {
            idx = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    if (idx < 0) return null
    var startIdx = idx
    while (startIdx > 0 && points[startIdx - 1].screenOn && points[startIdx].screenOn) {
        startIdx--
    }
    val screenOnStart = points[startIdx].timeMs
    val near = history.wakeEvents.filter {
        it.timeMs in (screenOnStart - 5_000L)..(screenOnStart + 2_000L)
    }
    return near.lastOrNull { it.fromScreenWake }?.reason ?: near.lastOrNull()?.reason
}

private fun plainWakeReason(raw: String): String = WakeReasonMapper.label(raw)

private fun sliceLevelSeries(
    points: List<HistoryLevelPoint>,
    viewStart: Long,
    viewEnd: Long,
): List<HistoryLevelPoint> {
    if (points.isEmpty() || viewEnd <= viewStart) return emptyList()
    val out = ArrayList<HistoryLevelPoint>()
    val startLevel = interpolateLevel(points, viewStart)
    val endLevel = interpolateLevel(points, viewEnd)
    if (startLevel != null) out.add(HistoryLevelPoint(viewStart, startLevel))
    for (p in points) {
        if (p.timeMs > viewStart && p.timeMs < viewEnd) out.add(p)
    }
    if (endLevel != null && (out.isEmpty() || out.last().timeMs < viewEnd)) {
        out.add(HistoryLevelPoint(viewEnd, endLevel))
    }
    return out
}

private fun interpolateLevel(points: List<HistoryLevelPoint>, timeMs: Long): Int? {
    if (points.isEmpty()) return null
    if (timeMs <= points.first().timeMs) return points.first().level
    if (timeMs >= points.last().timeMs) return points.last().level
    var lo = 0
    var hi = points.size - 1
    var idx = 0
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (points[mid].timeMs <= timeMs) {
            idx = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    val a = points[idx]
    if (a.timeMs == timeMs || idx == points.size - 1) return a.level
    val b = points[idx + 1]
    val span = (b.timeMs - a.timeMs).coerceAtLeast(1L)
    val frac = ((timeMs - a.timeMs).toDouble() / span).coerceIn(0.0, 1.0)
    return (a.level + (b.level - a.level) * frac).roundToInt().coerceIn(0, 100)
}

private fun flagSegments(
    points: List<HistoryFlagPoint>,
    startMs: Long,
    endMs: Long,
): List<TimeSegment> {
    if (points.isEmpty() || endMs <= startMs) return emptyList()
    var active = points.lastOrNull { it.timeMs <= startMs }?.active ?: false
    var cursor = startMs
    val out = ArrayList<TimeSegment>()
    for (p in points) {
        if (p.timeMs <= startMs) continue
        if (p.timeMs >= endMs) break
        if (p.active != active) {
            if (active && p.timeMs > cursor) out.add(TimeSegment(cursor, p.timeMs))
            cursor = p.timeMs
            active = p.active
        }
    }
    if (active && endMs > cursor) out.add(TimeSegment(cursor, endMs))
    return out
}

private fun formatGraphAxisTime(timeMs: Long, spanMs: Long): String {
    val zdt = Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault())
    val fmt = if (spanMs > 20L * 3600L * 1000L) {
        DateTimeFormatter.ofPattern("MMM d HH:mm", enLocale)
    } else {
        DateTimeFormatter.ofPattern("HH:mm", enLocale)
    }
    return fmt.format(zdt)
}

private fun formatCursorTime(timeMs: Long, history: HistoryData): String {
    val zdt = Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault())
    val first = history.statePoints.firstOrNull()?.timeMs
    val span = if (first != null) timeMs - first else 0L
    val fmt = if (span > 20L * 3600L * 1000L) {
        DateTimeFormatter.ofPattern("MMM d, HH:mm:ss", enLocale)
    } else {
        DateTimeFormatter.ofPattern("HH:mm:ss", enLocale)
    }
    return fmt.format(zdt)
}

private fun formatGraphDuration(ms: Long): String {
    if (ms < 60_000L) return "less than a minute"
    val totalMinutes = ms / 60_000L
    val days = totalMinutes / (24L * 60L)
    val hours = (totalMinutes % (24L * 60L)) / 60L
    val minutes = totalMinutes % 60L
    return when {
        days > 0 -> "${days}d ${hours}h"
        hours > 0 -> "${hours}h ${minutes}m"
        else -> "${minutes}m"
    }
}
