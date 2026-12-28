package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PeriodAnalyzerF13Test {
    @Test
    fun shortDisconnectDuringChargingDoesNotStartNewUnpluggedPeriod() {
        val history = HistoryData(
            statePoints = listOf(
                HistoryStatePoint(1_000_000L, screenOn = false, running = false, charging = false),
                HistoryStatePoint(2_000_000L, screenOn = false, running = false, charging = true),
                HistoryStatePoint(3_000_000L, screenOn = true, running = true, charging = false),
                HistoryStatePoint(3_300_000L, screenOn = false, running = false, charging = true),
                HistoryStatePoint(4_000_000L, screenOn = false, running = false, charging = false),
                HistoryStatePoint(4_030_000L, screenOn = false, running = false, charging = true),
            ),
            levelPoints = listOf(
                HistoryLevelPoint(3_000_000L, 80),
                HistoryLevelPoint(3_300_000L, 70),
                HistoryLevelPoint(5_000_000L, 60),
            ),
            unplugEventsMs = listOf(3_000_000L, 4_000_000L),
        )
        val snapshot = DeviceSnapshot(
            readAtMs = 5_000_000L,
            mode = AccessMode.DIRECT,
            readerUid = 10565,
            history = history,
            summary = CycleSummary(startClockMs = 42L),
            uids = listOf(UidEstimate(uid = 1000, powerMah = 3.0)),
            battery = BatteryInfo(level = null, status = null),
            settings = emptyMap(),
        )
        val baseline = StoredSnapshot(
            ts = 3_010_000L,
            kind = SnapshotStore.KIND_UNPLUG,
            batteryLevel = 80,
            cycleStartMs = 42L,
            computedDrainMah = null,
            capacityMah = null,
            uids = mapOf(1000 to 1.0),
            screenOffUids = emptyMap(),
        )

        val analysis = PeriodAnalyzer.analyze(
            snapshot = snapshot,
            selection = PeriodSelection(PeriodKind.UNPLUGGED),
            latestUnplug = baseline,
            customStartSnapshot = null,
            customEndSnapshot = null,
            nowMs = 5_100_000L,
        )

        assertEquals(3_010_000L, analysis.startMs)
        assertEquals(3_300_000L, analysis.endMs)
        assertTrue(analysis.isCharging)
        assertTrue(analysis.endedAtPlugIn)
    }

    @Test
    fun shortFlapAloneIsNotAConfirmedUnplugEvent() {
        val history = HistoryData(
            statePoints = listOf(
                HistoryStatePoint(1_000_000L, screenOn = false, running = false, charging = true),
                HistoryStatePoint(2_000_000L, screenOn = false, running = false, charging = false),
                HistoryStatePoint(2_030_000L, screenOn = false, running = false, charging = true),
            ),
        )
        val snapshot = DeviceSnapshot(
            readAtMs = 3_000_000L,
            mode = AccessMode.DIRECT,
            readerUid = 10565,
            history = history,
            summary = CycleSummary(),
            uids = emptyList(),
            battery = BatteryInfo(),
            settings = emptyMap(),
        )
        assertEquals(null, PeriodAnalyzer.findLastConfirmedUnplug(snapshot, 3_000_000L))
    }
}
