package com.pildefteri.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pildefteri.app.core.AccessOutcome
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.LiveBatteryStatus
import com.pildefteri.app.core.LivePeriodOverlay
import com.pildefteri.app.core.NightReport
import com.pildefteri.app.core.NightReportAnalyzer
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PeriodKind
import com.pildefteri.app.core.PowerState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ohLocale = Locale.US

private data class OhShare(val state: PowerState, val pct: Int)

private enum class OhVerdictTone { LIME, NEUTRAL }

private data class OhVerdict(
    val title: String,
    val detail: String?,
    val tone: OhVerdictTone,
)

private data class OhHeroModel(
    val contextLine: String,
    val detail: String?,
    val value: String,
    val unit: String,
    val charging: Boolean,
    val validPeriod: Boolean,
)

@Composable
internal fun OverviewHome(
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
) {
    val context = LocalContext.current
    val motion = rememberMotionEnabled()
    val fontScale = LocalDensity.current.fontScale
    val scrollState = rememberScrollState()
    var whyVisible by rememberSaveable { mutableStateOf(false) }

    val nightReport = remember(snapshot.readAtMs, periodKind) {
        if (periodKind == PeriodKind.UNPLUGGED) {
            NightReportAnalyzer.analyze(snapshot, snapshot.readAtMs)
        } else {
            null
        }
    }
    val liveAnalysis = remember(analysis, snapshot.readAtMs, liveStatus) {
        LivePeriodOverlay.withLiveTail(analysis, snapshot.readAtMs, liveStatus)
    }
    val graphAnalysis = liveAnalysis ?: analysis
    val hero = remember(analysis, liveAnalysis, liveStatus) {
        ohHeroModel(analysis, liveAnalysis, liveStatus)
    }
    val shares = remember(analysis) { ohShares(analysis) }
    val usingFallbackApps = analysis?.appsKnown != true && fallbackAnalysis?.appsKnown == true
    val topApps = when {
        analysis?.appsKnown == true -> analysis.topApps
        usingFallbackApps -> fallbackAnalysis?.topApps.orEmpty()
        else -> emptyList()
    }
    val verdict = remember(analysis, fallbackAnalysis, nightReport, context) {
        ohVerdict(context, analysis, fallbackAnalysis, nightReport)
    }
    val stackPill = fontScale > 1.35f
    val mascotLevel = liveStatus?.levelPct ?: snapshot.battery.level ?: analysis?.endLevel ?: 0
    val liveCharging = liveStatus?.charging ?: (analysis?.isCharging == true)

    Box(modifier = Modifier.fillMaxSize()) {
        NeoBackdrop(modifier = Modifier.matchParentSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
                .verticalScroll(scrollState)
                .padding(horizontal = PdDimens.screenHorizontal)
                .padding(top = 2.dp, bottom = 28.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                OhLiveChip(
                    text = refreshNote ?: if (liveStatus != null) {
                        "Live · read ${ohTime(snapshot.readAtMs)}"
                    } else {
                        "Read ${ohTime(snapshot.readAtMs)}"
                    },
                    live = refreshNote == null && liveStatus != null,
                )
            }
            Spacer(Modifier.height(8.dp))
            LedgerPeriodSwitch(
                selected = periodKind,
                onSelect = { kind ->
                    if (kind == PeriodKind.CUSTOM) {
                        openCustomPeriodPicker(context, customStartMs, customEndMs, onCustomSelected)
                    } else {
                        onPeriodSelected(kind)
                    }
                },
            )
            Spacer(Modifier.height(16.dp))
            OhNeoHero(
                hero = hero,
                verdict = verdict,
                shares = shares,
                mascotLevel = mascotLevel,
                liveCharging = liveCharging,
                showMascot = !stackPill,
                stackPill = stackPill,
                onWhy = { whyVisible = true },
            )
            Spacer(Modifier.height(16.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .neoGlass(RoundedCornerShape(30.dp))
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "Battery curve",
                        style = PdType.SectionTitle.copy(color = NeoColors.Cream),
                        modifier = Modifier.weight(1f),
                    )
                    if (graphAnalysis?.startMs != null && graphAnalysis?.endMs != null) {
                        BasicText(
                            text = ohRangeShort(graphAnalysis.startMs, graphAnalysis.endMs),
                            style = PdType.Caption.copy(color = NeoColors.Cyan),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                if (graphAnalysis != null) {
                    LedgerBatteryGraph(snapshot = snapshot, analysis = graphAnalysis)
                } else {
                    BasicText(
                        text = "No battery level data for this period.",
                        style = PdType.Caption.copy(color = NeoColors.Lavender),
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
            if (nightReport != null) {
                Spacer(Modifier.height(12.dp))
                OhNeoNightStrip(
                    report = nightReport,
                    stackPill = stackPill,
                    onTap = { whyVisible = true },
                )
            }
            Spacer(Modifier.height(12.dp))
            OhNeoStateBlocks(
                analysis = analysis,
                onOpenWhy = { whyVisible = true },
            )
            Spacer(Modifier.height(12.dp))
            OhNeoTopAppsCard(
                apps = topApps,
                usingFallback = usingFallbackApps && analysis?.appsKnown != true,
                hasPeriodApps = analysis?.appsKnown == true,
                onOpenApps = onOpenApps,
                onWhy = { whyVisible = true },
                motion = motion,
            )
        }

        OhWhySheet(
            visible = whyVisible,
            onDismiss = { whyVisible = false },
            snapshot = snapshot,
            analysis = analysis,
            fallbackAnalysis = fallbackAnalysis,
            liveStatus = liveStatus,
            access = access,
            nightReport = nightReport,
            verdict = verdict,
        )
    }
}

@Composable
private fun OhLiveChip(text: String, live: Boolean) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color(0x2EFFFFFF))
            .border(1.dp, Color(0x38FFFFFF), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (live) NeoColors.Lime else NeoColors.Cyan),
        )
        Spacer(Modifier.width(6.dp))
        BasicText(
            text = text,
            style = PdType.Caption.copy(
                color = NeoColors.Lavender,
                textAlign = TextAlign.End,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 2,
        )
    }
}

@Composable
private fun OhNeoHero(
    hero: OhHeroModel,
    verdict: OhVerdict,
    shares: List<OhShare>,
    mascotLevel: Int,
    liveCharging: Boolean,
    showMascot: Boolean,
    stackPill: Boolean,
    onWhy: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        val contextPill: @Composable (Modifier) -> Unit = { modifier ->
            Box(
                modifier = modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0x26FFFFFF))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                BasicText(
                    text = hero.contextLine,
                    style = PdType.Caption.copy(color = NeoColors.Lavender),
                    maxLines = 3,
                )
            }
        }
        val chargingChip: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(NeoColors.Lime, NeoColors.Mint)))
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NeoBoltIcon(modifier = Modifier.size(11.dp), color = NeoColors.Ink)
                Spacer(Modifier.width(4.dp))
                BasicText(
                    text = "Charging now",
                    style = PdType.CaptionStrong.copy(color = NeoColors.Ink, fontSize = 12.sp),
                    maxLines = 1,
                )
            }
        }
        if (stackPill) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                contextPill(Modifier.fillMaxWidth())
                if (hero.charging) chargingChip()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                contextPill(Modifier.weight(1f, fill = false))
                if (hero.charging) chargingChip()
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    OhHeroNumber(
                        value = hero.value,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicText(
                        text = hero.unit,
                        style = PdType.HeroUnit.copy(
                            color = NeoColors.Lime,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                        ),
                        maxLines = 2,
                        modifier = Modifier.padding(bottom = 9.dp),
                    )
                }
                if (hero.detail != null) {
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = hero.detail,
                        style = PdType.Caption.copy(color = NeoColors.Lavender),
                        maxLines = 4,
                    )
                }
                if (!showMascot) {
                    Spacer(Modifier.height(6.dp))
                    OhNowSticker(mascotLevel = mascotLevel, liveCharging = liveCharging)
                }
            }
            if (showMascot) {
                Spacer(Modifier.width(8.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(94.dp),
                ) {
                    GummyBattery(
                        levelPct = mascotLevel,
                        charging = liveCharging,
                        modifier = Modifier.size(width = 88.dp, height = 132.dp),
                    )
                    Spacer(Modifier.height(2.dp))
                    OhNowSticker(mascotLevel = mascotLevel, liveCharging = liveCharging)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        OhNeoVerdictBand(verdict = verdict, onClick = onWhy)
        if (shares.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            OhNeoDrainBar(shares = shares)
        }
    }
}

@Composable
private fun OhHeroNumber(
    value: String,
    modifier: Modifier = Modifier,
) {
    val sizeSpec = TextAutoSize.StepBased(
        minFontSize = 34.sp,
        maxFontSize = 86.sp,
        stepSize = 2.sp,
    )
    Box(modifier = modifier) {
        BasicText(
            text = value,
            style = PdType.Hero.copy(color = NeoColors.Violet),
            maxLines = 1,
            softWrap = false,
            autoSize = sizeSpec,
            modifier = Modifier.graphicsLayer {
                translationX = 4.dp.toPx()
                translationY = 5.dp.toPx()
            },
        )
        BasicText(
            text = value,
            style = PdType.Hero.copy(
                brush = Brush.verticalGradient(
                    colors = listOf(NeoColors.Cream, Color(0xFFFFE98A)),
                ),
            ),
            maxLines = 1,
            softWrap = false,
            autoSize = sizeSpec,
        )
    }
}

@Composable
private fun OhNowSticker(mascotLevel: Int, liveCharging: Boolean) {
    Row(
        modifier = Modifier
            .graphicsLayer { rotationZ = -4f }
            .clip(CircleShape)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        if (liveCharging) NeoColors.Lime else NeoColors.Pink,
                        if (liveCharging) NeoColors.Mint else NeoColors.Tangerine,
                    )
                )
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = "Now ${mascotLevel.coerceIn(0, 100)}%",
            style = PdType.CaptionStrong.copy(color = NeoColors.Ink, fontSize = 12.sp),
            maxLines = 1,
        )
    }
}

@Composable
private fun OhNeoVerdictBand(
    verdict: OhVerdict,
    onClick: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val lime = verdict.tone == OhVerdictTone.LIME
    val shape = RoundedCornerShape(22.dp)
    val fg = if (lime) NeoColors.Ink else NeoColors.Cream
    val sub = if (lime) NeoColors.Ink.copy(alpha = 0.74f) else NeoColors.Lavender
    val badgeBrush = if (lime) {
        Brush.horizontalGradient(listOf(NeoColors.Ink, NeoColors.Ink))
    } else {
        Brush.horizontalGradient(listOf(NeoColors.Pink, NeoColors.Tangerine))
    }
    val badgeFg = if (lime) NeoColors.Lime else NeoColors.Ink
    val backgroundModifier = if (lime) {
        Modifier.background(Brush.horizontalGradient(listOf(NeoColors.Lime, NeoColors.Mint)))
    } else {
        Modifier
            .background(Brush.verticalGradient(listOf(Color(0xFF3A2382), Color(0xFF22134F))))
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(Color(0x80FF4FB8), Color(0x668A5CFF), Color(0x664CE6FF))
                ),
                shape,
            )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .pressScale(interaction, motion)
            .clip(shape)
            .then(backgroundModifier)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .semantics(mergeDescendants = true) {}
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = verdict.title,
                style = PdType.BodyStrong.copy(
                    color = fg,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                ),
            )
            if (verdict.detail != null) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = verdict.detail,
                    style = PdType.Caption.copy(color = sub),
                    maxLines = 3,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(badgeBrush),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = "Why",
                style = PdType.CaptionStrong.copy(
                    color = badgeFg,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    textAlign = TextAlign.Center,
                ),
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 7.sp,
                    maxFontSize = 11.sp,
                    stepSize = 1.sp,
                ),
            )
        }
    }
}

@Composable
private fun OhNeoDrainBar(shares: List<OhShare>) {
    val description = shares.joinToString(", ") { share ->
        "${ohStateShareLabel(share.state)} ${share.pct} percent"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(11.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0x33FFFFFF))
            .semantics { contentDescription = "Estimated drop split: $description" },
    ) {
        for (share in shares) {
            if (share.pct <= 0) continue
            Box(
                modifier = Modifier
                    .weight(share.pct.toFloat())
                    .fillMaxHeight()
                    .background(ohNeoStateColor(share.state)),
            )
        }
    }
}

private fun ohNeoStateColor(state: PowerState): Color = when (state) {
    PowerState.SCREEN_ON -> NeoColors.ScreenOn
    PowerState.AWAKE_SCREEN_OFF -> NeoColors.AwakeOff
    PowerState.DEEP_SLEEP -> NeoColors.DeepSleep
}

@Composable
private fun OhNeoNightStrip(
    report: NightReport,
    stackPill: Boolean,
    onTap: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val causeKnown = report.likelyCause != "Unknown"
    val left: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier = modifier) {
            BasicText(
                text = "Last night",
                style = PdType.CaptionStrong.copy(color = NeoColors.Cyan),
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                BasicText(
                    text = "${report.lostPct}%",
                    style = PdType.NightValue.copy(
                        brush = Brush.horizontalGradient(listOf(NeoColors.Lime, NeoColors.Cyan)),
                    ),
                    maxLines = 1,
                )
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = "lost while unplugged",
                    style = PdType.Caption.copy(color = NeoColors.Lavender),
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
        }
    }
    val badge: @Composable () -> Unit = {
        val brush = if (causeKnown) {
            Brush.horizontalGradient(listOf(NeoColors.Lime, NeoColors.Mint))
        } else {
            Brush.horizontalGradient(listOf(NeoColors.Pink, NeoColors.Tangerine))
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(brush)
                .padding(horizontal = 13.dp, vertical = 8.dp),
        ) {
            BasicText(
                text = if (causeKnown) report.likelyCause else "Why",
                style = PdType.CaptionStrong.copy(color = NeoColors.Ink),
                maxLines = 2,
            )
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction, motion)
            .neoGlass(RoundedCornerShape(26.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onTap()
            }
            .semantics(mergeDescendants = true) {}
            .padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
    ) {
        if (stackPill) {
            Column(modifier = Modifier.fillMaxWidth()) {
                left(Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                badge()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                left(Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                badge()
            }
        }
    }
}

private data class OhStateTile(
    val state: PowerState,
    val label: String,
    val durationMs: Long?,
    val pct: Int?,
)

@Composable
private fun OhNeoStateBlocks(
    analysis: PeriodAnalysis?,
    onOpenWhy: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val haptics = LocalHapticFeedback.current
    val tiles = listOf(
        OhStateTile(
            state = PowerState.SCREEN_ON,
            label = "Screen on",
            durationMs = analysis?.screenOnMs,
            pct = analysis?.screenOnBatteryPct,
        ),
        OhStateTile(
            state = PowerState.AWAKE_SCREEN_OFF,
            label = "Awake, off",
            durationMs = analysis?.awakeScreenOffMs,
            pct = analysis?.awakeScreenOffBatteryPct,
        ),
        OhStateTile(
            state = PowerState.DEEP_SLEEP,
            label = "Deep sleep",
            durationMs = analysis?.deepSleepMs,
            pct = analysis?.deepSleepBatteryPct,
        ),
    )
    val allSharesMissing = tiles.all { it.pct == null }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (tile in tiles) {
                val interaction = remember(tile.state) { MutableInteractionSource() }
                val fg = when (tile.state) {
                    PowerState.SCREEN_ON -> NeoColors.TileScreenText
                    PowerState.AWAKE_SCREEN_OFF -> NeoColors.TileAwakeText
                    PowerState.DEEP_SLEEP -> NeoColors.TileSleepText
                }
                val brush = when (tile.state) {
                    PowerState.SCREEN_ON -> Brush.verticalGradient(listOf(NeoColors.TileScreenTop, NeoColors.TileScreenBottom))
                    PowerState.AWAKE_SCREEN_OFF -> Brush.verticalGradient(listOf(NeoColors.TileAwakeTop, NeoColors.TileAwakeBottom))
                    PowerState.DEEP_SLEEP -> Brush.verticalGradient(listOf(NeoColors.TileSleepTop, NeoColors.TileSleepBottom))
                }
                val shape = RoundedCornerShape(26.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .heightIn(min = 112.dp)
                        .pressScale(interaction, motion)
                        .clip(shape)
                        .background(brush)
                        .border(1.dp, Color.White.copy(alpha = 0.42f), shape)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Button,
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenWhy()
                        }
                        .semantics(mergeDescendants = true) {},
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        drawOval(
                            color = Color.White.copy(alpha = 0.22f),
                            topLeft = Offset(size.width * 0.02f, -size.height * 0.30f),
                            size = Size(size.width * 0.92f, size.height * 0.58f),
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.26f),
                            radius = size.width * 0.045f,
                            center = Offset(size.width * 0.82f, size.height * 0.18f),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        BasicText(
                            text = tile.label,
                            style = PdType.CaptionStrong.copy(color = fg),
                            maxLines = 2,
                        )
                        Column {
                            BasicText(
                                text = ohDurationOrDash(tile.durationMs),
                                style = PdType.BodyStrong.copy(
                                    color = fg,
                                    fontSize = 21.sp,
                                    lineHeight = 24.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                maxLines = 1,
                                softWrap = false,
                                autoSize = TextAutoSize.StepBased(
                                    minFontSize = 12.sp,
                                    maxFontSize = 21.sp,
                                    stepSize = 1.sp,
                                ),
                            )
                            if (tile.pct != null) {
                                Spacer(Modifier.height(2.dp))
                                BasicText(
                                    text = "${tile.pct}% of drop",
                                    style = PdType.Caption.copy(
                                        color = fg.copy(alpha = 0.86f),
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (allSharesMissing && analysis?.startMs != null && (analysis.dropPct ?: 0) > 0) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x26FFFFFF))
                    .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                BasicText(
                    text = "Drop split needs more continuous state data.",
                    style = PdType.Caption.copy(color = NeoColors.Lavender),
                )
            }
        }
    }
}

private val ohAppBarGradients = listOf(
    listOf(NeoColors.Lime, NeoColors.Mint),
    listOf(NeoColors.Pink, NeoColors.Tangerine),
    listOf(NeoColors.Cyan, Color(0xFF7C9BFF)),
    listOf(NeoColors.Tangerine, NeoColors.Pink),
    listOf(NeoColors.Violet, NeoColors.Cyan),
)

@Composable
private fun OhNeoTopAppsCard(
    apps: List<com.pildefteri.app.core.AppShare>,
    usingFallback: Boolean,
    hasPeriodApps: Boolean,
    onOpenApps: () -> Unit,
    onWhy: () -> Unit,
    motion: Boolean,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .neoGlass(RoundedCornerShape(30.dp))
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "Top apps",
                style = PdType.SectionTitle.copy(color = NeoColors.Cream),
                modifier = Modifier.weight(1f),
            )
            if (apps.isNotEmpty()) {
                OhNeonTextButton(
                    label = "See all",
                    background = Color(0x334CE6FF),
                    borderColor = Color(0x594CE6FF),
                    textColor = NeoColors.Cyan,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenApps()
                    },
                )
            }
        }
        BasicText(
            text = when {
                hasPeriodApps -> "Estimated share of app use in this period"
                usingFallback -> "Estimated share of app use · current cycle"
                else -> "Estimated share of app use"
            },
            style = PdType.Caption.copy(color = NeoColors.Lavender),
        )
        if (apps.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            val shown = apps.take(5)
            for ((index, app) in shown.withIndex()) {
                if (index > 0) Spacer(Modifier.height(12.dp))
                val fraction = (app.percent / 100f).coerceIn(0f, 1f)
                val animated by animateFloatAsState(
                    targetValue = fraction,
                    animationSpec = if (motion) {
                        spring(dampingRatio = 0.8f, stiffness = 180f)
                    } else {
                        snap()
                    },
                    label = "appBar",
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = appLabel(context, app.uid),
                        style = PdType.BodyStrong.copy(
                            color = NeoColors.Cream,
                            fontSize = 14.5.sp,
                            lineHeight = 19.sp,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicText(
                        text = "${app.percent}%",
                        style = PdType.BodyStrong.copy(
                            color = NeoColors.Cream,
                            fontSize = 14.5.sp,
                            lineHeight = 19.sp,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0x26FFFFFF)),
                ) {
                    if (animated > 0.005f) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(animated)
                                .clip(RoundedCornerShape(5.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        ohAppBarGradients[index % ohAppBarGradients.size]
                                    )
                                ),
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "App estimates aren't available for this period.",
                    style = PdType.Body.copy(color = NeoColors.Lavender),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                OhNeonTextButton(
                    label = "Why",
                    background = Color(0x33FF4FB8),
                    borderColor = Color(0x59FF4FB8),
                    textColor = NeoColors.Pink,
                    onClick = onWhy,
                )
            }
        }
    }
}

@Composable
private fun OhNeonTextButton(
    label: String,
    background: Color,
    borderColor: Color,
    textColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = PdType.CaptionStrong.copy(color = textColor),
            maxLines = 1,
        )
    }
}

@Composable
private fun OhWhySheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis?,
    fallbackAnalysis: PeriodAnalysis?,
    liveStatus: LiveBatteryStatus?,
    access: AccessOutcome,
    nightReport: NightReport?,
    verdict: OhVerdict,
) {
    val effectiveAnalysis = remember(analysis, snapshot.readAtMs, liveStatus) {
        LivePeriodOverlay.withLiveTail(analysis, snapshot.readAtMs, liveStatus)
    }
    val liveExtended = analysis != null && effectiveAnalysis != null &&
        effectiveAnalysis.endMs != analysis.endMs
    LedgerSheet(visible = visible, onDismiss = onDismiss) {
        val haptics = LocalHapticFeedback.current
        val context = LocalContext.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "Why this number",
                    style = PdType.Title.copy(color = NeoColors.Cream),
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0x2EFFFFFF))
                        .border(1.dp, Color(0x38FFFFFF), CircleShape)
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
                    Canvas(modifier = Modifier.size(14.dp)) {
                        drawLine(
                            color = NeoColors.Cream,
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = NeoColors.Cream,
                            start = Offset(size.width, 0f),
                            end = Offset(0f, size.height),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState),
            ) {
                OhNeoWhySection("The headline", ohDropExplanation(effectiveAnalysis, liveExtended))
                if (nightReport != null) {
                    OhNeoWhySection(
                        "Last night",
                        "${nightReport.text} The night window is 22:00 to 06:00.",
                    )
                }
                OhNeoWhySection("Where it went", ohStatesExplanation(analysis))
                OhNeoWhySection(
                    "Top apps",
                    ohAppsExplanation(context, analysis, fallbackAnalysis),
                )
                if (verdict.tone == OhVerdictTone.NEUTRAL) {
                    OhNeoWhySection(
                        "Why no cause is claimed",
                        "Drain shares are only reported when there are enough uninterrupted intervals in a single state while not charging. Without them the app shows the exact level drop and the time spent in each state, but does not guess a cause.",
                    )
                }
                OhNeoWhySection(
                    "Reading the curve",
                    "The curve shows battery level only for this period. Its color shows what the phone was doing while the level moved: amber for screen on, coral for awake with screen off, cobalt for deep sleep, and green for charging. Drag sideways on the curve to inspect a point, or pinch to zoom; drag vertically to scroll the page.",
                )
                OhNeoWhySection("Data source", ohSourceExplanation(snapshot, access))
                Spacer(Modifier.height(16.dp))
            }
            if (scrollState.maxValue > 0 && scrollState.value < scrollState.maxValue) {
                BasicText(
                    text = "Scroll for more",
                    style = PdType.Caption.copy(
                        color = NeoColors.LavenderDim,
                        textAlign = TextAlign.Center,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 6.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.horizontalGradient(listOf(NeoColors.Lime, NeoColors.Mint)))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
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
                    style = PdType.BodyStrong.copy(color = NeoColors.Ink, fontSize = 15.sp),
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun OhNeoWhySection(title: String, text: String) {
    Column(modifier = Modifier.padding(bottom = 16.dp)) {
        BasicText(
            text = title,
            style = PdType.CaptionStrong.copy(color = NeoColors.Cyan),
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(3.dp))
        BasicText(
            text = text,
            style = PdType.Body.copy(color = NeoColors.Cream, lineHeight = 22.sp),
        )
    }
}

private fun ohHeroModel(
    analysis: PeriodAnalysis?,
    effective: PeriodAnalysis?,
    live: LiveBatteryStatus?,
): OhHeroModel {
    if (analysis == null) {
        return OhHeroModel(
            contextLine = "Reading battery data",
            detail = null,
            value = "—",
            unit = "used",
            charging = false,
            validPeriod = false,
        )
    }
    val shown = effective ?: analysis
    val drop = shown.dropPct
    val value: String
    val unit: String
    when {
        drop == null -> {
            value = "—"
            unit = "used"
        }
        drop > 0 -> {
            value = "$drop%"
            unit = "used"
        }
        drop == 0 -> {
            value = "0%"
            unit = "used"
        }
        else -> {
            value = "${-drop}%"
            unit = "gained"
        }
    }
    val liveCharging = live?.charging ?: analysis.isCharging
    val start = analysis.startMs
    val end = analysis.endMs
    if (start == null || end == null) {
        return OhHeroModel(
            contextLine = when (analysis.kind) {
                PeriodKind.UNPLUGGED -> "Since unplugged"
                PeriodKind.FULL_CHARGE -> "Full charge"
                PeriodKind.CUSTOM -> "Custom period"
            },
            detail = "No battery history is available for this period.",
            value = value,
            unit = unit,
            charging = liveCharging,
            validPeriod = false,
        )
    }
    val shownEnd = shown.endMs ?: end
    val shownEndLevel = shown.endLevel
    val estimateText = analysis.estimatedEmptyAtMs
        ?.takeIf { it > shownEnd && !liveCharging && !analysis.isCharging }
        ?.let { "About ${ohDuration(it - shownEnd)} left (estimated)" }
    val contextLine: String
    val detailParts = ArrayList<String>()
    when (analysis.kind) {
        PeriodKind.UNPLUGGED -> {
            val elapsed = ohDuration((end - start).coerceAtLeast(0L))
            if (analysis.isCharging && analysis.endedAtPlugIn) {
                contextLine = "Unplugged ${ohNb(elapsed)} · ${ohNb("${ohTime(start)} → ${ohTime(end)}")}"
                shownEndLevel?.let { detailParts.add("$it% left at plug-in") }
            } else if (analysis.isCharging) {
                contextLine = "Unplugged since ${ohNb(ohTime(start))} · plug-in time unclear"
                shownEndLevel?.let { detailParts.add("$it% left") }
            } else {
                contextLine = "Unplugged ${ohNb(elapsed)} ago · ${ohNb(ohTime(start))}"
                shownEndLevel?.let { detailParts.add("$it% left") }
                estimateText?.let { detailParts.add(it) }
            }
        }
        PeriodKind.FULL_CHARGE -> {
            val startLevel = analysis.startLevel?.let { "$it%" } ?: "—"
            val endLevel = shownEndLevel?.let { "$it%" } ?: "—"
            contextLine = "Battery cycle from ${ohNb(ohDateTimeShort(start))}"
            detailParts.add("Started $startLevel · now $endLevel")
            if (analysis.fullChargeConfirmed == false) {
                detailParts.add("full charge not confirmed")
            }
            estimateText?.let { detailParts.add(it) }
        }
        PeriodKind.CUSTOM -> {
            contextLine = if (analysis.dataStartsAtMs != null) {
                "Data from ${ohNb(ohDateTimeShort(analysis.dataStartsAtMs))}"
            } else {
                "Custom period"
            }
            val startLevel = analysis.startLevel?.let { "$it%" } ?: "—"
            val endLevel = shownEndLevel?.let { "$it%" } ?: "—"
            detailParts.add("${ohRangeShort(start, shownEnd)} · $startLevel → $endLevel")
            estimateText?.let { detailParts.add(it) }
        }
    }
    return OhHeroModel(
        contextLine = contextLine,
        detail = detailParts.takeIf { it.isNotEmpty() }?.joinToString(" · "),
        value = value,
        unit = unit,
        charging = liveCharging,
        validPeriod = true,
    )
}

private fun ohShares(analysis: PeriodAnalysis?): List<OhShare> {
    if (analysis == null) return emptyList()
    return listOfNotNull(
        analysis.screenOnBatteryPct?.let { OhShare(PowerState.SCREEN_ON, it) },
        analysis.awakeScreenOffBatteryPct?.let { OhShare(PowerState.AWAKE_SCREEN_OFF, it) },
        analysis.deepSleepBatteryPct?.let { OhShare(PowerState.DEEP_SLEEP, it) },
    ).filter { it.pct > 0 }
}

private fun ohVerdict(
    context: android.content.Context,
    analysis: PeriodAnalysis?,
    fallbackAnalysis: PeriodAnalysis?,
    nightReport: NightReport?,
): OhVerdict {
    if (analysis == null) {
        return OhVerdict("Reading battery data", null, OhVerdictTone.NEUTRAL)
    }
    if (analysis.startMs == null) {
        return OhVerdict(
            "No data for this period",
            "Choose another period or check again after a refresh.",
            OhVerdictTone.NEUTRAL,
        )
    }
    val shares = ohShares(analysis)
    val majority = analysis.majorityDrainState
    if (majority != null) {
        val pct = shares.firstOrNull { it.state == majority }?.pct
            ?: when (majority) {
                PowerState.SCREEN_ON -> analysis.screenOnBatteryPct
                PowerState.AWAKE_SCREEN_OFF -> analysis.awakeScreenOffBatteryPct
                PowerState.DEEP_SLEEP -> analysis.deepSleepBatteryPct
            }
        return OhVerdict(
            title = "Mostly ${ohStateVerdictPhrase(majority)}",
            detail = pct?.let { "$it% of the estimated drop" },
            tone = OhVerdictTone.LIME,
        )
    }
    if (shares.isNotEmpty()) {
        val top = shares.maxByOrNull { it.pct } ?: return OhVerdict("Cause not clear from this data", null, OhVerdictTone.NEUTRAL)
        return OhVerdict(
            title = "${ohStateLead(top.state)} led the drop",
            detail = "${top.pct}% of the estimated drop",
            tone = OhVerdictTone.LIME,
        )
    }
    if (analysis.appsKnown) {
        val top = analysis.topApps.firstOrNull()
        if (top != null) {
            return OhVerdict(
                title = "Top app: ${appLabel(context, top.uid)}",
                detail = "${top.percent}% of estimated app use in this period",
                tone = OhVerdictTone.LIME,
            )
        }
    }
    val cycleTop = if (!analysis.appsKnown && fallbackAnalysis?.appsKnown == true) {
        fallbackAnalysis.topApps.firstOrNull()
    } else {
        null
    }
    if (cycleTop != null) {
        return OhVerdict(
            title = "Cause not split for this period",
            detail = "Top app this cycle: ${appLabel(context, cycleTop.uid)} · ${cycleTop.percent}% estimated",
            tone = OhVerdictTone.NEUTRAL,
        )
    }
    if (nightReport != null && nightReport.likelyCause != "Unknown") {
        return OhVerdict(
            title = "Last night: ${ohNightCausePhrase(nightReport.likelyCause)}",
            detail = "Lost ${nightReport.lostPct}% while unplugged",
            tone = OhVerdictTone.LIME,
        )
    }
    return OhVerdict(
        title = "Cause not clear from this data",
        detail = "The drop still counts; splitting it needs more continuous records.",
        tone = OhVerdictTone.NEUTRAL,
    )
}

private fun ohStateVerdictPhrase(state: PowerState): String = when (state) {
    PowerState.SCREEN_ON -> "screen use"
    PowerState.AWAKE_SCREEN_OFF -> "awake background use"
    PowerState.DEEP_SLEEP -> "deep sleep drain"
}

private fun ohStateLead(state: PowerState): String = when (state) {
    PowerState.SCREEN_ON -> "Screen use"
    PowerState.AWAKE_SCREEN_OFF -> "Awake background use"
    PowerState.DEEP_SLEEP -> "Deep sleep"
}

private fun ohStateShareLabel(state: PowerState): String = when (state) {
    PowerState.SCREEN_ON -> "Screen on"
    PowerState.AWAKE_SCREEN_OFF -> "Awake, off"
    PowerState.DEEP_SLEEP -> "Deep sleep"
}

private fun ohNightCausePhrase(cause: String): String = when (cause) {
    "screen use" -> "screen use"
    "awake background use" -> "awake background use"
    "sleep drain" -> "sleep drain"
    else -> cause
}

private fun ohStateColor(state: PowerState): androidx.compose.ui.graphics.Color = when (state) {
    PowerState.SCREEN_ON -> PdColors.ScreenOn
    PowerState.AWAKE_SCREEN_OFF -> PdColors.AwakeOff
    PowerState.DEEP_SLEEP -> PdColors.DeepSleep
}

private fun ohStateTextColor(state: PowerState): androidx.compose.ui.graphics.Color = when (state) {
    PowerState.SCREEN_ON -> PdColors.Ink
    PowerState.AWAKE_SCREEN_OFF -> PdColors.Ink
    PowerState.DEEP_SLEEP -> PdColors.Surface
}

private fun ohDropExplanation(analysis: PeriodAnalysis?, liveExtended: Boolean = false): String {
    if (analysis == null) return "No battery data is loaded yet."
    val start = analysis.startMs
    val end = analysis.endMs
    if (start == null || end == null) {
        return analysis.note ?: "The period is unknown, so this number cannot be explained yet."
    }
    val startLevel = analysis.startLevel?.let { "$it%" } ?: "not recorded"
    val endLevel = analysis.endLevel?.let { "$it%" } ?: "not recorded"
    val drop = analysis.dropPct?.let { "$it%" } ?: "not recorded"
    val parts = ArrayList<String>()
    parts.add(
        "Counts battery level drops while not charging from ${ohDateTimeRange(start, end)}. " +
            "Start level $startLevel, end level $endLevel, total drops $drop. Charging gains are not counted."
    )
    if (liveExtended) {
        parts.add("The live battery level adds the change since the last data read; history records refresh automatically.")
    }
    if (analysis.dataStartsAtMs != null) {
        parts.add("History begins at ${ohDateTimeShort(analysis.dataStartsAtMs)}, so earlier time is not covered.")
    }
    if (analysis.kind == PeriodKind.UNPLUGGED && analysis.isCharging && analysis.endedAtPlugIn) {
        parts.add("The period ends when the charger connected.")
    }
    if (analysis.kind == PeriodKind.UNPLUGGED && analysis.isCharging && !analysis.endedAtPlugIn) {
        parts.add("The plug-in time was not found, so charging time may be included.")
    }
    if (analysis.kind == PeriodKind.FULL_CHARGE && analysis.fullChargeConfirmed == false) {
        parts.add("The cycle did not start at 100%, so this is not a confirmed full charge.")
    }
    if (analysis.estimatedEmptyAtMs != null && end != null && analysis.estimatedEmptyAtMs > end) {
        parts.add("Time left is estimated from the average drop rate while not charging in this period.")
    }
    return parts.joinToString(" ")
}

private fun ohStatesExplanation(analysis: PeriodAnalysis?): String {
    if (analysis == null) return "No battery data is loaded yet."
    val durations = "Time in each state: Screen on ${ohDurationOrDash(analysis.screenOnMs)}, " +
        "Awake with screen off ${ohDurationOrDash(analysis.awakeScreenOffMs)}, " +
        "Deep sleep ${ohDurationOrDash(analysis.deepSleepMs)}."
    val shares = ohShares(analysis)
    if (shares.isEmpty()) {
        return "There isn't enough continuous time in a single state to split the drop. $durations"
    }
    val shareText = shares.joinToString(", ") { share ->
        "${ohStateShareLabel(share.state)} ${share.pct}%"
    }
    return "Share of the estimated drop: $shareText. " +
        "Drain shares use only intervals spent entirely in one state while not charging, preferring charge mAh readings; " +
        "if there isn't enough continuous data, no share is claimed. $durations"
}

private fun ohAppsExplanation(
    context: android.content.Context,
    analysis: PeriodAnalysis?,
    fallbackAnalysis: PeriodAnalysis?,
): String {
    val base = "Per-app use is estimated from Android battery stats between saved snapshots. " +
        "Percentages are shares of estimated app use, not shares of battery level."
    if (analysis?.appsKnown == true) {
        val top = analysis.topApps.firstOrNull()
        val topText = top?.let { " Top app: ${appLabel(context, it.uid)} (${it.percent}%)." } ?: ""
        return "$base This period has a valid snapshot pair, so the Top apps card uses this period.$topText"
    }
    if (fallbackAnalysis?.appsKnown == true && fallbackAnalysis.topApps.isNotEmpty()) {
        val top = fallbackAnalysis.topApps.firstOrNull()
        val topText = top?.let { " Top app: ${appLabel(context, it.uid)} (${it.percent}%)." } ?: ""
        return "$base No valid app snapshot covers this period, so the Top apps card shows estimated use from the current battery cycle instead.$topText"
    }
    val note = analysis?.note?.let { " $it" } ?: ""
    return "$base No valid app snapshot covers this period, so app use is not shown.$note"
}

private fun ohSourceExplanation(snapshot: DeviceSnapshot, access: AccessOutcome): String {
    val mode = when (access.mode.label.lowercase(Locale.US)) {
        "direct" -> "direct read"
        else -> access.mode.label
    }
    val uidPart = access.readerUid?.let { " (reader uid $it)" } ?: ""
    return "Battery level and charging state update live while this screen is visible. " +
        "Battery history, summaries, and app data come from Android batterystats, read via " +
        "$mode$uidPart at ${ohDateTime(snapshot.readAtMs)}."
}

private fun ohTime(ms: Long): String =
    DateTimeFormatter.ofPattern("HH:mm", ohLocale)
        .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

private fun ohDateTimeShort(ms: Long): String =
    DateTimeFormatter.ofPattern("MMM d, HH:mm", ohLocale)
        .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

private fun ohDateTime(ms: Long): String =
    DateTimeFormatter.ofPattern("MMM d, HH:mm", ohLocale)
        .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

private fun ohRangeShort(startMs: Long, endMs: Long): String {
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(startMs).atZone(zone)
    val end = Instant.ofEpochMilli(endMs).atZone(zone)
    return if (start.toLocalDate() == end.toLocalDate()) {
        "${DateTimeFormatter.ofPattern("HH:mm", ohLocale).format(start)} → " +
            DateTimeFormatter.ofPattern("HH:mm", ohLocale).format(end)
    } else {
        "${DateTimeFormatter.ofPattern("MMM d HH:mm", ohLocale).format(start)} → " +
            DateTimeFormatter.ofPattern("MMM d HH:mm", ohLocale).format(end)
    }
}

private fun ohDateTimeRange(startMs: Long, endMs: Long): String {
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(startMs).atZone(zone)
    val end = Instant.ofEpochMilli(endMs).atZone(zone)
    val startText = DateTimeFormatter.ofPattern("MMM d, HH:mm", ohLocale).format(start)
    val endText = if (start.toLocalDate() == end.toLocalDate()) {
        DateTimeFormatter.ofPattern("HH:mm", ohLocale).format(end)
    } else {
        DateTimeFormatter.ofPattern("MMM d, HH:mm", ohLocale).format(end)
    }
    return "$startText to $endText"
}

private fun ohDuration(ms: Long): String {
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

private fun ohDurationOrDash(ms: Long?): String {
    if (ms == null || ms < 0L) return "—"
    if (ms < 60_000L) return "0m"
    return ohDuration(ms)
}

private fun ohNb(text: String): String = text.replace(" ", " ")
