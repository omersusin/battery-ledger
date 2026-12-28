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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pildefteri.app.core.AccessOutcome
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.LiveBatteryStatus
import com.pildefteri.app.core.LivePeriodOverlay
import com.pildefteri.app.core.NightReportAnalyzer
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PeriodKind
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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
    refreshNote: String?,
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

    val readLabel = when {
        refreshNote != null -> refreshNote.uppercase(Locale.US)
        liveCharging -> "CHARGING · READ ${czClock(snapshot.readAtMs)}"
        liveStatus != null -> "LIVE · READ ${czClock(snapshot.readAtMs)}"
        else -> "READ ${czClock(snapshot.readAtMs)}"
    }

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
                    // app bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 12.dp, top = 4.dp)
                            .heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BrandMark()
                        Spacer(Modifier.width(8.dp))
                        BasicText(
                            text = "Battery Ledger",
                            style = CzType.Period.copy(
                                color = CzColors.Cream.copy(alpha = 0.95f),
                                fontSize = 14.5.sp,
                            ),
                        )
                        Spacer(Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                ) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenBattery()
                                }
                                .semantics { contentDescription = "Battery controls and alerts" },
                            contentAlignment = Alignment.Center,
                        ) {
                            CzIcon(
                                glyph = CzGlyph.Settings,
                                modifier = Modifier.size(22.dp),
                                tint = CzColors.Cream,
                                strokeUnits = 1.85f,
                                alpha = 0.9f,
                            )
                        }
                    }

                    // live kicker
                    Row(
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp).padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(5.2.dp)
                                .clip(CircleShape)
                                .background(CzColors.Amber),
                        )
                        Spacer(Modifier.width(5.5.dp))
                        BasicText(
                            text = readLabel,
                            style = CzType.Kicker.copy(color = CzColors.CreamWarm),
                            maxLines = 1,
                        )
                    }

                    // hero number + right meta
                    val heroTop = Modifier.padding(start = 18.dp, end = 20.dp).padding(top = 2.dp)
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
                        val cause = nightReport.likelyCause
                        val nightSub = if (cause == "Unknown") {
                            "${nightReport.lostPct}% lost while unplugged · cause unclear"
                        } else {
                            "${nightReport.lostPct}% lost while unplugged · likely $cause"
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
                                    contentDescription = "Last night. $nightSub. Opens sleep details."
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
                                    text = "Last night",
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

@Composable
private fun BrandMark() {
    Canvas(modifier = Modifier.size(18.dp)) {
        val stroke = 1.55.dp.toPx()
        drawRoundRect(
            color = CzColors.Cream.copy(alpha = 0.86f),
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(5.2.dp.toPx(), 5.2.dp.toPx()),
            style = Stroke(width = stroke),
        )
        drawRoundRect(
            color = CzColors.Amber,
            topLeft = Offset(4.2.dp.toPx(), 7.4.dp.toPx()),
            size = Size(9.0.dp.toPx() * 0.73f, 5.9.dp.toPx()),
            cornerRadius = CornerRadius(1.3.dp.toPx(), 1.3.dp.toPx()),
            style = Fill,
        )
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
    startMs: Long,
    endMs: Long,
    extraHeight: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    var selected by remember(points, startMs, endMs) { mutableStateOf<Int?>(null) }
    val span = (endMs - startMs).coerceAtLeast(1L)
    val first = points.first()
    val last = points.last()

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
                    .pointerInput(points, startMs, endMs) {
                        detectTapGestures { offset ->
                            selected = nearestTraceIndex(points, startMs, endMs, size.width.toFloat(), offset.x)
                        }
                    }
                    .pointerInput(points, startMs, endMs) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                selected = nearestTraceIndex(points, startMs, endMs, size.width.toFloat(), offset.x)
                            },
                            onHorizontalDrag = { change, _ ->
                                selected = nearestTraceIndex(points, startMs, endMs, size.width.toFloat(), change.position.x)
                            },
                        )
                    },
            ) {
                if (points.size < 2) return@Canvas
                val topPad = 8.dp.toPx()
                val bottomPad = 3.dp.toPx()
                val left = 0f
                val right = size.width
                val bottom = size.height - bottomPad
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

                // inspected point
                selected?.let { idx ->
                    if (idx in mapped.indices) {
                        val m = mapped[idx]
                        drawLine(
                            color = CzColors.Cream.copy(alpha = 0.38f),
                            start = Offset(m.x, 0f),
                            end = Offset(m.x, size.height),
                            strokeWidth = 1.dp.toPx(),
                        )
                        drawCircle(CzColors.Cream, radius = 3.4.dp.toPx(), center = m)
                        drawCircle(CzColors.Amber, radius = 1.6.dp.toPx(), center = m)
                    }
                }
            }

            selected?.let { idx ->
                if (idx in points.indices) {
                    val p = points[idx]
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 0.dp, end = 2.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CzColors.StageInk.copy(alpha = 0.88f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        BasicText(
                            text = "${czClock(p.timeMs)} · ${p.level}%",
                            style = CzType.Readout.copy(color = CzColors.Cream),
                            maxLines = 1,
                        )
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

private fun nearestTraceIndex(
    points: List<CzTracePoint>,
    startMs: Long,
    endMs: Long,
    width: Float,
    x: Float,
): Int {
    if (width <= 0f) return 0
    val span = (endMs - startMs).coerceAtLeast(1L)
    val t = startMs + ((x / width).coerceIn(0f, 1f) * span).toLong()
    var best = 0
    var bestDist = Long.MAX_VALUE
    for (i in points.indices) {
        val d = abs(points[i].timeMs - t)
        if (d < bestDist) {
            bestDist = d
            best = i
        }
    }
    return best
}

// ---------------------------------------------------------------------------
// Bottom navigation
// ---------------------------------------------------------------------------
@Composable
private fun CurrentNavBar(
    onOpenHome: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenSleep: () -> Unit,
    onOpenBattery: () -> Unit,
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
                val selected = index == 0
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
