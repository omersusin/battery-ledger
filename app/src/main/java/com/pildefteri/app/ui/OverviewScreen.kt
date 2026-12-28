package com.pildefteri.app.ui

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.view.ContextThemeWrapper
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.core.view.WindowCompat
import com.pildefteri.app.core.AccessCoordinator
import com.pildefteri.app.core.AccessMode
import com.pildefteri.app.core.AccessOutcome
import com.pildefteri.app.core.AppShare
import com.pildefteri.app.core.BatteryRepository
import com.pildefteri.app.core.BatteryWidgetProvider
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.LiveBatteryReader
import com.pildefteri.app.core.LiveBatteryStatus
import com.pildefteri.app.core.LoadResult
import com.pildefteri.app.core.NightReportAnalyzer
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PeriodKind
import com.pildefteri.app.core.PeriodSelection
import com.pildefteri.app.core.PowerState
import com.pildefteri.app.core.StopAppResult
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale
import kotlin.math.min
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

private const val TAB_OVERVIEW = "ozet"
private const val TAB_APPS = "uygulamalar"
private const val TAB_SLEEP = "uyku"
private const val TAB_BATTERY = "pil"

private val enLocale = Locale.US

private const val RESUME_RELOAD_MIN_INTERVAL_MS = 60_000L
private const val AUTO_RELOAD_MIN_GAP_MS = 45_000L
private const val POWER_RELOAD_DEBOUNCE_MS = 2_500L
private const val LEVEL_RELOAD_DELTA_PCT = 4
private const val LEVEL_RELOAD_MIN_INTERVAL_MS = 120_000L

@Composable
fun PilDefteriApp(
    repository: BatteryRepository,
    coordinator: AccessCoordinator,
    forceMode: AccessMode?,
) {
    val appContext = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    var loadTrigger by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf<LoadResult?>(null) }
    var cachedSnapshot by remember { mutableStateOf<DeviceSnapshot?>(null) }
    var cacheChecked by remember { mutableStateOf(false) }
    var firstResume by remember { mutableStateOf(true) }
    var selectedTab by rememberSaveable { mutableStateOf(TAB_OVERVIEW) }
    var liveStatus by remember { mutableStateOf<LiveBatteryStatus?>(null) }
    var lastLoadStartedAt by remember { mutableLongStateOf(0L) }
    var autoReloadAt by remember { mutableStateOf<Long?>(null) }
    var baselineLevelPct by remember { mutableStateOf<Int?>(null) }

    var periodKindName by rememberSaveable { mutableStateOf(PeriodKind.UNPLUGGED.name) }
    var customStartMs by rememberSaveable { mutableLongStateOf(0L) }
    var customEndMs by rememberSaveable { mutableLongStateOf(0L) }
    var analysis by remember { mutableStateOf<PeriodAnalysis?>(null) }
    var fallbackAnalysis by remember { mutableStateOf<PeriodAnalysis?>(null) }
    var cycleSnapshots by remember { mutableStateOf<List<com.pildefteri.app.core.StoredSnapshot>>(emptyList()) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (firstResume) {
            firstResume = false
        } else if (!isLoading) {
            val now = System.currentTimeMillis()
            if (now - lastLoadStartedAt >= RESUME_RELOAD_MIN_INTERVAL_MS) {
                autoReloadAt = null
                loadTrigger++
            }
        }
    }

    LaunchedEffect(Unit) {
        cachedSnapshot = repository.loadCachedSnapshot()
        cacheChecked = true
    }

    LaunchedEffect(loadTrigger, forceMode) {
        autoReloadAt = null
        isLoading = true
        lastLoadStartedAt = System.currentTimeMillis()
        val loaded = repository.load(forceMode)
        result = loaded
        isLoading = false
        if (loaded.snapshot != null) {
            baselineLevelPct = liveStatus?.levelPct ?: loaded.snapshot.battery.level
        }
    }

    // Visible-only receiver: no service, no polling, no wakelock. Live level and charging
    // state come from system broadcasts; history/app data is re-read only on power events,
    // on a 4% level change while discharging (at most once per 2 minutes) or on resume
    // after at least 60 seconds.
    LaunchedEffect(lifecycleOwner, appContext) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            liveStatus = LiveBatteryReader.readStatus(appContext)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val now = System.currentTimeMillis()
                    when (intent?.action) {
                        Intent.ACTION_BATTERY_CHANGED -> {
                            val status = LiveBatteryReader.readStatusFromIntent(intent, now) ?: return
                            liveStatus = status
                            if (!status.charging) {
                                val baseline = baselineLevelPct
                                val level = status.levelPct
                                if (baseline != null && level != null &&
                                    kotlin.math.abs(level - baseline) >= LEVEL_RELOAD_DELTA_PCT &&
                                    now - lastLoadStartedAt >= LEVEL_RELOAD_MIN_INTERVAL_MS
                                ) {
                                    val target = maxOf(
                                        now + POWER_RELOAD_DEBOUNCE_MS,
                                        lastLoadStartedAt + AUTO_RELOAD_MIN_GAP_MS,
                                    )
                                    val current = autoReloadAt
                                    autoReloadAt = if (current == null) target else maxOf(current, target)
                                }
                            }
                        }
                        Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED -> {
                            val status = LiveBatteryReader.readStatus(appContext)
                            if (status != null) liveStatus = status
                            val target = maxOf(
                                now + POWER_RELOAD_DEBOUNCE_MS,
                                lastLoadStartedAt + AUTO_RELOAD_MIN_GAP_MS,
                            )
                            val current = autoReloadAt
                            autoReloadAt = if (current == null) target else maxOf(current, target)
                        }
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                appContext.registerReceiver(receiver, filter)
            }
            try {
                awaitCancellation()
            } finally {
                runCatching { appContext.unregisterReceiver(receiver) }
            }
        }
    }

    LaunchedEffect(autoReloadAt, isLoading) {
        val target = autoReloadAt ?: return@LaunchedEffect
        if (isLoading) return@LaunchedEffect
        val wait = (target - System.currentTimeMillis()).coerceAtLeast(0L)
        if (wait > 0L) delay(wait)
        if (autoReloadAt == target && !isLoading) {
            autoReloadAt = null
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                loadTrigger++
            }
        }
    }

    val snapshot = result?.snapshot ?: cachedSnapshot
    val showingSaved = result?.snapshot == null && cachedSnapshot != null
    val refreshNote = if (showingSaved && isLoading && snapshot != null) {
        "Saved ${formatTimeOfDay(snapshot.readAtMs)} · updating"
    } else null
    val displayAccess = result?.access ?: cachedSnapshot?.let {
        AccessOutcome(mode = it.mode, readerUid = it.readerUid)
    }
    val selection = remember(periodKindName, customStartMs, customEndMs) {
        when (PeriodKind.valueOf(periodKindName)) {
            PeriodKind.CUSTOM -> PeriodSelection(
                kind = PeriodKind.CUSTOM,
                customStartMs = customStartMs.takeIf { it > 0L },
                customEndMs = customEndMs.takeIf { it > 0L },
            )
            else -> PeriodSelection(kind = PeriodKind.valueOf(periodKindName))
        }
    }

    LaunchedEffect(snapshot?.readAtMs, selection) {
        val snap = snapshot
        if (snap != null) {
            val primary = repository.analyze(snap, selection)
            analysis = primary
            fallbackAnalysis = if (selection.kind == PeriodKind.UNPLUGGED && !primary.appsKnown) {
                repository.analyze(snap, PeriodSelection(PeriodKind.FULL_CHARGE))
            } else null
        } else {
            analysis = null
            fallbackAnalysis = null
        }
    }

    LaunchedEffect(snapshot?.readAtMs, snapshot?.summary?.startClockMs) {
        val snap = snapshot
        cycleSnapshots = if (snap != null) {
            repository.snapshotsInCycle(snap.summary.startClockMs)
        } else emptyList()
    }

    LaunchedEffect(snapshot?.readAtMs, analysis?.endMs, analysis?.estimatedEmptyAtMs, analysis?.isCharging) {
        val snap = snapshot
        val a = analysis
        if (snap != null && a != null) {
            BatteryWidgetProvider.storeAnalysis(appContext, snap, a)
        }
    }

    val overviewReady = selectedTab == TAB_OVERVIEW &&
        snapshot != null && displayAccess != null &&
        (result == null || (result?.access?.ok == true && result?.snapshot != null))
    val view = LocalView.current
    SideEffect {
        val activity = view.context.findActivity() ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = overviewReady
    }

    if (overviewReady && snapshot != null && displayAccess != null) {
        CurrentHome(
            snapshot = snapshot,
            analysis = analysis,
            fallbackAnalysis = fallbackAnalysis,
            liveStatus = liveStatus,
            access = displayAccess,
            periodKind = PeriodKind.valueOf(periodKindName),
            customStartMs = customStartMs,
            customEndMs = customEndMs,
            refreshNote = refreshNote,
            onPeriodSelected = { kind -> periodKindName = kind.name },
            onCustomSelected = { start, end ->
                customStartMs = start
                customEndMs = end
                periodKindName = PeriodKind.CUSTOM.name
            },
            onOpenApps = { selectedTab = TAB_APPS },
            onOpenSleep = { selectedTab = TAB_SLEEP },
            onOpenBattery = { selectedTab = TAB_BATTERY },
        )
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PdColors.Background),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when {
                    result != null && !result!!.access.ok -> CenteredMessage(
                        title = "Battery Ledger",
                        message = result!!.access.errorMessage ?: "Could not access battery data.",
                    )

                    result != null && result!!.snapshot == null -> CenteredMessage(
                        title = "Battery Ledger",
                        message = if (result!!.parseFailed) {
                            "Could not parse battery data."
                        } else {
                            "Could not read battery data."
                        },
                    )

                    snapshot == null || displayAccess == null -> CenteredMessage(
                        title = "Battery Ledger",
                        message = if (!isLoading && cacheChecked && result == null) {
                            "Could not read battery data."
                        } else {
                            "Reading data..."
                        },
                    )

                    selectedTab == TAB_APPS -> AppsTab(
                        snapshot = snapshot,
                        analysis = analysis,
                        fallbackAnalysis = fallbackAnalysis,
                        periodKind = PeriodKind.valueOf(periodKindName),
                        customStartMs = customStartMs,
                        customEndMs = customEndMs,
                        refreshNote = refreshNote,
                        onStopApp = { packages ->
                            var outcome = StopAppResult(true)
                            for (pkg in packages) {
                                val one = coordinator.stopApp(pkg)
                                if (!one.ok) {
                                    outcome = one
                                    break
                                }
                            }
                            outcome
                        },
                        onPeriodSelected = { kind -> periodKindName = kind.name },
                        onCustomSelected = { start, end ->
                            customStartMs = start
                            customEndMs = end
                            periodKindName = PeriodKind.CUSTOM.name
                        },
                    )

                    selectedTab == TAB_SLEEP -> SleepTab(
                        snapshot = snapshot,
                        analysis = analysis,
                        periodKind = PeriodKind.valueOf(periodKindName),
                        customStartMs = customStartMs,
                        customEndMs = customEndMs,
                        refreshNote = refreshNote,
                        onPeriodSelected = { kind -> periodKindName = kind.name },
                        onCustomSelected = { start, end ->
                            customStartMs = start
                            customEndMs = end
                            periodKindName = PeriodKind.CUSTOM.name
                        },
                    )

                    selectedTab == TAB_BATTERY -> BatteryTab(
                        snapshot = snapshot,
                        analysis = analysis,
                        cycleSnapshots = cycleSnapshots,
                        periodKind = PeriodKind.valueOf(periodKindName),
                        customStartMs = customStartMs,
                        customEndMs = customEndMs,
                        refreshNote = refreshNote,
                        onPeriodSelected = { kind -> periodKindName = kind.name },
                        onCustomSelected = { start, end ->
                            customStartMs = start
                            customEndMs = end
                            periodKindName = PeriodKind.CUSTOM.name
                        },
                    )

                    else -> OverviewHome(
                        snapshot = snapshot,
                        analysis = analysis,
                        fallbackAnalysis = fallbackAnalysis,
                        liveStatus = liveStatus,
                        access = displayAccess,
                        periodKind = PeriodKind.valueOf(periodKindName),
                        customStartMs = customStartMs,
                        customEndMs = customEndMs,
                        refreshNote = refreshNote,
                        onPeriodSelected = { kind ->
                            periodKindName = kind.name
                        },
                        onCustomSelected = { start, end ->
                            customStartMs = start
                            customEndMs = end
                            periodKindName = PeriodKind.CUSTOM.name
                        },
                        onOpenApps = { selectedTab = TAB_APPS },
                    )
                }
            }
            LedgerDock(
                selectedTab = selectedTab,
                onSelect = { selectedTab = it },
            )
        }
    }
}

private fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

@Composable
private fun OverviewTab(
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis?,
    access: AccessOutcome,
    periodKind: PeriodKind,
    customStartMs: Long,
    customEndMs: Long,
    refreshNote: String?,
    onPeriodSelected: (PeriodKind) -> Unit,
    onCustomSelected: (Long, Long) -> Unit,
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            )
            .verticalScroll(scrollState)
            .padding(horizontal = PdDimens.screenHorizontal)
            .padding(top = PdDimens.screenTop, bottom = 28.dp),
    ) {
        PeriodButtons(
            selected = periodKind,
            onSelect = { kind ->
                if (kind == PeriodKind.CUSTOM) {
                    openCustomPeriodPicker(context, customStartMs, customEndMs, onCustomSelected)
                } else {
                    onPeriodSelected(kind)
                }
            },
        )
        if (refreshNote != null) {
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = refreshNote,
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        }

        Spacer(Modifier.height(PdDimens.sectionGap))
        BasicText(
            text = headlineText(analysis),
            style = PdType.OverviewHeadline.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(PdDimens.smallGap))
        BasicText(
            text = secondaryText(analysis),
            style = PdType.Secondary.copy(color = PdColors.Secondary),
        )
        val remainingText = estimatedRemainingText(analysis)
        if (remainingText != null) {
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = remainingText,
                style = PdType.Secondary.copy(color = PdColors.Secondary),
            )
        }
        var whyExpanded by rememberSaveable { mutableStateOf(false) }
        Spacer(Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clickable(role = Role.Button) { whyExpanded = !whyExpanded },
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicText(
                text = if (whyExpanded) "Why this number? Hide" else "Why this number?",
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        }
        if (whyExpanded) {
            BasicText(
                text = whyExplanation(analysis),
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        }

        val nightReport = remember(snapshot.readAtMs, periodKind) {
            if (periodKind == PeriodKind.UNPLUGGED) {
                NightReportAnalyzer.analyze(snapshot, snapshot.readAtMs)
            } else null
        }
        val boxText = nightReport?.text ?: screenOffSentence(context, analysis)
        if (boxText != null) {
            Spacer(Modifier.height(18.dp))
            TintedBox(text = boxText)
            Spacer(Modifier.height(PdDimens.sectionGap))
        } else {
            Spacer(Modifier.height(18.dp))
        }
        OverviewBatteryGraph(
            snapshot = snapshot,
            analysis = analysis,
        )

        Spacer(Modifier.height(18.dp))
        StateColumns(analysis)

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Top consumers (estimated)",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Percentages are shares of estimated app use.",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
        Spacer(Modifier.height(6.dp))
        TopApps(
            analysis = analysis,
            accessMode = access.mode,
        )
    }
}

@Composable
internal fun PeriodButtons(
    selected: PeriodKind,
    onSelect: (PeriodKind) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PdPeriodButton(
            label = "Since unplugged",
            selected = selected == PeriodKind.UNPLUGGED,
            onClick = { onSelect(PeriodKind.UNPLUGGED) },
            modifier = Modifier.weight(1f),
        )
        PdPeriodButton(
            label = "Full charge",
            selected = selected == PeriodKind.FULL_CHARGE,
            onClick = { onSelect(PeriodKind.FULL_CHARGE) },
            modifier = Modifier.weight(1f),
        )
        PdPeriodButton(
            label = "Custom",
            selected = selected == PeriodKind.CUSTOM,
            onClick = { onSelect(PeriodKind.CUSTOM) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PdPeriodButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg = if (selected || pressed) PdColors.ActiveTab else PdColors.Surface
    val fg = if (selected || pressed) PdColors.Ink else PdColors.Secondary
    Box(
        modifier = modifier
            .heightIn(min = PdDimens.buttonHeight)
            .clip(RoundedCornerShape(PdDimens.periodButtonRadius))
            .background(bg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.selected = selected }
            .padding(horizontal = 6.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = PdType.Period.copy(color = fg, textAlign = TextAlign.Center),
        )
    }
}

@Composable
private fun TintedBox(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PdDimens.tintedBoxRadius))
            .background(PdColors.TintedBox)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        BasicText(
            text = text,
            style = PdType.TintedBox.copy(color = PdColors.Text),
        )
    }
}

@Composable
private fun BatteryGraph(analysis: PeriodAnalysis?) {
    val start = analysis?.startMs
    val end = analysis?.endMs
    val series = analysis?.levelSeries.orEmpty()
    val segments = analysis?.stateSegments.orEmpty()
    val startLevel = analysis?.startLevel
    val endLevel = analysis?.endLevel
    val description = if (start != null && end != null && series.size >= 2) {
        "Battery level graph. Start ${startLevel?.let { "$it%" } ?: "unknown"}, end ${endLevel?.let { "$it%" } ?: "unknown"}."
    } else {
        "No data for the battery level graph."
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(PdDimens.graphHeight),
        ) {
            val leftLabelWidth = 46.dp
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = description },
            ) {
                val left = leftLabelWidth.toPx()
                val right = 2.dp.toPx()
                val top = 8.dp.toPx()
                val bottom = 8.dp.toPx()
                val graphWidth = (size.width - left - right).coerceAtLeast(1f)
                val graphHeight = (size.height - top - bottom).coerceAtLeast(1f)
                if (start != null && end != null && end > start && series.size >= 2) {
                    val span = (end - start).toFloat()
                    val path = Path()
                    series.forEachIndexed { index, point ->
                        val fx = ((point.timeMs - start).toFloat() / span).coerceIn(0f, 1f)
                        val fy = ((100 - point.level).toFloat() / 100f).coerceIn(0f, 1f)
                        val x = left + fx * graphWidth
                        val y = top + fy * graphHeight
                        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = PdColors.Text,
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                    val last = series.last()
                    val lx = left + ((last.timeMs - start).toFloat() / span).coerceIn(0f, 1f) * graphWidth
                    val ly = top + ((100 - last.level).toFloat() / 100f).coerceIn(0f, 1f) * graphHeight
                    drawCircle(color = PdColors.Text, radius = 3.dp.toPx(), center = Offset(lx, ly))
                }
            }
            if (analysis != null && (start == null || end == null || series.size < 2)) {
                BasicText(
                    text = "No battery level data for this period.",
                    style = PdType.AxisLabel.copy(
                        color = PdColors.Secondary,
                        textAlign = TextAlign.Center,
                    ),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(start = 46.dp, end = 2.dp),
                )
            }
            BasicText(
                text = "100%",
                style = PdType.AxisLabel.copy(color = PdColors.Secondary),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 2.dp),
            )
            BasicText(
                text = "0%",
                style = PdType.AxisLabel.copy(color = PdColors.Secondary),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 2.dp),
            )
        }
        StateStrip(
            segments = segments,
            startMs = start,
            endMs = end,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 46.dp, end = 2.dp)
                .height(PdDimens.stateStripHeight),
        )
        Spacer(Modifier.height(6.dp))
        if (start != null && end != null) {
            val span = end - start
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 46.dp, end = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    text = formatAxisTime(start, span),
                    style = PdType.AxisLabel.copy(color = PdColors.Secondary),
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    text = formatAxisTime(end, span),
                    style = PdType.AxisLabel.copy(color = PdColors.Secondary, textAlign = TextAlign.End),
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            BasicText(
                text = "No time data",
                style = PdType.AxisLabel.copy(color = PdColors.Secondary),
                modifier = Modifier.padding(start = 46.dp),
            )
        }
    }
}

@Composable
private fun StateStrip(
    segments: List<com.pildefteri.app.core.StateSegment>,
    startMs: Long?,
    endMs: Long?,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier.clip(RoundedCornerShape(2.dp)),
    ) {
        if (startMs == null || endMs == null || endMs <= startMs || segments.isEmpty()) return@Canvas
        val span = (endMs - startMs).toFloat()
        for (seg in segments) {
            val a = ((seg.startMs - startMs).toFloat() / span).coerceIn(0f, 1f)
            val b = ((seg.endMs - startMs).toFloat() / span).coerceIn(0f, 1f)
            val x = a * size.width
            val w = ((b - a) * size.width).coerceAtLeast(0f)
            if (w > 0f) {
                drawRect(
                    color = stateColor(seg.state),
                    topLeft = Offset(x, 0f),
                    size = androidx.compose.ui.geometry.Size(w, size.height),
                )
            }
        }
    }
}

private fun stateColor(state: PowerState): androidx.compose.ui.graphics.Color = when (state) {
    PowerState.SCREEN_ON -> PdColors.ScreenOn
    PowerState.AWAKE_SCREEN_OFF -> PdColors.AwakeOff
    PowerState.DEEP_SLEEP -> PdColors.DeepSleep
}

@Composable
private fun StateColumns(analysis: PeriodAnalysis?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StateColumn(
            title = "Screen on",
            color = PdColors.ScreenOn,
            durationMs = analysis?.screenOnMs,
            batteryPct = analysis?.screenOnBatteryPct,
            modifier = Modifier.weight(1f),
        )
        StateColumn(
            title = "Awake, off",
            color = PdColors.AwakeOff,
            durationMs = analysis?.awakeScreenOffMs,
            batteryPct = analysis?.awakeScreenOffBatteryPct,
            modifier = Modifier.weight(1f),
        )
        StateColumn(
            title = "Deep sleep",
            color = PdColors.DeepSleep,
            durationMs = analysis?.deepSleepMs,
            batteryPct = analysis?.deepSleepBatteryPct,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StateColumn(
    title: String,
    color: androidx.compose.ui.graphics.Color,
    durationMs: Long?,
    batteryPct: Int?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(PdDimens.stateSquare)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
            Spacer(Modifier.width(6.dp))
            BasicText(
                text = title,
                style = PdType.ColumnTitle.copy(color = PdColors.Text),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = formatDuration(durationMs),
            style = PdType.Duration.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(3.dp))
        BasicText(
            text = "Share of battery drop: ${batteryPct?.let { "$it%" } ?: "Unknown"}",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
    }
}

@Composable
private fun TopApps(
    analysis: PeriodAnalysis?,
    accessMode: AccessMode,
) {
    val context = LocalContext.current
    if (analysis == null) {
        BasicText(
            text = "Unknown",
            style = PdType.AppName.copy(color = PdColors.Secondary),
        )
        return
    }
    if (!analysis.appsKnown) {
        BasicText(
            text = if (analysis.note != null) analysis.note else "Estimated app usage is unknown for this period.",
            style = PdType.AppName.copy(color = PdColors.Secondary),
        )
        return
    }
    if (analysis.topApps.isEmpty()) {
        BasicText(
            text = "No estimated app usage in this period.",
            style = PdType.AppName.copy(color = PdColors.Secondary),
        )
        return
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        for (app in analysis.topApps) {
            AppShareRow(context = context, app = app)
        }
    }
}

@Composable
private fun AppShareRow(
    context: Context,
    app: AppShare,
) {
    val label = remember(app.uid) { appLabel(context, app.uid) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = PdType.AppName.copy(color = PdColors.Text),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        BasicText(
            text = "${app.percent}%",
            style = PdType.AppPercent.copy(color = PdColors.Text, textAlign = TextAlign.End),
        )
    }
}

@Composable
private fun PdBottomBar(
    selectedTab: String,
    onSelect: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PdColors.Surface)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(PdDimens.tabHeight),
        ) {
            PdTabButton(
                label = "Overview",
                selected = selectedTab == TAB_OVERVIEW,
                onClick = { onSelect(TAB_OVERVIEW) },
                modifier = Modifier.weight(1f),
            )
            PdTabButton(
                label = "Apps",
                selected = selectedTab == TAB_APPS,
                onClick = { onSelect(TAB_APPS) },
                modifier = Modifier.weight(1f),
            )
            PdTabButton(
                label = "Sleep",
                selected = selectedTab == TAB_SLEEP,
                onClick = { onSelect(TAB_SLEEP) },
                modifier = Modifier.weight(1f),
            )
            PdTabButton(
                label = "Battery",
                selected = selectedTab == TAB_BATTERY,
                onClick = { onSelect(TAB_BATTERY) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PdTabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg = if (selected || pressed) PdColors.ActiveTab else PdColors.Surface
    val fg = if (selected) PdColors.Text else PdColors.Secondary
    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(bg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = PdType.Tab.copy(color = fg, textAlign = TextAlign.Center),
        )
    }
}

@Composable
private fun CenteredMessage(
    title: String,
    message: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 24.dp, vertical = 32.dp),
    ) {
        BasicText(
            text = title,
            style = PdType.EmptyTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(12.dp))
        BasicText(
            text = message,
            style = PdType.Secondary.copy(color = PdColors.Secondary),
        )
    }
}

@Composable
private fun PlaceholderTab(
    title: String,
    message: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = PdDimens.screenHorizontal, vertical = PdDimens.screenTop),
    ) {
        BasicText(
            text = title,
            style = PdType.EmptyTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(12.dp))
        BasicText(
            text = message,
            style = PdType.Secondary.copy(color = PdColors.Secondary),
        )
    }
}

private fun whyExplanation(analysis: PeriodAnalysis?): String {
    if (analysis == null) return "No battery data is loaded yet."
    val start = analysis.startMs
    val end = analysis.endMs
    if (start == null || end == null) {
        return analysis.note ?: "The period is unknown, so this number cannot be explained yet."
    }
    val startLevel = analysis.startLevel?.let { "$it%" } ?: "Unknown"
    val endLevel = analysis.endLevel?.let { "$it%" } ?: "Unknown"
    val drop = analysis.dropPct?.let { "$it%" } ?: "Unknown"
    val statePart = if (analysis.screenOnMs != null && analysis.awakeScreenOffMs != null && analysis.deepSleepMs != null) {
        "Time is split into screen on, awake with screen off, and deep sleep. State shares split the battery drop by time in each state."
    } else {
        "State times are unknown for this period."
    }
    return "The headline counts battery level drops while not charging from ${formatDateTimeRange(start, end)}. Start level $startLevel, end level $endLevel, total drops $drop. Charging gains are not counted. $statePart App percentages are shares of estimated app use, not shares of battery level."
}

internal fun headlineText(analysis: PeriodAnalysis?): String {
    if (analysis == null) return "Loading battery data."
    if (analysis.note != null && analysis.startMs == null) return "No data for this period."
    val dataStart = analysis.dataStartsAtMs
    if (dataStart != null) {
        return "Showing data from ${formatDateTimeShort(dataStart)}."
    }
    val drop = analysis.dropPct
    if (drop == null) {
        return when {
            analysis.startLevel == null && analysis.endLevel == null ->
                "Battery level is unknown."
            analysis.startLevel == null ->
                "Start level is unknown."
            analysis.endLevel == null ->
                "End level is unknown."
            else -> "Battery level is unknown."
        }
    }
    return when {
        drop > 0 -> {
            val tail = when (analysis.majorityDrainState) {
                PowerState.SCREEN_ON -> ", mostly with the screen on."
                PowerState.AWAKE_SCREEN_OFF -> ", mostly awake with the screen off."
                PowerState.DEEP_SLEEP -> ", mostly in deep sleep."
                null -> "."
            }
            "${drop}% used$tail"
        }
        drop == 0 -> "Battery level did not change."
        else -> "Battery level rose by ${-drop}%."
    }
}

private fun estimatedRemainingText(analysis: PeriodAnalysis?): String? {
    val end = analysis?.endMs ?: return null
    val estimate = analysis.estimatedEmptyAtMs ?: return null
    if (estimate <= end) return null
    return "Estimated remaining: ${formatDuration(estimate - end)} (estimated)."
}

internal fun secondaryText(analysis: PeriodAnalysis?): String {
    if (analysis == null) return "Loading data."
    if (analysis.startMs == null) {
        return analysis.note ?: "The start time is unknown for this period."
    }
    val end = analysis.endMs ?: return "The end time is unknown."
    val levelPart = analysis.endLevel?.let { ", $it% left." } ?: "."
    return when (analysis.kind) {
        PeriodKind.UNPLUGGED -> {
            val elapsed = (end - analysis.startMs).coerceAtLeast(0L)
            val startClock = formatTimeOfDay(analysis.startMs)
            if (analysis.isCharging) {
                val levelAtPlugIn = analysis.endLevel?.let { ", $it% left at plug-in." } ?: "."
                if (analysis.endedAtPlugIn) {
                    "Charging now. This period ended at plug-in: ${formatElapsed(elapsed)} unplugged from $startClock$levelAtPlugIn"
                } else {
                    "Charging now. Plug-in time is unknown, so charging time may be included$levelAtPlugIn"
                }
            } else {
                "Unplugged ${formatElapsed(elapsed)} ago at $startClock$levelPart"
            }
        }
        PeriodKind.FULL_CHARGE -> {
            val start = formatDateTimeShort(analysis.startMs)
            val startLevel = analysis.startLevel?.let { "$it%" } ?: "Unknown"
            val endLevel = analysis.endLevel?.let { "$it% left" } ?: "current level Unknown"
            val base = "Started $start at $startLevel; $endLevel."
            if (analysis.fullChargeConfirmed == true) {
                base
            } else {
                "$base A full charge could not be confirmed at this start."
            }
        }
        PeriodKind.CUSTOM -> {
            val displayStart = analysis.requestedStartMs ?: analysis.startMs
            val range = "${formatDateTimeRange(displayStart, end)}$levelPart"
            "Selected period: $range"
        }
    }
}

private fun screenOffSentence(context: Context, analysis: PeriodAnalysis?): String? {
    if (analysis == null) return null
    val awakeOff = analysis.awakeScreenOffMs
    val deepSleep = analysis.deepSleepMs
    val screenOffMs = if (awakeOff != null && deepSleep != null) awakeOff + deepSleep else null
    if (screenOffMs == null || screenOffMs < 15L * 60_000L) return null
    if (!analysis.screenOffAppsKnown) return null
    val top = analysis.screenOffTopApp ?: return null
    val label = appLabel(context, top.uid)
    return "While the screen was off, $label used the most battery: about ${top.percent}% of estimated screen-off app use."
}

internal fun appLabel(context: Context, uid: Int): String {
    if (uid < 10000) return "Android system"
    val pm = context.packageManager
    val packages = try {
        pm.getPackagesForUid(uid)
    } catch (_: Throwable) {
        null
    }
    if (packages.isNullOrEmpty()) return "Unknown app"
    val labels = packages.mapNotNull { pkg ->
        runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString().trim()
        }.getOrNull()
    }.filter { it.isNotEmpty() }.distinct()
    if (labels.isEmpty()) return "Unknown app"
    if (labels.size == 1) return labels.first()
    return labels.minByOrNull { it.length } ?: labels.first()
}

private fun formatElapsed(ms: Long): String {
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

private fun formatDuration(ms: Long?): String {
    if (ms == null) return "Unknown"
    if (ms < 0L) return "Unknown"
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

private fun formatAxisTime(timeMs: Long, spanMs: Long): String {
    val zdt = Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault())
    val fmt = if (spanMs > 20L * 3600L * 1000L) {
        DateTimeFormatter.ofPattern("MMM d HH:mm", enLocale)
    } else {
        DateTimeFormatter.ofPattern("HH:mm", enLocale)
    }
    return fmt.format(zdt)
}

private fun formatTimeOfDay(timeMs: Long): String {
    val zdt = Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofPattern("HH:mm", enLocale).format(zdt)
}

private fun formatDateTimeShort(timeMs: Long): String {
    val zdt = Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofPattern("MMM d, HH:mm", enLocale).format(zdt)
}

private fun formatDateTimeRange(startMs: Long, endMs: Long): String {
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(startMs).atZone(zone)
    val end = Instant.ofEpochMilli(endMs).atZone(zone)
    val dayFmt = DateTimeFormatter.ofPattern("MMM d", enLocale)
    val timeFmt = DateTimeFormatter.ofPattern("HH:mm", enLocale)
    val sameDay = start.toLocalDate() == end.toLocalDate()
    return if (sameDay) {
        "${start.format(dayFmt)}, ${start.format(timeFmt)} - ${end.format(timeFmt)}"
    } else {
        "${start.format(dayFmt)}, ${start.format(timeFmt)} - ${end.format(dayFmt)}, ${end.format(timeFmt)}"
    }
}

private fun englishDialogContext(base: Context): Context {
    val wrapped = ContextThemeWrapper(base, android.R.style.Theme_Material_Dialog_Alert)
    val config = Configuration(base.resources.configuration)
    config.setLocale(Locale.US)
    wrapped.applyOverrideConfiguration(config)
    return wrapped
}

internal fun openCustomPeriodPicker(
    context: Context,
    customStartMs: Long,
    customEndMs: Long,
    onCustomSelected: (Long, Long) -> Unit,
) {
    val now = System.currentTimeMillis()
    val initialStart = customStartMs.takeIf { it > 0L }?.coerceAtMost(now - 60_000L)
        ?: (now - 24L * 60L * 60L * 1000L)
    val initialEnd = customEndMs.takeIf { it > 0L }?.coerceAtMost(now) ?: now
    showDateTimePicker(context, initialStart, "Start time") { pickedStartRaw ->
        val pickedStart = pickedStartRaw.coerceAtMost(now - 60_000L)
        val endDefault = maxOf(initialEnd, pickedStart + 3_600_000L).coerceAtMost(now)
        showDateTimePicker(context, endDefault, "End time") { pickedEndRaw ->
            val pickedEnd = pickedEndRaw.coerceAtMost(now)
            if (pickedEnd <= pickedStart) {
                Toast.makeText(
                    context,
                    "End time must be after the start time.",
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                onCustomSelected(pickedStart, pickedEnd)
            }
        }
    }
}

private fun showDateTimePicker(
    context: Context,
    initialMs: Long,
    title: String,
    onPicked: (Long) -> Unit,
) {
    val dialogContext = englishDialogContext(context)
    val calendar = Calendar.getInstance().apply { timeInMillis = initialMs }
    val dateDialog = DatePickerDialog(
        dialogContext,
        { _, year, month, day ->
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, calendar.get(Calendar.HOUR_OF_DAY))
                set(Calendar.MINUTE, calendar.get(Calendar.MINUTE))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val timeDialog = TimePickerDialog(
                dialogContext,
                { _, hour, minute ->
                    cal.set(Calendar.HOUR_OF_DAY, hour)
                    cal.set(Calendar.MINUTE, minute)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    onPicked(cal.timeInMillis)
                },
                calendar.get(Calendar.HOUR_OF_DAY),
                calendar.get(Calendar.MINUTE),
                true,
            )
            timeDialog.setTitle(title)
            timeDialog.show()
        },
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH),
        calendar.get(Calendar.DAY_OF_MONTH),
    )
    dateDialog.setTitle(title)
    dateDialog.datePicker.maxDate = System.currentTimeMillis()
    dateDialog.show()
}

@Suppress("unused")
private fun minOf(a: Long, b: Long): Long = min(a, b)
