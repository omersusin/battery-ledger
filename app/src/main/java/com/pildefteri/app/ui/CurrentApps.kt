package com.pildefteri.app.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pildefteri.app.core.AppActivityAnalyzer
import com.pildefteri.app.core.AppBreakdown
import com.pildefteri.app.core.AppBreakdownAnalyzer
import com.pildefteri.app.core.AppComponentShare
import com.pildefteri.app.core.AppUsage
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PeriodKind
import com.pildefteri.app.core.StopAppResult
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val AppsBody = TextStyle(
    fontFamily = CzText, fontWeight = FontWeight.Normal,
    fontSize = 14.sp, lineHeight = 20.sp,
)
private val AppsLabel = TextStyle(
    fontFamily = CzText, fontWeight = FontWeight.Medium,
    fontSize = 12.sp, lineHeight = 16.sp,
)
private val AppsKicker = TextStyle(
    fontFamily = CzMono, fontWeight = FontWeight.Medium,
    fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.45.sp,
)
private val AppsHeroPercent = TextStyle(
    fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
    fontSize = 48.sp, lineHeight = 52.sp, letterSpacing = (-0.8).sp,
)

private data class CurrentAppGroup(
    val label: String,
    val powerMah: Double,
    val screenOffMah: Double,
    val uids: List<Int>,
)

private data class CurrentAppItem(
    val group: CurrentAppGroup,
    val percent: Int,
    val breakdown: AppBreakdown,
    val screenTimeMs: Long?,
    val openCount: Int?,
)

private data class AppsComputed(
    val totalPower: Double,
    val items: List<CurrentAppItem>,
)

@Composable
internal fun CurrentApps(
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis?,
    fallbackAnalysis: PeriodAnalysis?,
    periodKind: PeriodKind,
    customStartMs: Long,
    customEndMs: Long,
    refreshNote: String?,
    onStopApp: suspend (List<String>) -> StopAppResult,
    onPeriodSelected: (PeriodKind) -> Unit,
    onCustomSelected: (Long, Long) -> Unit,
    onOpenHome: () -> Unit,
    onOpenSleep: () -> Unit,
    onOpenBattery: () -> Unit,
) {
    val context = LocalContext.current
    val motion = rememberMotionEnabled()
    val fontScale = LocalDensity.current.fontScale
    val stacked = fontScale > 1.35f
    var periodVisible by remember { mutableStateOf(false) }
    var selectedLabel by remember { mutableStateOf<String?>(null) }

    val fallback = fallbackAnalysis?.takeIf {
        periodKind == PeriodKind.UNPLUGGED && analysis != null && !analysis.appsKnown && it.appsKnown
    }
    val shown = fallback ?: analysis
    val computed by produceState<AppsComputed?>(
        initialValue = null,
        snapshot.readAtMs,
        periodKind,
        analysis?.startMs,
        analysis?.endMs,
        analysis?.appsKnown,
        fallbackAnalysis?.startMs,
        fallbackAnalysis?.endMs,
        fallbackAnalysis?.appsKnown,
    ) {
        value = withContext(Dispatchers.IO) {
            val activityByUid = AppActivityAnalyzer.analyze(snapshot, shown?.startMs, shown?.endMs, shown?.kind)
            val activityKnown = snapshot.history.topEvents.isNotEmpty() &&
                shown?.startMs != null && shown?.endMs != null
            val componentsByUid = snapshot.uids.associate { it.uid to it.components }
            val groups = groupAppsByLabel(context, shown?.allApps.orEmpty())
            val totalPower = groups.sumOf { it.powerMah }
            val items = groups.map { group ->
                val percent = if (totalPower > 0.0) {
                    (group.powerMah / totalPower * 100.0).roundToInt().coerceIn(0, 100)
                } else {
                    0
                }
                val breakdown = AppBreakdownAnalyzer.analyze(
                    AppBreakdownAnalyzer.aggregate(componentsByUid, group.uids)
                )
                val activities = group.uids.map { activityByUid[it] }
                CurrentAppItem(
                    group = group,
                    percent = percent,
                    breakdown = breakdown,
                    screenTimeMs = if (activityKnown) activities.sumOf { it?.foregroundMs ?: 0L } else null,
                    openCount = if (activityKnown) activities.sumOf { it?.openCount ?: 0 } else null,
                )
            }
            AppsComputed(totalPower = totalPower, items = items)
        }
    }
    val totalPower = computed?.totalPower ?: 0.0
    val items = computed?.items.orEmpty()
    LaunchedEffect(periodKind, customStartMs, customEndMs) {
        selectedLabel = null
    }
    val selectedItem = selectedLabel?.let { label -> items.firstOrNull { it.group.label == label } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(CzColors.PaperHi, CzColors.Paper))),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    ),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 28.dp),
            ) {
                item(key = "header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = "Apps",
                            style = CzType.Headline.copy(color = CzColors.Ink),
                            modifier = Modifier.weight(1f),
                        )
                        PeriodChip(
                            label = czPeriodLabel(periodKind),
                            onClick = { periodVisible = true },
                        )
                    }
                }
                if (refreshNote != null) {
                    item(key = "refresh_note") {
                        Spacer(Modifier.height(6.dp))
                        BasicText(
                            text = refreshNote,
                            style = CzType.Support.copy(color = CzColors.Secondary),
                        )
                    }
                }
                item(key = "period_summary") {
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        text = secondaryText(analysis),
                        style = CzType.Support.copy(color = CzColors.Secondary),
                    )
                }
                if (fallback != null) {
                    item(key = "fallback_note") {
                        Spacer(Modifier.height(8.dp))
                        val noteStyle = CzType.Support.copy(color = CzColors.Secondary)
                        BasicText(
                            text = analysis?.note
                                ?: "No valid unplug snapshot was saved for this period, so estimated app use is unknown for the full period.",
                            style = noteStyle,
                        )
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            text = "Showing estimated app use from the current battery cycle instead: ${secondaryText(fallback)}",
                            style = noteStyle,
                        )
                    }
                }
                item(key = "gap") { Spacer(Modifier.height(20.dp)) }
                when {
                    shown == null -> item(key = "unknown") {
                        BasicText(
                            text = "Unknown",
                            style = CzType.Support.copy(color = CzColors.Secondary),
                        )
                    }

                    !shown.appsKnown -> item(key = "apps_unknown") {
                        BasicText(
                            text = shown.note ?: "Estimated app usage is unknown for this period.",
                            style = AppsBody.copy(color = CzColors.Secondary),
                        )
                    }

                    computed == null -> item(key = "loading") {
                        BasicText(
                            text = "Loading estimated app use…",
                            style = AppsBody.copy(color = CzColors.Secondary),
                        )
                    }

                    items.isEmpty() -> item(key = "empty") {
                        BasicText(
                            text = "No estimated app usage in this period.",
                            style = AppsBody.copy(color = CzColors.Secondary),
                        )
                    }

                    else -> {
                        item(key = "summary") {
                            BasicText(
                                text = buildString {
                                    append("About ${formatMah(totalPower)} estimated across ")
                                    append(items.size)
                                    append(if (items.size == 1) " app. " else " apps. ")
                                    append("Percentages are shares of estimated app use. Tap an app for details, screen time, and open count.")
                                },
                                style = CzType.Support.copy(color = CzColors.Secondary),
                            )
                            if (shown.appDataStartMs != null && shown.appDataEndMs != null) {
                                Spacer(Modifier.height(4.dp))
                                BasicText(
                                    text = "App data from saved snapshots: ${formatSnapshotTime(shown.appDataStartMs)} to ${formatSnapshotTime(shown.appDataEndMs)}.",
                                    style = CzType.Support.copy(color = CzColors.Secondary),
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                        val hero = items.first()
                        item(key = "hero") {
                            HeroAppTile(
                                item = hero,
                                stacked = stacked,
                                onClick = { selectedLabel = hero.group.label },
                            )
                        }
                        if (items.size > 1) {
                            item(key = "list_gap") { Spacer(Modifier.height(10.dp)) }
                            itemsIndexed(
                                items.drop(1),
                                key = { _, item -> "app_${item.group.label}" },
                            ) { index, item ->
                                if (index > 0) {
                                    Box(Modifier.fillMaxWidth().height(1.dp).background(CzColors.Hair))
                                }
                                AppRow(
                                    item = item,
                                    stacked = stacked,
                                    onClick = { selectedLabel = item.group.label },
                                )
                            }
                        }
                    }
                }
            }
            CurrentNavBar(
                onOpenHome = onOpenHome,
                onOpenApps = {},
                onOpenSleep = onOpenSleep,
                onOpenBattery = onOpenBattery,
                selectedIndex = 1,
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
        if (selectedItem != null) {
            CurrentAppSheet(
                item = selectedItem,
                context = context,
                onDismiss = { selectedLabel = null },
                onStopApp = onStopApp,
            )
        }
    }
}

@Composable
private fun PeriodChip(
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
private fun HeroAppTile(
    item: CurrentAppItem,
    stacked: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val motion = rememberMotionEnabled()
    val mostly = mostlyLabel(item.breakdown.likelyReason)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(CzColors.StageTop, CzColors.StageBot)))
            .czPressAlpha(interaction, motion, 0.84f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription =
                    "Top app ${item.group.label}, ${item.percent}% of estimated app use. Opens details."
            }
            .padding(18.dp),
    ) {
        BasicText(
            text = "TOP APP · ESTIMATED",
            style = AppsKicker.copy(color = CzColors.StageSec),
        )
        Spacer(Modifier.height(12.dp))
        if (!stacked) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CurrentAppIcon(
                    uid = item.group.uids.first(),
                    label = item.group.label,
                    size = 56.dp,
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = item.group.label,
                        style = CzType.RowTitle.copy(color = CzColors.Cream),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (mostly != null) {
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            text = mostly,
                            style = AppsLabel.copy(color = CzColors.CreamWarm),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = "${item.percent}%",
                    style = AppsHeroPercent.copy(color = CzColors.Amber),
                    maxLines = 1,
                )
            }
        } else {
            Row(verticalAlignment = Alignment.Top) {
                CurrentAppIcon(
                    uid = item.group.uids.first(),
                    label = item.group.label,
                    size = 56.dp,
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = item.group.label,
                        style = CzType.RowTitle.copy(color = CzColors.Cream),
                    )
                    if (mostly != null) {
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            text = mostly,
                            style = AppsLabel.copy(color = CzColors.CreamWarm),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            BasicText(
                text = "${item.percent}%",
                style = AppsHeroPercent.copy(color = CzColors.Amber),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AppRow(
    item: CurrentAppItem,
    stacked: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val motion = rememberMotionEnabled()
    val base = Modifier
        .fillMaxWidth()
        .heightIn(min = 60.dp)
        .czPressAlpha(interaction, motion, 0.7f)
        .clickable(
            interactionSource = interaction,
            indication = null,
            role = Role.Button,
            onClick = onClick,
        )
        .semantics {
            contentDescription =
                "${item.group.label}, ${item.percent}% of estimated app use. Opens details."
        }
        .padding(vertical = 10.dp)
    if (!stacked) {
        Row(
            modifier = base,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CurrentAppIcon(uid = item.group.uids.first(), label = item.group.label, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            BasicText(
                text = item.group.label,
                style = CzType.RowName.copy(color = CzColors.Ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            ShareBar(fraction = item.percent / 100f, modifier = Modifier.width(56.dp))
            Spacer(Modifier.width(10.dp))
            BasicText(
                text = "${item.percent}%",
                style = CzType.RowPercent.copy(color = CzColors.Ink),
                maxLines = 1,
            )
        }
    } else {
        Row(
            modifier = base,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CurrentAppIcon(uid = item.group.uids.first(), label = item.group.label, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = item.group.label,
                    style = CzType.RowName.copy(color = CzColors.Ink),
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ShareBar(fraction = item.percent / 100f, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    BasicText(
                        text = "${item.percent}%",
                        style = CzType.RowPercent.copy(color = CzColors.Ink),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Int = 4,
    color: Color = CzColors.AmberDeep,
) {
    Box(
        modifier = modifier
            .height(height.dp)
            .clip(RoundedCornerShape((height / 2).dp))
            .background(CzColors.Track),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .clip(RoundedCornerShape((height / 2).dp))
                .background(color),
        )
    }
}

@Composable
private fun CurrentAppSheet(
    item: CurrentAppItem,
    context: Context,
    onDismiss: () -> Unit,
    onStopApp: suspend (List<String>) -> StopAppResult,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val packages = remember(item.group.uids, context) { stopPackages(context, item.group.uids) }
    var confirming by remember(item.group.label) { mutableStateOf(false) }
    var busy by remember(item.group.label) { mutableStateOf(false) }
    var stopMessage by remember(item.group.label) { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // Dialog windows resolve their own density; pass the caller's font_scale override through.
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
                    // Header: drag down (or tap X) to close.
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
                            CurrentAppIcon(
                                uid = item.group.uids.first(),
                                label = item.group.label,
                                size = 44.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                BasicText(
                                    text = item.group.label,
                                    style = CzType.WhyTitle.copy(color = CzColors.Ink),
                                    modifier = Modifier.semantics { heading() },
                                )
                                BasicText(
                                    text = "Estimated app use",
                                    style = AppsLabel.copy(color = CzColors.Secondary),
                                )
                            }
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
                            .padding(top = 14.dp, bottom = 20.dp),
                    ) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            BasicText(
                                text = "${item.percent}%",
                                style = CzType.WhyBig.copy(color = CzColors.Ink),
                                modifier = Modifier.alignByBaseline(),
                            )
                            Spacer(Modifier.width(8.dp))
                            BasicText(
                                text = "of estimated app use",
                                style = AppsLabel.copy(
                                    color = CzColors.Secondary,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                modifier = Modifier.alignByBaseline(),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        BasicText(
                            text = "Estimated battery use: ${formatMah(item.group.powerMah)} (${item.percent}% of estimated app use).",
                            style = AppsBody.copy(color = CzColors.Ink),
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            text = if (item.group.screenOffMah >= 0.005) {
                                "Estimated while the screen was off: ${formatMah(item.group.screenOffMah)}."
                            } else {
                                "No screen-off use estimated for this app."
                            },
                            style = AppsBody.copy(color = CzColors.Ink),
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            text = if (item.screenTimeMs != null && item.openCount != null) {
                                "Screen time: ${formatActivityDuration(item.screenTimeMs)}. Opened: ${item.openCount} ${if (item.openCount == 1) "time" else "times"}."
                            } else {
                                "Screen time and open count: Unknown for this period."
                            },
                            style = AppsBody.copy(color = CzColors.Ink),
                        )

                        Spacer(Modifier.height(18.dp))
                        BasicText(
                            text = "Estimated breakdown since last charge",
                            style = AppsLabel.copy(
                                color = CzColors.Secondary,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                        Spacer(Modifier.height(6.dp))
                        if (item.breakdown.components.isEmpty()) {
                            BasicText(
                                text = "Component breakdown: Unknown for this app.",
                                style = AppsBody.copy(color = CzColors.Ink),
                            )
                        } else {
                            val total = item.breakdown.totalMah.coerceAtLeast(0.0001)
                            for (share in item.breakdown.components) {
                                ComponentBarRow(
                                    share = share,
                                    fraction = (share.mah / total).toFloat(),
                                )
                            }
                            item.breakdown.likelyReason?.let { reason ->
                                Spacer(Modifier.height(6.dp))
                                BasicText(
                                    text = "Likely reason: $reason.",
                                    style = AppsBody.copy(color = CzColors.Ink),
                                )
                            }
                        }

                        if (packages.isNotEmpty()) {
                            Spacer(Modifier.height(20.dp))
                            Box(Modifier.fillMaxWidth().height(1.dp).background(CzColors.Hair))
                            Spacer(Modifier.height(14.dp))
                            if (!confirming) {
                                val interaction = remember { MutableInteractionSource() }
                                val motion = rememberMotionEnabled()
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(CzColors.Inset)
                                        .czPressAlpha(interaction, motion, 0.68f)
                                        .clickable(
                                            enabled = !busy,
                                            interactionSource = interaction,
                                            indication = null,
                                            role = Role.Button,
                                        ) {
                                            confirming = true
                                            stopMessage = null
                                        }
                                        .padding(horizontal = 24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BasicText(
                                        text = "Stop app",
                                        style = CzType.Button.copy(color = CzColors.Ink),
                                    )
                                }
                            } else {
                                BasicText(
                                    text = "Stopping this app closes it and its notifications may not arrive until you open it again.",
                                    style = AppsBody.copy(color = CzColors.Ink),
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    val confirmInteraction = remember { MutableInteractionSource() }
                                    val motion = rememberMotionEnabled()
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(CzColors.Ink)
                                            .czPressAlpha(confirmInteraction, motion, 0.72f)
                                            .clickable(
                                                enabled = !busy,
                                                interactionSource = confirmInteraction,
                                                indication = null,
                                                role = Role.Button,
                                            ) {
                                                busy = true
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                scope.launch {
                                                    val outcome = onStopApp(packages)
                                                    busy = false
                                                    confirming = false
                                                    stopMessage = if (outcome.ok) {
                                                        "App stopped."
                                                    } else {
                                                        outcome.message ?: "Could not stop app."
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 20.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BasicText(
                                            text = if (busy) "Stopping..." else "Confirm stop",
                                            style = CzType.Button.copy(color = CzColors.Cream),
                                        )
                                    }
                                    val cancelInteraction = remember { MutableInteractionSource() }
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(CzColors.Inset)
                                            .czPressAlpha(cancelInteraction, motion, 0.68f)
                                            .clickable(
                                                enabled = !busy,
                                                interactionSource = cancelInteraction,
                                                indication = null,
                                                role = Role.Button,
                                            ) {
                                                confirming = false
                                                stopMessage = null
                                            }
                                            .padding(horizontal = 20.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BasicText(
                                            text = "Cancel",
                                            style = CzType.Button.copy(color = CzColors.Ink),
                                        )
                                    }
                                }
                            }
                            if (stopMessage != null) {
                                Spacer(Modifier.height(8.dp))
                                BasicText(
                                    text = stopMessage!!,
                                    style = AppsBody.copy(color = CzColors.Secondary),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComponentBarRow(
    share: AppComponentShare,
    fraction: Float,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = share.label,
                style = CzType.RowName.copy(color = CzColors.Ink, fontSize = 15.sp),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            BasicText(
                text = "${share.percent}% · ${formatMah(share.mah)}",
                style = AppsLabel.copy(color = CzColors.Secondary),
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(5.dp))
        ShareBar(
            fraction = fraction,
            modifier = Modifier.fillMaxWidth(),
            height = 6,
        )
    }
}

private fun mostlyLabel(reason: String?): String? {
    val base = reason?.removeSuffix(" use") ?: return null
    if (base.isEmpty()) return null
    val display = if (base.all { it.isUpperCase() || !it.isLetter() }) {
        base
    } else {
        base.replaceFirstChar { it.lowercase() }
    }
    return "mostly $display"
}

private fun groupAppsByLabel(context: Context, apps: List<AppUsage>): List<CurrentAppGroup> {
    val totals = LinkedHashMap<String, Triple<Double, Double, MutableList<Int>>>()
    for (app in apps) {
        val label = appLabel(context, app.uid)
        val prev = totals[label]
        if (prev == null) {
            totals[label] = Triple(app.powerMah, app.screenOffMah, mutableListOf(app.uid))
        } else {
            prev.third.add(app.uid)
            totals[label] = Triple(
                prev.first + app.powerMah,
                prev.second + app.screenOffMah,
                prev.third,
            )
        }
    }
    return totals
        .map { (label, values) -> CurrentAppGroup(label, values.first, values.second, values.third) }
        .sortedByDescending { it.powerMah }
}

private fun stopPackages(context: Context, uids: List<Int>): List<String> {
    if (uids.isEmpty() || uids.any { it < 10000 }) return emptyList()
    val pm = context.packageManager
    val packages = uids.flatMap { uid ->
        runCatching { pm.getPackagesForUid(uid)?.toList() ?: emptyList() }.getOrDefault(emptyList())
    }.distinct()
    if (packages.isEmpty()) return emptyList()
    if (packages.any { it == context.packageName || it.contains("shizuku", ignoreCase = true) }) {
        return emptyList()
    }
    for (pkg in packages) {
        val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return emptyList()
        if ((info.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return emptyList()
    }
    return packages
}

private fun formatSnapshotTime(timeMs: Long): String =
    DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US)
        .format(Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault()))

private fun formatActivityDuration(ms: Long): String {
    if (ms < 60_000L) {
        val seconds = ms / 1000L
        return if (seconds <= 0L) "0m" else "${seconds}s"
    }
    val totalMinutes = ms / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
}

private fun formatMah(value: Double): String = when {
    value >= 100.0 -> String.format(Locale.US, "%.0f mAh", value)
    value >= 1.0 -> String.format(Locale.US, "%.1f mAh", value)
    else -> String.format(Locale.US, "%.2f mAh", value)
}
