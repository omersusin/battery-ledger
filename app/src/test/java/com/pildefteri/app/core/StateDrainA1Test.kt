package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StateDrainA1Test {

    @Test
    fun alternatingStatesUseOnlyPureIntervalsForTrueRates() {
        val snapshot = baseSnapshot(
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(0L, screenOn = true, running = true),
                    HistoryStatePoint(1_800_000L, screenOn = false, running = false),
                    HistoryStatePoint(3_600_000L, screenOn = true, running = true),
                    HistoryStatePoint(5_400_000L, screenOn = false, running = false),
                ),
                chargePoints = listOf(
                    HistoryChargePoint(0L, 4500),
                    HistoryChargePoint(1_800_000L, 4125),
                    HistoryChargePoint(3_600_000L, 4105),
                    HistoryChargePoint(5_400_000L, 3730),
                    HistoryChargePoint(7_200_000L, 3710),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(0L, 100),
                    HistoryLevelPoint(3_600_000L, 90),
                    HistoryLevelPoint(7_200_000L, 80),
                ),
            ),
            readAtMs = 7_200_000L,
            summary = CycleSummary(capacityMah = 5000.0),
        )
        val analysis = analyzeCustom(snapshot, 0L, 7_200_000L)

        assertEquals(750.0, analysis.screenOnRateMahPerHour!!, 0.001)
        assertEquals(15.0, analysis.screenOnRatePctPerHour!!, 0.001)
        assertEquals(40.0, analysis.deepSleepRateMahPerHour!!, 0.001)
        assertEquals(0.8, analysis.deepSleepRatePctPerHour!!, 0.001)
        assertNull(analysis.awakeScreenOffRateMahPerHour)
        assertEquals(750.0, analysis.screenOnDrainMah!!, 0.001)
        assertEquals(40.0, analysis.deepSleepDrainMah!!, 0.001)
        assertEquals(95, analysis.screenOnBatteryPct)
        assertEquals(5, analysis.deepSleepBatteryPct)
        assertEquals(PowerState.SCREEN_ON, analysis.majorityDrainState)
    }

    @Test
    fun tooLittlePureDataGivesUnknown() {
        val snapshot = baseSnapshot(
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(0L, screenOn = true, running = true),
                    HistoryStatePoint(300_000L, screenOn = false, running = false),
                ),
                chargePoints = listOf(
                    HistoryChargePoint(0L, 4500),
                    HistoryChargePoint(300_000L, 4462),
                    HistoryChargePoint(600_000L, 4461),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(0L, 100),
                    HistoryLevelPoint(600_000L, 99),
                ),
            ),
            readAtMs = 600_000L,
            summary = CycleSummary(capacityMah = 5000.0),
        )
        val analysis = analyzeCustom(snapshot, 0L, 600_000L)
        assertNull(analysis.screenOnRateMahPerHour)
        assertNull(analysis.deepSleepRateMahPerHour)
        assertNull(analysis.screenOnBatteryPct)
        assertNull(analysis.deepSleepBatteryPct)
        assertNull(analysis.majorityDrainState)
    }

    @Test
    fun fullChargeUsesSummaryScreenOnAndOffDischarge() {
        val snapshot = baseSnapshot(
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(0L, screenOn = true, running = true),
                    HistoryStatePoint(3_600_000L, screenOn = false, running = false),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(0L, 100),
                    HistoryLevelPoint(7_200_000L, 70),
                ),
            ),
            readAtMs = 7_200_000L,
            summary = CycleSummary(
                startClockMs = 0L,
                capacityMah = 5000.0,
                screenOnDischargeMah = 1500.0,
                screenOffDischargeMah = 100.0,
                dischargeMah = 1600.0,
            ),
        )
        val analysis = PeriodAnalyzer.analyze(
            snapshot = snapshot,
            selection = PeriodSelection(PeriodKind.FULL_CHARGE),
            latestUnplug = null,
            customStartSnapshot = null,
            customEndSnapshot = null,
            nowMs = 7_200_000L,
        )
        assertEquals(1500.0, analysis.screenOnRateMahPerHour!!, 0.001)
        assertEquals(100.0, analysis.deepSleepRateMahPerHour!!, 0.001)
        assertEquals(30.0, analysis.screenOnRatePctPerHour!!, 0.001)
        assertEquals(2.0, analysis.deepSleepRatePctPerHour!!, 0.001)
    }

    private fun analyzeCustom(snapshot: DeviceSnapshot, startMs: Long, endMs: Long): PeriodAnalysis =
        PeriodAnalyzer.analyze(
            snapshot = snapshot,
            selection = PeriodSelection(PeriodKind.CUSTOM, startMs, endMs),
            latestUnplug = null,
            customStartSnapshot = null,
            customEndSnapshot = null,
            nowMs = snapshot.readAtMs,
        )

    private fun baseSnapshot(
        history: HistoryData,
        readAtMs: Long,
        summary: CycleSummary,
    ): DeviceSnapshot = DeviceSnapshot(
        readAtMs = readAtMs,
        mode = AccessMode.DIRECT,
        readerUid = 10565,
        history = history,
        summary = summary,
        uids = emptyList(),
        battery = BatteryInfo(level = 80),
        settings = emptyMap(),
    )
}
