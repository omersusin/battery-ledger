package com.pildefteri.app.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import com.pildefteri.app.core.AppUpdateInfo
import com.pildefteri.app.core.BatteryHealthAnalyzer
import com.pildefteri.app.core.ChargeAlertSettings
import com.pildefteri.app.core.ChargeAlertStore
import com.pildefteri.app.core.ChargingSpeedAnalyzer
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.HeatAnalyzer
import com.pildefteri.app.core.LiveBatteryAnalyzer
import com.pildefteri.app.core.LiveBatteryReader
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PeriodAnalyzer
import com.pildefteri.app.core.PeriodKind
import com.pildefteri.app.core.PeriodSelection
import com.pildefteri.app.core.ScreenOnRecordAnalyzer
import com.pildefteri.app.core.StoredSnapshot
import com.pildefteri.app.core.TimeLeftAnalyzer
import com.pildefteri.app.core.UnusualUseAnalyzer
import com.pildefteri.app.core.UpdateImpactAnalyzer
import com.pildefteri.app.core.UpdateImpactRow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val enLocale = Locale.US

@Composable
internal fun BatteryTab(
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis?,
    cycleSnapshots: List<StoredSnapshot> = emptyList(),
    periodKind: PeriodKind,
    customStartMs: Long,
    customEndMs: Long,
    refreshNote: String? = null,
    onPeriodSelected: (PeriodKind) -> Unit,
    onCustomSelected: (Long, Long) -> Unit,
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val record = remember(snapshot.history.statePoints, snapshot.readAtMs) {
        ScreenOnRecordAnalyzer.findHighest(snapshot)
    }
    val historyStart = remember(snapshot.history.statePoints, snapshot.history.levelPoints) {
        listOfNotNull(
            snapshot.history.statePoints.firstOrNull()?.timeMs,
            snapshot.history.levelPoints.firstOrNull()?.timeMs,
        ).minOrNull()
    }
    val timeLeft = remember(snapshot.readAtMs, analysis?.startMs, analysis?.endMs, analysis?.isCharging, analysis?.estimatedEmptyAtMs) {
        TimeLeftAnalyzer.analyze(snapshot, analysis)
    }
    val health = remember(snapshot.readAtMs, snapshot.summary.capacityMah, snapshot.battery, snapshot.history.healthStatus) {
        BatteryHealthAnalyzer.analyze(snapshot)
    }
    val heat = remember(snapshot.readAtMs, analysis?.startMs, analysis?.endMs, snapshot.thermal, snapshot.history.temperaturePoints.size) {
        HeatAnalyzer.analyze(snapshot, analysis?.startMs, analysis?.endMs)
    }
    val updates = remember(snapshot.readAtMs, analysis?.startMs, analysis?.endMs) {
        val start = analysis?.startMs
        val end = analysis?.endMs
        if (start != null && end != null && end > start) {
            loadUpdatedApps(context, start, end)
        } else emptyList()
    }
    val updateImpact = remember(snapshot.readAtMs, analysis?.startMs, analysis?.endMs, cycleSnapshots, updates) {
        UpdateImpactAnalyzer.analyze(
            cycleStartMs = snapshot.summary.startClockMs,
            snapshots = cycleSnapshots,
            current = snapshot,
            startMs = analysis?.startMs,
            endMs = analysis?.endMs,
            updates = updates,
            maxRows = 5,
        )
    }
    var liveBattery by remember(snapshot.readAtMs) {
        mutableStateOf(LiveBatteryAnalyzer.analyze(snapshot))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, context, snapshot.readAtMs) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                liveBattery = LiveBatteryReader.read(context, snapshot, null)
                delay(1_000L)
            }
        }
    }
    val chargingSpeed = remember(snapshot.readAtMs, snapshot.history.statePoints, snapshot.history.levelPoints) {
        ChargingSpeedAnalyzer.analyze(snapshot)
    }
    val previousAnalysis = remember(snapshot.readAtMs, analysis?.startMs, analysis?.endMs) {
        val start = analysis?.startMs
        val end = analysis?.endMs
        if (start != null && end != null && end > start) {
            val length = end - start
            val prevStart = start - length
            val prevEnd = start
            val historyStart = listOfNotNull(
                snapshot.history.statePoints.firstOrNull()?.timeMs,
                snapshot.history.levelPoints.firstOrNull()?.timeMs,
            ).minOrNull()
            if (historyStart != null && prevStart >= historyStart - 3_000L) {
                PeriodAnalyzer.analyze(
                    snapshot = snapshot,
                    selection = PeriodSelection(PeriodKind.CUSTOM, prevStart, prevEnd),
                    latestUnplug = null,
                    customStartSnapshot = null,
                    customEndSnapshot = null,
                    nowMs = snapshot.readAtMs,
                )
            } else null
        } else null
    }
    val unusualUse = remember(analysis) { UnusualUseAnalyzer.analyze(analysis) }

    var exportStatus by remember { mutableStateOf<String?>(null) }
    var shareStatus by remember { mutableStateOf<String?>(null) }
    var pendingExport by remember { mutableStateOf("") }
    var chargeAlerts by remember { mutableStateOf(ChargeAlertStore.load(context)) }
    val saveAlerts: (ChargeAlertSettings) -> Unit = { settings ->
        chargeAlerts = settings
        ChargeAlertStore.save(context, settings)
    }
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
            text = "Battery",
            style = PdType.Headline.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(PdDimens.smallGap))
        BasicText(
            text = secondaryText(analysis),
            style = PdType.Secondary.copy(color = PdColors.Secondary),
        )

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Time left",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(6.dp))
        when {
            timeLeft.isFull -> {
                BasicText(
                    text = "Full",
                    style = PdType.Headline.copy(color = PdColors.Text),
                )
                BasicText(
                    text = "Battery is full.",
                    style = PdType.Secondary.copy(color = PdColors.Secondary),
                )
            }
            timeLeft.minutes != null -> {
                BasicText(
                    text = formatMinutes(timeLeft.minutes),
                    style = PdType.Headline.copy(color = PdColors.Text),
                )
                BasicText(
                    text = if (timeLeft.charging) {
                        "Time to full (estimated)."
                    } else {
                        "Estimated time left (estimated)."
                    },
                    style = PdType.Secondary.copy(color = PdColors.Secondary),
                )
            }
            timeLeft.charging -> {
                BasicText(
                    text = "Time to full: Unknown",
                    style = PdType.AppName.copy(color = PdColors.Secondary),
                )
            }
            else -> {
                BasicText(
                    text = "Estimated time left: Unknown",
                    style = PdType.AppName.copy(color = PdColors.Secondary),
                )
            }
        }
        if (timeLeft.detail != null) {
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = timeLeft.detail,
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        }

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Battery health",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(6.dp))
        InfoRow("Health status", health.statusText ?: "Unknown")
        InfoRow("Learned full charge capacity", formatMah(health.learnedCapacityMah))
        InfoRow("Design capacity", formatMah(health.designCapacityMah))
        InfoRow(
            "Capacity vs design",
            health.healthPct?.let { "$it% (estimated)" } ?: "Unknown",
        )
        InfoRow("Cycle count", health.cycleCount?.toString() ?: "Unknown")
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Battery replacement warning: this phone's battery may have been replaced. Replacement batteries can report incorrect capacity, health, or cycle count values.",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
        if (health.note != null) {
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = health.note,
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        }

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Heat",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(6.dp))
        InfoRow("Battery now", formatTemp(heat.batteryNowC))
        if (heat.warmestNowName != null && heat.warmestNowC != null) {
            InfoRow("Warmest now", "${heat.warmestNowName} ${formatTemp(heat.warmestNowC)}")
        }
        InfoRow("Thermal status", HeatAnalyzer.thermalStatusLabel(heat.thermalStatus))
        InfoRow("Voltage now", liveBattery.voltageV?.let { "%.2f V".format(enLocale, it) } ?: "Unknown")
        InfoRow("Current now", liveBattery.currentMa?.let { "%.0f mA".format(enLocale, it) } ?: "Unknown")
        InfoRow("Power now", formatPower(liveBattery.powerMw))
        InfoRow("Battery state", if (liveBattery.charging) "Charging" else "On battery")
        if (heat.periodMinC != null && heat.periodMaxC != null && heat.periodAvgC != null) {
            InfoRow(
                "Battery in selected period",
                "${formatTemp(heat.periodMinC)} to ${formatTemp(heat.periodMaxC)}",
            )
            InfoRow("Average in selected period", formatTemp(heat.periodAvgC))
        } else {
            InfoRow("Battery in selected period", "Unknown")
        }
        InfoRow(
            "Time at 40°C or above",
            heat.timeAbove40Ms?.let { "${formatRecordDuration(it)} (estimated)" } ?: "Unknown",
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Live temperature, voltage, current, and power come from Android thermal service. Period range uses battery history temperature records; time at or above 40°C is estimated from those samples.",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Charging alerts",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Notifications appear only while charging. No background polling.",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
        Spacer(Modifier.height(6.dp))
        AlertRow(
            label = "Charge level alert",
            value = if (chargeAlerts.chargeLevelEnabled) "On" else "Off",
            onClick = {
                saveAlerts(chargeAlerts.copy(chargeLevelEnabled = !chargeAlerts.chargeLevelEnabled))
            },
        )
        ThresholdRow(
            label = "Alert level",
            value = "${chargeAlerts.chargeLevelPct}%",
            onMinus = {
                saveAlerts(chargeAlerts.copy(chargeLevelPct = (chargeAlerts.chargeLevelPct - 5).coerceAtLeast(50)))
            },
            onPlus = {
                saveAlerts(chargeAlerts.copy(chargeLevelPct = (chargeAlerts.chargeLevelPct + 5).coerceAtMost(100)))
            },
        )
        AlertRow(
            label = "High temperature alert",
            value = if (chargeAlerts.tempEnabled) "On" else "Off",
            onClick = {
                saveAlerts(chargeAlerts.copy(tempEnabled = !chargeAlerts.tempEnabled))
            },
        )
        ThresholdRow(
            label = "Temperature limit",
            value = "${chargeAlerts.tempThresholdC}°C",
            onMinus = {
                saveAlerts(chargeAlerts.copy(tempThresholdC = (chargeAlerts.tempThresholdC - 1).coerceAtLeast(35)))
            },
            onPlus = {
                saveAlerts(chargeAlerts.copy(tempThresholdC = (chargeAlerts.tempThresholdC + 1).coerceAtMost(60)))
            },
        )

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Charging speed",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = chargingSpeed.note ?: "Charging speed is estimated from battery history.",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
        Spacer(Modifier.height(8.dp))
        val liveSession = chargingSpeed.sessions.firstOrNull { it.ongoing }
        if (liveSession != null) {
            BasicText(
                text = "Live cable test",
                style = PdType.ColumnTitle.copy(color = PdColors.Text),
            )
            BasicText(
                text = "Charging for ${formatRecordDuration(liveSession.durationMs)}. Current ${liveBattery.currentMa?.let { "%.0f mA".format(enLocale, it) } ?: "Unknown"}, power ${formatPower(liveBattery.powerMw)}. Values update while this screen is visible.",
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
            Spacer(Modifier.height(8.dp))
        }
        for (session in chargingSpeed.sessions) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
            ) {
                BasicText(
                    text = "${formatRecordDayTime(session.startMs)} to ${formatRecordDayTime(session.endMs)}${if (session.ongoing) " (current)" else ""}",
                    style = PdType.ColumnTitle.copy(color = PdColors.Text),
                )
                Spacer(Modifier.height(2.dp))
                val levels = if (session.startLevel != null && session.endLevel != null) {
                    "${session.startLevel}% to ${session.endLevel}%"
                } else "Level Unknown"
                BasicText(
                    text = "$levels in ${formatRecordDuration(session.durationMs)}. ${formatRatePerHour(session.ratePctPerHour)}.",
                    style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                )
                if (session.addedMah != null) {
                    BasicText(
                        text = "About ${formatMah(session.addedMah)} added (estimated).",
                        style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                    )
                }
                if (session.disconnectCount > 0) {
                    BasicText(
                        text = "${session.disconnectCount} earlier charging starts within 10 minutes before this session.",
                        style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Compare periods",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Compares the selected period with the same length immediately before it.",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
        Spacer(Modifier.height(8.dp))
        when {
            analysis?.startMs == null || analysis?.endMs == null -> {
                BasicText(
                    text = "Unknown",
                    style = PdType.AppName.copy(color = PdColors.Secondary),
                )
            }
            previousAnalysis?.startMs == null || previousAnalysis.endMs == null -> {
                BasicText(
                    text = "Previous period: Unknown. Not enough battery history before this period.",
                    style = PdType.AppName.copy(color = PdColors.Secondary),
                )
            }
            else -> {
                val prev = previousAnalysis
                InfoRow(
                    "Selected period",
                    formatRecordDayTime(analysis.startMs) + " to " + formatRecordDayTime(analysis.endMs),
                )
                InfoRow(
                    "Previous period",
                    formatRecordDayTime(prev.startMs) + " to " + formatRecordDayTime(prev.endMs),
                )
                InfoRow(
                    "Battery drop",
                    "${formatPct(analysis.dropPct)} vs ${formatPct(prev.dropPct)}",
                )
                InfoRow(
                    "Screen on",
                    "${formatOptionalDuration(analysis.screenOnMs)} vs ${formatOptionalDuration(prev.screenOnMs)}",
                )
                InfoRow(
                    "Deep sleep",
                    "${formatOptionalDuration(analysis.deepSleepMs)} vs ${formatOptionalDuration(prev.deepSleepMs)}",
                )
                InfoRow(
                    "Drain rate",
                    "${formatRatePerHour(drainRate(analysis))} vs ${formatRatePerHour(drainRate(prev))}",
                )
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = "Values are selected period vs previous period. Drain rate is estimated from battery drop while not charging.",
                    style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Unusual use",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(6.dp))
        if (!unusualUse.enoughData) {
            BasicText(
                text = "Not enough data in this period to check unusual use.",
                style = PdType.AppName.copy(color = PdColors.Secondary),
            )
        } else {
            val message = when {
                unusualUse.highScreenOffRate ->
                    "Unusual: screen-off drain is higher than screen-on drain in this period."
                unusualUse.topScreenOffUid != null &&
                    unusualUse.topScreenOffMah != null &&
                    unusualUse.topScreenOffMah >= 10.0 ->
                    "High background use: ${appLabel(context, unusualUse.topScreenOffUid)} used about ${formatMah(unusualUse.topScreenOffMah)} while the screen was off (estimated)."
                else -> "No unusual use found in this period."
            }
            BasicText(
                text = message,
                style = PdType.AppName.copy(color = PdColors.Text),
            )
            Spacer(Modifier.height(4.dp))
            InfoRow("Overall drain", formatRatePerHour(unusualUse.overallRatePctPerHour))
            InfoRow("Screen on drain", formatRatePerHour(unusualUse.screenOnRatePctPerHour))
            InfoRow("Screen off drain", formatRatePerHour(unusualUse.screenOffRatePctPerHour))
        }

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Highest screen-on time",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(6.dp))
        if (record == null) {
            BasicText(
                text = "Unknown",
                style = PdType.AppName.copy(color = PdColors.Secondary),
            )
        } else {
            BasicText(
                text = formatRecordDuration(record.screenOnMs),
                style = PdType.Headline.copy(color = PdColors.Text),
            )
            Spacer(Modifier.height(4.dp))
            val range = if (isSameDay(record.startMs, record.endMs)) {
                "${formatRecordDay(record.startMs)} ${formatRecordTime(record.startMs)} to ${formatRecordTime(record.endMs)}"
            } else {
                "${formatRecordDay(record.startMs)} ${formatRecordTime(record.startMs)} to ${formatRecordDay(record.endMs)} ${formatRecordTime(record.endMs)}"
            }
            BasicText(
                text = "Unplugged $range${if (record.ongoing) " (still unplugged)" else ""}.",
                style = PdType.Secondary.copy(color = PdColors.Secondary),
            )
            Spacer(Modifier.height(4.dp))
            val since = historyStart?.let { " since ${formatRecordDayTime(it)}" } ?: ""
            BasicText(
                text = "Measured from battery history on this phone$since. Charging time is not counted.",
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        }

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Settings and measured drain",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Drain rates are estimated from the battery drop split across states in the selected period.",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
        Spacer(Modifier.height(8.dp))
        val drop = analysis?.dropPct
        DrainRateRow("Screen on", analysis?.screenOnBatteryPct, analysis?.screenOnMs, drop)
        DrainRateRow("Awake, screen off", analysis?.awakeScreenOffBatteryPct, analysis?.awakeScreenOffMs, drop)
        DrainRateRow("Deep sleep", analysis?.deepSleepBatteryPct, analysis?.deepSleepMs, drop)

        Spacer(Modifier.height(16.dp))
        BasicText(
            text = "Current phone settings",
            style = PdType.ColumnTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Values read from this phone when the data was loaded. A setting's effect on drain stays Unknown until there is data before and after a change.",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
        Spacer(Modifier.height(8.dp))
        SettingsRows(context, snapshot.settings)

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Export and share",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Exports the selected period summary and app estimates. Share card saves a PNG image of the headline and key numbers.",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            ActionTextButton("Export CSV") {
                val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", enLocale)
                    .format(Instant.now().atZone(ZoneId.systemDefault()))
                pendingExport = BatteryExport.csv(context, snapshot, analysis, health, heat, updateImpact)
                exportStatus = null
                csvLauncher.launch("battery-ledger-$stamp.csv")
            }
            ActionTextButton("Export JSON") {
                val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", enLocale)
                    .format(Instant.now().atZone(ZoneId.systemDefault()))
                pendingExport = BatteryExport.json(context, snapshot, analysis, health, heat, updateImpact)
                exportStatus = null
                jsonLauncher.launch("battery-ledger-$stamp.json")
            }
        }
        ActionTextButton("Share summary card") {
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
        if (exportStatus != null) {
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = exportStatus!!,
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        }
        if (shareStatus != null) {
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = shareStatus!!,
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        }
    }
}

@Composable
private fun DrainRateRow(label: String, sharePct: Int?, durationMs: Long?, totalDropPct: Int?) {
    val rateText = if (sharePct != null && durationMs != null && durationMs >= 60_000L && totalDropPct != null) {
        val hours = durationMs / 3_600_000.0
        val stateDropPct = totalDropPct * sharePct / 100.0
        val rate = stateDropPct / hours
        val formatted = if (rate >= 10.0) "%.0f".format(enLocale, rate) else "%.1f".format(enLocale, rate)
        "$formatted% per hour (estimated)"
    } else {
        "Unknown"
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        BasicText(
            text = label,
            style = PdType.ColumnTitle.copy(color = PdColors.Text),
        )
        BasicText(
            text = rateText,
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
    }
}

@Composable
private fun SettingsRows(context: Context, settings: Map<String, String>) {
    val rows = listOf(
        "Battery saver" to onOff(settings["low_power"]),
        "Adaptive battery" to onOff(settings["adaptive_battery_management_enabled"]),
        "Cached apps freezer" to onOff(settings["cached_apps_freezer"]),
        "Adaptive sleep" to onOff(settings["adaptive_sleep"]),
        "App standby" to onOff(settings["app_standby_enabled"]),
        "Screen timeout" to timeoutText(settings["screen_off_timeout"]),
        "Peak refresh rate" to hzText(settings["peak_refresh_rate"]),
        "Minimum refresh rate" to hzText(settings["min_refresh_rate"]),
        "Screen brightness" to brightnessText(settings),
    )
    for ((label, value) in rows) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            BasicText(
                text = label,
                style = PdType.AppName.copy(color = PdColors.Text),
                modifier = Modifier.weight(1f),
            )
            BasicText(
                text = value,
                style = PdType.AppName.copy(color = PdColors.Secondary),
            )
        }
    }
}

private fun onOff(value: String?): String = when (value?.trim()?.lowercase(Locale.US)) {
    "1", "true", "enabled" -> "On"
    "0", "false", "disabled" -> "Off"
    else -> "Unknown"
}

private fun timeoutText(value: String?): String {
    val ms = value?.trim()?.toLongOrNull() ?: return "Unknown"
    if (ms <= 0L) return "Unknown"
    return if (ms % 60_000L == 0L) "${ms / 60_000L}m" else "${ms / 1000L}s"
}

private fun hzText(value: String?): String {
    val hz = value?.trim()?.toDoubleOrNull() ?: return "Unknown"
    return if (hz == hz.roundToInt().toDouble()) "${hz.roundToInt()} Hz" else "$hz Hz"
}

private fun brightnessText(settings: Map<String, String>): String {
    val raw = settings["screen_brightness"]?.trim()?.toIntOrNull() ?: return "Unknown"
    val mode = when (settings["screen_brightness_mode"]?.trim()) {
        "1" -> "automatic"
        "0" -> "manual"
        else -> "mode Unknown"
    }
    return "$raw of 255 ($mode)"
}

private fun formatRecordDuration(ms: Long): String {
    val totalMinutes = ms / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

private fun isSameDay(a: Long, b: Long): Boolean {
    val zone = ZoneId.systemDefault()
    return Instant.ofEpochMilli(a).atZone(zone).toLocalDate() ==
        Instant.ofEpochMilli(b).atZone(zone).toLocalDate()
}

private fun formatRecordDay(timeMs: Long): String =
    DateTimeFormatter.ofPattern("MMM d", enLocale)
        .format(Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault()))

private fun formatRecordTime(timeMs: Long): String =
    DateTimeFormatter.ofPattern("HH:mm", enLocale)
        .format(Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault()))

private fun formatRecordDayTime(timeMs: Long): String =
    DateTimeFormatter.ofPattern("MMM d, HH:mm", enLocale)
        .format(Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault()))

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = PdType.AppName.copy(color = PdColors.Text),
            modifier = Modifier.weight(1f),
        )
        BasicText(
            text = value,
            style = PdType.AppName.copy(color = PdColors.Secondary, textAlign = TextAlign.End),
        )
    }
}

@Composable
private fun UpdateImpactRowView(row: UpdateImpactRow) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = row.label,
                style = PdType.AppName.copy(color = PdColors.Text),
                modifier = Modifier.weight(1f),
            )
            if (!row.versionName.isNullOrBlank()) {
                BasicText(
                    text = row.versionName,
                    style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = "Updated ${formatUpdateTime(row.lastUpdateMs)}",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
        Spacer(Modifier.height(2.dp))
        if (row.unknownReason != null) {
            BasicText(
                text = "Impact: Unknown. ${row.unknownReason}",
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        } else {
            BasicText(
                text = "Before: ${formatRate(row.beforeRateMahPerHour)} (estimated). After: ${formatRate(row.afterRateMahPerHour)} (estimated).",
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
            val change = row.changePct
            BasicText(
                text = if (change != null) {
                    val signed = if (change > 0) "+$change%" else "$change%"
                    "Estimated change: $signed."
                } else {
                    "Estimated change: Unknown (use was near zero before the update)."
                },
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        }
    }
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

private fun formatMinutes(minutes: Long): String {
    val hours = minutes / 60L
    val mins = minutes % 60L
    return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
}

private fun formatMah(value: Double?): String {
    if (value == null) return "Unknown"
    val rounded = value.roundToInt()
    return if (kotlin.math.abs(value - rounded) < 0.05) {
        "$rounded mAh"
    } else {
        "%.1f mAh".format(enLocale, value)
    }
}

private fun formatTemp(value: Double?): String {
    if (value == null) return "Unknown"
    return "%.1f°C".format(enLocale, value)
}

private fun formatRate(value: Double?): String {
    if (value == null) return "Unknown"
    return if (value >= 10.0) {
        "%.0f mAh/h".format(enLocale, value)
    } else {
        "%.1f mAh/h".format(enLocale, value)
    }
}

private fun formatUpdateTime(timeMs: Long): String =
    DateTimeFormatter.ofPattern("MMM d, HH:mm", enLocale)
        .format(Instant.ofEpochMilli(timeMs).atZone(ZoneId.systemDefault()))

@Composable
private fun AlertRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = PdType.AppName.copy(color = PdColors.Text),
            modifier = Modifier.weight(1f),
        )
        ActionTextButton(label = value, onClick = onClick)
    }
}

@Composable
private fun ThresholdRow(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText(
            text = label,
            style = PdType.AppName.copy(color = PdColors.Text),
            modifier = Modifier.weight(1f),
        )
        ActionTextButton(label = "-", onClick = onMinus)
        BasicText(
            text = value,
            style = PdType.ColumnTitle.copy(color = PdColors.Text),
        )
        ActionTextButton(label = "+", onClick = onPlus)
    }
}

@Composable
private fun ActionTextButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            text = label,
            style = PdType.ColumnTitle.copy(color = PdColors.Text),
        )
    }
}

private fun formatPower(mw: Double?): String {
    if (mw == null) return "Unknown"
    return if (mw >= 1000.0) {
        "%.2f W".format(enLocale, mw / 1000.0)
    } else {
        "%.0f mW".format(enLocale, mw)
    }
}

private fun formatPct(value: Int?): String = if (value == null) "Unknown" else "$value%"

private fun formatOptionalDuration(ms: Long?): String {
    if (ms == null) return "Unknown"
    return formatRecordDuration(ms)
}

private fun nonChargingMs(a: PeriodAnalysis?): Long? {
    val screenOn = a?.screenOnMs ?: return null
    val awake = a.awakeScreenOffMs ?: return null
    val deep = a.deepSleepMs ?: return null
    return screenOn + awake + deep
}

private fun drainRate(a: PeriodAnalysis?): Double? {
    val drop = a?.dropPct ?: return null
    val ms = nonChargingMs(a) ?: return null
    if (ms <= 0L) return null
    return drop / (ms / 3_600_000.0)
}

private fun formatRatePerHour(value: Double?): String {
    if (value == null) return "Unknown"
    val formatted = if (value >= 10.0) "%.0f".format(enLocale, value) else "%.1f".format(enLocale, value)
    return "$formatted% per hour (estimated)"
}
