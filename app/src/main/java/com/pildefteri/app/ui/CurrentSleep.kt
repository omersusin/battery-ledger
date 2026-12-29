package com.pildefteri.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pildefteri.app.core.AlarmEntry
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.HistoryStatePoint
import com.pildefteri.app.core.NightReportAnalyzer
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PeriodKind
import com.pildefteri.app.core.PowerState
import com.pildefteri.app.core.SleepAnalysis
import com.pildefteri.app.core.SleepAnalyzer
import com.pildefteri.app.core.SleepCause
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

private val SleepBody = TextStyle(
    fontFamily = CzText, fontWeight = FontWeight.Normal,
    fontSize = 14.sp, lineHeight = 20.sp,
)
private val SleepLabel = TextStyle(
    fontFamily = CzText, fontWeight = FontWeight.Medium,
    fontSize = 12.sp, lineHeight = 16.sp,
)
private val SleepHeroDuration = TextStyle(
    fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
    fontSize = 64.sp, lineHeight = 68.sp, letterSpacing = (-0.8).sp,
)
private val SleepHeroMeta = TextStyle(
    fontFamily = CzText, fontWeight = FontWeight.Medium,
    fontSize = 16.sp, lineHeight = 22.sp,
)

internal data class SleepTimelineSegment(
    val startMs: Long,
    val endMs: Long,
    val state: PowerState,
)

internal fun sleepTimelineSegments(
    points: List<HistoryStatePoint>,
    startMs: Long,
    endMs: Long,
): List<SleepTimelineSegment> {
    if (points.isEmpty() || endMs <= startMs) return emptyList()
    val out = ArrayList<SleepTimelineSegment>()
    for (i in points.indices) {
        val p = points[i]
        if (p.charging) continue
        val next = if (i + 1 < points.size) points[i + 1].timeMs else endMs
        val a = max(p.timeMs, startMs)
        val b = minOf(next, endMs)
        if (b <= a) continue
        val state = when {
            p.screenOn -> PowerState.SCREEN_ON
            p.running -> PowerState.AWAKE_SCREEN_OFF
            else -> PowerState.DEEP_SLEEP
        }
        val last = out.lastOrNull()
        if (last != null && last.state == state && last.endMs >= a) {
            out[out.size - 1] = last.copy(endMs = max(last.endMs, b))
        } else {
            out.add(SleepTimelineSegment(a, b, state))
        }
    }
    return out
}

private enum class SleepSheet { WAKES, WAKELOCKS, ALARMS }

private data class SleepScreenData(
    val sleep: SleepAnalysis,
    val nightReport: com.pildefteri.app.core.NightReport?,
    val timeline: List<SleepTimelineSegment>,
)

@Composable
internal fun CurrentSleep(
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis?,
    periodKind: PeriodKind,
    customStartMs: Long,
    customEndMs: Long,
    refreshNote: String?,
    onPeriodSelected: (PeriodKind) -> Unit,
    onCustomSelected: (Long, Long) -> Unit,
    onOpenHome: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenBattery: () -> Unit,
) {
    val context = LocalContext.current
    val scroll = rememberScrollState()
    var periodVisible by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<SleepSheet?>(null) }

    val cachedSleepData = remember { arrayOfNulls<SleepScreenData>(1) }
    val data by produceState<SleepScreenData?>(
        initialValue = cachedSleepData[0],
        snapshot.readAtMs,
        analysis?.startMs,
        analysis?.endMs,
    ) {
        val computed = withContext(Dispatchers.Default) {
            val t0 = android.os.SystemClock.elapsedRealtime()
            val sleep = SleepAnalyzer.analyze(snapshot, analysis?.startMs, analysis?.endMs)
            val nightReport = NightReportAnalyzer.analyze(snapshot, snapshot.readAtMs)
            val timeline = if (nightReport == null) {
                emptyList()
            } else {
                sleepTimelineSegments(snapshot.history.statePoints, nightReport.startMs, nightReport.endMs)
            }
            android.util.Log.i(
                "PilDefteriSleep",
                "sleep compute=${android.os.SystemClock.elapsedRealtime() - t0}ms causes=${sleep.causes.size}",
            )
            SleepScreenData(sleep, nightReport, timeline)
        }
        cachedSleepData[0] = computed
        value = computed
    }
    LaunchedEffect(periodKind, customStartMs, customEndMs) {
        sheet = null
    }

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
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    )
                    .verticalScroll(scroll)
                    .padding(horizontal = 24.dp)
                    .padding(top = 18.dp, bottom = 28.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "Sleep",
                        style = CzType.Headline.copy(color = CzColors.Ink),
                        modifier = Modifier.weight(1f),
                    )
                    SleepPeriodChip(
                        label = czPeriodLabel(periodKind),
                        onClick = { periodVisible = true },
                    )
                }
                if (refreshNote != null) {
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        text = refreshNote,
                        style = CzType.Support.copy(color = CzColors.Secondary),
                    )
                }
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = secondaryText(analysis),
                    style = CzType.Support.copy(color = CzColors.Secondary),
                )

                val screenData = data
                if (screenData == null) {
                    Spacer(Modifier.height(20.dp))
                    BasicText(
                        text = "Analyzing sleep…",
                        style = SleepBody.copy(color = CzColors.Secondary),
                    )
                } else {
                    val sleep = screenData.sleep
                    val nightReport = screenData.nightReport
                    val timeline = screenData.timeline
                    if (nightReport != null) {
                        Spacer(Modifier.height(20.dp))
                        LastSleepBlock(
                            report = nightReport,
                            timeline = timeline,
                        )
                    }

                    if (sleep.note != null) {
                        Spacer(Modifier.height(20.dp))
                        BasicText(
                            text = sleep.note,
                            style = SleepBody.copy(color = CzColors.Secondary),
                        )
                    } else {
                        Spacer(Modifier.height(20.dp))
                        SleepStatTiles(sleep)

                        Spacer(Modifier.height(24.dp))
                        WakeCausesBlock(
                            causes = sleep.causes,
                            screenOnCauses = sleep.screenOnCauses,
                            onOpenAll = { sheet = SleepSheet.WAKES },
                        )

                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(CzColors.Hair))
                        SleepLinkRow(
                            title = "Wakelocks",
                            subtitle = "Top app and kernel wakelocks · time and count",
                            onClick = { sheet = SleepSheet.WAKELOCKS },
                        )
                        Box(Modifier.fillMaxWidth().height(1.dp).background(CzColors.Hair))
                        SleepLinkRow(
                            title = "Alarms",
                            subtitle = "Top alarms · running time and wakeups",
                            onClick = { sheet = SleepSheet.ALARMS },
                        )
                    }
                }
            }
            CurrentNavBar(
                onOpenHome = onOpenHome,
                onOpenApps = onOpenApps,
                onOpenSleep = {},
                onOpenBattery = onOpenBattery,
                selectedIndex = 2,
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
        when (sheet) {
            SleepSheet.WAKES -> data?.let { screenData ->
                SleepWakeCausesSheet(
                    sleep = screenData.sleep,
                    onDismiss = { sheet = null },
                )
            }
            SleepSheet.WAKELOCKS -> SleepWakelocksSheet(
                snapshot = snapshot,
                context = context,
                onDismiss = { sheet = null },
            )
            SleepSheet.ALARMS -> SleepAlarmsSheet(
                snapshot = snapshot,
                context = context,
                onDismiss = { sheet = null },
            )
            null -> Unit
        }
    }
}

@Composable
private fun SleepPeriodChip(
    label: String,
    onClick: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .background(CzColors.Inset)
            .czPressAlpha(interaction, motion, 0.68f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "Period: $label. Change period." }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = CzType.Period.copy(color = CzColors.Ink),
            maxLines = 1,
        )
        Spacer(Modifier.width(4.dp))
        CzIcon(
            glyph = CzGlyph.ChevronDown,
            modifier = Modifier.size(15.dp),
            tint = CzColors.Ink,
            strokeUnits = 2.1f,
            alpha = 0.9f,
        )
    }
}

@Composable
private fun LastSleepBlock(
    report: com.pildefteri.app.core.NightReport,
    timeline: List<SleepTimelineSegment>,
) {
    val duration = czDuration(report.endMs - report.startMs)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { heading() },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "LAST SLEEP",
                style = SleepLabel.copy(color = CzColors.Secondary, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.weight(1f),
            )
            BasicText(
                text = czSleepRange(report.startMs, report.endMs),
                style = SleepLabel.copy(color = CzColors.Secondary),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            BasicText(
                text = duration,
                style = SleepHeroDuration.copy(color = CzColors.Ink),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 28.sp,
                    maxFontSize = 64.sp,
                    stepSize = 2.sp,
                ),
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(10.dp))
            BasicText(
                text = "asleep",
                style = SleepHeroMeta.copy(color = CzColors.Secondary),
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = czSleepLossLine(report),
            style = SleepHeroMeta.copy(color = CzColors.Ink, fontWeight = FontWeight.SemiBold),
        )
        report.topWakeReason?.let { reason ->
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = "Top wake reason: $reason",
                style = CzType.Support.copy(color = CzColors.Secondary),
            )
        }
        if (timeline.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SleepTimelineStrip(
                segments = timeline,
                startMs = report.startMs,
                endMs = report.endMs,
            )
        }
    }
}

@Composable
private fun SleepTimelineStrip(
    segments: List<SleepTimelineSegment>,
    startMs: Long,
    endMs: Long,
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(CzColors.Track)
            .semantics {
                contentDescription =
                    "Sleep timeline from ${czClock(startMs)} to ${czClock(endMs)}: deep sleep teal, awake coral, screen on amber."
            },
    ) {
        val span = (endMs - startMs).coerceAtLeast(1L).toFloat()
        for (seg in segments) {
            val x1 = ((seg.startMs - startMs) / span * size.width).coerceIn(0f, size.width)
            val x2 = ((seg.endMs - startMs) / span * size.width).coerceIn(0f, size.width)
            if (x2 > x1) {
                drawRect(
                    color = czStateColor(seg.state),
                    topLeft = Offset(x1, 0f),
                    size = Size(x2 - x1, size.height),
                )
            }
        }
    }
}

@Composable
private fun SleepStatTiles(sleep: SleepAnalysis) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SleepStatTile(
            label = "Deep sleep",
            value = formatSleepDuration(sleep.deepSleepMs),
            background = CzColors.StateDeep,
            content = CzColors.Cream,
            modifier = Modifier.weight(1f),
        )
        SleepStatTile(
            label = "Awake, off",
            value = formatSleepDuration(sleep.awakeScreenOffMs),
            background = CzColors.StateAwake,
            content = CzColors.Ink,
            modifier = Modifier.weight(1f),
        )
        SleepStatTile(
            label = "Wakes",
            value = sleep.wakeCount.toString(),
            background = CzColors.Inset,
            content = CzColors.Ink,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SleepStatTile(
    label: String,
    value: String,
    background: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(background)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        BasicText(
            text = value,
            style = CzType.WhyMeta.copy(color = content),
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = label,
            style = SleepLabel.copy(color = content),
        )
    }
}

@Composable
private fun WakeCausesBlock(
    causes: List<SleepCause>,
    screenOnCauses: List<SleepCause>,
    onOpenAll: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .czPressAlpha(interaction, motion, 0.7f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onOpenAll,
            )
            .semantics {
                contentDescription = "Woke the phone most. Opens all wake causes."
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = "Woke the phone most",
            style = CzType.RowName.copy(color = CzColors.Ink, fontSize = 18.sp),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        BasicText(
            text = "All",
            style = SleepLabel.copy(color = CzColors.Secondary),
        )
        Spacer(Modifier.width(4.dp))
        CzIcon(
            glyph = CzGlyph.ChevronRight,
            modifier = Modifier.size(16.dp),
            tint = CzColors.Ink,
            strokeUnits = 2.2f,
            alpha = 0.62f,
        )
    }
    if (causes.isEmpty()) {
        BasicText(
            text = "No wake events found in this period.",
            style = SleepBody.copy(color = CzColors.Secondary),
        )
    } else {
        val motion2 = rememberMotionEnabled()
        for (cause in causes.take(3)) {
            val rowInteraction = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .czPressAlpha(rowInteraction, motion2, 0.7f)
                    .clickable(
                        interactionSource = rowInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onOpenAll,
                    )
                    .padding(vertical = 7.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        text = cause.label,
                        style = CzType.RowName.copy(color = CzColors.Ink),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicText(
                        text = "${cause.count} ${if (cause.count == 1) "time" else "times"}",
                        style = CzType.RowPercent.copy(color = CzColors.Ink, fontSize = 18.sp),
                    )
                }
                BasicText(
                    text = "${formatSleepDuration(cause.awakeMs)} awake",
                    style = SleepLabel.copy(color = CzColors.Secondary),
                )
            }
        }
    }
    if (screenOnCauses.isNotEmpty()) {
        Spacer(Modifier.height(4.dp))
        val motion3 = rememberMotionEnabled()
        val interaction3 = remember { MutableInteractionSource() }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .czPressAlpha(interaction3, motion3, 0.7f)
                .clickable(
                    interactionSource = interaction3,
                    indication = null,
                    role = Role.Button,
                    onClick = onOpenAll,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = "Screen-on wakes",
                    style = CzType.RowName.copy(color = CzColors.Ink),
                )
                BasicText(
                    text = "Listed separately · ${screenOnCauses.size} causes",
                    style = SleepLabel.copy(color = CzColors.Secondary),
                )
            }
            CzIcon(
                glyph = CzGlyph.ChevronRight,
                modifier = Modifier.size(16.dp),
                tint = CzColors.Ink,
                strokeUnits = 2.2f,
                alpha = 0.62f,
            )
        }
    }
}

@Composable
private fun SleepLinkRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .czPressAlpha(interaction, motion, 0.68f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "$title. $subtitle. Opens details." }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = CzType.RowName.copy(color = CzColors.Ink, fontSize = 18.sp),
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = subtitle,
                style = SleepLabel.copy(color = CzColors.Secondary),
            )
        }
        Spacer(Modifier.width(8.dp))
        CzIcon(
            glyph = CzGlyph.ChevronRight,
            modifier = Modifier.size(16.dp),
            tint = CzColors.Ink,
            strokeUnits = 2.2f,
            alpha = 0.62f,
        )
    }
}

@Composable
private fun SleepSheetShell(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        CompositionLocalProvider(LocalDensity provides density) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CzColors.Scrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.92f)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(Brush.verticalGradient(listOf(CzColors.PaperHi, CzColors.PaperLow)))
                        .pointerInput(Unit) { detectTapGestures { } }
                        .windowInsetsPadding(WindowInsets.navigationBars),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                var dragTotal = 0f
                                detectVerticalDragGestures(
                                    onDragStart = { dragTotal = 0f },
                                    onDragEnd = {
                                        if (dragTotal > 72.dp.toPx()) onDismiss()
                                        dragTotal = 0f
                                    },
                                    onDragCancel = { dragTotal = 0f },
                                    onVerticalDrag = { change, dragAmount ->
                                        change.consume()
                                        dragTotal += dragAmount
                                    },
                                )
                            },
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 32.dp, height = 4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(CzColors.Handle),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 22.dp, end = 14.dp, top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = title,
                                style = CzType.WhyTitle.copy(color = CzColors.Ink),
                                modifier = Modifier.weight(1f).semantics { heading() },
                            )
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button,
                                        onClick = onDismiss,
                                    )
                                    .semantics { contentDescription = "Close" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(CzColors.CloseCircle),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CzIcon(
                                        glyph = CzGlyph.Close,
                                        modifier = Modifier.size(16.dp),
                                        tint = CzColors.Ink,
                                        strokeUnits = 2.0f,
                                    )
                                }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 22.dp)
                            .padding(top = 12.dp, bottom = 20.dp),
                    ) {
                        content()
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepWakeCausesSheet(
    sleep: SleepAnalysis,
    onDismiss: () -> Unit,
) {
    var expanded by remember { mutableStateOf<String?>(null) }
    SleepSheetShell(title = "Wake causes", onDismiss = onDismiss) {
        BasicText(
            text = "Background wakes",
            style = CzType.RowName.copy(color = CzColors.Ink, fontSize = 18.sp),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Ranked by screen-off awake time. Tap a cause for raw history names.",
            style = SleepBody.copy(color = CzColors.Secondary),
        )
        Spacer(Modifier.height(8.dp))
        if (sleep.causes.isEmpty()) {
            BasicText(
                text = "No wake events found in this period.",
                style = SleepBody.copy(color = CzColors.Secondary),
            )
        } else {
            for (cause in sleep.causes) {
                SleepCauseSheetRow(
                    cause = cause,
                    expanded = expanded == cause.label,
                    onToggle = { expanded = if (expanded == cause.label) null else cause.label },
                )
            }
        }
        if (sleep.screenOnCauses.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(CzColors.Hair))
            Spacer(Modifier.height(14.dp))
            BasicText(
                text = "Screen-on wakes",
                style = CzType.RowName.copy(color = CzColors.Ink, fontSize = 18.sp),
            )
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "These wakes happened while the screen was on.",
                style = SleepBody.copy(color = CzColors.Secondary),
            )
            Spacer(Modifier.height(8.dp))
            for (cause in sleep.screenOnCauses) {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            text = cause.label,
                            style = CzType.RowName.copy(color = CzColors.Ink),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        BasicText(
                            text = "${cause.count} ${if (cause.count == 1) "time" else "times"}, ${formatSleepDuration(cause.awakeMs)}",
                            style = SleepLabel.copy(color = CzColors.Secondary),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepCauseSheetRow(
    cause: SleepCause,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .czPressAlpha(interaction, motion, 0.7f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onToggle,
            )
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .padding(vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = cause.label,
                style = CzType.RowName.copy(color = CzColors.Ink),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            BasicText(
                text = "${cause.count} ${if (cause.count == 1) "time" else "times"}, ${formatSleepDuration(cause.awakeMs)} awake",
                style = SleepLabel.copy(color = CzColors.Secondary),
            )
        }
        if (expanded) {
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = if (cause.rawReasons.isEmpty()) {
                    "No raw history name recorded."
                } else {
                    "Raw history names: ${cause.rawReasons.joinToString(", ")}"
                },
                style = SleepLabel.copy(color = CzColors.Secondary),
            )
        }
    }
}

@Composable
private fun SleepWakelocksSheet(
    snapshot: DeviceSnapshot,
    context: android.content.Context,
    onDismiss: () -> Unit,
) {
    SleepSheetShell(title = "Wakelocks", onDismiss = onDismiss) {
        BasicText(
            text = "Top app and kernel wakelocks from Android battery stats when data was loaded. Time and count are since the last charge.",
            style = SleepBody.copy(color = CzColors.Secondary),
        )
        Spacer(Modifier.height(16.dp))
        BasicText(
            text = "App wakelocks",
            style = CzType.RowName.copy(color = CzColors.Ink, fontSize = 18.sp),
        )
        Spacer(Modifier.height(6.dp))
        val partialLocks = remember(snapshot.readAtMs, snapshot.partialWakeLocks) {
            snapshot.partialWakeLocks.sortedByDescending { it.runningMs }.take(5)
        }
        if (partialLocks.isEmpty()) {
            BasicText(
                text = "No app wakelock data.",
                style = SleepBody.copy(color = CzColors.Secondary),
            )
        } else {
            for (lock in partialLocks) {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            text = lock.uid?.let { appLabel(context, it) } ?: "Android system",
                            style = CzType.RowName.copy(color = CzColors.Ink),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        BasicText(
                            text = "${formatAlarmRunning(lock.runningMs)}, ${lock.count} ${if (lock.count == 1) "time" else "times"}",
                            style = SleepLabel.copy(color = CzColors.Secondary),
                        )
                    }
                    BasicText(
                        text = lock.name,
                        style = SleepLabel.copy(color = CzColors.Secondary),
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        BasicText(
            text = "Kernel wakelocks",
            style = CzType.RowName.copy(color = CzColors.Ink, fontSize = 18.sp),
        )
        Spacer(Modifier.height(6.dp))
        val kernelLocks = remember(snapshot.readAtMs, snapshot.kernelWakeLocks) {
            snapshot.kernelWakeLocks.sortedByDescending { it.runningMs }.take(5)
        }
        if (kernelLocks.isEmpty()) {
            BasicText(
                text = "No kernel wakelock data.",
                style = SleepBody.copy(color = CzColors.Secondary),
            )
        } else {
            for (lock in kernelLocks) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = lock.name,
                        style = SleepBody.copy(color = CzColors.Ink),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicText(
                        text = "${formatAlarmRunning(lock.runningMs)}, ${lock.count} ${if (lock.count == 1) "time" else "times"}",
                        style = SleepLabel.copy(color = CzColors.Secondary),
                    )
                }
            }
        }
    }
}

@Composable
private fun SleepAlarmsSheet(
    snapshot: DeviceSnapshot,
    context: android.content.Context,
    onDismiss: () -> Unit,
) {
    SleepSheetShell(title = "Alarms", onDismiss = onDismiss) {
        BasicText(
            text = "Top alarms from Android alarm manager when data was loaded. Running time and wakeups are since boot.",
            style = SleepBody.copy(color = CzColors.Secondary),
        )
        Spacer(Modifier.height(12.dp))
        val alarmRows = remember(snapshot.readAtMs, snapshot.alarms) {
            snapshot.alarms
                .groupBy { Triple(it.uid, it.packageName, it.name) }
                .map { (key, list) ->
                    AlarmEntry(
                        uid = key.first,
                        packageName = key.second,
                        name = key.third,
                        runningMs = list.sumOf { it.runningMs },
                        wakeups = list.sumOf { it.wakeups },
                        alarms = list.sumOf { it.alarms },
                    )
                }
                .sortedWith(
                    compareByDescending<AlarmEntry> { it.wakeups }
                        .thenByDescending { it.runningMs }
                )
                .take(8)
        }
        if (alarmRows.isEmpty()) {
            BasicText(
                text = "No alarm data.",
                style = SleepBody.copy(color = CzColors.Secondary),
            )
        } else {
            for (alarm in alarmRows) {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            text = appLabel(context, alarm.uid),
                            style = CzType.RowName.copy(color = CzColors.Ink),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        BasicText(
                            text = "${alarm.alarms} ${if (alarm.alarms == 1) "alarm" else "alarms"}, ${alarm.wakeups} ${if (alarm.wakeups == 1) "wakeup" else "wakeups"}",
                            style = SleepLabel.copy(color = CzColors.Secondary),
                        )
                    }
                    if (!alarm.name.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            text = alarm.name,
                            style = SleepLabel.copy(color = CzColors.Secondary),
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = "Running ${formatAlarmRunning(alarm.runningMs)}",
                        style = SleepLabel.copy(color = CzColors.Secondary),
                    )
                }
            }
        }
    }
}

private fun formatAlarmRunning(ms: Long): String {
    if (ms <= 0L) return "0s"
    if (ms < 1_000L) return "<1s"
    if (ms < 60_000L) return "${ms / 1_000L}s"
    return formatSleepDuration(ms)
}

private fun formatSleepDuration(ms: Long?): String {
    if (ms == null || ms < 0L) return "Unknown"
    if (ms < 60_000L) {
        val seconds = ms / 1000L
        return if (seconds <= 0L) "0m" else "${seconds}s"
    }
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
