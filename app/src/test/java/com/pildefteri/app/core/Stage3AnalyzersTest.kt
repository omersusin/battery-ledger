package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage3AnalyzersTest {

    @Test
    fun timeLeftUsesUnpluggedEstimate() {
        val snapshot = baseSnapshot()
        val end = 3_600_000L
        val analysis = baseAnalysis(
            startMs = 0L,
            endMs = end,
            isCharging = false,
            estimatedEmptyAtMs = end + 2L * 3_600_000L + 30L * 60_000L,
        )
        val result = TimeLeftAnalyzer.analyze(snapshot, analysis)
        assertFalse(result.charging)
        assertEquals(150L, result.minutes)
        assertFalse(result.isFull)
    }

    @Test
    fun timeLeftEstimatesChargingTimeToFull() {
        val snapshot = baseSnapshot(
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(0L, screenOn = false, running = false, charging = false),
                    HistoryStatePoint(600_000L, screenOn = true, running = true, charging = true),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(600_000L, 50),
                    HistoryLevelPoint(1_800_000L, 54),
                ),
            ),
            readAtMs = 1_800_000L,
            battery = BatteryInfo(level = 54, status = 2),
        )
        val analysis = baseAnalysis(
            startMs = 600_000L,
            endMs = 1_800_000L,
            endLevel = 54,
            isCharging = true,
        )
        val result = TimeLeftAnalyzer.analyze(snapshot, analysis)
        assertTrue(result.charging)
        assertEquals(230L, result.minutes)
        assertFalse(result.isFull)
    }

    @Test
    fun heatAnalyzerComputesPeriodStatsAndHotTime() {
        val snapshot = baseSnapshot(
            history = HistoryData(
                temperaturePoints = listOf(
                    HistoryTempPoint(0L, 390),
                    HistoryTempPoint(600_000L, 410),
                    HistoryTempPoint(1_200_000L, 420),
                    HistoryTempPoint(1_800_000L, 380),
                ),
            ),
            thermal = ThermalInfo(
                status = 0,
                readings = listOf(
                    ThermalReading("battery", 2, 38.7),
                    ThermalReading("CPU7", 0, 58.1),
                    ThermalReading("vbat", 6, 3.786),
                ),
            ),
        )
        val result = HeatAnalyzer.analyze(snapshot, 0L, 1_800_000L)
        assertEquals(38.7, result.batteryNowC!!, 0.001)
        assertEquals("CPU7", result.warmestNowName)
        assertEquals(58.1, result.warmestNowC!!, 0.001)
        assertEquals("None", HeatAnalyzer.thermalStatusLabel(result.thermalStatus))
        assertEquals(38.0, result.periodMinC!!, 0.001)
        assertEquals(42.0, result.periodMaxC!!, 0.001)
        assertEquals(40.0, result.periodAvgC!!, 0.001)
        assertEquals(20L * 60_000L, result.timeAbove40Ms)
        assertEquals(4, result.sampleCount)
    }

    @Test
    fun batteryHealthComputesCapacityPercentWhenDesignKnown() {
        val snapshot = baseSnapshot(
            summary = CycleSummary(capacityMah = 4505.0),
            battery = BatteryInfo(
                designCapacityMah = 5000.0,
                cycleCount = 67,
                healthText = "good",
            ),
            history = HistoryData(healthStatus = "good"),
        )
        val result = BatteryHealthAnalyzer.analyze(snapshot)
        assertEquals("Good", result.statusText)
        assertEquals(4505.0, result.learnedCapacityMah!!, 0.001)
        assertEquals(5000.0, result.designCapacityMah!!, 0.001)
        assertEquals(90, result.healthPct)
        assertEquals(67, result.cycleCount)
        assertNull(result.note)
    }

    @Test
    fun batteryHealthIsHonestInDirectMode() {
        val snapshot = baseSnapshot(
            summary = CycleSummary(capacityMah = 4505.0),
            history = HistoryData(healthStatus = "good"),
        )
        val result = BatteryHealthAnalyzer.analyze(snapshot)
        assertEquals("Good", result.statusText)
        assertEquals(4505.0, result.learnedCapacityMah!!, 0.001)
        assertNull(result.healthPct)
        assertNull(result.cycleCount)
        assertNotNull(result.note)
        assertTrue(result.note!!.contains("design capacity"))
    }

    @Test
    fun updateImpactComparesRatesBeforeAndAfterUpdate() {
        val cycleStart = 0L
        val snapshots = listOf(
            stored(0L, cycleStart, mapOf(10001 to 0.0)),
            stored(1_800_000L, cycleStart, mapOf(10001 to 30.0)),
            stored(3_600_000L, cycleStart, mapOf(10001 to 30.0)),
            stored(5_400_000L, cycleStart, mapOf(10001 to 75.0)),
        )
        val current = baseSnapshot(
            readAtMs = 5_400_000L,
            summary = CycleSummary(startClockMs = cycleStart),
            uids = listOf(UidEstimate(uid = 10001, powerMah = 75.0)),
        )
        val update = AppUpdateInfo(
            packageName = "com.example.app",
            label = "Example",
            uid = 10001,
            lastUpdateMs = 2_700_000L,
            versionName = "2.0",
        )
        val result = UpdateImpactAnalyzer.analyze(
            cycleStartMs = cycleStart,
            snapshots = snapshots,
            current = current,
            startMs = 0L,
            endMs = 5_400_000L,
            updates = listOf(update),
        )
        assertEquals(1, result.rows.size)
        val row = result.rows.first()
        assertNull(row.unknownReason)
        assertEquals(60.0, row.beforeRateMahPerHour!!, 0.001)
        assertEquals(90.0, row.afterRateMahPerHour!!, 0.001)
        assertEquals(50, row.changePct)
    }

    @Test
    fun updateImpactIsUnknownWithoutSnapshotsBeforeUpdate() {
        val cycleStart = 0L
        val snapshots = listOf(
            stored(0L, cycleStart, mapOf(10001 to 0.0)),
            stored(1_800_000L, cycleStart, mapOf(10001 to 30.0)),
            stored(3_600_000L, cycleStart, mapOf(10001 to 60.0)),
        )
        val current = baseSnapshot(
            readAtMs = 3_600_000L,
            summary = CycleSummary(startClockMs = cycleStart),
            uids = listOf(UidEstimate(uid = 10001, powerMah = 60.0)),
        )
        val update = AppUpdateInfo(
            packageName = "com.example.app",
            label = "Example",
            uid = 10001,
            lastUpdateMs = 900_000L,
            versionName = "2.0",
        )
        val result = UpdateImpactAnalyzer.analyze(
            cycleStartMs = cycleStart,
            snapshots = snapshots,
            current = current,
            startMs = 0L,
            endMs = 3_600_000L,
            updates = listOf(update),
        )
        val row = result.rows.single()
        assertNull(row.beforeRateMahPerHour)
        assertEquals(60.0, row.afterRateMahPerHour!!, 0.001)
        assertNull(row.changePct)
        assertNotNull(row.unknownReason)
    }

    private fun stored(
        ts: Long,
        cycleStart: Long,
        uids: Map<Int, Double>,
    ): StoredSnapshot = StoredSnapshot(
        ts = ts,
        kind = SnapshotStore.KIND_OPEN,
        batteryLevel = 80,
        cycleStartMs = cycleStart,
        computedDrainMah = null,
        capacityMah = 4505.0,
        uids = uids,
        screenOffUids = emptyMap(),
    )

    private fun baseSnapshot(
        history: HistoryData = HistoryData(),
        readAtMs: Long = 1_800_000L,
        summary: CycleSummary = CycleSummary(),
        uids: List<UidEstimate> = emptyList(),
        battery: BatteryInfo = BatteryInfo(),
        thermal: ThermalInfo = ThermalInfo(),
    ): DeviceSnapshot = DeviceSnapshot(
        readAtMs = readAtMs,
        mode = AccessMode.DIRECT,
        readerUid = 10565,
        history = history,
        summary = summary,
        uids = uids,
        battery = battery,
        settings = emptyMap(),
        thermal = thermal,
    )

    private fun baseAnalysis(
        startMs: Long,
        endMs: Long,
        endLevel: Int? = 50,
        isCharging: Boolean = false,
        estimatedEmptyAtMs: Long? = null,
    ): PeriodAnalysis = PeriodAnalysis(
        kind = PeriodKind.UNPLUGGED,
        startMs = startMs,
        endMs = endMs,
        startLevel = 60,
        endLevel = endLevel,
        dropPct = 10,
        screenOnMs = 0L,
        awakeScreenOffMs = 0L,
        deepSleepMs = 0L,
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
        isCharging = isCharging,
        estimatedEmptyAtMs = estimatedEmptyAtMs,
    )
}
