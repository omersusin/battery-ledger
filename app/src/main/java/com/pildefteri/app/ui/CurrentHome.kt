package com.pildefteri.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pildefteri.app.core.AccessOutcome
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.HistoryData
import com.pildefteri.app.core.LiveBatteryStatus
import com.pildefteri.app.core.LivePeriodOverlay
import com.pildefteri.app.core.NightReportAnalyzer
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PeriodKind
import com.pildefteri.app.core.PowerState
import kotlin.math.max
import kotlin.math.min

@Composable
internal fun CurrentHome(
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis?,
    fallbackAnalysis: PeriodAnalysis?,
    liveStatus: LiveBatteryStatus?,
    access: AccessOutcome,
    periodKind: PeriodKind,
    customStartMs: Long,
    customEndMs: Long,
    staleNote: String?,
    onPeriodSelected: (PeriodKind) -> Unit,
    onCustomSelected: (Long, Long) -> Unit,
    onOpenApps: () -> Unit,
    onOpenSleep: () -> Unit,
    onOpenBattery: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val motion = rememberMotionEnabled()
    val fontScale = LocalDensity.current.fontScale
    // Tall phones get calmer breathing room instead of a large empty paper tail under the last row.
    val extra = (LocalConfiguration.current.screenHeightDp.dp - 800.dp).coerceIn(0.dp, 120.dp)
    val gap = extra * 0.20f
    var whyVisible by rememberSaveable { mutableStateOf(false) }
    var periodVisible by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()

    val effective = remember(analysis, snapshot.readAtMs, liveStatus) {
        LivePeriodOverlay.withLiveTail(analysis, snapshot.readAtMs, liveStatus)
    }
    val nightReport = remember(snapshot.readAtMs, periodKind) {
        NightReportAnalyzer.analyze(snapshot, snapshot.readAtMs)
    }
    val brief = remember(analysis, effective) { czBrief(analysis, effective) }
    val range = remember(effective?.startMs, effective?.endMs) { czRange(effective) }
    val tracePoints = remember(effective) { czTracePoints(effective) }
    val liveCharging = liveStatus?.charging ?: (effective?.isCharging == true)
    val level = liveStatus?.levelPct ?: effective?.endLevel ?: snapshot.battery.level ?: 0
    val estimateMs = effective?.estimatedEmptyAtMs?.takeIf { estimate ->
        val end = effective.endMs
        !liveCharging && !effective.isCharging && end != null && estimate > end
    }
    val estimateText = if (estimateMs != null && effective?.endMs != null) {
        czDuration(estimateMs - effective.endMs!!)
    } else null

    val usingFallbackApps = analysis?.appsKnown != true && fallbackAnalysis?.appsKnown == true
    val topApps = when {
        analysis?.appsKnown == true -> analysis.topApps
        usingFallbackApps -> fallbackAnalysis?.topApps.orEmpty()
        else -> emptyList()
    }
    val topApp = topApps.firstOrNull()
    val topAppName = topApp?.let { appLabel(context, it.uid) }
    val periodLabel = czPeriodLabel(periodKind)
    val stacked = fontScale > 1.35f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(CzColors.PaperHi, CzColors.Paper))),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scroll),
            ) {
                // ------------------------------------------------------------- stage
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind { drawStageBackdrop() }
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        ),
                ) {
                    // hero number + right meta
                    val heroTop = Modifier.padding(start = 18.dp, end = 20.dp).padding(top = 12.dp)
                    if (!stacked) {
                        Row(
                            modifier = Modifier.fillMaxWidth().then(heroTop),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                BasicText(
                                    text = level.toString(),
                                    style = CzType.HeroNumber.copy(color = CzColors.Cream),
                                    maxLines = 1,
                                )
                                BasicText(
                                    text = "%",
                                    style = CzType.HeroUnit.copy(color = CzColors.Cream),
                                    modifier = Modifier.padding(start = 1.dp, bottom = 8.dp),
                                    maxLines = 1,
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                modifier = Modifier.padding(bottom = 2.dp),
                            ) {
                                if (liveCharging) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CzIcon(
                                            glyph = CzGlyph.Bolt,
                                            modifier = Modifier.size(15.dp),
                                            tint = CzColors.Amber,
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        BasicText(
                                            text = "Charging",
                                            style = CzType.HeroMeta.copy(color = CzColors.Cream),
                                            maxLines = 1,
                                        )
                                    }
                                } else {
                                    BasicText(
                                        text = estimateText?.let { "≈$it" } ?: "—",
                                        style = CzType.HeroMeta.copy(color = CzColors.Cream),
                                        maxLines = 1,
                                    )
                                }
                                Spacer(Modifier.height(3.dp))
                                val sub = when {
                                    liveCharging -> {
                                        val plug = if (effective?.endedAtPlugIn == true) {
                                            effective.endLevel ?: level
                                        } else level
                                        "plugged in at $plug%"
                                    }
                                    estimateText != null -> "left · estimated"
                                    else -> "estimate unavailable"
                                }
                                BasicText(
                                    text = sub,
                                    style = CzType.HeroSub.copy(color = CzColors.StageSec),
                                    maxLines = 1,
                                )
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth().then(heroTop)) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                BasicText(
                                    text = level.toString(),
                                    style = CzType.HeroNumber.copy(color = CzColors.Cream),
                                    maxLines = 1,
                                )
                                BasicText(
                                    text = "%",
                                    style = CzType.HeroUnit.copy(color = CzColors.Cream),
                                    modifier = Modifier.padding(start = 1.dp, bottom = 8.dp),
                                    maxLines = 1,
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (liveCharging) {
                                    CzIcon(CzGlyph.Bolt, Modifier.size(15.dp), CzColors.Amber)
                                    Spacer(Modifier.width(4.dp))
                                    BasicText(
                                        "Charging",
                                        style = CzType.HeroMeta.copy(color = CzColors.Cream),
                                    )
                                } else {
                                    BasicText(
                                        estimateText?.let { "≈$it" } ?: "—",
                                        style = CzType.HeroMeta.copy(color = CzColors.Cream),
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                val sub = when {
                                    liveCharging -> {
                                        val plug = if (effective?.endedAtPlugIn == true) {
                                            effective.endLevel ?: level
                                        } else level
                                        "plugged in at $plug%"
                                    }
                                    estimateText != null -> "left · estimated"
                                    else -> "estimate unavailable"
                                }
                                BasicText(
                                    sub,
                                    style = CzType.HeroSub.copy(color = CzColors.StageSec),
                                )
                            }
                        }
                    }

                    // energy trace
                    Spacer(Modifier.height(4.dp))
                    if (tracePoints.size >= 2 && effective?.startMs != null && effective.endMs != null) {
                        CurrentTrace(
                            points = tracePoints,
                            history = snapshot.history,
                            startMs = effective.startMs!!,
                            endMs = effective.endMs!!,
                            extraHeight = extra * 0.28f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .height(118.dp + extra * 0.28f),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicText(
                                text = "No battery level history for this period.",
                                style = CzType.Support.copy(color = CzColors.StageSec),
                            )
                        }
                    }

                    // room for the sheet's rounded top corners plus a clear gap under the time ticks
                    Spacer(Modifier.height(40.dp))
                }

                // ------------------------------------------------------------- paper sheet
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = (-28).dp)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(Brush.verticalGradient(listOf(CzColors.PaperHi, CzColors.Paper)))
                        .padding(horizontal = 20.dp)
                        .padding(top = 12.dp, bottom = 10.dp),
                ) {
                    val periodInteraction = remember { MutableInteractionSource() }
                    val periodClick = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .czPressAlpha(periodInteraction, motion, 0.68f)
                        .clickable(
                            interactionSource = periodInteraction,
                            indication = null,
                            role = Role.Button,
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            periodVisible = true
                        }
                        .semantics {
                            contentDescription = "Period: $periodLabel. Change period."
                        }

                    val rangeOnOwnLine = stacked || (range != null && (range.start.length > 5 || range.end.length > 5))
                    if (!rangeOnOwnLine) {
                        Row(
                            modifier = periodClick,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = periodLabel,
                                style = CzType.Period.copy(color = CzColors.Ink),
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(5.dp))
                            CzIcon(
                                glyph = CzGlyph.ChevronDown,
                                modifier = Modifier.size(15.dp),
                                tint = CzColors.Ink,
                                strokeUnits = 2.1f,
                                alpha = 0.9f,
                            )
                            Spacer(Modifier.weight(1f))
                            if (range != null) {
                                CzRangeLine(
                                    start = range.start,
                                    end = range.end,
                                    style = CzType.MonoSmall.copy(color = CzColors.Secondary),
                                    arrowSize = 10,
                                )
                                Spacer(Modifier.width(5.dp))
                                BasicText(
                                    text = "·",
                                    style = CzType.MonoSmall.copy(color = CzColors.Secondary),
                                )
                                Spacer(Modifier.width(5.dp))
                                BasicText(
                                    text = range.elapsed,
                                    style = CzType.MonoSmall.copy(color = CzColors.Secondary),
                                    maxLines = 1,
                                )
                            }
                        }
                    } else {
                        Column(modifier = periodClick, verticalArrangement = Arrangement.Center) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BasicText(
                                    text = periodLabel,
                                    style = CzType.Period.copy(color = CzColors.Ink),
                                    maxLines = 1,
                                )
                                Spacer(Modifier.width(5.dp))
                                CzIcon(
                                    glyph = CzGlyph.ChevronDown,
                                    modifier = Modifier.size(15.dp),
                                    tint = CzColors.Ink,
                                    strokeUnits = 2.1f,
                                    alpha = 0.9f,
                                )
                            }
                            if (range != null) {
                                Spacer(Modifier.height(3.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CzRangeLine(
                                        start = range.start,
                                        end = range.end,
                                        style = CzType.MonoSmall.copy(color = CzColors.Secondary),
                                        arrowSize = 10,
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    BasicText("·", style = CzType.MonoSmall.copy(color = CzColors.Secondary))
                                    Spacer(Modifier.width(5.dp))
                                    BasicText(
                                        text = range.elapsed,
                                        style = CzType.MonoSmall.copy(color = CzColors.Secondary),
                                    )
                                }
                            }
                        }
                    }

                    staleNote?.let { note ->
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            text = note,
                            style = CzType.Support.copy(color = CzColors.Secondary),
                        )
                    }
                    Spacer(Modifier.height(4.dp + gap * 0.8f))
                    BasicText(
                        text = brief.headline,
                        style = CzType.Headline.copy(color = CzColors.Ink),
                    )
                    brief.support?.let { support ->
                        Spacer(Modifier.height(4.dp + gap * 0.4f))
                        BasicText(
                            text = support,
                            style = CzType.Support.copy(color = CzColors.Secondary),
                        )
                    }

                    if (brief.bars.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp + gap * 0.9f))
                        CzSegmentedBar(items = brief.bars, height = 6.4.dp)
                        Spacer(Modifier.height(8.dp + gap * 0.4f))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            for (item in brief.bars) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            Modifier
                                                .size(5.2.dp)
                                                .clip(CircleShape)
                                                .background(item.color),
                                        )
                                        Spacer(Modifier.width(5.2.dp))
                                        BasicText(
                                            text = item.label,
                                            style = CzType.LegendLabel.copy(color = CzColors.Secondary),
                                            maxLines = 1,
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    BasicText(
                                        text = item.valueText,
                                        style = CzType.LegendValue.copy(color = CzColors.Ink),
                                        modifier = Modifier.padding(start = 10.4.dp),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        brief.footnote?.let { note ->
                            Spacer(Modifier.height(5.dp))
                            BasicText(
                                text = note,
                                style = CzType.Footnote.copy(color = CzColors.Secondary),
                            )
                        }
                    }

                    if (topApp != null && topAppName != null) {
                        Spacer(Modifier.height(8.dp + gap * 0.8f))
                        CzHairline()
                        val rowInteraction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 66.dp)
                                .czPressAlpha(rowInteraction, motion, 0.66f)
                                .clickable(
                                    interactionSource = rowInteraction,
                                    indication = null,
                                    role = Role.Button,
                                ) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    whyVisible = true
                                }
                                .semantics {
                                    contentDescription = "Top app $topAppName, ${topApp.percent}% of estimated app use. Opens explanation."
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CurrentAppIcon(uid = topApp.uid, label = topAppName, size = 34.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                BasicText(
                                    text = "TOP APP · ESTIMATED",
                                    style = CzType.Micro.copy(color = CzColors.Secondary),
                                    maxLines = 1,
                                )
                                Spacer(Modifier.height(2.dp))
                                BasicText(
                                    text = topAppName,
                                    style = CzType.RowTitle.copy(color = CzColors.Ink),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(1.dp))
                                BasicText(
                                    text = "of estimated app use",
                                    style = CzType.RowSub.copy(color = CzColors.Secondary),
                                    maxLines = 1,
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            BasicText(
                                text = "${topApp.percent}%",
                                style = CzType.RowPercent.copy(color = CzColors.Ink),
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(5.dp))
                            CzIcon(
                                glyph = CzGlyph.ChevronRight,
                                modifier = Modifier.size(16.dp),
                                tint = CzColors.Ink,
                                strokeUnits = 2.2f,
                                alpha = 0.62f,
                            )
                        }
                    }

                    if (nightReport != null) {
                        Spacer(Modifier.height(2.dp + gap * 0.5f))
                        CzHairline()
                        val rowInteraction = remember { MutableInteractionSource() }
                        val nightSub = buildString {
                            append(czSleepRange(nightReport.startMs, nightReport.endMs))
                            append(" · ")
                            append(czDuration(nightReport.endMs - nightReport.startMs))
                            append(" · ")
                            append(czSleepLossLine(nightReport))
                            nightReport.topWakeReason?.let { reason ->
                                append(" · Top wake: ")
                                append(reason)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .czPressAlpha(rowInteraction, motion, 0.66f)
                                .clickable(
                                    interactionSource = rowInteraction,
                                    indication = null,
                                    role = Role.Button,
                                ) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenSleep()
                                }
                                .semantics {
                                    contentDescription = "Last sleep. $nightSub. Opens sleep details."
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                                CzIcon(
                                    glyph = CzGlyph.Sleep,
                                    modifier = Modifier.size(24.dp),
                                    tint = CzColors.Ink,
                                    strokeUnits = 1.95f,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                BasicText(
                                    text = "Last sleep",
                                    style = CzType.RowName.copy(color = CzColors.Ink),
                                )
                                Spacer(Modifier.height(1.dp))
                                BasicText(
                                    text = nightSub,
                                    style = CzType.RowSub.copy(color = CzColors.Secondary),
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            CzIcon(
                                glyph = CzGlyph.ChevronRight,
                                modifier = Modifier.size(16.dp),
                                tint = CzColors.Ink,
                                strokeUnits = 2.2f,
                                alpha = 0.62f,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp + gap * 0.8f))
                }
            }

            CurrentNavBar(
                onOpenHome = {},
                onOpenApps = onOpenApps,
                onOpenSleep = onOpenSleep,
                onOpenBattery = onOpenBattery,
            )
        }

        if (periodVisible) {
            CurrentPeriodDialog(
                visible = true,
                selected = periodKind,
                onDismiss = { periodVisible = false },
                onSelect = { kind -> onPeriodSelected(kind) },
                onCustomPick = {
                    openCustomPeriodPicker(context, customStartMs, customEndMs, onCustomSelected)
                },
            )
        }
        if (whyVisible) {
            CurrentWhySheet(
                visible = true,
                onDismiss = { whyVisible = false },
                snapshot = snapshot,
                analysis = analysis,
                fallbackAnalysis = fallbackAnalysis,
                liveStatus = liveStatus,
                access = access,
                periodKind = periodKind,
                nightReport = nightReport,
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStageBackdrop() {
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(CzColors.StageTop, CzColors.StageMid, CzColors.StageBot),
            startY = 0f,
            endY = size.height,
        )
    )
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x59234C3D), Color.Transparent),
            center = Offset(size.width * 0.14f, size.height * 0.08f),
            radius = size.width * 0.78f,
        )
    )
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(CzColors.Amber.copy(alpha = 0.10f), Color.Transparent),
            center = Offset(size.width * 0.90f, size.height * 0.74f),
            radius = size.width * 0.52f,
        )
    )
}

@Composable
private fun CzHairline() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(CzColors.Hair),
    )
}

// ---------------------------------------------------------------------------
// Trace chart
// ---------------------------------------------------------------------------
@Composable
private fun CurrentTrace(
    points: List<CzTracePoint>,
    history: HistoryData,
    startMs: Long,
    endMs: Long,
    extraHeight: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    var selectedMs by remember(points, startMs, endMs) { mutableStateOf<Long?>(null) }
    val span = (endMs - startMs).coerceAtLeast(1L)
    val first = points.first()
    val last = points.last()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val largeText = LocalDensity.current.fontScale > 1.35f
    val stateSpans = remember(history, startMs, endMs) { traceStateSpans(history, startMs, endMs) }
    val selected = selectedMs
    val selectedInfo = remember(selected, history) {
        selected?.let { buildCursorInfo(context, history, it) }
    }
    val fingerOnRight = selected != null && ((selected - startMs).toFloat() / span.toFloat()) > 0.5f

    Column(modifier = modifier) {
        Box(modifier = Modifier.fillMaxWidth().height(116.dp + extraHeight)) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics {
                        contentDescription =
                            "Battery level from ${first.level}% at ${czClock(first.timeMs)} to " +
                                "${last.level}% at ${czClock(last.timeMs)}. Drag sideways to inspect."
                    }
                    .pointerInput(points, history, startMs, endMs) {
                        detectTapGestures { offset ->
                            selectedMs = traceTimeAt(startMs, endMs, size.width.toFloat(), offset.x)
                        }
                    }
                    .pointerInput(points, history, startMs, endMs) {
                        var lastState: CursorState? = null
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                val t = traceTimeAt(startMs, endMs, size.width.toFloat(), offset.x)
                                selectedMs = t
                                lastState = cursorStateAt(history, t)
                            },
                            onDragEnd = { lastState = null },
                            onDragCancel = { lastState = null },
                            onHorizontalDrag = { change, _ ->
                                val t = traceTimeAt(startMs, endMs, size.width.toFloat(), change.position.x)
                                selectedMs = t
                                val state = cursorStateAt(history, t)
                                if (state != null) {
                                    if (lastState != null && state != lastState) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    lastState = state
                                }
                            },
                        )
                    },
            ) {
                if (points.size < 2) return@Canvas
                val topPad = 8.dp.toPx()
                val bandHeight = 8.dp.toPx()
                val bandTop = size.height - bandHeight
                val bottom = bandTop - 6.dp.toPx()
                val left = 0f
                val right = size.width
                val (lo, hi) = czLevelBounds(points)
                val levelSpan = (hi - lo).coerceAtLeast(1)

                fun px(i: Int): Offset {
                    val p = points[i]
                    val x = left + ((p.timeMs - startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f) * (right - left)
                    val y = bottom - ((p.level - lo).toFloat() / levelSpan.toFloat()) * (bottom - topPad)
                    return Offset(x, y)
                }

                val mapped = points.indices.map { px(it) }
                // Straight, round-joined segments keep every recorded level exactly on the line and avoid
                // overshoot when the live overlay appends a point a minute or two after the last snapshot.
                val curve = Path().apply {
                    moveTo(mapped.first().x, mapped.first().y)
                    for (i in 1 until mapped.size) {
                        lineTo(mapped[i].x, mapped[i].y)
                    }
                }
                val area = Path().apply {
                    addPath(curve)
                    lineTo(mapped.last().x, bottom)
                    lineTo(mapped.first().x, bottom)
                    close()
                }
                drawPath(
                    path = area,
                    brush = Brush.verticalGradient(
                        colors = listOf(CzColors.Amber.copy(alpha = 0.25f), CzColors.Amber.copy(alpha = 0f)),
                        startY = topPad,
                        endY = bottom,
                    ),
                )
                val lineStyle = Stroke(
                    width = 2.35.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                )
                drawPath(curve, color = CzColors.Amber.copy(alpha = 0.12f), style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(curve, color = CzColors.Amber.copy(alpha = 0.16f), style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(
                    path = curve,
                    brush = Brush.horizontalGradient(
                        colors = listOf(CzColors.CreamWarm, CzColors.AmberHi),
                        startX = left,
                        endX = right,
                    ),
                    style = lineStyle,
                )

                // start marker
                val s0 = mapped.first()
                drawCircle(CzColors.Cream, radius = 3.3.dp.toPx(), center = s0)
                drawCircle(CzColors.StageInk, radius = 1.45.dp.toPx(), center = s0)

                // end halo + marker
                val e = mapped.last()
                val haloRadius = 17.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            CzColors.Amber.copy(alpha = 0.34f),
                            CzColors.Amber.copy(alpha = 0.10f),
                            Color.Transparent,
                        ),
                        center = e,
                        radius = haloRadius,
                    ),
                    radius = haloRadius,
                    center = e,
                )
                drawCircle(CzColors.Cream, radius = 5.3.dp.toPx(), center = e)
                drawCircle(CzColors.AmberHi, radius = 3.0.dp.toPx(), center = e)

                // state band: 8 dp, same x mapping as the line (colors from docs/DESIGN.md)
                for (s in stateSpans) {
                    val x1 = left + ((s.startMs - startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f) * (right - left)
                    val x2 = left + ((s.endMs - startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f) * (right - left)
                    if (x2 > x1) {
                        drawRect(
                            color = czStateColor(s.state),
                            topLeft = Offset(x1, bandTop),
                            size = Size(x2 - x1, bandHeight),
                        )
                    }
                }

                // inspected point: the finger's time, not the nearest recorded level point
                selected?.let { t ->
                    val x = left + ((t - startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f) * (right - left)
                    drawLine(
                        color = CzColors.Cream.copy(alpha = 0.38f),
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                    val level = traceLevelAt(points, t)
                    if (level != null) {
                        val fracY = ((level - lo) / levelSpan.toFloat()).coerceIn(0f, 1f)
                        val y = bottom - fracY * (bottom - topPad)
                        drawCircle(CzColors.Cream, radius = 3.4.dp.toPx(), center = Offset(x, y))
                        drawCircle(CzColors.Amber, radius = 1.6.dp.toPx(), center = Offset(x, y))
                    }
                }
            }

            if (selected != null && selectedInfo != null) {
                val clock = czClock(selected)
                val firstLine = selectedInfo.levelText?.let { "$clock · $it" } ?: clock
                Box(
                    modifier = Modifier
                        .align(if (fingerOnRight) Alignment.TopStart else Alignment.TopEnd)
                        .padding(start = if (fingerOnRight) 2.dp else 0.dp, end = if (fingerOnRight) 0.dp else 2.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CzColors.StageInk.copy(alpha = 0.90f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Column(modifier = Modifier.widthIn(max = if (largeText) 280.dp else 200.dp)) {
                        BasicText(
                            text = firstLine,
                            style = CzType.Readout.copy(color = CzColors.Cream),
                            maxLines = 1,
                        )
                        selectedInfo.stateLine?.let { line ->
                            Spacer(Modifier.height(1.dp))
                            BasicText(
                                text = line,
                                style = CzType.ReadoutState.copy(color = CzColors.CreamWarm),
                                maxLines = if (largeText) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val mid = startMs + (endMs - startMs) / 2L
            BasicText(czClock(startMs), style = CzType.Axis.copy(color = CzColors.StageDim), maxLines = 1)
            BasicText(czClock(mid), style = CzType.Axis.copy(color = CzColors.StageDim), maxLines = 1)
            BasicText(czClock(endMs), style = CzType.Axis.copy(color = CzColors.StageDim), maxLines = 1)
        }
    }
}

private fun traceTimeAt(startMs: Long, endMs: Long, width: Float, x: Float): Long {
    if (width <= 0f) return startMs
    val span = (endMs - startMs).coerceAtLeast(1L)
    return startMs + ((x / width).coerceIn(0f, 1f) * span).toLong()
}

private fun traceLevelAt(points: List<CzTracePoint>, timeMs: Long): Float? {
    if (points.isEmpty()) return null
    if (timeMs <= points.first().timeMs) return points.first().level.toFloat()
    if (timeMs >= points.last().timeMs) return points.last().level.toFloat()
    var i = 0
    while (i < points.size - 2 && points[i + 1].timeMs <= timeMs) i++
    val a = points[i]
    val b = points[i + 1]
    val spanT = (b.timeMs - a.timeMs).coerceAtLeast(1L)
    val frac = ((timeMs - a.timeMs).toFloat() / spanT.toFloat()).coerceIn(0f, 1f)
    return a.level + (b.level - a.level) * frac
}

private data class TraceStateSpan(val startMs: Long, val endMs: Long, val state: PowerState)

private fun traceStateSpans(history: HistoryData, startMs: Long, endMs: Long): List<TraceStateSpan> {
    val points = history.statePoints
    if (points.isEmpty() || endMs <= startMs) return emptyList()
    val out = ArrayList<TraceStateSpan>()
    for (i in points.indices) {
        val p = points[i]
        if (p.charging) continue
        val next = if (i + 1 < points.size) points[i + 1].timeMs else endMs
        val a = maxOf(p.timeMs, startMs)
        val b = minOf(next, endMs)
        if (b <= a) continue
        val state = when {
            p.screenOn -> PowerState.SCREEN_ON
            p.running -> PowerState.AWAKE_SCREEN_OFF
            else -> PowerState.DEEP_SLEEP
        }
        val last = out.lastOrNull()
        if (last != null && last.state == state && last.endMs >= a) {
            out[out.size - 1] = last.copy(endMs = maxOf(last.endMs, b))
        } else {
            out.add(TraceStateSpan(a, b, state))
        }
    }
    return out
}

// ---------------------------------------------------------------------------
// Bottom navigation
// ---------------------------------------------------------------------------
@Composable
internal fun CurrentNavBar(
    onOpenHome: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenSleep: () -> Unit,
    onOpenBattery: () -> Unit,
    selectedIndex: Int = 0,
) {
    val items = listOf(
        Triple("Home", CzGlyph.Home, onOpenHome),
        Triple("Apps", CzGlyph.Apps, onOpenApps),
        Triple("Sleep", CzGlyph.Sleep, onOpenSleep),
        Triple("Battery", CzGlyph.Battery, onOpenBattery),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xFFF8F5EE), Color(0xFFF3F0E7))))
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFDDD7C8)))
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for ((index, item) in items.withIndex()) {
                val selected = index == selectedIndex
                val haptics = LocalHapticFeedback.current
                val motion = rememberMotionEnabled()
                val interaction = remember { MutableInteractionSource() }
                val tint = if (selected) CzColors.Ink else CzColors.NavInactive
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .czPressAlpha(interaction, motion, 0.66f)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                        ) {
                            if (!selected) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                item.third()
                            }
                        }
                        .semantics {
                            this.selected = selected
                        }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 13.dp, height = 2.6.dp)
                            .clip(RoundedCornerShape(1.3.dp))
                            .background(if (selected) CzColors.AmberDeep else Color.Transparent),
                    )
                    Spacer(Modifier.height(4.dp))
                    CzIcon(
                        glyph = item.second,
                        modifier = Modifier.size(23.dp),
                        tint = tint,
                        strokeUnits = if (selected) 2.0f else 1.85f,
                    )
                    Spacer(Modifier.height(3.dp))
                    BasicText(
                        text = item.first,
                        style = (if (selected) CzType.TabLabel else CzType.TabLabelIdle).copy(color = tint),
                        maxLines = 1,
                    )
                }
            }
        }
        // Keep the labels off the very bottom edge when the system reports no navigation-bar inset
        // (gesture pill drawn transparent on some ROMs).
        Spacer(Modifier.height(10.dp))
    }
}
