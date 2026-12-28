package com.pildefteri.app.ui

import android.content.Context
import android.content.pm.ApplicationInfo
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pildefteri.app.core.AppActivityAnalyzer
import com.pildefteri.app.core.AppBreakdownAnalyzer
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
import kotlinx.coroutines.launch

private data class AppGroup(
    val label: String,
    val powerMah: Double,
    val screenOffMah: Double,
    val uids: List<Int>,
)

@Composable
internal fun AppsTab(
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis?,
    fallbackAnalysis: PeriodAnalysis? = null,
    periodKind: PeriodKind,
    customStartMs: Long,
    customEndMs: Long,
    refreshNote: String? = null,
    onStopApp: suspend (List<String>) -> StopAppResult = { StopAppResult(false, "Stopping is not available.") },
    onPeriodSelected: (PeriodKind) -> Unit,
    onCustomSelected: (Long, Long) -> Unit,
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var expandedLabel by rememberSaveable { mutableStateOf<String?>(null) }
    val fallback = fallbackAnalysis?.takeIf {
        periodKind == PeriodKind.UNPLUGGED && analysis != null && !analysis.appsKnown && it.appsKnown
    }
    val shown = fallback ?: analysis
    val activityByUid = remember(snapshot.readAtMs, shown?.startMs, shown?.endMs, shown?.kind) {
        AppActivityAnalyzer.analyze(snapshot, shown?.startMs, shown?.endMs, shown?.kind)
    }
    val hasActivityHistory = snapshot.history.topEvents.isNotEmpty()
    val componentsByUid = remember(snapshot.readAtMs, snapshot.uids) {
        snapshot.uids.associate { it.uid to it.components }
    }

    LaunchedEffect(periodKind, customStartMs, customEndMs) {
        expandedLabel = null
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
            text = "Apps",
            style = PdType.Headline.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(PdDimens.smallGap))
        BasicText(
            text = secondaryText(analysis),
            style = PdType.Secondary.copy(color = PdColors.Secondary),
        )
        if (fallback != null) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = analysis?.note
                    ?: "No valid unplug snapshot was saved for this period, so estimated app use is unknown for the full period.",
                style = PdType.Secondary.copy(color = PdColors.Secondary),
            )
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "Showing estimated app use from the current battery cycle instead: ${secondaryText(fallback)}",
                style = PdType.Secondary.copy(color = PdColors.Secondary),
            )
        }

        Spacer(Modifier.height(22.dp))
        BasicText(
            text = "Estimated battery use",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        if (shown?.appDataStartMs != null && shown.appDataEndMs != null) {
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "App data from saved snapshots: ${formatSnapshotTime(shown.appDataStartMs)} to ${formatSnapshotTime(shown.appDataEndMs)}.",
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
        }
        Spacer(Modifier.height(6.dp))

        when {
            shown == null -> {
                BasicText(
                    text = "Unknown",
                    style = PdType.AppName.copy(color = PdColors.Secondary),
                )
            }

            !shown.appsKnown -> {
                BasicText(
                    text = shown.note
                        ?: "Estimated app usage is unknown for this period.",
                    style = PdType.Secondary.copy(color = PdColors.Secondary),
                )
            }

            shown.allApps.isEmpty() -> {
                BasicText(
                    text = "No estimated app usage in this period.",
                    style = PdType.AppName.copy(color = PdColors.Secondary),
                )
            }

            else -> {
                val groups = remember(shown, context) {
                    groupAppsByLabel(context, shown.allApps)
                }
                val totalPower = groups.sumOf { it.powerMah }
                BasicText(
                    text = buildString {
                        append("About ${formatMah(totalPower)} estimated across ")
                        append(groups.size)
                        append(if (groups.size == 1) " app. " else " apps. ")
                        append("Percentages are shares of estimated app use. Tap an app for details, screen time, and open count.")
                    },
                    style = PdType.Secondary.copy(color = PdColors.Secondary),
                )
                Spacer(Modifier.height(6.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    for (group in groups) {
                        val percent = if (totalPower > 0.0) {
                            (group.powerMah / totalPower * 100.0).roundToInt().coerceIn(0, 100)
                        } else {
                            0
                        }
                        val expanded = expandedLabel == group.label
                        val activities = group.uids.map { activityByUid[it] }
                        val activityKnown = hasActivityHistory && shown.startMs != null && shown.endMs != null
                        val screenTimeMs = if (activityKnown) {
                            activities.sumOf { it?.foregroundMs ?: 0L }
                        } else null
                        val openCount = if (activityKnown) {
                            activities.sumOf { it?.openCount ?: 0 }
                        } else null
                        AppListRow(
                            context = context,
                            label = group.label,
                            powerMah = group.powerMah,
                            percent = percent,
                            screenOffMah = group.screenOffMah,
                            screenTimeMs = screenTimeMs,
                            openCount = openCount,
                            components = AppBreakdownAnalyzer.aggregate(componentsByUid, group.uids),
                            uids = group.uids,
                            expanded = expanded,
                            onStopApp = onStopApp,
                            onToggle = {
                                expandedLabel = if (expanded) null else group.label
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun groupAppsByLabel(context: Context, apps: List<AppUsage>): List<AppGroup> {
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
        .map { (label, values) -> AppGroup(label, values.first, values.second, values.third) }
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

@Composable
private fun AppListRow(
    context: Context,
    label: String,
    powerMah: Double,
    percent: Int,
    screenOffMah: Double,
    screenTimeMs: Long?,
    openCount: Int?,
    components: Map<String, Double>,
    uids: List<Int>,
    expanded: Boolean,
    onStopApp: suspend (List<String>) -> StopAppResult,
    onToggle: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg = if (pressed) PdColors.Surface else Color.Transparent
    val scope = rememberCoroutineScope()
    val packages = remember(uids, context) { stopPackages(context, uids) }
    var confirming by remember(label) { mutableStateOf(false) }
    var busy by remember(label) { mutableStateOf(false) }
    var stopMessage by remember(label) { mutableStateOf<String?>(null) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onToggle,
            )
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .padding(horizontal = 4.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = label,
                style = PdType.AppName.copy(color = PdColors.Text),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            BasicText(
                text = "$percent%",
                style = PdType.AppPercent.copy(color = PdColors.Text, textAlign = TextAlign.End),
            )
        }
        if (expanded) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = "Estimated battery use: ${formatMah(powerMah)} ($percent% of estimated app use).",
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
            if (screenOffMah >= 0.005) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = "Estimated while the screen was off: ${formatMah(screenOffMah)}.",
                    style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                )
            } else {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = "No screen-off use estimated for this app.",
                    style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                )
            }
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = if (screenTimeMs != null && openCount != null) {
                    "Screen time: ${formatActivityDuration(screenTimeMs)}. Opened: $openCount ${if (openCount == 1) "time" else "times"}."
                } else {
                    "Screen time and open count: Unknown for this period."
                },
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
            val breakdown = remember(components) { AppBreakdownAnalyzer.analyze(components) }
            Spacer(Modifier.height(2.dp))
            if (breakdown.components.isEmpty()) {
                BasicText(
                    text = "Component breakdown: Unknown for this app.",
                    style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                )
            } else {
                BasicText(
                    text = "Estimated breakdown since last charge: " +
                        breakdown.components.take(4).joinToString(", ") {
                            "${it.label} ${it.percent}% (${formatMah(it.mah)})"
                        } + ".",
                    style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                )
                if (breakdown.likelyReason != null) {
                    BasicText(
                        text = "Likely reason: ${breakdown.likelyReason}.",
                        style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                    )
                }
            }
            if (packages.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                if (!confirming) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable(
                                enabled = !busy,
                                role = Role.Button,
                            ) {
                                confirming = true
                                stopMessage = null
                            },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicText(
                            text = "Stop app",
                            style = PdType.ColumnTitle.copy(color = PdColors.Text),
                        )
                    }
                } else {
                    BasicText(
                        text = "Stopping this app closes it and its notifications may not arrive until you open it again.",
                        style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(enabled = !busy, role = Role.Button) {
                                    busy = true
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
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = if (busy) "Stopping..." else "Confirm stop",
                                style = PdType.ColumnTitle.copy(color = PdColors.Text),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(enabled = !busy, role = Role.Button) {
                                    confirming = false
                                    stopMessage = null
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = "Cancel",
                                style = PdType.ColumnTitle.copy(color = PdColors.Secondary),
                            )
                        }
                    }
                }
                if (stopMessage != null) {
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = stopMessage!!,
                        style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                    )
                }
            }
        }
    }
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
