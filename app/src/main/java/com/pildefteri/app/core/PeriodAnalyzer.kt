package com.pildefteri.app.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class PeriodKind {
    UNPLUGGED,
    FULL_CHARGE,
    CUSTOM,
}

data class PeriodSelection(
    val kind: PeriodKind = PeriodKind.UNPLUGGED,
    val customStartMs: Long? = null,
    val customEndMs: Long? = null,
)

data class StateSegment(
    val startMs: Long,
    val endMs: Long,
    val state: PowerState,
)

data class TimeSegment(
    val startMs: Long,
    val endMs: Long,
)

data class AppShare(
    val uid: Int,
    val powerMah: Double,
    val percent: Int,
)

data class AppUsage(
    val uid: Int,
    val powerMah: Double,
    val percent: Int,
    val screenOffMah: Double,
)

data class PeriodAnalysis(
    val kind: PeriodKind,
    val startMs: Long?,
    val endMs: Long?,
    val requestedStartMs: Long? = null,
    val dataStartsAtMs: Long? = null,
    val startLevel: Int?,
    val endLevel: Int?,
    val dropPct: Int?,
    val screenOnMs: Long?,
    val awakeScreenOffMs: Long?,
    val deepSleepMs: Long?,
    val screenOnBatteryPct: Int?,
    val awakeScreenOffBatteryPct: Int?,
    val deepSleepBatteryPct: Int?,
    val majorityState: PowerState?,
    val levelSeries: List<HistoryLevelPoint>,
    val stateSegments: List<StateSegment>,
    val appsKnown: Boolean,
    val allApps: List<AppUsage> = emptyList(),
    val topApps: List<AppShare>,
    val screenOffTopApp: AppShare?,
    val screenOffAppsKnown: Boolean,
    val isCharging: Boolean = false,
    val endedAtPlugIn: Boolean = false,
    val fullChargeConfirmed: Boolean? = null,
    val chargingSegments: List<TimeSegment> = emptyList(),
    val estimatedEmptyAtMs: Long? = null,
    val note: String? = null,
    val majorityDrainState: PowerState? = null,
    val screenOnRateMahPerHour: Double? = null,
    val awakeScreenOffRateMahPerHour: Double? = null,
    val deepSleepRateMahPerHour: Double? = null,
    val screenOnRatePctPerHour: Double? = null,
    val awakeScreenOffRatePctPerHour: Double? = null,
    val deepSleepRatePctPerHour: Double? = null,
    val screenOnDrainMah: Double? = null,
    val awakeScreenOffDrainMah: Double? = null,
    val deepSleepDrainMah: Double? = null,
    val appDataStartMs: Long? = null,
    val appDataEndMs: Long? = null,
)

object PeriodAnalyzer {

    fun isCurrentlyCharging(snapshot: DeviceSnapshot): Boolean {
        val status = snapshot.battery.status
        if (status == BATTERY_STATUS_CHARGING || status == BATTERY_STATUS_FULL) return true
        if (status == BATTERY_STATUS_DISCHARGING || status == BATTERY_STATUS_NOT_CHARGING) return false
        return snapshot.history.statePoints.lastOrNull()?.charging == true
    }

    fun findPlugInAfter(snapshot: DeviceSnapshot, startMs: Long): Long? =
        snapshot.history.statePoints.firstOrNull { it.timeMs > startMs && it.charging }?.timeMs

    fun findLastConfirmedUnplug(snapshot: DeviceSnapshot, endNowMs: Long): Long? {
        val points = snapshot.history.statePoints
        if (points.isEmpty()) return null
        var charging = points.first().charging
        var offStart: Long? = null
        var lastConfirmed: Long? = null
        for (i in 1 until points.size) {
            val p = points[i]
            if (p.charging == charging) continue
            if (charging && !p.charging) {
                offStart = p.timeMs
            } else if (!charging && p.charging && offStart != null) {
                if (p.timeMs - offStart > UNPLUG_CONFIRM_MS) lastConfirmed = offStart
                offStart = null
            }
            charging = p.charging
        }
        if (offStart != null && endNowMs - offStart > UNPLUG_CONFIRM_MS) {
            lastConfirmed = offStart
        }
        return lastConfirmed
    }

    fun analyze(
        snapshot: DeviceSnapshot,
        selection: PeriodSelection,
        latestUnplug: StoredSnapshot?,
        customStartSnapshot: StoredSnapshot?,
        customEndSnapshot: StoredSnapshot?,
        nowMs: Long,
        unplugEndSnapshot: StoredSnapshot? = null,
    ): PeriodAnalysis {
        val currentCycleStart = snapshot.summary.startClockMs
        val endNow = snapshot.readAtMs
        val chargingNow = isCurrentlyCharging(snapshot)

        var startMs: Long? = null
        var endMs: Long? = endNow
        var requestedStartMs: Long? = null
        var dataStartsAtMs: Long? = null
        var baseline: StoredSnapshot? = null
        var endSnapshotOverride: StoredSnapshot? = null
        var appBaselineValid = false
        var endedAtPlugIn = false
        var fullChargeConfirmed: Boolean? = null

        when (selection.kind) {
            PeriodKind.UNPLUGGED -> {
                val confirmedEventMs = findLastConfirmedUnplug(snapshot, endNow)
                if (latestUnplug != null &&
                    (confirmedEventMs == null || confirmedEventMs <= latestUnplug.ts + 90_000L)
                ) {
                    startMs = latestUnplug.ts
                    baseline = latestUnplug
                    appBaselineValid = latestUnplug.uids.isNotEmpty() &&
                        latestUnplug.cycleStartMs != null &&
                        latestUnplug.cycleStartMs == currentCycleStart
                } else if (confirmedEventMs != null) {
                    startMs = confirmedEventMs
                    baseline = null
                } else if (latestUnplug != null) {
                    startMs = latestUnplug.ts
                    baseline = latestUnplug
                    appBaselineValid = latestUnplug.uids.isNotEmpty() &&
                        latestUnplug.cycleStartMs != null &&
                        latestUnplug.cycleStartMs == currentCycleStart
                }
                endMs = endNow
                if (chargingNow && startMs != null) {
                    val plugInMs = findPlugInAfter(snapshot, startMs)
                    if (plugInMs != null && plugInMs > startMs && plugInMs <= endNow) {
                        endMs = plugInMs
                        endedAtPlugIn = true
                        endSnapshotOverride = unplugEndSnapshot?.takeIf {
                            it.ts > startMs && it.ts <= plugInMs
                        }
                    }
                }
            }

            PeriodKind.FULL_CHARGE -> {
                startMs = currentCycleStart
                endMs = endNow
                baseline = null
                appBaselineValid = snapshot.uids.isNotEmpty() && currentCycleStart != null
            }

            PeriodKind.CUSTOM -> {
                val requestedStart = selection.customStartMs
                val requestedEnd = selection.customEndMs
                if (requestedStart == null || requestedEnd == null || requestedEnd <= requestedStart) {
                    return emptyAnalysis(selection, "Select a valid start and end for the custom period.")
                }
                val clampedEnd = minOf(requestedEnd, endNow)
                val clampedStart = minOf(requestedStart, clampedEnd)
                requestedStartMs = clampedStart
                val historyStart = listOfNotNull(
                    snapshot.history.levelPoints.firstOrNull()?.timeMs,
                    snapshot.history.statePoints.firstOrNull()?.timeMs,
                ).minOrNull()
                if (historyStart != null && clampedStart < historyStart - 3_000L) {
                    if (clampedEnd <= historyStart + 3_000L) {
                        return emptyAnalysis(
                            selection,
                            "No battery history is available for this period.",
                        ).copy(requestedStartMs = clampedStart, endMs = clampedEnd)
                    }
                    startMs = historyStart
                    dataStartsAtMs = historyStart
                } else {
                    startMs = clampedStart
                }
                endMs = clampedEnd
                val startSnap = customStartSnapshot
                val isNearNow = requestedEnd >= endNow - 120_000L
                val endSnap = if (isNearNow) null else customEndSnapshot
                endSnapshotOverride = endSnap
                val startCycle = startSnap?.cycleStartMs
                val endCycle = if (isNearNow) currentCycleStart else endSnap?.cycleStartMs
                val endDataMs = if (isNearNow) endNow else endSnap?.ts
                val startOffsetOk = startSnap != null &&
                    abs(clampedStart - startSnap.ts) <= APP_SNAPSHOT_MAX_OFFSET_MS
                val endOffsetOk = endDataMs != null &&
                    abs(clampedEnd - endDataMs) <= APP_SNAPSHOT_MAX_OFFSET_MS
                appBaselineValid = startSnap != null &&
                    startSnap.uids.isNotEmpty() &&
                    startCycle != null &&
                    startCycle == endCycle &&
                    startOffsetOk &&
                    endOffsetOk &&
                    (isNearNow || (endSnap != null && endSnap.uids.isNotEmpty()))
                baseline = startSnap
            }
        }

        if (startMs == null || endMs == null || endMs <= startMs) {
            return emptyAnalysis(
                selection,
                if (selection.kind == PeriodKind.UNPLUGGED) {
                    "Unplug time was not found."
                } else {
                    "Period time was not found."
                },
            )
        }

        val start = startMs
        val end = endMs

        val startLevel = when {
            selection.kind == PeriodKind.UNPLUGGED && baseline != null && start == baseline.ts ->
                baseline.batteryLevel ?: levelAt(snapshot.history.levelPoints, start)
            else -> levelAt(snapshot.history.levelPoints, start)
        }
        if (selection.kind == PeriodKind.FULL_CHARGE) {
            fullChargeConfirmed = startLevel == 100
        }
        val endLevel = if (end >= endNow) {
            snapshot.battery.level ?: levelAt(snapshot.history.levelPoints, end)
        } else {
            levelAt(snapshot.history.levelPoints, end)
        }

        val dropPct = sumOfLevelDrops(
            points = snapshot.history.levelPoints,
            startMs = start,
            endMs = end,
            startLevel = startLevel,
            endLevel = endLevel,
        )

        val stateResult = buildStateSegments(snapshot.history.statePoints, start, end)
        val segments = stateResult.segments
        val durations = stateResult.durations

        val stateDrain = estimateStateDrain(
            snapshot = snapshot,
            segments = segments,
            startMs = start,
            endMs = end,
            kind = selection.kind,
        )
        val totalDrop = dropPct?.toDouble() ?: 0.0
        val nonChargingMs = durations?.let {
            (it[PowerState.SCREEN_ON] ?: 0L) +
                (it[PowerState.AWAKE_SCREEN_OFF] ?: 0L) +
                (it[PowerState.DEEP_SLEEP] ?: 0L)
        }
        val sharesReliable = stateResult.known &&
            durations != null &&
            stateDrain.sharesReliable &&
            (dropPct ?: 0) >= MIN_SPLIT_DROP_PCT.toInt() &&
            (nonChargingMs ?: 0L) >= MIN_SPLIT_DURATION_MS
        val shareTotal = stateDrain.shareDrain.values.filterNotNull().sum()
        fun reliableStatePct(state: PowerState): Int? {
            if (!sharesReliable) return null
            val stateDuration = durations?.get(state) ?: 0L
            if (stateDuration < MIN_STATE_SPLIT_DURATION_MS) return null
            val value = stateDrain.shareDrain[state] ?: return null
            if (shareTotal <= 0.0) return null
            return pct(value, shareTotal)
        }
        val screenOnPct = reliableStatePct(PowerState.SCREEN_ON)
        val awakeOffPct = reliableStatePct(PowerState.AWAKE_SCREEN_OFF)
        val deepSleepPct = reliableStatePct(PowerState.DEEP_SLEEP)
        val majority = if (stateResult.known && nonChargingMs != null && nonChargingMs > 0L) {
            durations?.maxByOrNull { it.value }?.key
        } else null
        val majorityDrainState = if (sharesReliable) {
            val top = PowerState.entries.mapNotNull { state ->
                val duration = durations?.get(state) ?: 0L
                if (duration < MIN_STATE_SPLIT_DURATION_MS) return@mapNotNull null
                val value = stateDrain.shareDrain[state] ?: return@mapNotNull null
                state to value
            }.maxByOrNull { it.second }
            if (top != null && shareTotal > 0.0 && top.second / shareTotal > 0.5) top.first else null
        } else null

        val levelSeries = buildLevelSeries(
            points = snapshot.history.levelPoints,
            startMs = start,
            endMs = end,
            startLevel = startLevel,
            endLevel = endLevel,
        )
        val chargingSegments = buildChargingSegments(snapshot.history.statePoints, start, end)
        val endsNearNow = end >= endNow - NOW_TOLERANCE_MS
        val canEstimate = endsNearNow && !chargingNow
        val estimatedEmptyAtMs = if (
            canEstimate && endLevel != null && stateResult.known && nonChargingMs != null &&
            nonChargingMs >= 15L * 60_000L && totalDrop > 0.0
        ) {
            val hours = nonChargingMs / 3_600_000.0
            val ratePctPerHour = totalDrop / hours
            if (ratePctPerHour > 0.0) {
                end + ((endLevel / ratePctPerHour) * 3_600_000.0).toLong()
            } else null
        } else null

        val currentUidMap = snapshot.uids.associate { it.uid to it.powerMah }
        val currentScreenOffMap = snapshot.uids
            .filter { it.screenOffMah > 0.0 }
            .associate { it.uid to it.screenOffMah }

        val appShares: List<AppShare>
        val allApps: List<AppUsage>
        val screenOffTop: AppShare?
        val appsKnown: Boolean
        var appsNote: String? = null
        var appDataStartMs: Long? = null
        var appDataEndMs: Long? = null

        when (selection.kind) {
            PeriodKind.FULL_CHARGE -> {
                appsKnown = appBaselineValid
                allApps = if (appsKnown) {
                    appUsages(currentUidMap, emptyMap(), currentScreenOffMap, emptyMap())
                } else emptyList()
                appShares = sharesFrom(allApps)
                screenOffTop = if (appsKnown) topShare(currentScreenOffMap, emptyMap()) else null
            }

            PeriodKind.UNPLUGGED -> {
                val endSnap = endSnapshotOverride
                val endValid = if (!chargingNow) {
                    true
                } else {
                    endedAtPlugIn && endSnap != null && baseline != null &&
                        endSnap.ts > baseline.ts &&
                        endSnap.cycleStartMs == baseline.cycleStartMs &&
                        endSnap.uids.isNotEmpty()
                }
                appsKnown = appBaselineValid && baseline != null && endValid
                if (appsKnown) {
                    val endUids = if (chargingNow) endSnap!!.uids else currentUidMap
                    val endScreenOff = if (chargingNow) endSnap!!.screenOffUids else currentScreenOffMap
                    allApps = appUsages(
                        endUids,
                        baseline!!.uids,
                        endScreenOff,
                        baseline!!.screenOffUids,
                    )
                    appShares = sharesFrom(allApps)
                    screenOffTop = topShare(endScreenOff, baseline!!.screenOffUids)
                } else {
                    allApps = emptyList()
                    appShares = emptyList()
                    screenOffTop = null
                    appsNote = when {
                        baseline == null ->
                            "No valid unplug snapshot was saved for this period, so estimated app use is unknown."
                        baseline.uids.isEmpty() ->
                            "The unplug snapshot has no app data, so estimated app use is unknown."
                        baseline.cycleStartMs == null || baseline.cycleStartMs != currentCycleStart ->
                            "The unplug snapshot is from a different battery stats cycle, so estimated app use is unknown."
                        chargingNow ->
                            "No app snapshot was saved before charging started, so estimated app use is unknown."
                        else -> "Estimated app usage is unknown for this period."
                    }
                }
            }

            PeriodKind.CUSTOM -> {
                val nearNow = end >= endNow - 120_000L
                val dataStart = baseline?.ts
                val dataEnd = if (nearNow) snapshot.readAtMs else endSnapshotOverride?.ts
                val startOffsetOk = dataStart != null &&
                    abs(start - dataStart) <= APP_SNAPSHOT_MAX_OFFSET_MS
                val endOffsetOk = dataEnd != null &&
                    abs(end - dataEnd) <= APP_SNAPSHOT_MAX_OFFSET_MS
                val endCycle = if (nearNow) currentCycleStart else endSnapshotOverride?.cycleStartMs
                appsKnown = appBaselineValid && baseline != null && startOffsetOk && endOffsetOk
                if (appsKnown) {
                    val endUids = if (nearNow) {
                        currentUidMap
                    } else {
                        endSnapshotOverride?.uids ?: emptyMap()
                    }
                    val endScreenOff = if (nearNow) {
                        currentScreenOffMap
                    } else {
                        endSnapshotOverride?.screenOffUids ?: emptyMap()
                    }
                    appDataStartMs = dataStart
                    appDataEndMs = dataEnd
                    allApps = appUsages(endUids, baseline!!.uids, endScreenOff, baseline!!.screenOffUids)
                    appShares = sharesFrom(allApps)
                    screenOffTop = topShare(endScreenOff, baseline!!.screenOffUids)
                } else {
                    allApps = emptyList()
                    appShares = emptyList()
                    screenOffTop = null
                    appsNote = when {
                        baseline == null ->
                            "No saved battery snapshot at the selected start, so estimated app use is unknown."
                        baseline.uids.isEmpty() ->
                            "The saved snapshot near the selected start has no app data, so estimated app use is unknown."
                        dataEnd == null ->
                            "No saved battery snapshot at the selected end, so estimated app use is unknown."
                        !startOffsetOk && !endOffsetOk ->
                            "The nearest saved snapshots are more than 15 minutes from the selected period, so estimated app use is unknown."
                        !startOffsetOk ->
                            "The nearest saved snapshot is more than 15 minutes before the selected start, so estimated app use is unknown."
                        !endOffsetOk ->
                            "The nearest saved snapshot is more than 15 minutes before the selected end, so estimated app use is unknown."
                        !nearNow && endSnapshotOverride?.uids.isNullOrEmpty() ->
                            "The saved snapshot near the selected end has no app data, so estimated app use is unknown."
                        baseline.cycleStartMs == null || baseline.cycleStartMs != endCycle ->
                            "The saved snapshots are from different battery stats cycles, so estimated app use is unknown."
                        else -> "Estimated app use is unknown for this period."
                    }
                }
            }
        }

        return PeriodAnalysis(
            kind = selection.kind,
            startMs = start,
            endMs = end,
            requestedStartMs = requestedStartMs,
            dataStartsAtMs = dataStartsAtMs,
            startLevel = startLevel,
            endLevel = endLevel,
            dropPct = dropPct,
            screenOnMs = durations?.get(PowerState.SCREEN_ON),
            awakeScreenOffMs = durations?.get(PowerState.AWAKE_SCREEN_OFF),
            deepSleepMs = durations?.get(PowerState.DEEP_SLEEP),
            screenOnBatteryPct = screenOnPct,
            awakeScreenOffBatteryPct = awakeOffPct,
            deepSleepBatteryPct = deepSleepPct,
            majorityState = majority,
            majorityDrainState = majorityDrainState,
            screenOnRateMahPerHour = stateDrain.mahPerHour[PowerState.SCREEN_ON],
            awakeScreenOffRateMahPerHour = stateDrain.mahPerHour[PowerState.AWAKE_SCREEN_OFF],
            deepSleepRateMahPerHour = stateDrain.mahPerHour[PowerState.DEEP_SLEEP],
            screenOnRatePctPerHour = stateDrain.pctPerHour[PowerState.SCREEN_ON],
            awakeScreenOffRatePctPerHour = stateDrain.pctPerHour[PowerState.AWAKE_SCREEN_OFF],
            deepSleepRatePctPerHour = stateDrain.pctPerHour[PowerState.DEEP_SLEEP],
            screenOnDrainMah = stateDrain.estimatedDrainMah[PowerState.SCREEN_ON],
            awakeScreenOffDrainMah = stateDrain.estimatedDrainMah[PowerState.AWAKE_SCREEN_OFF],
            deepSleepDrainMah = stateDrain.estimatedDrainMah[PowerState.DEEP_SLEEP],
            levelSeries = levelSeries,
            stateSegments = segments,
            appsKnown = appsKnown,
            allApps = allApps,
            topApps = appShares,
            screenOffTopApp = screenOffTop,
            screenOffAppsKnown = appsKnown,
            isCharging = chargingNow,
            endedAtPlugIn = endedAtPlugIn,
            fullChargeConfirmed = fullChargeConfirmed,
            chargingSegments = chargingSegments,
            estimatedEmptyAtMs = estimatedEmptyAtMs,
            note = appsNote,
            appDataStartMs = appDataStartMs,
            appDataEndMs = appDataEndMs,
        )
    }

    private fun emptyAnalysis(selection: PeriodSelection, note: String): PeriodAnalysis =
        PeriodAnalysis(
            kind = selection.kind,
            startMs = null,
            endMs = null,
            startLevel = null,
            endLevel = null,
            dropPct = null,
            screenOnMs = null,
            awakeScreenOffMs = null,
            deepSleepMs = null,
            screenOnBatteryPct = null,
            awakeScreenOffBatteryPct = null,
            deepSleepBatteryPct = null,
            majorityState = null,
            levelSeries = emptyList(),
            stateSegments = emptyList(),
            appsKnown = false,
            topApps = emptyList(),
            screenOffTopApp = null,
            screenOffAppsKnown = false,
            note = note,
        )

    private data class StateBuildResult(
        val segments: List<StateSegment>,
        val durations: Map<PowerState, Long>?,
        val known: Boolean,
    )

    private fun sumOfLevelDrops(
        points: List<HistoryLevelPoint>,
        startMs: Long,
        endMs: Long,
        startLevel: Int?,
        endLevel: Int?,
    ): Int? {
        val startLvl = startLevel ?: return null
        val endLvl = endLevel ?: return null
        var prevLevel = startLvl
        var drops = 0
        for (p in points) {
            if (p.timeMs <= startMs) continue
            if (p.timeMs >= endMs) break
            if (p.level < prevLevel) drops += prevLevel - p.level
            prevLevel = p.level
        }
        if (endLvl < prevLevel) drops += prevLevel - endLvl
        return drops
    }

    private fun buildStateSegments(
        points: List<HistoryStatePoint>,
        startMs: Long,
        endMs: Long,
    ): StateBuildResult {
        if (points.isEmpty()) {
            return StateBuildResult(emptyList(), null, false)
        }
        val first = points.first().timeMs
        if (startMs < first - 3_000L) {
            return StateBuildResult(emptyList(), null, false)
        }
        val effectiveStart = max(startMs, first)
        val startPoint = stateAtPoint(points, effectiveStart) ?: points.first()
        var currentState: PowerState? = if (startPoint.charging) null else stateOf(startPoint)
        var cursor = effectiveStart
        val segments = ArrayList<StateSegment>()
        for (p in points) {
            if (p.timeMs <= effectiveStart) continue
            if (p.timeMs >= endMs) break
            val newState = if (p.charging) null else stateOf(p)
            if (newState != currentState) {
                if (currentState != null && p.timeMs > cursor) {
                    segments.add(StateSegment(cursor, p.timeMs, currentState))
                }
                cursor = p.timeMs
                currentState = newState
            }
        }
        if (currentState != null && endMs > cursor) {
            segments.add(StateSegment(cursor, endMs, currentState))
        }
        val durations = LinkedHashMap<PowerState, Long>()
        for (seg in segments) {
            durations[seg.state] = (durations[seg.state] ?: 0L) + (seg.endMs - seg.startMs)
        }
        for (state in PowerState.entries) durations.putIfAbsent(state, 0L)
        return StateBuildResult(segments, durations, true)
    }

    private fun buildChargingSegments(
        points: List<HistoryStatePoint>,
        startMs: Long,
        endMs: Long,
    ): List<TimeSegment> {
        if (points.isEmpty()) return emptyList()
        val first = points.first().timeMs
        if (startMs < first - 3_000L) return emptyList()
        val effectiveStart = max(startMs, first)
        val startPoint = stateAtPoint(points, effectiveStart) ?: points.first()
        var charging = startPoint.charging
        var cursor = effectiveStart
        val out = ArrayList<TimeSegment>()
        for (p in points) {
            if (p.timeMs <= effectiveStart) continue
            if (p.timeMs >= endMs) break
            if (p.charging != charging) {
                if (charging && p.timeMs > cursor) out.add(TimeSegment(cursor, p.timeMs))
                cursor = p.timeMs
                charging = p.charging
            }
        }
        if (charging && endMs > cursor) out.add(TimeSegment(cursor, endMs))
        return out
    }

    private fun stateOf(p: HistoryStatePoint): PowerState = when {
        p.screenOn -> PowerState.SCREEN_ON
        p.running -> PowerState.AWAKE_SCREEN_OFF
        else -> PowerState.DEEP_SLEEP
    }

    private fun stateAtPoint(points: List<HistoryStatePoint>, timeMs: Long): HistoryStatePoint? {
        var lo = 0
        var hi = points.size - 1
        var found: HistoryStatePoint? = null
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (points[mid].timeMs <= timeMs) {
                found = points[mid]
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }

    private data class StateDrainResult(
        val mahPerHour: Map<PowerState, Double?>,
        val pctPerHour: Map<PowerState, Double?>,
        val estimatedDrainMah: Map<PowerState, Double?>,
        val shareDrain: Map<PowerState, Double?>,
        val sharesReliable: Boolean,
    )

    private fun estimateStateDrain(
        snapshot: DeviceSnapshot,
        segments: List<StateSegment>,
        startMs: Long,
        endMs: Long,
        kind: PeriodKind,
    ): StateDrainResult {
        val states = PowerState.entries
        val durationMs = LinkedHashMap<PowerState, Long>()
        val pureChargeMs = LinkedHashMap<PowerState, Long>()
        val pureChargeMah = LinkedHashMap<PowerState, Double>()
        val pureLevelMs = LinkedHashMap<PowerState, Long>()
        val pureLevelDropPct = LinkedHashMap<PowerState, Double>()
        for (state in states) {
            durationMs[state] = 0L
            pureChargeMs[state] = 0L
            pureChargeMah[state] = 0.0
            pureLevelMs[state] = 0L
            pureLevelDropPct[state] = 0.0
        }
        for (seg in segments) {
            durationMs[seg.state] = (durationMs[seg.state] ?: 0L) + (seg.endMs - seg.startMs)
        }

        val charges = snapshot.history.chargePoints
        for (i in 0 until charges.size - 1) {
            val a = charges[i]
            val b = charges[i + 1]
            if (a.timeMs < startMs || b.timeMs > endMs || b.timeMs <= a.timeMs) continue
            val drain = a.chargeMah - b.chargeMah
            if (drain <= 0) continue
            val state = segmentContaining(segments, a.timeMs, b.timeMs) ?: continue
            pureChargeMs[state] = (pureChargeMs[state] ?: 0L) + (b.timeMs - a.timeMs)
            pureChargeMah[state] = (pureChargeMah[state] ?: 0.0) + drain.toDouble()
        }

        val levels = snapshot.history.levelPoints
        for (i in 0 until levels.size - 1) {
            val a = levels[i]
            val b = levels[i + 1]
            if (a.timeMs < startMs || b.timeMs > endMs || b.timeMs <= a.timeMs) continue
            val drop = a.level - b.level
            if (drop <= 0) continue
            val state = segmentContaining(segments, a.timeMs, b.timeMs) ?: continue
            pureLevelMs[state] = (pureLevelMs[state] ?: 0L) + (b.timeMs - a.timeMs)
            pureLevelDropPct[state] = (pureLevelDropPct[state] ?: 0.0) + drop.toDouble()
        }

        val capacity = snapshot.summary.capacityMah ?: snapshot.battery.maxCapacityMah
        val summaryRatesMah = LinkedHashMap<PowerState, Double>()
        if (kind == PeriodKind.FULL_CHARGE) {
            val screenOnMs = durationMs[PowerState.SCREEN_ON] ?: 0L
            val screenOffMs = (durationMs[PowerState.AWAKE_SCREEN_OFF] ?: 0L) +
                (durationMs[PowerState.DEEP_SLEEP] ?: 0L)
            val summaryScreenOn = snapshot.summary.screenOnDischargeMah
            val summaryScreenOff = snapshot.summary.screenOffDischargeMah
            if (summaryScreenOn != null && screenOnMs >= MIN_PURE_RATE_MS) {
                summaryRatesMah[PowerState.SCREEN_ON] = summaryScreenOn / (screenOnMs / 3_600_000.0)
            }
            if (summaryScreenOff != null && screenOffMs >= MIN_PURE_RATE_MS) {
                val offStates = states.filter {
                    it != PowerState.SCREEN_ON && (durationMs[it] ?: 0L) >= MIN_PURE_RATE_MS
                }
                if (offStates.size == 1) {
                    summaryRatesMah[offStates.first()] = summaryScreenOff / (screenOffMs / 3_600_000.0)
                }
            }
        }

        val mahMap = LinkedHashMap<PowerState, Double?>()
        val pctMap = LinkedHashMap<PowerState, Double?>()
        val estMah = LinkedHashMap<PowerState, Double?>()
        val shareDrain = LinkedHashMap<PowerState, Double?>()
        for (state in states) {
            var mah: Double? = null
            var pct: Double? = null
            val summaryRate = summaryRatesMah[state]
            if (summaryRate != null && summaryRate > 0.0) {
                mah = summaryRate
                pct = if (capacity != null && capacity > 0.0) summaryRate / capacity * 100.0 else null
            }
            if (mah == null && pct == null) {
                val chargeMs = pureChargeMs[state] ?: 0L
                val levelMs = pureLevelMs[state] ?: 0L
                if (chargeMs >= MIN_PURE_RATE_MS) {
                    val rate = (pureChargeMah[state] ?: 0.0) / (chargeMs / 3_600_000.0)
                    if (rate > 0.0) {
                        mah = rate
                        pct = if (capacity != null && capacity > 0.0) rate / capacity * 100.0 else null
                    }
                } else if (levelMs >= MIN_PURE_RATE_MS) {
                    val rate = (pureLevelDropPct[state] ?: 0.0) / (levelMs / 3_600_000.0)
                    if (rate > 0.0) {
                        pct = rate
                        mah = if (capacity != null && capacity > 0.0) rate * capacity / 100.0 else null
                    }
                }
            }
            mahMap[state] = mah
            pctMap[state] = pct
            val hours = (durationMs[state] ?: 0L) / 3_600_000.0
            estMah[state] = when {
                mah != null -> mah * hours
                pct != null && capacity != null && capacity > 0.0 -> pct * capacity / 100.0 * hours
                hours == 0.0 -> 0.0
                else -> null
            }
            shareDrain[state] = when {
                pct != null -> pct * hours
                mah != null && capacity != null && capacity > 0.0 -> mah / capacity * 100.0 * hours
                else -> null
            }
        }
        val required = states.filter { (durationMs[it] ?: 0L) >= MIN_STATE_SPLIT_DURATION_MS }
        val sharesReliable = required.isNotEmpty() &&
            required.all { shareDrain[it] != null } &&
            shareDrain.values.filterNotNull().sum() > 0.0
        return StateDrainResult(mahMap, pctMap, estMah, shareDrain, sharesReliable)
    }

    private fun segmentContaining(
        segments: List<StateSegment>,
        fromMs: Long,
        toMs: Long,
    ): PowerState? {
        if (segments.isEmpty() || toMs < fromMs) return null
        var lo = 0
        var hi = segments.size - 1
        var candidate: StateSegment? = null
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (segments[mid].startMs <= fromMs) {
                candidate = segments[mid]
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        val seg = candidate ?: return null
        return if (seg.startMs <= fromMs && toMs <= seg.endMs) seg.state else null
    }

    private fun pct(value: Double, total: Double): Int? {
        if (total <= 0.0) return 0
        return (value / total * 100.0).roundToInt().coerceIn(0, 100)
    }

    private fun levelAt(points: List<HistoryLevelPoint>, timeMs: Long): Int? {
        var lo = 0
        var hi = points.size - 1
        var found: HistoryLevelPoint? = null
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (points[mid].timeMs <= timeMs) {
                found = points[mid]
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found?.level
    }

    private fun buildLevelSeries(
        points: List<HistoryLevelPoint>,
        startMs: Long,
        endMs: Long,
        startLevel: Int?,
        endLevel: Int?,
    ): List<HistoryLevelPoint> {
        if (points.isNotEmpty() && startMs < points.first().timeMs - 3_000L) {
            return emptyList()
        }
        if (startLevel == null && endLevel == null && points.isEmpty()) return emptyList()
        val out = ArrayList<HistoryLevelPoint>()
        if (startLevel != null) out.add(HistoryLevelPoint(startMs, startLevel))
        for (p in points) {
            if (p.timeMs > startMs && p.timeMs < endMs) {
                if (out.isNotEmpty() && out.last().level == p.level && p.timeMs <= out.last().timeMs) continue
                out.add(p)
            }
        }
        if (endLevel != null) {
            if (out.isEmpty() || out.last().timeMs < endMs) out.add(HistoryLevelPoint(endMs, endLevel))
        }
        if (out.size <= 2000) return out
        val sampled = ArrayList<HistoryLevelPoint>(2000)
        val step = (out.size - 1) / 1998.0
        var i = 0
        while (i < 1998) {
            val idx = (i * step).roundToInt().coerceIn(0, out.size - 1)
            if (sampled.isEmpty() || sampled.last().timeMs != out[idx].timeMs) sampled.add(out[idx])
            i++
        }
        if (sampled.last().timeMs != out.last().timeMs) sampled.add(out.last())
        return sampled
    }

    private fun appUsages(
        current: Map<Int, Double>,
        baseline: Map<Int, Double>,
        currentScreenOff: Map<Int, Double>,
        baselineScreenOff: Map<Int, Double>,
    ): List<AppUsage> {
        val deltas = ArrayList<Pair<Int, Double>>()
        var total = 0.0
        for ((uid, power) in current) {
            val delta = power - (baseline[uid] ?: 0.0)
            if (delta > 0.0) {
                deltas.add(uid to delta)
                total += delta
            }
        }
        if (total <= 0.0) return emptyList()
        return deltas
            .sortedByDescending { it.second }
            .map { (uid, power) ->
                val offDelta = (
                    (currentScreenOff[uid] ?: 0.0) -
                        (baselineScreenOff[uid] ?: 0.0)
                    ).coerceAtLeast(0.0)
                AppUsage(
                    uid = uid,
                    powerMah = power,
                    percent = (power / total * 100.0).roundToInt().coerceIn(0, 100),
                    screenOffMah = offDelta,
                )
            }
    }

    private fun sharesFrom(usages: List<AppUsage>): List<AppShare> =
        usages.take(5).map { AppShare(uid = it.uid, powerMah = it.powerMah, percent = it.percent) }

    private fun shares(current: Map<Int, Double>, baseline: Map<Int, Double>): List<AppShare> {
        val deltas = ArrayList<Pair<Int, Double>>()
        var total = 0.0
        for ((uid, power) in current) {
            val delta = power - (baseline[uid] ?: 0.0)
            if (delta > 0.0) {
                deltas.add(uid to delta)
                total += delta
            }
        }
        if (total <= 0.0) return emptyList()
        return deltas
            .sortedByDescending { it.second }
            .take(5)
            .map { (uid, power) ->
                AppShare(
                    uid = uid,
                    powerMah = power,
                    percent = (power / total * 100.0).roundToInt().coerceIn(0, 100),
                )
            }
    }

    private fun topShare(current: Map<Int, Double>, baseline: Map<Int, Double>): AppShare? {
        val list = shares(current, baseline)
        return list.firstOrNull()
    }

    @Suppress("unused")
    private fun doubleAbs(v: Double): Double = abs(v)

    private const val BATTERY_STATUS_CHARGING = 2
    private const val BATTERY_STATUS_DISCHARGING = 3
    private const val BATTERY_STATUS_NOT_CHARGING = 4
    private const val BATTERY_STATUS_FULL = 5
    private const val MIN_SPLIT_DROP_PCT = 5.0
    private const val MIN_SPLIT_DURATION_MS = 30L * 60_000L
    private const val MIN_STATE_SPLIT_DURATION_MS = 60_000L
    private const val MIN_PURE_RATE_MS = 10L * 60_000L
    private const val NOW_TOLERANCE_MS = 120_000L
    private const val APP_SNAPSHOT_MAX_OFFSET_MS = 15L * 60_000L
}
