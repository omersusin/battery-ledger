package com.pildefteri.app.core

import kotlin.math.roundToInt

data class AppUpdateInfo(
    val packageName: String,
    val label: String,
    val uid: Int,
    val lastUpdateMs: Long,
    val versionName: String? = null,
)

data class UpdateImpactRow(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val lastUpdateMs: Long,
    val beforeRateMahPerHour: Double?,
    val afterRateMahPerHour: Double?,
    val changePct: Int?,
    val unknownReason: String?,
)

data class UpdateImpactSummary(
    val rows: List<UpdateImpactRow>,
    val note: String? = null,
)

object UpdateImpactAnalyzer {

    private const val MIN_WINDOW_MS = 15L * 60_000L

    fun analyze(
        cycleStartMs: Long?,
        snapshots: List<StoredSnapshot>,
        current: DeviceSnapshot,
        startMs: Long?,
        endMs: Long?,
        updates: List<AppUpdateInfo>,
        maxRows: Int = 5,
    ): UpdateImpactSummary {
        if (startMs == null || endMs == null || endMs <= startMs) {
            return UpdateImpactSummary(emptyList(), "No selected period.")
        }
        val selected = updates
            .filter { it.lastUpdateMs in startMs..endMs }
            .sortedByDescending { it.lastUpdateMs }
            .take(maxRows)
        if (selected.isEmpty()) return UpdateImpactSummary(emptyList(), null)

        val currentStored = StoredSnapshot(
            ts = current.readAtMs,
            kind = SnapshotStore.KIND_OPEN,
            batteryLevel = current.battery.level ?: current.history.levelPoints.lastOrNull()?.level,
            cycleStartMs = current.summary.startClockMs,
            computedDrainMah = current.summary.computedDrainMah,
            capacityMah = current.summary.capacityMah,
            uids = current.uids.associate { it.uid to it.powerMah },
            screenOffUids = current.uids
                .filter { it.screenOffMah > 0.0 }
                .associate { it.uid to it.screenOffMah },
        )
        val sameCycle = (snapshots + currentStored)
            .filter { cycleStartMs != null && it.cycleStartMs == cycleStartMs && it.uids.isNotEmpty() }
            .sortedBy { it.ts }
            .distinctBy { it.ts }

        val rows = selected.map { update ->
            if (cycleStartMs == null) {
                return@map unknownRow(update, "Battery cycle start is unknown.")
            }
            if (update.lastUpdateMs < cycleStartMs) {
                return@map unknownRow(update, "This update happened before the current battery cycle started.")
            }
            val before = sameCycle.filter { it.ts <= update.lastUpdateMs }
            val after = sameCycle.filter { it.ts > update.lastUpdateMs }
            val beforeRate = rate(before, update.uid)
            val afterRate = rate(after, update.uid)
            if (beforeRate == null || afterRate == null) {
                val reason = when {
                    beforeRate == null && afterRate == null ->
                        "Not enough saved battery snapshots before and after the update in this battery cycle."
                    beforeRate == null ->
                        "Not enough saved battery snapshots before the update in this battery cycle."
                    else ->
                        "Not enough saved battery snapshots after the update in this battery cycle."
                }
                return@map UpdateImpactRow(
                    packageName = update.packageName,
                    label = update.label,
                    versionName = update.versionName,
                    lastUpdateMs = update.lastUpdateMs,
                    beforeRateMahPerHour = beforeRate,
                    afterRateMahPerHour = afterRate,
                    changePct = null,
                    unknownReason = reason,
                )
            }
            val changePct = when {
                beforeRate > 0.01 -> ((afterRate - beforeRate) / beforeRate * 100.0).roundToInt()
                afterRate <= 0.01 -> 0
                else -> null
            }
            UpdateImpactRow(
                packageName = update.packageName,
                label = update.label,
                versionName = update.versionName,
                lastUpdateMs = update.lastUpdateMs,
                beforeRateMahPerHour = beforeRate,
                afterRateMahPerHour = afterRate,
                changePct = changePct,
                unknownReason = null,
            )
        }
        return UpdateImpactSummary(rows, null)
    }

    private fun unknownRow(update: AppUpdateInfo, reason: String): UpdateImpactRow =
        UpdateImpactRow(
            packageName = update.packageName,
            label = update.label,
            versionName = update.versionName,
            lastUpdateMs = update.lastUpdateMs,
            beforeRateMahPerHour = null,
            afterRateMahPerHour = null,
            changePct = null,
            unknownReason = reason,
        )

    private fun rate(window: List<StoredSnapshot>, uid: Int): Double? {
        if (window.size < 2) return null
        val first = window.first()
        val last = window.last()
        val span = last.ts - first.ts
        if (span < MIN_WINDOW_MS) return null
        val delta = (last.uids[uid] ?: 0.0) - (first.uids[uid] ?: 0.0)
        if (delta < -0.001) return null
        val hours = span / 3_600_000.0
        return (delta.coerceAtLeast(0.0)) / hours
    }
}
