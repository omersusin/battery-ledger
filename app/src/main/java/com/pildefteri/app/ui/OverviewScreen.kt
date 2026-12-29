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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.core.view.WindowCompat
import com.pildefteri.app.core.AccessCoordinator
import com.pildefteri.app.core.AccessMode
import com.pildefteri.app.core.AccessOutcome
import com.pildefteri.app.core.BatteryRepository
import com.pildefteri.app.core.BatteryWidgetProvider
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.LiveBatteryReader
import com.pildefteri.app.core.LiveBatteryStatus
import com.pildefteri.app.core.LoadResult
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
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

private const val TAB_OVERVIEW = "ozet"
private const val TAB_APPS = "uygulamalar"
private const val TAB_SLEEP = "uyku"
private const val TAB_BATTERY = "pil"

private val enLocale = Locale.US

private const val RESUME_RELOAD_MIN_INTERVAL_MS = 20_000L
private const val AUTO_RELOAD_MIN_GAP_MS = 60_000L
private const val POWER_RELOAD_DEBOUNCE_MS = 2_500L
private const val CHARGING_RELOAD_INTERVAL_MS = 60_000L

@Composable
fun PilDefteriApp(
    repository: BatteryRepository,
    coordinator: AccessCoordinator,
    forceMode: AccessMode?,
    forceSetup: Boolean = false,
    initialCachedSnapshot: DeviceSnapshot? = null,
) {
    val appContext = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    var loadTrigger by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf<LoadResult?>(null) }
    var cachedSnapshot by remember { mutableStateOf(initialCachedSnapshot) }
    var cacheChecked by remember { mutableStateOf(initialCachedSnapshot != null) }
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
        if (!cacheChecked) {
            cachedSnapshot = repository.loadCachedSnapshot()
            cacheChecked = true
        }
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

    // Visible-only receiver: no service, no polling loop, no wakelock. Live level and charging
    // state come from system broadcasts. Recorded data re-reads automatically on power events,
    // on any level change, or every minute while charging, with a 60 s minimum gap between
    // reads; returning to the app also refreshes it when the last read is older than 20 s.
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
                            val baseline = baselineLevelPct
                            val level = status.levelPct
                            val levelChanged = baseline != null && level != null && level != baseline
                            val chargingDue = status.charging &&
                                now - lastLoadStartedAt >= CHARGING_RELOAD_INTERVAL_MS
                            if (levelChanged || chargingDue) {
                                val target = maxOf(
                                    now + POWER_RELOAD_DEBOUNCE_MS,
                                    lastLoadStartedAt + AUTO_RELOAD_MIN_GAP_MS,
                                )
                                val current = autoReloadAt
                                autoReloadAt = if (current == null) target else maxOf(current, target)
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
    val loadFailed = result != null && (result?.access?.ok != true || result?.snapshot == null)
    val failedSavedNote = if (showingSaved && loadFailed && snapshot != null) {
        "Couldn't refresh · saved ${formatTimeOfDay(snapshot.readAtMs)}"
    } else null
    val refreshNote = when {
        snapshot == null -> null
        showingSaved && isLoading -> "Saved ${formatTimeOfDay(snapshot.readAtMs)} · updating"
        showingSaved && loadFailed -> failedSavedNote
        else -> null
    }
    val displayAccess = if (loadFailed) {
        cachedSnapshot?.let { AccessOutcome(mode = it.mode, readerUid = it.readerUid) }
    } else {
        result?.access ?: cachedSnapshot?.let { AccessOutcome(mode = it.mode, readerUid = it.readerUid) }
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

    val hasContent = snapshot != null && displayAccess != null
    val overviewReady = selectedTab == TAB_OVERVIEW && hasContent
    val appsReady = selectedTab == TAB_APPS && hasContent
    val sleepReady = selectedTab == TAB_SLEEP && hasContent
    val batteryReady = selectedTab == TAB_BATTERY && hasContent
    val showSetup = forceSetup || (result != null && result?.access?.ok != true && snapshot == null)
    val view = LocalView.current
    SideEffect {
        val activity = view.context.findActivity() ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(activity.window, view)
        val lightPaper = appsReady || sleepReady || batteryReady
        controller.isAppearanceLightStatusBars = lightPaper && !showSetup
        controller.isAppearanceLightNavigationBars = (overviewReady || lightPaper) && !showSetup
    }
    val stopApps: suspend (List<String>) -> StopAppResult = { packages ->
        var outcome = StopAppResult(true)
        for (pkg in packages) {
            val one = coordinator.stopApp(pkg)
            if (!one.ok) {
                outcome = one
                break
            }
        }
        outcome
    }

    if (showSetup) {
        SetupScreen(
            isRetrying = isLoading,
            onRetry = { loadTrigger++ },
        )
    } else if (overviewReady && snapshot != null && displayAccess != null) {
        CurrentHome(
            snapshot = snapshot,
            analysis = analysis,
            fallbackAnalysis = fallbackAnalysis,
            liveStatus = liveStatus,
            access = displayAccess,
            periodKind = PeriodKind.valueOf(periodKindName),
            customStartMs = customStartMs,
            customEndMs = customEndMs,
            staleNote = failedSavedNote,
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
    } else if (appsReady && snapshot != null) {
        CurrentApps(
            snapshot = snapshot,
            analysis = analysis,
            fallbackAnalysis = fallbackAnalysis,
            periodKind = PeriodKind.valueOf(periodKindName),
            customStartMs = customStartMs,
            customEndMs = customEndMs,
            refreshNote = refreshNote,
            onStopApp = stopApps,
            onPeriodSelected = { kind -> periodKindName = kind.name },
            onCustomSelected = { start, end ->
                customStartMs = start
                customEndMs = end
                periodKindName = PeriodKind.CUSTOM.name
            },
            onOpenHome = { selectedTab = TAB_OVERVIEW },
            onOpenSleep = { selectedTab = TAB_SLEEP },
            onOpenBattery = { selectedTab = TAB_BATTERY },
        )
    } else if (sleepReady && snapshot != null) {
        CurrentSleep(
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
            onOpenHome = { selectedTab = TAB_OVERVIEW },
            onOpenApps = { selectedTab = TAB_APPS },
            onOpenBattery = { selectedTab = TAB_BATTERY },
        )
    } else if (batteryReady && snapshot != null) {
        CurrentBattery(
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
            onOpenHome = { selectedTab = TAB_OVERVIEW },
            onOpenApps = { selectedTab = TAB_APPS },
            onOpenSleep = { selectedTab = TAB_SLEEP },
        )
    } else {
        val message = when {
            result != null && !result!!.access.ok && snapshot == null ->
                result!!.access.errorMessage ?: "Could not access battery data."
            result != null && result!!.snapshot == null && snapshot == null ->
                if (result!!.parseFailed) "Could not parse battery data." else "Could not read battery data."
            snapshot == null || displayAccess == null ->
                if (!isLoading && cacheChecked && result == null) "Could not read battery data."
                else "Reading battery history…"
            else -> "Reading battery history…"
        }
        CurrentLoadingScreen(message = message)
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
private fun CurrentLoadingScreen(message: String) {
    val context = LocalContext.current
    val live = remember {
        runCatching { LiveBatteryReader.readStatus(context.applicationContext) }.getOrNull()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(CzColors.StageTop, CzColors.StageMid, CzColors.StageBot)
                )
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
                .padding(horizontal = 24.dp)
                .padding(top = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LedgerBrandMark()
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = "Battery Ledger",
                    style = CzType.Period.copy(color = CzColors.Cream),
                )
            }
            Spacer(Modifier.height(28.dp))
            val level = live?.levelPct
            if (level != null) {
                Row(verticalAlignment = Alignment.Bottom) {
                    BasicText(
                        text = level.toString(),
                        style = CzType.HeroNumber.copy(color = CzColors.Cream),
                    )
                    BasicText(
                        text = "%",
                        style = CzType.HeroUnit.copy(color = CzColors.Cream),
                    )
                }
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = if (live.charging) "Charging" else "On battery",
                    style = CzType.HeroMeta.copy(color = CzColors.Cream),
                )
                Spacer(Modifier.height(20.dp))
            }
            BasicText(
                text = message,
                style = CzType.Support.copy(color = CzColors.StageSec),
            )
        }
    }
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

