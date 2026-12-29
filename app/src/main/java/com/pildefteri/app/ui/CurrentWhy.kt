package com.pildefteri.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pildefteri.app.core.AccessOutcome
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.LiveBatteryStatus
import com.pildefteri.app.core.LivePeriodOverlay
import com.pildefteri.app.core.NightReport
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PeriodKind
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun CzRangeLine(
    start: String,
    end: String,
    style: androidx.compose.ui.text.TextStyle,
    tint: Color = CzColors.Secondary,
    arrowSize: Int = 9,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(text = start, style = style.copy(color = tint), maxLines = 1)
        Spacer(Modifier.width(4.dp))
        CzIcon(
            glyph = CzGlyph.ArrowRight,
            modifier = Modifier.size(arrowSize.dp),
            tint = tint,
            strokeUnits = 2.4f,
        )
        Spacer(Modifier.width(4.dp))
        BasicText(text = end, style = style.copy(color = tint), maxLines = 1)
    }
}

private data class WhyAppRow(
    val label: String,
    val pct: Int,
    val uid: Int?,
    val other: Boolean,
)

@Composable
internal fun CurrentWhySheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis?,
    fallbackAnalysis: PeriodAnalysis?,
    liveStatus: LiveBatteryStatus?,
    access: AccessOutcome,
    periodKind: PeriodKind,
    nightReport: NightReport?,
) {
    if (!visible) return
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val motion = rememberMotionEnabled()
    val density = LocalDensity.current
    val fontScale = density.fontScale
    val stacked = fontScale > 1.35f
    val effective = remember(analysis, snapshot.readAtMs, liveStatus) {
        LivePeriodOverlay.withLiveTail(analysis, snapshot.readAtMs, liveStatus)
    }
    val base = effective ?: analysis
    val range = czRange(base)
    val times = remember(analysis) { czStateTimes(analysis) }
    val timeBars = remember(times) { czTimeBars(times) }
    val shares = remember(analysis) { czDropShares(analysis) }
    val drop = base?.dropPct
    val startLevel = analysis?.startLevel
    val endLevel = base?.endLevel
    val periodTitle = czPeriodLabel(periodKind).uppercase(Locale.US)

    val appSource = when {
        analysis?.appsKnown == true -> analysis
        fallbackAnalysis?.appsKnown == true && periodKind == PeriodKind.UNPLUGGED -> fallbackAnalysis
        else -> null
    }
    val usingFallbackApps = appSource === fallbackAnalysis && analysis?.appsKnown != true
    val appRows = remember(appSource, context) {
        val rows = ArrayList<WhyAppRow>()
        val top = appSource?.topApps.orEmpty()
        var used = 0
        for (item in top.take(2)) {
            rows.add(WhyAppRow(appLabel(context, item.uid), item.percent, item.uid, false))
            used += item.percent
        }
        if (rows.isNotEmpty()) {
            val rest = (100 - used).coerceIn(0, 100)
            if (rest > 0) rows.add(WhyAppRow("Other apps", rest, null, true))
        }
        rows
    }
    val appsNote = when {
        usingFallbackApps -> "No valid app snapshot covers this period. Showing estimated use from the current battery cycle instead."
        appSource != null -> "Estimated from batterystats. Share of app use, not battery %."
        else -> "Estimated app use is unavailable for this period. No valid snapshot pair covers it."
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // Dialog windows resolve LocalDensity from their own window; pass the caller's density
        // (including a debug font_scale override) into the sheet explicitly.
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
                    .fillMaxHeight(0.93f)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Brush.verticalGradient(listOf(CzColors.PaperHi, CzColors.PaperLow)))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .windowInsetsPadding(WindowInsets.navigationBars),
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

                // header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 14.dp, top = 8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = if (drop != null) "Why $drop%?" else "Why this number?",
                            style = CzType.WhyTitle.copy(color = CzColors.Ink),
                            modifier = Modifier.semantics { heading() },
                        )
                        Spacer(Modifier.height(5.dp))
                        val kicker = CzType.SectionLabel.copy(
                            color = CzColors.Secondary,
                            fontSize = 8.9.sp,
                            letterSpacing = 0.35.sp,
                        )
                        if (stacked) {
                            // Large text: keep the range on its own line and let mono labels scale with the body.
                            Column {
                                BasicText(text = periodTitle, style = kicker)
                                if (range != null) {
                                    Spacer(Modifier.height(3.dp))
                                    CzRangeLine(
                                        start = range.start,
                                        end = range.end,
                                        style = kicker,
                                        tint = CzColors.Secondary,
                                        arrowSize = 12,
                                    )
                                }
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (range != null) {
                                    BasicText(
                                        text = "$periodTitle · ${range.start}",
                                        style = kicker,
                                        maxLines = 1,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    CzIcon(
                                        glyph = CzGlyph.ArrowRight,
                                        modifier = Modifier.size(9.dp),
                                        tint = CzColors.Secondary,
                                        strokeUnits = 2.4f,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    BasicText(text = range.end, style = kicker, maxLines = 1)
                                } else {
                                    BasicText(text = periodTitle, style = kicker, maxLines = 1)
                                }
                            }
                        }
                    }
                    // 48dp touch target, 34dp tonal circle; round right edge aligns with the 22dp margin
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDismiss()
                            }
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

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp)
                        .padding(top = 18.dp),
                ) {
                    // summary
                    if (!stacked) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row {
                                    BasicText(
                                        text = drop?.let { "$it%" } ?: "—",
                                        style = CzType.WhyBig.copy(color = CzColors.Ink),
                                        modifier = Modifier.alignByBaseline(),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    BasicText(
                                        text = "dropped",
                                        style = CzType.RowSub.copy(
                                            color = CzColors.Secondary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.6.sp,
                                        ),
                                        modifier = Modifier.alignByBaseline(),
                                    )
                                }
                                BasicText(
                                    text = "while not charging",
                                    style = CzType.RowSub.copy(color = CzColors.Secondary, fontSize = 11.4.sp),
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                if (startLevel != null && endLevel != null) {
                                    BasicText(
                                        text = "$startLevel% → $endLevel%",
                                        style = CzType.WhyMeta.copy(color = CzColors.Ink),
                                    )
                                }
                                if (range != null) {
                                    Spacer(Modifier.height(5.dp))
                                    CzRangeLine(
                                        start = range.start,
                                        end = range.end,
                                        style = CzType.MonoSmall.copy(fontSize = 9.0.sp),
                                        tint = CzColors.Secondary,
                                        arrowSize = 9,
                                    )
                                    Spacer(Modifier.height(5.dp))
                                    BasicText(
                                        text = "${range.elapsed} elapsed",
                                        style = CzType.RowSub.copy(color = CzColors.Secondary, fontSize = 11.4.sp),
                                    )
                                }
                            }
                        }
                    } else {
                        Row {
                            BasicText(
                                text = drop?.let { "$it%" } ?: "—",
                                style = CzType.WhyBig.copy(color = CzColors.Ink),
                                modifier = Modifier.alignByBaseline(),
                            )
                            Spacer(Modifier.width(8.dp))
                            BasicText(
                                text = "dropped",
                                style = CzType.RowSub.copy(
                                    color = CzColors.Secondary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.6.sp,
                                ),
                                modifier = Modifier.alignByBaseline(),
                            )
                        }
                        BasicText(
                            text = "while not charging",
                            style = CzType.RowSub.copy(color = CzColors.Secondary, fontSize = 11.4.sp),
                        )
                        if (startLevel != null && endLevel != null) {
                            Spacer(Modifier.height(8.dp))
                            BasicText(
                                text = "$startLevel% → $endLevel%",
                                style = CzType.WhyMeta.copy(color = CzColors.Ink),
                            )
                        }
                        if (range != null) {
                            Spacer(Modifier.height(5.dp))
                            CzRangeLine(
                                start = range.start,
                                end = range.end,
                                style = CzType.MonoSmall.copy(fontSize = 9.0.sp),
                                tint = CzColors.Secondary,
                                arrowSize = 9,
                            )
                            Spacer(Modifier.height(4.dp))
                            BasicText(
                                text = "${range.elapsed} elapsed",
                                style = CzType.RowSub.copy(color = CzColors.Secondary, fontSize = 11.4.sp),
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(CzColors.Hair))
                    Spacer(Modifier.height(14.dp))

                    // where the time went
                    BasicText(
                        text = "WHERE THE TIME WENT",
                        style = CzType.SectionLabel.copy(color = CzColors.Secondary),
                    )
                    if (timeBars.isNotEmpty()) {
                        Spacer(Modifier.height(9.dp))
                        CzSegmentedBar(items = timeBars, height = 7.4.dp)
                        Spacer(Modifier.height(9.dp))
                        for (t in times) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier
                                        .size(5.6.dp)
                                        .clip(CircleShape)
                                        .background(t.color),
                                )
                                Spacer(Modifier.width(6.dp))
                                BasicText(
                                    text = t.label,
                                    style = CzType.WhyRowLabel.copy(color = CzColors.Ink),
                                    modifier = Modifier.weight(1f),
                                )
                                BasicText(
                                    text = czDuration(t.ms),
                                    style = CzType.WhyRowValue.copy(color = CzColors.Ink),
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.height(8.dp))
                        BasicText(
                            text = "No state time was recorded for this period.",
                            style = CzType.Body.copy(color = CzColors.Secondary),
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    if (shares.isEmpty()) {
                        CzWhyCallout(
                            title = "Drop split unavailable",
                            body = "Not enough unbroken data to split it. We don't guess.",
                        )
                    } else {
                        val bodyText = shares.joinToString(" · ") { "${it.label} ${it.valueText}" }
                        CzWhyCallout(
                            title = "Estimated drop share",
                            body = "$bodyText. Single-state intervals only.",
                        )
                    }

                    // top apps
                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = "TOP APPS · ESTIMATED",
                            style = CzType.SectionLabel.copy(color = CzColors.Secondary),
                            modifier = Modifier.weight(1f),
                        )
                        if (!stacked) {
                            BasicText(
                                text = "SHARES OF APP USE",
                                style = CzType.SectionLabelSmall.copy(color = CzColors.Secondary),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (appRows.isEmpty()) {
                        BasicText(
                            text = appsNote,
                            style = CzType.Body.copy(color = CzColors.Secondary),
                        )
                    } else {
                        for (row in appRows) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (row.other || row.uid == null) {
                                    OtherAppsIcon(size = 24.dp)
                                } else {
                                    CurrentAppIcon(uid = row.uid, label = row.label, size = 24.dp)
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        BasicText(
                                            text = row.label,
                                            style = CzType.RowName.copy(
                                                color = CzColors.Ink,
                                                fontSize = 14.8.sp,
                                            ),
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                        )
                                        BasicText(
                                            text = "${row.pct}%",
                                            style = CzType.WhyRowValue.copy(color = CzColors.Ink),
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    CzBarLine(fraction = row.pct / 100f, height = 3.2.dp)
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        BasicText(
                            text = appsNote,
                            style = CzType.Footnote.copy(color = CzColors.Secondary),
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(CzColors.Hair))
                    Spacer(Modifier.height(14.dp))

                    BasicText(
                        text = "HOW DROP IS COUNTED",
                        style = CzType.SectionLabel.copy(color = CzColors.Secondary),
                    )
                    Spacer(Modifier.height(7.dp))
                    BasicText(
                        text = "Only level drops while not charging count.",
                        style = CzType.Body.copy(color = CzColors.Ink),
                    )
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = "Charging gains are ignored.",
                        style = CzType.Body.copy(color = CzColors.Ink),
                    )
                    Spacer(Modifier.height(9.dp))
                    val mode = access.mode.label.uppercase(Locale.US)
                    BasicText(
                        text = "SOURCE · ANDROID BATTERYSTATS · $mode READ · ${czClock(snapshot.readAtMs)}",
                        style = CzType.SectionLabelSmall.copy(color = CzColors.Secondary, letterSpacing = 0.22.sp),
                    )
                    if (nightReport != null) {
                        Spacer(Modifier.height(10.dp))
                        val nightLine = buildString {
                            append("Last sleep: ")
                            append(czSleepRange(nightReport.startMs, nightReport.endMs))
                            append(" (")
                            append(czDuration(nightReport.endMs - nightReport.startMs))
                            append("). ")
                            if (nightReport.chargedWhileSlept) {
                                append("Charged while you slept.")
                            } else {
                                val perHour = String.format(Locale.US, "%.1f", nightReport.pctPerHour)
                                append("${nightReport.lostPct}% lost, $perHour%/h.")
                            }
                            nightReport.topWakeReason?.let { reason ->
                                append(" Top wake reason: $reason.")
                            }
                        }
                        BasicText(
                            text = nightLine,
                            style = CzType.Footnote.copy(color = CzColors.Secondary),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }

                // dismiss action
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp)
                        .padding(top = 8.dp, bottom = 14.dp),
                ) {
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .czPressAlpha(interaction, motion, 0.8f)
                            .clip(RoundedCornerShape(25.dp))
                            .background(CzColors.Ink)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Button,
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDismiss()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = "Got it",
                            style = CzType.Button.copy(color = CzColors.Cream),
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
internal fun CzSegmentedBar(
    items: List<CzBarPiece>,
    height: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    val visible = items.filter { it.fraction > 0f }
    if (visible.isEmpty()) return
    Row(
        modifier = modifier.fillMaxWidth().height(height),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for ((index, item) in visible.withIndex()) {
            Box(
                modifier = Modifier
                    .weight(item.fraction.coerceAtLeast(0.001f))
                    .height(height)
                    .clip(RoundedCornerShape(height / 2f))
                    .background(item.color),
            )
        }
    }
}

@Composable
internal fun CzBarLine(
    fraction: Float,
    height: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2f))
            .background(CzColors.Track),
    ) {
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0.01f, 1f))
                    .height(height)
                    .clip(RoundedCornerShape(height / 2f))
                    .background(CzColors.Ink),
            )
        }
    }
}

@Composable
private fun CzWhyCallout(title: String, body: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CzColors.Inset)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(width = 3.2.dp, height = 32.dp)
                .clip(RoundedCornerShape(1.6.dp))
                .background(CzColors.AmberDeep),
        )
        Spacer(Modifier.width(8.dp))
        Column {
            BasicText(
                text = title,
                style = CzType.CalloutTitle.copy(color = CzColors.Ink),
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = body,
                style = CzType.CalloutBody.copy(color = CzColors.Secondary),
            )
        }
    }
}

@Composable
internal fun CurrentPeriodDialog(
    visible: Boolean,
    selected: PeriodKind,
    onDismiss: () -> Unit,
    onSelect: (PeriodKind) -> Unit,
    onCustomPick: () -> Unit,
) {
    if (!visible) return
    val haptics = LocalHapticFeedback.current
    val motion = rememberMotionEnabled()
    val density = LocalDensity.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // Dialog windows resolve LocalDensity from their own window; pass the caller's density
        // (including a debug font_scale override) into the sheet explicitly.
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
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(CzColors.PaperHi)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 14.dp),
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(width = 32.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(CzColors.Handle),
                    )
                }
                Spacer(Modifier.height(16.dp))
                BasicText(
                    text = "Period",
                    style = CzType.WhyTitle.copy(color = CzColors.Ink),
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(8.dp))
                val options = listOf(
                    PeriodKind.UNPLUGGED to "Since unplugged",
                    PeriodKind.FULL_CHARGE to "Full charge",
                    PeriodKind.CUSTOM to "Custom period…",
                )
                for ((kind, label) in options) {
                    val isSelected = kind == selected
                    val interaction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .czPressAlpha(interaction, motion, 0.62f)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Button,
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (kind == PeriodKind.CUSTOM) {
                                    onDismiss()
                                    onCustomPick()
                                } else {
                                    onDismiss()
                                    if (!isSelected) onSelect(kind)
                                }
                            }
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) CzColors.AmberDeep else Color.Transparent),
                        )
                        Spacer(Modifier.width(10.dp))
                        BasicText(
                            text = label,
                            style = CzType.RowName.copy(
                                color = if (isSelected) CzColors.Ink else CzColors.Secondary,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 16.sp,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            BasicText(
                                text = "Selected",
                                style = CzType.Footnote.copy(color = CzColors.Secondary),
                            )
                        }
                    }
                }
            }
            }
        }
    }
}
