package com.pildefteri.app.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.HistoryData
import com.pildefteri.app.core.HistoryFlagPoint
import com.pildefteri.app.core.HistoryLevelPoint
import com.pildefteri.app.core.HistoryStatePoint
import com.pildefteri.app.core.HistoryTopEvent
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PowerState
import com.pildefteri.app.core.StateSegment
import com.pildefteri.app.core.TimeSegment
import com.pildefteri.app.core.WakeReasonMapper
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private val lgLocale = Locale.US
private const val LG_MIN_ZOOM_SPAN_MS = 5L * 60_000L

private data class LgYAxis(val min: Int, val max: Int, val mid: Int)

private data class LgCursor(
    val headline: String,
    val detail: String?,
)

/**
 * Battery level curve for the selected period only. The curve is colored by what the
 * phone was doing while the level moved: amber = screen on, coral = awake with screen
 * off, cobalt = deep sleep, green = charging. Horizontal drags scrub; horizontal pinch
 * zooms; vertical drags are left to the scrolling parent.
 */
@Composable
internal fun LedgerBatteryGraph(
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val fontScale = LocalDensity.current.fontScale
    val gutterWidth = 36.dp + 12.dp * (fontScale - 1f).coerceIn(0f, 1.2f)
    val signalLabelWidth = 64.dp + 28.dp * (fontScale - 1f).coerceIn(0f, 1.2f)
    val periodStart = analysis.startMs
    val periodEnd = analysis.endMs
    if (periodStart == null || periodEnd == null || periodEnd <= periodStart) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(140.dp)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicText(
                text = "No battery level data for this period.",
                style = PdType.Caption.copy(color = NeoColors.Lavender),
            )
        }
        return
    }

    val fullStart = periodStart
    val fullEnd = periodEnd
    val fullSpan = (fullEnd - fullStart).coerceAtLeast(1L)
    var viewStart by remember(analysis.kind, fullStart, fullEnd) { mutableLongStateOf(fullStart) }
    var viewEnd by remember(analysis.kind, fullStart, fullEnd) { mutableLongStateOf(fullEnd) }
    var zoomed by remember(analysis.kind, fullStart, fullEnd) { mutableStateOf(false) }
    var cursorMs by remember(analysis.kind, fullStart, fullEnd) { mutableStateOf<Long?>(null) }
    var showSignals by rememberSaveable { mutableStateOf(false) }

    val series = analysis.levelSeries
    val stateSegments = analysis.stateSegments
    val chargingSegments = analysis.chargingSegments
    val signalSegments = remember(snapshot.history.wifiPoints, snapshot.history.mobilePoints, snapshot.history.gpsPoints, fullStart, fullEnd) {
        Triple(
            lgFlagSegments(snapshot.history.wifiPoints, fullStart, fullEnd),
            lgFlagSegments(snapshot.history.mobilePoints, fullStart, fullEnd),
            lgFlagSegments(snapshot.history.gpsPoints, fullStart, fullEnd),
        )
    }
    val hasSignalData = signalSegments.first.isNotEmpty() ||
        signalSegments.second.isNotEmpty() ||
        signalSegments.third.isNotEmpty()

    val visibleLevels = remember(series, viewStart, viewEnd) {
        if (series.isEmpty()) {
            emptyList()
        } else {
            var first = series.indexOfFirst { it.timeMs >= viewStart }
            if (first < 0) {
                first = series.lastIndex
            } else if (first > 0) {
                first -= 1
            }
            var last = series.indexOfLast { it.timeMs <= viewEnd }
            if (last < 0) {
                last = 0
            } else if (last < series.lastIndex) {
                last += 1
            }
            if (last < first) emptyList() else series.subList(first, last + 1)
        }
    }
    val yAxis = remember(visibleLevels) { lgFitYAxis(visibleLevels.map { it.level }) }
    val visibleSpan = (viewEnd - viewStart).coerceAtLeast(1L)
    val cursorInfo = remember(cursorMs, snapshot.history, context, fullSpan) {
        cursorMs?.let { lgCursorInfo(context, snapshot.history, it, fullSpan) }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(PdDimens.graphHeight),
        ) {
            Column(
                modifier = Modifier
                    .width(gutterWidth)
                    .height(PdDimens.graphHeight)
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.Start,
            ) {
                BasicText(
                    text = "${yAxis.max}%",
                    style = PdType.AxisLabel.copy(color = NeoColors.Lavender),
                    maxLines = 1,
                    softWrap = false,
                )
                BasicText(
                    text = "${yAxis.mid}%",
                    style = PdType.AxisLabel.copy(color = NeoColors.Lavender),
                    maxLines = 1,
                    softWrap = false,
                )
                BasicText(
                    text = "${yAxis.min}%",
                    style = PdType.AxisLabel.copy(color = NeoColors.Lavender),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(PdDimens.graphHeight),
            ) {
                val currentStart by rememberUpdatedState(viewStart)
                val currentEnd by rememberUpdatedState(viewEnd)
                val graphDescription = remember(viewStart, viewEnd, yAxis) {
                    "Battery level curve from ${lgAxisTime(viewStart, visibleSpan)} to " +
                        "${lgAxisTime(viewEnd, visibleSpan)}, ${yAxis.min}% to ${yAxis.max}%. " +
                        "Drag sideways to inspect a point."
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(PdDimens.graphHeight)
                        .semantics { contentDescription = graphDescription }
                        .pointerInput(fullStart, fullEnd) {
                            val domainSpan = (fullEnd - fullStart).coerceAtLeast(1L)
                            val minSpan = minOf(domainSpan, LG_MIN_ZOOM_SPAN_MS).coerceAtLeast(1L)
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val width = size.width.toFloat().coerceAtLeast(1f)
                                var gestureStart = currentStart
                                var gestureEnd = currentEnd
                                fun timeAt(x: Float): Long {
                                    val frac = (x / width).coerceIn(0f, 1f)
                                    return gestureStart + (frac * (gestureEnd - gestureStart)).toLong()
                                }
                                var mode = 0 // 0 undecided, 1 horizontal scrub, 2 vertical (parent scrolls), 3 pinch zoom
                                var lastDistance = 0f
                                val slop = viewConfiguration.touchSlop
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break
                                    if (pressed.size >= 2) {
                                        mode = 3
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
                                                .coerceIn(minSpan, domainSpan)
                                            val anchor = gestureStart + (centroidFrac * oldSpan).toLong()
                                            var newStart = anchor - (centroidFrac * newSpan).toLong()
                                            newStart = newStart.coerceIn(fullStart, fullEnd - newSpan)
                                            gestureStart = newStart
                                            gestureEnd = newStart + newSpan
                                            viewStart = gestureStart
                                            viewEnd = gestureEnd
                                            zoomed = newSpan < domainSpan
                                        }
                                        lastDistance = distance
                                        pressed[0].consume()
                                        pressed[1].consume()
                                        continue
                                    }
                                    if (mode == 3) break
                                    lastDistance = 0f
                                    val change = pressed[0]
                                    val dx = change.position.x - down.position.x
                                    val dy = change.position.y - down.position.y
                                    if (mode == 0) {
                                        when {
                                            abs(dx) > slop && abs(dx) > abs(dy) -> mode = 1
                                            abs(dy) > slop && abs(dy) >= abs(dx) -> {
                                                // Vertical gesture belongs to the page scroll.
                                                mode = 2
                                                break
                                            }
                                        }
                                    }
                                    if (mode == 1) {
                                        cursorMs = timeAt(change.position.x)
                                        change.consume()
                                    }
                                }
                                if (mode == 0) {
                                    cursorMs = timeAt(down.position.x)
                                }
                            }
                        },
                ) {
                    val topPad = 10.dp.toPx()
                    val bottomPad = 10.dp.toPx()
                    val plotHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                    val span = (viewEnd - viewStart).coerceAtLeast(1L).toFloat()
                    val ySpan = (yAxis.max - yAxis.min).coerceAtLeast(1)
                    fun xFor(t: Long): Float = ((t - viewStart).toFloat() / span) * size.width
                    fun yFor(level: Int): Float =
                        topPad + ((yAxis.max - level).coerceIn(0, ySpan).toFloat() / ySpan) * plotHeight

                    val gridColor = Color(0x1FFFFFFF)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, yFor(yAxis.max)),
                        end = Offset(size.width, yFor(yAxis.max)),
                        strokeWidth = 1.dp.toPx(),
                    )
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, yFor(yAxis.mid)),
                        end = Offset(size.width, yFor(yAxis.mid)),
                        strokeWidth = 1.dp.toPx(),
                    )
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, yFor(yAxis.min)),
                        end = Offset(size.width, yFor(yAxis.min)),
                        strokeWidth = 1.dp.toPx(),
                    )

                    if (visibleLevels.size >= 2) {
                        val area = Path()
                        val baseY = yFor(yAxis.min)
                        area.moveTo(xFor(visibleLevels.first().timeMs), baseY)
                        for (point in visibleLevels) {
                            area.lineTo(xFor(point.timeMs), yFor(point.level))
                        }
                        area.lineTo(xFor(visibleLevels.last().timeMs), baseY)
                        area.close()
                        clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height) {
                            drawPath(
                                path = area,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        NeoColors.Cyan.copy(alpha = 0.36f),
                                        NeoColors.Violet.copy(alpha = 0.16f),
                                        Color.Transparent,
                                    ),
                                    startY = topPad,
                                    endY = size.height,
                                ),
                            )
                        }
                    }

                    val glowWidth = 9.dp.toPx()
                    val lineWidth = 3.1.dp.toPx()
                    clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height) {
                        for (i in 1 until visibleLevels.size) {
                            val a = visibleLevels[i - 1]
                            val b = visibleLevels[i]
                            if (b.timeMs <= a.timeMs) continue
                            val x1 = xFor(a.timeMs)
                            val x2 = xFor(b.timeMs)
                            if ((x1 < 0f && x2 < 0f) || (x1 > size.width && x2 > size.width)) continue
                            val mid = a.timeMs + (b.timeMs - a.timeMs) / 2
                            val color = lgSegmentColor(mid, stateSegments, chargingSegments)
                            drawLine(
                                color = color.copy(alpha = 0.30f),
                                start = Offset(x1, yFor(a.level)),
                                end = Offset(x2, yFor(b.level)),
                                strokeWidth = glowWidth,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = color,
                                start = Offset(x1, yFor(a.level)),
                                end = Offset(x2, yFor(b.level)),
                                strokeWidth = lineWidth,
                                cap = StrokeCap.Round,
                            )
                        }
                    }

                    val lastPoint = series.lastOrNull()
                    if (lastPoint != null && lastPoint.timeMs in viewStart..viewEnd) {
                        val cx = xFor(lastPoint.timeMs)
                        val cy = yFor(lastPoint.level)
                        val endColor = lgSegmentColor(lastPoint.timeMs, stateSegments, chargingSegments)
                        drawCircle(color = endColor.copy(alpha = 0.35f), radius = 14.dp.toPx(), center = Offset(cx, cy))
                        drawCircle(color = NeoColors.Cream, radius = 7.dp.toPx(), center = Offset(cx, cy))
                        drawCircle(color = endColor, radius = 4.6.dp.toPx(), center = Offset(cx, cy))
                    }

                    val selected = cursorMs
                    if (selected != null && selected in viewStart..viewEnd) {
                        val cx = xFor(selected)
                        val selectedLevel = lgInterpolateLevel(series, selected)
                        drawLine(
                            color = NeoColors.Cream.copy(alpha = 0.75f),
                            start = Offset(cx, 0f),
                            end = Offset(cx, size.height),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        if (selectedLevel != null) {
                            val cy = yFor(selectedLevel)
                            drawCircle(color = NeoColors.Cream.copy(alpha = 0.35f), radius = 12.dp.toPx(), center = Offset(cx, cy))
                            drawCircle(color = NeoColors.Cream, radius = 7.dp.toPx(), center = Offset(cx, cy))
                            drawCircle(color = NeoColors.Lime, radius = 4.2.dp.toPx(), center = Offset(cx, cy))
                        }
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.width(gutterWidth))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    text = lgAxisTime(viewStart, visibleSpan),
                    style = PdType.AxisLabel.copy(color = NeoColors.Lavender),
                    maxLines = 1,
                    softWrap = false,
                )
                if (visibleSpan > 20L * 60_000L) {
                    BasicText(
                        text = lgAxisTime(viewStart + visibleSpan / 2, visibleSpan),
                        style = PdType.AxisLabel.copy(color = NeoColors.Lavender),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                BasicText(
                    text = lgAxisTime(viewEnd, visibleSpan),
                    style = PdType.AxisLabel.copy(
                        color = NeoColors.Lavender,
                        textAlign = TextAlign.End,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0x4D120A30))
                    .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                val info = cursorInfo
                if (info != null) {
                    BasicText(
                        text = info.headline,
                        style = PdType.BodyStrong.copy(color = NeoColors.Cream, fontSize = 14.sp, lineHeight = 19.sp),
                    )
                    if (info.detail != null) {
                        BasicText(
                            text = info.detail,
                            style = PdType.Caption.copy(color = NeoColors.Lavender),
                            maxLines = 2,
                        )
                    }
                } else {
                    val startLevel = analysis.startLevel
                    val endLevel = analysis.endLevel
                    val summary = if (startLevel != null && endLevel != null) {
                        "Start $startLevel% · End $endLevel%"
                    } else {
                        "Level ${endLevel?.let { "$it%" } ?: "not recorded"}"
                    }
                    BasicText(
                        text = summary,
                        style = PdType.BodyStrong.copy(color = NeoColors.Cream, fontSize = 14.sp, lineHeight = 19.sp),
                    )
                    BasicText(
                        text = "Drag across the curve to inspect",
                        style = PdType.Caption.copy(color = NeoColors.Lavender),
                    )
                }
            }
            if (zoomed) {
                val interaction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.horizontalGradient(listOf(NeoColors.Lime, NeoColors.Mint)))
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Button,
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewStart = fullStart
                            viewEnd = fullEnd
                            zoomed = false
                            cursorMs = null
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "Reset zoom",
                        style = PdType.CaptionStrong.copy(color = NeoColors.Ink),
                    )
                }
            }
        }

        if (hasSignalData) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x334CE6FF))
                    .border(1.dp, Color(0x594CE6FF), RoundedCornerShape(14.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showSignals = !showSignals
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText(
                    text = if (showSignals) "Hide signals" else "Show signals",
                    style = PdType.CaptionStrong.copy(color = NeoColors.Cyan),
                )
                LgChevron(up = showSignals)
            }
            if (showSignals) {
                Spacer(Modifier.height(8.dp))
                if (signalSegments.first.isNotEmpty()) {
                    LgSignalStrip("Wi-Fi", signalSegments.first, viewStart, viewEnd, signalLabelWidth, NeoColors.Lime)
                }
                if (signalSegments.second.isNotEmpty()) {
                    LgSignalStrip("Mobile", signalSegments.second, viewStart, viewEnd, signalLabelWidth, NeoColors.Pink)
                }
                if (signalSegments.third.isNotEmpty()) {
                    LgSignalStrip("Location", signalSegments.third, viewStart, viewEnd, signalLabelWidth, NeoColors.Cyan)
                }
                Spacer(Modifier.height(5.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.width(signalLabelWidth))
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        BasicText(
                            text = lgAxisTime(viewStart, visibleSpan),
                            style = PdType.AxisLabel.copy(color = NeoColors.Lavender),
                            maxLines = 1,
                            softWrap = false,
                        )
                        BasicText(
                            text = lgAxisTime(viewStart + visibleSpan / 2, visibleSpan),
                            style = PdType.AxisLabel.copy(color = NeoColors.Lavender),
                            maxLines = 1,
                            softWrap = false,
                        )
                        BasicText(
                            text = lgAxisTime(viewEnd, visibleSpan),
                            style = PdType.AxisLabel.copy(color = NeoColors.Lavender),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LgChevron(up: Boolean) {
    Canvas(modifier = Modifier.size(12.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        if (up) {
            drawLine(NeoColors.Cyan, Offset(w * 0.15f, h * 0.62f), Offset(w * 0.5f, h * 0.28f), stroke, StrokeCap.Round)
            drawLine(NeoColors.Cyan, Offset(w * 0.5f, h * 0.28f), Offset(w * 0.85f, h * 0.62f), stroke, StrokeCap.Round)
        } else {
            drawLine(NeoColors.Cyan, Offset(w * 0.15f, h * 0.38f), Offset(w * 0.5f, h * 0.72f), stroke, StrokeCap.Round)
            drawLine(NeoColors.Cyan, Offset(w * 0.5f, h * 0.72f), Offset(w * 0.85f, h * 0.38f), stroke, StrokeCap.Round)
        }
    }
}

@Composable
private fun LgSignalStrip(
    label: String,
    segments: List<TimeSegment>,
    viewStart: Long,
    viewEnd: Long,
    labelWidth: Dp,
    color: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = PdType.AxisLabel.copy(color = NeoColors.Lavender),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(labelWidth),
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(8.dp),
        ) {
            val span = (viewEnd - viewStart).coerceAtLeast(1L).toFloat()
            drawRoundRect(
                color = Color(0x26FFFFFF),
                size = size,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f, size.height / 2f),
            )
            for (seg in segments) {
                val a = maxOf(seg.startMs, viewStart)
                val b = minOf(seg.endMs, viewEnd)
                if (b <= a) continue
                val x1 = ((a - viewStart) / span) * size.width
                val x2 = ((b - viewStart) / span) * size.width
                if (x2 - x1 < 1f) continue
                drawLine(
                    color = color,
                    start = Offset(x1, size.height / 2f),
                    end = Offset(x2, size.height / 2f),
                    strokeWidth = 5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

private fun lgSegmentColor(
    timeMs: Long,
    stateSegments: List<StateSegment>,
    chargingSegments: List<TimeSegment>,
): Color {
    for (seg in chargingSegments) {
        if (timeMs >= seg.startMs && timeMs < seg.endMs) return NeoColors.Charging
    }
    var lo = 0
    var hi = stateSegments.lastIndex
    var found = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (stateSegments[mid].startMs <= timeMs) {
            found = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    if (found < 0) return NeoColors.Cream
    val seg = stateSegments[found]
    if (timeMs > seg.endMs) return NeoColors.Cream
    return when (seg.state) {
        PowerState.SCREEN_ON -> NeoColors.ScreenOn
        PowerState.AWAKE_SCREEN_OFF -> NeoColors.AwakeOff
        PowerState.DEEP_SLEEP -> NeoColors.DeepSleep
    }
}

private fun lgFitYAxis(levels: List<Int>): LgYAxis {
    if (levels.isEmpty()) return LgYAxis(0, 100, 50)
    val lowest = levels.min()
    val highest = levels.max()
    val pad = maxOf(2, ((highest - lowest) * 0.12).roundToInt())
    var hi = (highest + pad).coerceAtMost(100)
    var lo = (lowest - pad).coerceAtLeast(0)
    if (hi - lo < 10) {
        val center = (hi + lo) / 2
        lo = (center - 5).coerceAtLeast(0)
        hi = (lo + 10).coerceAtMost(100)
        if (hi - lo < 10) lo = (hi - 10).coerceAtLeast(0)
    }
    return LgYAxis(lo, hi, ((lo + hi) / 2f).roundToInt())
}

private fun lgInterpolateLevel(points: List<HistoryLevelPoint>, timeMs: Long): Int? {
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

private fun lgLevelAt(points: List<HistoryLevelPoint>, timeMs: Long): Int? {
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

private fun lgStateAt(points: List<HistoryStatePoint>, timeMs: Long): HistoryStatePoint? {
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

private fun lgActiveTopApp(events: List<HistoryTopEvent>, timeMs: Long): HistoryTopEvent? {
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

private fun lgAppLabelForEvent(context: Context, uid: Int, packageName: String): String? {
    if (packageName.isNotBlank()) {
        val pm = context.packageManager
        val label = runCatching {
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString().trim()
        }.getOrNull()
        if (!label.isNullOrEmpty()) return label
    }
    val fallback = appLabel(context, uid)
    return fallback.takeIf { it != "Unknown app" }
}

private fun lgWakeReasonAt(history: HistoryData, timeMs: Long): String? {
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
    val raw = near.lastOrNull { it.fromScreenWake }?.reason ?: near.lastOrNull()?.reason ?: return null
    val label = WakeReasonMapper.label(raw)
    return label.takeIf { it != "Unknown" }
}

private fun lgCursorInfo(
    context: Context,
    history: HistoryData,
    timeMs: Long,
    periodSpan: Long,
): LgCursor {
    val level = lgInterpolateLevel(history.levelPoints, timeMs)
    val point = lgStateAt(history.statePoints, timeMs)
    val stateText = when {
        point == null -> "No state record"
        point.charging -> "Charging"
        point.screenOn -> "Screen on"
        point.running -> "Awake, screen off"
        else -> "Deep sleep"
    }
    val zdt = Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault())
    val fmt = if (periodSpan > 20L * 3_600_000L) {
        DateTimeFormatter.ofPattern("MMM d, HH:mm", lgLocale)
    } else {
        DateTimeFormatter.ofPattern("HH:mm", lgLocale)
    }
    val headline = buildString {
        append(fmt.format(zdt))
        append(" · ")
        append(level?.let { "$it%" } ?: "level not recorded")
        append(" · ")
        append(stateText)
    }
    val details = ArrayList<String>()
    if (point?.screenOn == true) {
        val app = lgActiveTopApp(history.topEvents, timeMs)
        if (app != null) {
            lgAppLabelForEvent(context, app.uid, app.packageName)?.let { details.add(it) }
        }
        lgWakeReasonAt(history, timeMs)?.let { details.add("Woke by $it") }
    }
    return LgCursor(
        headline = headline,
        detail = details.takeIf { it.isNotEmpty() }?.joinToString(" · "),
    )
}

private fun lgFlagSegments(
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

private fun lgAxisTime(timeMs: Long, spanMs: Long): String {
    val zdt = Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault())
    val fmt = if (spanMs > 20L * 3_600_000L) {
        DateTimeFormatter.ofPattern("MMM d HH:mm", lgLocale)
    } else {
        DateTimeFormatter.ofPattern("HH:mm", lgLocale)
    }
    return fmt.format(zdt)
}
