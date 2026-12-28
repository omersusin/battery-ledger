package com.pildefteri.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.pildefteri.app.core.AlarmEntry
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PeriodKind
import com.pildefteri.app.core.SleepAnalyzer
import com.pildefteri.app.core.SleepCause

@Composable
internal fun SleepTab(
    snapshot: DeviceSnapshot,
    analysis: PeriodAnalysis?,
    periodKind: PeriodKind,
    customStartMs: Long,
    customEndMs: Long,
    refreshNote: String? = null,
    onPeriodSelected: (PeriodKind) -> Unit,
    onCustomSelected: (Long, Long) -> Unit,
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val sleep = remember(snapshot.readAtMs, analysis?.startMs, analysis?.endMs) {
        SleepAnalyzer.analyze(snapshot, analysis?.startMs, analysis?.endMs)
    }
    var expandedCause by rememberSaveable { mutableStateOf<String?>(null) }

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
            text = "Sleep",
            style = PdType.Headline.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(PdDimens.smallGap))
        BasicText(
            text = secondaryText(analysis),
            style = PdType.Secondary.copy(color = PdColors.Secondary),
        )

        Spacer(Modifier.height(20.dp))
        if (sleep.note != null) {
            BasicText(
                text = sleep.note,
                style = PdType.Secondary.copy(color = PdColors.Secondary),
            )
            return@Column
        }
        SleepStatRow("Deep sleep", formatSleepDuration(sleep.deepSleepMs))
        SleepStatRow("Awake, screen off", formatSleepDuration(sleep.awakeScreenOffMs))
        SleepStatRow("Wakes", sleep.wakeCount.toString())

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "What woke the phone",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Background wakes ranked by screen-off awake time. Tap a cause for raw history names.",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
        Spacer(Modifier.height(8.dp))
        if (sleep.causes.isEmpty()) {
            BasicText(
                text = "No wake events found in this period.",
                style = PdType.AppName.copy(color = PdColors.Secondary),
            )
        } else {
            for (cause in sleep.causes) {
                SleepCauseRow(
                    cause = cause,
                    expanded = expandedCause == cause.label,
                    onToggle = {
                        expandedCause = if (expandedCause == cause.label) null else cause.label
                    },
                )
            }
        }

        if (sleep.screenOnCauses.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            BasicText(
                text = "Screen-on wakes",
                style = PdType.ColumnTitle.copy(color = PdColors.Text),
            )
            Spacer(Modifier.height(4.dp))
            for (cause in sleep.screenOnCauses.take(4)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = cause.label,
                        style = PdType.AppName.copy(color = PdColors.Text),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicText(
                        text = "${cause.count} ${if (cause.count == 1) "time" else "times"}, ${formatSleepDuration(cause.awakeMs)}",
                        style = PdType.ColumnPercent.copy(color = PdColors.Secondary, textAlign = TextAlign.End),
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Wakelocks",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Top app and kernel wakelocks from Android battery stats when data was loaded. Time and count are since the last charge.",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
        Spacer(Modifier.height(8.dp))
        BasicText(
            text = "App wakelocks",
            style = PdType.ColumnTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(4.dp))
        val partialLocks = remember(snapshot.readAtMs, snapshot.partialWakeLocks) {
            snapshot.partialWakeLocks.sortedByDescending { it.runningMs }.take(5)
        }
        if (partialLocks.isEmpty()) {
            BasicText(
                text = "No app wakelock data.",
                style = PdType.AppName.copy(color = PdColors.Secondary),
            )
        } else {
            for (lock in partialLocks) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = lock.uid?.let { appLabel(context, it) } ?: "Android system",
                            style = PdType.AppName.copy(color = PdColors.Text),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        BasicText(
                            text = "${formatAlarmRunning(lock.runningMs)}, ${lock.count} ${if (lock.count == 1) "time" else "times"}",
                            style = PdType.ColumnPercent.copy(color = PdColors.Secondary, textAlign = TextAlign.End),
                        )
                    }
                    BasicText(
                        text = lock.name,
                        style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        BasicText(
            text = "Kernel wakelocks",
            style = PdType.ColumnTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(4.dp))
        val kernelLocks = remember(snapshot.readAtMs, snapshot.kernelWakeLocks) {
            snapshot.kernelWakeLocks.sortedByDescending { it.runningMs }.take(5)
        }
        if (kernelLocks.isEmpty()) {
            BasicText(
                text = "No kernel wakelock data.",
                style = PdType.AppName.copy(color = PdColors.Secondary),
            )
        } else {
            for (lock in kernelLocks) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = lock.name,
                        style = PdType.AppName.copy(color = PdColors.Text),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicText(
                        text = "${formatAlarmRunning(lock.runningMs)}, ${lock.count} ${if (lock.count == 1) "time" else "times"}",
                        style = PdType.ColumnPercent.copy(color = PdColors.Secondary, textAlign = TextAlign.End),
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        BasicText(
            text = "Alarms",
            style = PdType.SectionTitle.copy(color = PdColors.Text),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "Top alarms from Android alarm manager when data was loaded. Running time and wakeups are since boot.",
            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
        )
        Spacer(Modifier.height(8.dp))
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
                style = PdType.AppName.copy(color = PdColors.Secondary),
            )
        } else {
            for (alarm in alarmRows) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = appLabel(context, alarm.uid),
                            style = PdType.AppName.copy(color = PdColors.Text),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        BasicText(
                            text = "${alarm.alarms} ${if (alarm.alarms == 1) "alarm" else "alarms"}, ${alarm.wakeups} ${if (alarm.wakeups == 1) "wakeup" else "wakeups"}",
                            style = PdType.ColumnPercent.copy(
                                color = PdColors.Secondary,
                                textAlign = TextAlign.End,
                            ),
                        )
                    }
                    if (!alarm.name.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            text = alarm.name,
                            style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = "Running ${formatAlarmRunning(alarm.runningMs)}",
                        style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
                    )
                }
            }
        }
    }
}

@Composable
private fun SleepStatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = PdType.AppName.copy(color = PdColors.Secondary),
            modifier = Modifier.weight(1f),
        )
        BasicText(
            text = value,
            style = PdType.Duration.copy(color = PdColors.Text, textAlign = TextAlign.End),
        )
    }
}

@Composable
private fun SleepCauseRow(
    cause: SleepCause,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg = if (pressed) PdColors.Surface else Color.Transparent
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
                text = cause.label,
                style = PdType.AppName.copy(color = PdColors.Text),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            BasicText(
                text = "${cause.count} times, ${formatSleepDuration(cause.awakeMs)} awake",
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary, textAlign = TextAlign.End),
            )
        }
        if (expanded) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = if (cause.rawReasons.isEmpty()) {
                    "No raw history name recorded."
                } else {
                    "Raw history names: ${cause.rawReasons.joinToString(", ")}"
                },
                style = PdType.ColumnPercent.copy(color = PdColors.Secondary),
            )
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
