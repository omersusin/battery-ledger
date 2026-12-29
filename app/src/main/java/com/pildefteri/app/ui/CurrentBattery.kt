package com.pildefteri.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pildefteri.app.core.AppUpdateInfo
import com.pildefteri.app.core.BatteryHealthAnalyzer
import com.pildefteri.app.core.BatteryHealthSummary
import com.pildefteri.app.core.ChargeAlertSettings
import com.pildefteri.app.core.ChargeAlertStore
import com.pildefteri.app.core.ChargingSpeedAnalyzer
import com.pildefteri.app.core.ChargingSpeedSummary
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.HeatAnalyzer
import com.pildefteri.app.core.HeatSummary
import com.pildefteri.app.core.LiveBattery
import com.pildefteri.app.core.LiveBatteryAnalyzer
import com.pildefteri.app.core.LiveBatteryReader
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PeriodAnalyzer
import com.pildefteri.app.core.PeriodKind
import com.pildefteri.app.core.PeriodSelection
import com.pildefteri.app.core.RootModule
import com.pildefteri.app.core.ScreenOnRecord
import com.pildefteri.app.core.ScreenOnRecordAnalyzer
import com.pildefteri.app.core.StoredSnapshot
import com.pildefteri.app.core.TimeLeftAnalyzer
import com.pildefteri.app.core.UnusualUseAnalyzer
import com.pildefteri.app.core.UnusualUseSummary
import com.pildefteri.app.core.UpdateImpactAnalyzer
import com.pildefteri.app.core.UpdateImpactRow
import com.pildefteri.app.core.UpdateImpactSummary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive

private val BatteryBody = TextStyle(
    fontFamily = CzText, fontWeight = FontWeight.Normal,
    fontSize = 14.sp, lineHeight = 20.sp,
)
private val BatteryLabel = TextStyle(
    fontFamily = CzText, fontWeight = FontWeight.Medium,
    fontSize = 12.sp, lineHeight = 16.sp,
)
private val BatteryRowLabel = TextStyle(
    fontFamily = CzText, fontWeight = FontWeight.Medium,
    fontSize = 14.sp, lineHeight = 20.sp,
)
private val BatteryRowValue = TextStyle(
    fontFamily = CzText, fontWeight = FontWeight.SemiBold,
    fontSize = 14.sp, lineHeight = 20.sp,
)
private val BatteryTileValue = TextStyle(
    fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
    fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp,
)

private enum class BatterySheet { HEALTH, TEMP, CHARGING, COMPARE, ALERTS, EXPORT }

private data class BatteryDerived(
    val chargingSpeed: ChargingSpeedSummary,
    val previousAnalysis: PeriodAnalysis?,
    val unusualUse: UnusualUseSummary,
    val record: com.pildefteri.app.core.ScreenOnRecord?,
    val historyStart: Long?,
    val updateImpact: UpdateImpactSummary,
)

@Composable
private fun rememberLiveBattery(snapshot: DeviceSnapshot): LiveBattery {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var liveBattery by remember(snapshot.readAtMs) {
        mutableStateOf(LiveBatteryAnalyzer.analyze(snapshot))
    }
    LaunchedEffect(lifecycleOwner, context, snapshot.readAtMs) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                liveBattery = LiveBatteryReader.read(context, snapshot, null)
                delay(1_000L)
            }
        }
    }
    return liveBattery
}

@Composable
private fun BatteryLoadingSheet(title: String, onDismiss: () -> Unit) {
    BatterySheetShell(title = title, onDismiss = onDismiss) {
        BasicText(
            text = "Loading…",
            style = BatteryBody.copy(color = CzColors.Secondary),
        )
    }
}

@Composable
internal fun CurrentBattery(
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis?,
    cycleSnapshots: List<StoredSnapshot>,
    periodKind: PeriodKind,
    customStartMs: Long,
    customEndMs: Long,
    refreshNote: String?,
    onPeriodSelected: (PeriodKind) -> Unit,
    onCustomSelected: (Long, Long) -> Unit,
    onOpenHome: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenSleep: () -> Unit,
) {
    val context = LocalContext.current
    val scroll = rememberScrollState()
    var periodVisible by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<BatterySheet?>(null) }

    val health = remember(snapshot.readAtMs, snapshot.summary.capacityMah, snapshot.battery, snapshot.history.healthStatus) {
        BatteryHealthAnalyzer.analyze(snapshot)
    }
    val heat = remember(snapshot.readAtMs, analysis?.startMs, analysis?.endMs, snapshot.thermal, snapshot.history.temperaturePoints.size) {
        HeatAnalyzer.analyze(snapshot, analysis?.startMs, analysis?.endMs)
    }
    val timeLeft = remember(snapshot.readAtMs, analysis?.startMs, analysis?.endMs, analysis?.isCharging, analysis?.estimatedEmptyAtMs) {
        TimeLeftAnalyzer.analyze(snapshot, analysis)
    }
    var chargeAlerts by remember { mutableStateOf(ChargeAlertStore.load(context)) }
    val saveAlerts: (ChargeAlertSettings) -> Unit = { settings ->
        chargeAlerts = settings
        ChargeAlertStore.save(context, settings)
    }
    val powerManager = remember(context) { context.getSystemService(PowerManager::class.java) }
    var backgroundAllowed by remember {
        mutableStateOf(powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        backgroundAllowed = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
    LaunchedEffect(periodKind, customStartMs, customEndMs) {
        sheet = null
    }
    val derived by produceState<BatteryDerived?>(
        initialValue = null,
        snapshot.readAtMs,
        analysis?.startMs,
        analysis?.endMs,
        analysis?.kind,
        cycleSnapshots.size,
    ) {
        val appContext = context.applicationContext
        value = withContext(Dispatchers.IO) {
            val start = analysis?.startMs
            val end = analysis?.endMs
            val previous = if (start != null && end != null && end > start) {
                val length = end - start
                val prevStart = start - length
                val firstHistory = listOfNotNull(
                    snapshot.history.statePoints.firstOrNull()?.timeMs,
                    snapshot.history.levelPoints.firstOrNull()?.timeMs,
                ).minOrNull()
                if (firstHistory != null && prevStart >= firstHistory - 3_000L) {
                    PeriodAnalyzer.analyze(
                        snapshot = snapshot,
                        selection = PeriodSelection(PeriodKind.CUSTOM, prevStart, start),
                        latestUnplug = null,
                        customStartSnapshot = null,
                        customEndSnapshot = null,
                        nowMs = snapshot.readAtMs,
                    )
                } else null
            } else null
            val updates = if (start != null && end != null && end > start) {
                loadUpdatedApps(appContext, start, end)
            } else emptyList()
            BatteryDerived(
                chargingSpeed = ChargingSpeedAnalyzer.analyze(snapshot),
                previousAnalysis = previous,
                unusualUse = UnusualUseAnalyzer.analyze(analysis),
                record = ScreenOnRecordAnalyzer.findHighest(snapshot),
                historyStart = listOfNotNull(
                    snapshot.history.statePoints.firstOrNull()?.timeMs,
                    snapshot.history.levelPoints.firstOrNull()?.timeMs,
                ).minOrNull(),
                updateImpact = UpdateImpactAnalyzer.analyze(
                    cycleStartMs = snapshot.summary.startClockMs,
                    snapshots = cycleSnapshots,
                    current = snapshot,
                    startMs = start,
                    endMs = end,
                    updates = updates,
                    maxRows = 5,
                ),
            )
        }
    }
    val updateImpact = derived?.updateImpact ?: UpdateImpactSummary(emptyList(), null)
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var shareStatus by remember { mutableStateOf<String?>(null) }
    var pendingExport by remember { mutableStateOf("") }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(pendingExport.toByteArray(Charsets.UTF_8))
                } ?: error("no output stream")
            }.isSuccess
            exportStatus = if (ok) "CSV exported." else "Could not export CSV."
        }
    }
    val jsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(pendingExport.toByteArray(Charsets.UTF_8))
                } ?: error("no output stream")
            }.isSuccess
            exportStatus = if (ok) "JSON exported." else "Could not export JSON."
        }
    }
    fun startExportCsv() {
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US)
            .format(Instant.now().atZone(ZoneId.systemDefault()))
        pendingExport = BatteryExport.csv(context, snapshot, analysis, health, heat, updateImpact)
        exportStatus = null
        csvLauncher.launch("battery-ledger-$stamp.csv")
    }
    fun startExportJson() {
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US)
            .format(Instant.now().atZone(ZoneId.systemDefault()))
        pendingExport = BatteryExport.json(context, snapshot, analysis, health, heat, updateImpact)
        exportStatus = null
        jsonLauncher.launch("battery-ledger-$stamp.json")
    }
    fun startShareCard() {
        val file = ShareCardRenderer.render(context, snapshot, analysis, health, heat)
        if (file == null) {
            shareStatus = "Could not create share card."
        } else {
            val uri = runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrNull()
            if (uri == null) {
                shareStatus = "Could not create share card."
            } else {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val opened = runCatching {
                    context.startActivity(Intent.createChooser(send, "Share battery card"))
                }.isSuccess
                shareStatus = if (opened) null else "Could not open share sheet."
            }
        }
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
                        text = "Battery",
                        style = CzType.Headline.copy(color = CzColors.Ink),
                        modifier = Modifier.weight(1f),
                    )
                    BatteryPeriodChip(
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

                Spacer(Modifier.height(20.dp))
                val healthValue = health.healthPct?.let { "$it%" } ?: (health.statusText ?: "Unknown")
                val healthSubtitle = when {
                    health.healthPct != null && health.statusText != null -> "${health.statusText} · estimated"
                    health.healthPct != null -> "Estimated"
                    health.statusText != null -> "Status"
                    else -> "No data"
                }
                val tempValue = formatBatteryTemp(heat.batteryNowC)
                val tempSubtitle = if (heat.warmestNowC != null) {
                    "Warmest ${formatBatteryTemp(heat.warmestNowC)}"
                } else {
                    "Battery now"
                }
                val chargingValue = when {
                    timeLeft.isFull -> "Full"
                    timeLeft.minutes != null -> formatBatteryMinutes(timeLeft.minutes)
                    else -> "Unknown"
                }
                val chargingSubtitle = when {
                    timeLeft.isFull -> "Battery is full"
                    timeLeft.minutes != null && timeLeft.charging -> "To full · estimated"
                    timeLeft.minutes != null -> "Time left · estimated"
                    timeLeft.charging -> "Charging · estimate unknown"
                    else -> "Estimate unknown"
                }
                val compareValue = analysis?.dropPct?.let { "$it%" } ?: "Unknown"
                val compareSubtitle = "Period comparison"
                val alertsValue = when {
                    chargeAlerts.chargeLevelEnabled -> "${chargeAlerts.chargeLevelPct}%"
                    chargeAlerts.tempEnabled -> "${chargeAlerts.tempThresholdC}°C"
                    else -> "Off"
                }
                val alertsSubtitle = when {
                    chargeAlerts.chargeLevelEnabled && chargeAlerts.tempEnabled -> "Charge + temp on"
                    chargeAlerts.chargeLevelEnabled -> "Charge alert on"
                    chargeAlerts.tempEnabled -> "Temp alert on"
                    else -> "All alerts off"
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BatteryTile(
                            title = "Health",
                            value = healthValue,
                            subtitle = healthSubtitle,
                            modifier = Modifier.weight(1f),
                            onClick = { sheet = BatterySheet.HEALTH },
                        )
                        BatteryTile(
                            title = "Temp",
                            value = tempValue,
                            subtitle = tempSubtitle,
                            modifier = Modifier.weight(1f),
                            onClick = { sheet = BatterySheet.TEMP },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BatteryTile(
                            title = "Charging",
                            value = chargingValue,
                            subtitle = chargingSubtitle,
                            modifier = Modifier.weight(1f),
                            onClick = { sheet = BatterySheet.CHARGING },
                        )
                        BatteryTile(
                            title = "Compare",
                            value = compareValue,
                            subtitle = compareSubtitle,
                            modifier = Modifier.weight(1f),
                            onClick = { sheet = BatterySheet.COMPARE },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BatteryTile(
                            title = "Alerts",
                            value = alertsValue,
                            subtitle = alertsSubtitle,
                            modifier = Modifier.weight(1f),
                            onClick = { sheet = BatterySheet.ALERTS },
                        )
                        BatteryTile(
                            title = "Export",
                            value = "CSV · JSON",
                            subtitle = "PNG share card",
                            modifier = Modifier.weight(1f),
                            onClick = { sheet = BatterySheet.EXPORT },
                        )
                    }
                }
            }
            CurrentNavBar(
                onOpenHome = onOpenHome,
                onOpenApps = onOpenApps,
                onOpenSleep = onOpenSleep,
                onOpenBattery = {},
                selectedIndex = 3,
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
            BatterySheet.HEALTH -> BatteryHealthSheet(
                health = health,
                onDismiss = { sheet = null },
            )
            BatterySheet.TEMP -> BatteryTempSheet(
                snapshot = snapshot,
                heat = heat,
                onDismiss = { sheet = null },
            )
            BatterySheet.CHARGING -> derived?.let { d ->
                BatteryChargingSheet(
                    snapshot = snapshot,
                    chargingSpeed = d.chargingSpeed,
                    onDismiss = { sheet = null },
                )
            } ?: BatteryLoadingSheet(title = "Charging", onDismiss = { sheet = null })
            BatterySheet.COMPARE -> derived?.let { d ->
                BatteryCompareSheet(
                    snapshot = snapshot,
                    analysis = analysis,
                    previousAnalysis = d.previousAnalysis,
                    unusualUse = d.unusualUse,
                    record = d.record,
                    historyStart = d.historyStart,
                    updateImpact = d.updateImpact,
                    onDismiss = { sheet = null },
                )
            } ?: BatteryLoadingSheet(title = "Compare", onDismiss = { sheet = null })
            BatterySheet.ALERTS -> BatteryAlertsSheet(
                alerts = chargeAlerts,
                backgroundAllowed = backgroundAllowed,
                context = context,
                onSave = saveAlerts,
                onDismiss = { sheet = null },
            )
            BatterySheet.EXPORT -> BatteryExportSheet(
                exportStatus = exportStatus,
                shareStatus = shareStatus,
                onExportCsv = { startExportCsv() },
                onExportJson = { startExportJson() },
                onShareCard = { startShareCard() },
                onDismiss = { sheet = null },
            )
            null -> Unit
        }
    }
}

@Composable
private fun BatteryPeriodChip(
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
private fun BatteryTile(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)?,
) {
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    var base = modifier
        .heightIn(min = 108.dp)
        .clip(RoundedCornerShape(20.dp))
        .background(CzColors.Inset)
    if (onClick != null) {
        base = base
            .czPressAlpha(interaction, motion, 0.72f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "$title: $value. $subtitle. Opens details." }
    }
    Column(
        modifier = base.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(
            text = title,
            style = BatteryRowLabel.copy(color = CzColors.Secondary, fontWeight = FontWeight.SemiBold),
        )
        Spacer(Modifier.height(8.dp))
        BasicText(
            text = value,
            style = BatteryTileValue.copy(color = CzColors.Ink),
            maxLines = 2,
            autoSize = TextAutoSize.StepBased(
                minFontSize = 12.sp,
                maxFontSize = 22.sp,
                stepSize = 1.sp,
            ),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = subtitle,
            style = BatteryLabel.copy(color = CzColors.Secondary),
            maxLines = 2,
        )
    }
}

@Composable
private fun BatterySheetShell(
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
private fun BatterySheetRow(
    label: String,
    value: String,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
            verticalAlignment = Alignment.Top,
        ) {
            BasicText(
                text = label,
                style = BatteryBody.copy(color = CzColors.Secondary),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            BasicText(
                text = value,
                style = BatteryRowValue.copy(color = CzColors.Ink, textAlign = TextAlign.End),
                modifier = Modifier.weight(1f),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(CzColors.Hair.copy(alpha = 0.7f)))
    }
}

@Composable
private fun BatteryHealthSheet(
    health: com.pildefteri.app.core.BatteryHealthSummary,
    onDismiss: () -> Unit,
) {
    BatterySheetShell(title = "Health", onDismiss = onDismiss) {
        BatterySheetRow("Health status", health.statusText ?: "Unknown")
        BatterySheetRow("Learned full charge capacity", formatBatteryMah(health.learnedCapacityMah))
        BatterySheetRow("Design capacity", formatBatteryMah(health.designCapacityMah))
        BatterySheetRow(
            "Capacity vs design",
            health.healthPct?.let { "$it% (estimated)" } ?: "Unknown",
        )
        BatterySheetRow("Cycle count", health.cycleCount?.toString() ?: "Unknown")
        Spacer(Modifier.height(12.dp))
        BasicText(
            text = "Battery replacement warning: this phone's battery may have been replaced. Replacement batteries can report incorrect capacity, health, or cycle count values.",
            style = CzType.Support.copy(color = CzColors.Secondary),
        )
        if (health.note != null) {
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = health.note,
                style = CzType.Support.copy(color = CzColors.Secondary),
            )
        }
    }
}

@Composable
private fun BatteryTempSheet(
    snapshot: DeviceSnapshot,
    heat: HeatSummary,
    onDismiss: () -> Unit,
) {
    val liveBattery = rememberLiveBattery(snapshot)
    BatterySheetShell(title = "Temp", onDismiss = onDismiss) {
        BatterySheetRow("Battery now", formatBatteryTemp(heat.batteryNowC))
        if (heat.warmestNowName != null && heat.warmestNowC != null) {
            BatterySheetRow("Warmest now", "${heat.warmestNowName} ${formatBatteryTemp(heat.warmestNowC)}")
        }
        BatterySheetRow("Thermal status", HeatAnalyzer.thermalStatusLabel(heat.thermalStatus))
        BatterySheetRow(
            "Voltage now",
            liveBattery.voltageV?.let { String.format(Locale.US, "%.2f V", it) } ?: "Unknown",
        )
        BatterySheetRow(
            "Current now",
            liveBattery.currentMa?.let { String.format(Locale.US, "%.0f mA", it) } ?: "Unknown",
        )
        BatterySheetRow("Power now", formatBatteryPower(liveBattery.powerMw))
        BatterySheetRow("Battery state", if (liveBattery.charging) "Charging" else "On battery")
        if (heat.periodMinC != null && heat.periodMaxC != null && heat.periodAvgC != null) {
            BatterySheetRow(
                "Battery in selected period",
                "${formatBatteryTemp(heat.periodMinC)} to ${formatBatteryTemp(heat.periodMaxC)}",
            )
            BatterySheetRow("Average in selected period", formatBatteryTemp(heat.periodAvgC))
        } else {
            BatterySheetRow("Battery in selected period", "Unknown")
        }
        BatterySheetRow(
            "Time at 40°C or above",
            heat.timeAbove40Ms?.let { "${formatBatteryDuration(it)} (estimated)" } ?: "Unknown",
        )
        Spacer(Modifier.height(12.dp))
        BasicText(
            text = "Live temperature, voltage, current, and power come from Android thermal service. Period range uses battery history temperature records; time at or above 40°C is estimated from those samples.",
            style = CzType.Support.copy(color = CzColors.Secondary),
        )
    }
}

@Composable
private fun BatteryAlertsSheet(
    alerts: ChargeAlertSettings,
    backgroundAllowed: Boolean,
    context: Context,
    onSave: (ChargeAlertSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    BatterySheetShell(title = "Alerts", onDismiss = onDismiss) {
        BasicText(
            text = "Notifications appear only while charging. No background polling.",
            style = CzType.Support.copy(color = CzColors.Secondary),
        )
        Spacer(Modifier.height(14.dp))
        AlertPillRow(
            label = "Charge level alert",
            value = if (alerts.chargeLevelEnabled) "On" else "Off",
            highlighted = alerts.chargeLevelEnabled,
            onClick = { onSave(alerts.copy(chargeLevelEnabled = !alerts.chargeLevelEnabled)) },
        )
        Spacer(Modifier.height(8.dp))
        ThresholdPillRow(
            label = "Alert level",
            value = "${alerts.chargeLevelPct}%",
            onMinus = {
                onSave(alerts.copy(chargeLevelPct = (alerts.chargeLevelPct - 5).coerceAtLeast(50)))
            },
            onPlus = {
                onSave(alerts.copy(chargeLevelPct = (alerts.chargeLevelPct + 5).coerceAtMost(100)))
            },
        )
        Spacer(Modifier.height(8.dp))
        AlertPillRow(
            label = "High temperature alert",
            value = if (alerts.tempEnabled) "On" else "Off",
            highlighted = alerts.tempEnabled,
            onClick = { onSave(alerts.copy(tempEnabled = !alerts.tempEnabled)) },
        )
        Spacer(Modifier.height(8.dp))
        ThresholdPillRow(
            label = "Temperature limit",
            value = "${alerts.tempThresholdC}°C",
            onMinus = {
                onSave(alerts.copy(tempThresholdC = (alerts.tempThresholdC - 1).coerceAtLeast(35)))
            },
            onPlus = {
                onSave(alerts.copy(tempThresholdC = (alerts.tempThresholdC + 1).coerceAtMost(60)))
            },
        )
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(CzColors.Hair))
        Spacer(Modifier.height(14.dp))
        AlertPillRow(
            label = "Allow background (needed for unplug snapshots)",
            value = if (backgroundAllowed) "On" else "Off",
            highlighted = backgroundAllowed,
            onClick = { openBatteryOptimizationSettings(context) },
        )
    }
}

@Composable
private fun AlertPillRow(
    label: String,
    value: String,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = BatteryRowLabel.copy(color = CzColors.Ink),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(50))
                .background(if (highlighted) CzColors.Amber else CzColors.Inset)
                .czPressAlpha(interaction, motion, 0.7f)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = value,
                style = BatteryRowValue.copy(color = CzColors.Ink),
            )
        }
    }
}

@Composable
private fun ThresholdPillRow(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = BatteryRowLabel.copy(color = CzColors.Ink),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        ThresholdButton(label = "-", description = "$label decrease", onClick = onMinus)
        BasicText(
            text = value,
            style = BatteryRowValue.copy(color = CzColors.Ink, textAlign = TextAlign.Center),
            modifier = Modifier.width(56.dp),
        )
        ThresholdButton(label = "+", description = "$label increase", onClick = onPlus)
    }
}

@Composable
private fun ThresholdButton(
    label: String,
    description: String,
    onClick: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(CzColors.Inset)
            .czPressAlpha(interaction, motion, 0.7f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = BatteryRowValue.copy(color = CzColors.Ink, fontSize = 20.sp),
        )
    }
}

private fun openBatteryOptimizationSettings(context: Context) {
    try {
        context.startActivity(
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}"),
            )
        )
    } catch (_: Throwable) {
        try {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: Throwable) {
        }
    }
}

private val enBatteryLocale = Locale.US

private fun formatBatteryTemp(value: Double?): String {
    if (value == null) return "Unknown"
    return String.format(enBatteryLocale, "%.1f°C", value)
}

private fun formatBatteryMinutes(minutes: Long): String {
    val hours = minutes / 60L
    val mins = minutes % 60L
    return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
}

private fun formatBatteryPower(mw: Double?): String {
    if (mw == null) return "Unknown"
    return if (mw >= 1000.0) {
        String.format(enBatteryLocale, "%.2f W", mw / 1000.0)
    } else {
        String.format(enBatteryLocale, "%.0f mW", mw)
    }
}

private fun formatBatteryMah(value: Double?): String {
    if (value == null) return "Unknown"
    val rounded = kotlin.math.round(value).toInt()
    return if (kotlin.math.abs(value - rounded) < 0.05) {
        "$rounded mAh"
    } else {
        String.format(enBatteryLocale, "%.1f mAh", value)
    }
}

private fun formatBatteryDuration(ms: Long): String {
    val totalMinutes = ms / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
}

@Composable
private fun BatterySectionTitle(text: String) {
    BasicText(
        text = text,
        style = CzType.RowName.copy(color = CzColors.Ink, fontSize = 18.sp),
    )
}

@Composable
private fun BatteryChargingSheet(
    snapshot: DeviceSnapshot,
    chargingSpeed: ChargingSpeedSummary,
    onDismiss: () -> Unit,
) {
    val liveBattery = rememberLiveBattery(snapshot)
    BatterySheetShell(title = "Charging", onDismiss = onDismiss) {
        BasicText(
            text = chargingSpeed.note ?: "Charging speed is estimated from battery history.",
            style = CzType.Support.copy(color = CzColors.Secondary),
        )
        val liveSession = chargingSpeed.sessions.firstOrNull { it.ongoing }
        if (liveSession != null) {
            Spacer(Modifier.height(16.dp))
            BatterySectionTitle("Live cable test")
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "Charging for ${formatBatteryDuration(liveSession.durationMs)}. Current ${
                    liveBattery.currentMa?.let { String.format(enBatteryLocale, "%.0f mA", it) } ?: "Unknown"
                }, power ${formatBatteryPower(liveBattery.powerMw)}. Values update while this screen is visible.",
                style = BatteryBody.copy(color = CzColors.Ink),
            )
        }
        if (chargingSpeed.sessions.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            BasicText(
                text = "No charging sessions found in recent history.",
                style = BatteryBody.copy(color = CzColors.Secondary),
            )
        }
        for (session in chargingSpeed.sessions) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(CzColors.Hair))
            Spacer(Modifier.height(12.dp))
            BasicText(
                text = "${formatRecordDayTime(session.startMs)} to ${formatRecordDayTime(session.endMs)}${
                    if (session.ongoing) " (current)" else ""
                }",
                style = BatteryRowValue.copy(color = CzColors.Ink, fontSize = 16.sp),
            )
            Spacer(Modifier.height(3.dp))
            val levels = if (session.startLevel != null && session.endLevel != null) {
                "${session.startLevel}% to ${session.endLevel}%"
            } else {
                "Level Unknown"
            }
            BasicText(
                text = "$levels in ${formatBatteryDuration(session.durationMs)}. ${formatBatteryRatePerHour(session.ratePctPerHour)}.",
                style = BatteryBody.copy(color = CzColors.Ink),
            )
            if (session.addedMah != null) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = "About ${formatBatteryMah(session.addedMah)} added (estimated).",
                    style = BatteryBody.copy(color = CzColors.Ink),
                )
            }
            if (session.disconnectCount > 0) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = "${session.disconnectCount} earlier charging starts within 10 minutes before this session.",
                    style = BatteryBody.copy(color = CzColors.Secondary),
                )
            }
        }
    }
}

@Composable
private fun BatteryCompareSheet(
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis?,
    previousAnalysis: PeriodAnalysis?,
    unusualUse: UnusualUseSummary,
    record: ScreenOnRecord?,
    historyStart: Long?,
    updateImpact: UpdateImpactSummary,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    BatterySheetShell(title = "Compare", onDismiss = onDismiss) {
        BatterySectionTitle("Compare periods")
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Compares the selected period with the same length immediately before it.",
            style = CzType.Support.copy(color = CzColors.Secondary),
        )
        Spacer(Modifier.height(6.dp))
        when {
            analysis?.startMs == null || analysis.endMs == null -> {
                BatterySheetRow("Compare periods", "Unknown")
            }
            previousAnalysis?.startMs == null || previousAnalysis.endMs == null -> {
                BasicText(
                    text = "Previous period: Unknown. Not enough battery history before this period.",
                    style = BatteryBody.copy(color = CzColors.Ink),
                )
            }
            else -> {
                val curStart = analysis.startMs
                val curEnd = analysis.endMs
                BatterySheetRow(
                    "Selected period",
                    "${formatRecordDayTime(curStart)} to ${formatRecordDayTime(curEnd)}",
                )
                BatterySheetRow(
                    "Previous period",
                    "${formatRecordDayTime(previousAnalysis.startMs)} to ${formatRecordDayTime(previousAnalysis.endMs)}",
                )
                BatterySheetRow(
                    "Battery drop",
                    "${formatPctValue(analysis.dropPct)} vs ${formatPctValue(previousAnalysis.dropPct)}",
                )
                BatterySheetRow(
                    "Screen on",
                    "${formatOptionalDuration(analysis.screenOnMs)} vs ${formatOptionalDuration(previousAnalysis.screenOnMs)}",
                )
                BatterySheetRow(
                    "Deep sleep",
                    "${formatOptionalDuration(analysis.deepSleepMs)} vs ${formatOptionalDuration(previousAnalysis.deepSleepMs)}",
                )
                BatterySheetRow(
                    "Drain rate",
                    "${formatBatteryRatePerHour(drainRate(analysis))} vs ${formatBatteryRatePerHour(drainRate(previousAnalysis))}",
                )
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = "Values are selected period vs previous period. Drain rate is estimated from battery drop while not charging.",
                    style = BatteryLabel.copy(color = CzColors.Secondary),
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        BatterySectionTitle("Unusual use")
        Spacer(Modifier.height(6.dp))
        if (!unusualUse.enoughData) {
            BasicText(
                text = "Not enough data in this period to check unusual use.",
                style = BatteryBody.copy(color = CzColors.Secondary),
            )
        } else {
            val topUid = unusualUse.topScreenOffUid
            val topMah = unusualUse.topScreenOffMah
            val message = when {
                unusualUse.highScreenOffRate ->
                    "Unusual: screen-off drain is higher than screen-on drain in this period."
                topUid != null && topMah != null && topMah >= 10.0 ->
                    "High background use: ${appLabel(context, topUid)} used about ${formatBatteryMah(topMah)} while the screen was off (estimated)."
                else -> "No unusual use found in this period."
            }
            BasicText(
                text = message,
                style = BatteryBody.copy(color = CzColors.Ink),
            )
            Spacer(Modifier.height(8.dp))
            BatterySheetRow("Overall drain", formatBatteryRatePerHour(unusualUse.overallRatePctPerHour))
            BatterySheetRow("Screen on drain", formatBatteryRatePerHour(unusualUse.screenOnRatePctPerHour))
            BatterySheetRow("Screen off drain", formatBatteryRatePerHour(unusualUse.screenOffRatePctPerHour))
        }

        Spacer(Modifier.height(20.dp))
        BatterySectionTitle("Highest screen-on time")
        Spacer(Modifier.height(6.dp))
        if (record == null) {
            BasicText(
                text = "Unknown",
                style = BatteryBody.copy(color = CzColors.Secondary),
            )
        } else {
            BasicText(
                text = formatBatteryDuration(record.screenOnMs),
                style = CzType.HeroMeta.copy(color = CzColors.Ink, fontSize = 28.sp),
            )
            Spacer(Modifier.height(4.dp))
            val range = if (isSameDay(record.startMs, record.endMs)) {
                "${formatRecordDay(record.startMs)} ${formatRecordTime(record.startMs)} to ${formatRecordTime(record.endMs)}"
            } else {
                "${formatRecordDay(record.startMs)} ${formatRecordTime(record.startMs)} to ${formatRecordDay(record.endMs)} ${formatRecordTime(record.endMs)}"
            }
            BasicText(
                text = "Unplugged $range${if (record.ongoing) " (still unplugged)" else ""}.",
                style = BatteryBody.copy(color = CzColors.Ink),
            )
            Spacer(Modifier.height(4.dp))
            val since = historyStart?.let { " since ${formatRecordDayTime(it)}" } ?: ""
            BasicText(
                text = "Measured from battery history on this phone$since. Charging time is not counted.",
                style = CzType.Support.copy(color = CzColors.Secondary),
            )
        }

        Spacer(Modifier.height(20.dp))
        BatterySectionTitle("Measured drain rates")
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Drain rates are estimated from the battery drop split across states in the selected period.",
            style = CzType.Support.copy(color = CzColors.Secondary),
        )
        Spacer(Modifier.height(6.dp))
        val drop = analysis?.dropPct
        BatterySheetRow(
            "Screen on",
            drainRateText(analysis?.screenOnBatteryPct, analysis?.screenOnMs, drop),
        )
        BatterySheetRow(
            "Awake, screen off",
            drainRateText(analysis?.awakeScreenOffBatteryPct, analysis?.awakeScreenOffMs, drop),
        )
        BatterySheetRow(
            "Deep sleep",
            drainRateText(analysis?.deepSleepBatteryPct, analysis?.deepSleepMs, drop),
        )

        Spacer(Modifier.height(20.dp))
        BatterySectionTitle("Current phone settings")
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Values read from this phone when the data was loaded. A setting's effect on drain stays Unknown until there is data before and after a change.",
            style = CzType.Support.copy(color = CzColors.Secondary),
        )
        Spacer(Modifier.height(6.dp))
        val settingsRows = listOf(
            "Battery saver" to onOffValue(snapshot.settings["low_power"]),
            "Adaptive battery" to onOffValue(snapshot.settings["adaptive_battery_management_enabled"]),
            "Cached apps freezer" to onOffValue(snapshot.settings["cached_apps_freezer"]),
            "Adaptive sleep" to onOffValue(snapshot.settings["adaptive_sleep"]),
            "App standby" to onOffValue(snapshot.settings["app_standby_enabled"]),
            "Screen timeout" to timeoutValue(snapshot.settings["screen_off_timeout"]),
            "Peak refresh rate" to hzValue(snapshot.settings["peak_refresh_rate"]),
            "Minimum refresh rate" to hzValue(snapshot.settings["min_refresh_rate"]),
            "Screen brightness" to brightnessValue(snapshot.settings),
        )
        for ((label, value) in settingsRows) {
            BatterySheetRow(label, value)
        }

        if (updateImpact.rows.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            BatterySectionTitle("Update impact")
            updateImpact.note?.let { note ->
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = note,
                    style = CzType.Support.copy(color = CzColors.Secondary),
                )
            }
            for (row in updateImpact.rows) {
                BatteryUpdateImpactRow(row)
            }
        }

        if (snapshot.modules.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            BatterySectionTitle("Module effect")
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "Root modules read when the data was loaded. A module's effect on drain stays Unknown until there is data before and after a change.",
                style = CzType.Support.copy(color = CzColors.Secondary),
            )
            Spacer(Modifier.height(6.dp))
            for (module in snapshot.modules) {
                BatteryModuleRow(module)
            }
        }
    }
}

@Composable
private fun BatteryUpdateImpactRow(row: UpdateImpactRow) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = row.label,
                style = BatteryRowValue.copy(color = CzColors.Ink, fontSize = 15.sp),
                modifier = Modifier.weight(1f),
            )
            if (!row.versionName.isNullOrBlank()) {
                BasicText(
                    text = row.versionName,
                    style = BatteryLabel.copy(color = CzColors.Secondary),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = "Updated ${formatUpdateTime(row.lastUpdateMs)}",
            style = BatteryLabel.copy(color = CzColors.Secondary),
        )
        Spacer(Modifier.height(2.dp))
        if (row.unknownReason != null) {
            BasicText(
                text = "Impact: Unknown. ${row.unknownReason}",
                style = BatteryLabel.copy(color = CzColors.Secondary),
            )
        } else {
            BasicText(
                text = "Before: ${formatBatteryRate(row.beforeRateMahPerHour)} (estimated). After: ${formatBatteryRate(row.afterRateMahPerHour)} (estimated).",
                style = BatteryLabel.copy(color = CzColors.Secondary),
            )
            val change = row.changePct
            BasicText(
                text = if (change != null) {
                    val signed = if (change > 0) "+$change%" else "$change%"
                    "Estimated change: $signed."
                } else {
                    "Estimated change: Unknown (use was near zero before the update)."
                },
                style = BatteryLabel.copy(color = CzColors.Secondary),
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(CzColors.Hair.copy(alpha = 0.7f)))
    }
}

@Composable
private fun BatteryModuleRow(module: RootModule) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = module.name,
                style = BatteryRowValue.copy(color = CzColors.Ink, fontSize = 15.sp),
                modifier = Modifier.weight(1f),
            )
            if (!module.version.isNullOrBlank()) {
                BasicText(
                    text = module.version,
                    style = BatteryLabel.copy(color = CzColors.Secondary),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = if (module.enabled) "Enabled" else "Disabled",
            style = BatteryLabel.copy(color = CzColors.Secondary),
        )
        if (!module.description.isNullOrBlank()) {
            BasicText(
                text = module.description,
                style = BatteryLabel.copy(color = CzColors.Secondary),
            )
        }
    }
}

@Composable
private fun BatteryExportSheet(
    exportStatus: String?,
    shareStatus: String?,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit,
    onShareCard: () -> Unit,
    onDismiss: () -> Unit,
) {
    BatterySheetShell(title = "Export", onDismiss = onDismiss) {
        BasicText(
            text = "Exports the selected period summary and app estimates. Share card saves a PNG image of the headline and key numbers.",
            style = CzType.Support.copy(color = CzColors.Secondary),
        )
        Spacer(Modifier.height(16.dp))
        BatteryActionButton(label = "Export CSV", primary = true, onClick = onExportCsv)
        Spacer(Modifier.height(10.dp))
        BatteryActionButton(label = "Export JSON", primary = true, onClick = onExportJson)
        Spacer(Modifier.height(10.dp))
        BatteryActionButton(label = "Share summary card", primary = false, onClick = onShareCard)
        if (exportStatus != null) {
            Spacer(Modifier.height(12.dp))
            BasicText(
                text = exportStatus,
                style = BatteryBody.copy(color = CzColors.Ink),
            )
        }
        if (shareStatus != null) {
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = shareStatus,
                style = BatteryBody.copy(color = CzColors.Ink),
            )
        }
    }
}

@Composable
private fun BatteryActionButton(
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(50))
            .background(if (primary) CzColors.Amber else CzColors.Inset)
            .czPressAlpha(interaction, motion, 0.72f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = CzType.Button.copy(color = CzColors.Ink),
        )
    }
}

private fun formatRecordDayTime(timeMs: Long): String =
    DateTimeFormatter.ofPattern("MMM d, HH:mm", enBatteryLocale)
        .format(Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault()))

private fun formatRecordDay(timeMs: Long): String =
    DateTimeFormatter.ofPattern("MMM d", enBatteryLocale)
        .format(Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault()))

private fun formatRecordTime(timeMs: Long): String =
    DateTimeFormatter.ofPattern("HH:mm", enBatteryLocale)
        .format(Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault()))

private fun formatUpdateTime(timeMs: Long): String =
    DateTimeFormatter.ofPattern("MMM d, HH:mm", enBatteryLocale)
        .format(Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault()))

private fun isSameDay(a: Long, b: Long): Boolean {
    val zone = ZoneId.systemDefault()
    return Instant.ofEpochMilli(a).atZone(zone).toLocalDate() ==
        Instant.ofEpochMilli(b).atZone(zone).toLocalDate()
}

private fun nonChargingMs(a: PeriodAnalysis?): Long? {
    val screenOn = a?.screenOnMs ?: return null
    val awake = a?.awakeScreenOffMs ?: return null
    val deep = a?.deepSleepMs ?: return null
    return screenOn + awake + deep
}

private fun drainRate(a: PeriodAnalysis?): Double? {
    val drop = a?.dropPct ?: return null
    val ms = nonChargingMs(a) ?: return null
    if (ms <= 0L) return null
    return drop / (ms / 3_600_000.0)
}

private fun formatBatteryRatePerHour(value: Double?): String {
    if (value == null) return "Unknown"
    val formatted = if (value >= 10.0) {
        String.format(enBatteryLocale, "%.0f", value)
    } else {
        String.format(enBatteryLocale, "%.1f", value)
    }
    return "$formatted% per hour (estimated)"
}

private fun drainRateText(sharePct: Int?, durationMs: Long?, totalDropPct: Int?): String {
    if (sharePct == null || durationMs == null || durationMs < 60_000L || totalDropPct == null) return "Unknown"
    val hours = durationMs / 3_600_000.0
    val stateDropPct = totalDropPct * sharePct / 100.0
    val rate = stateDropPct / hours
    val formatted = if (rate >= 10.0) {
        String.format(enBatteryLocale, "%.0f", rate)
    } else {
        String.format(enBatteryLocale, "%.1f", rate)
    }
    return "$formatted% per hour (estimated)"
}

private fun formatOptionalDuration(ms: Long?): String =
    if (ms == null) "Unknown" else formatBatteryDuration(ms)

private fun formatPctValue(value: Int?): String = if (value == null) "Unknown" else "$value%"

private fun formatBatteryRate(value: Double?): String {
    if (value == null) return "Unknown"
    return if (value >= 10.0) {
        String.format(enBatteryLocale, "%.0f mAh/h", value)
    } else {
        String.format(enBatteryLocale, "%.1f mAh/h", value)
    }
}

private fun onOffValue(value: String?): String = when (value?.trim()?.lowercase(Locale.US)) {
    "1", "true", "enabled" -> "On"
    "0", "false", "disabled" -> "Off"
    else -> "Unknown"
}

private fun timeoutValue(value: String?): String {
    val ms = value?.trim()?.toLongOrNull() ?: return "Unknown"
    if (ms <= 0L) return "Unknown"
    return if (ms % 60_000L == 0L) "${ms / 60_000L}m" else "${ms / 1000L}s"
}

private fun hzValue(value: String?): String {
    val hz = value?.trim()?.toDoubleOrNull() ?: return "Unknown"
    return if (hz == hz.roundToInt().toDouble()) "${hz.roundToInt()} Hz" else "$hz Hz"
}

private fun brightnessValue(settings: Map<String, String>): String {
    val raw = settings["screen_brightness"]?.trim()?.toIntOrNull() ?: return "Unknown"
    val mode = when (settings["screen_brightness_mode"]?.trim()) {
        "1" -> "automatic"
        "0" -> "manual"
        else -> "mode Unknown"
    }
    return "$raw of 255 ($mode)"
}

private fun loadUpdatedApps(context: Context, startMs: Long, endMs: Long): List<AppUpdateInfo> {
    val pm = context.packageManager
    val packages = runCatching { pm.getInstalledPackages(0) }.getOrDefault(emptyList())
    val out = ArrayList<AppUpdateInfo>()
    for (pkg in packages) {
        val info = pkg.applicationInfo ?: continue
        if (pkg.packageName == context.packageName) continue
        val updated = pkg.lastUpdateTime
        if (updated < startMs || updated > endMs) continue
        val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrNull() ?: pkg.packageName
        out.add(
            AppUpdateInfo(
                packageName = pkg.packageName,
                label = label,
                uid = info.uid,
                lastUpdateMs = updated,
                versionName = pkg.versionName,
            )
        )
    }
    return out.sortedByDescending { it.lastUpdateMs }
}
