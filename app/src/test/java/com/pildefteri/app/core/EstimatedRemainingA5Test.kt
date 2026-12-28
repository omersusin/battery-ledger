package com.pildefteri.app.core

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class EstimatedRemainingA5Test {

    @Test
    fun pastCustomPeriodHasNoEstimatedRemaining() {
        val now = 7_200_000L
        val snapshot = DeviceSnapshot(
            readAtMs = now,
            mode = AccessMode.DIRECT,
            readerUid = 10565,
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(0L, screenOn = true, running = true),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(0L, 80),
                    HistoryLevelPoint(1_800_000L, 70),
                    HistoryLevelPoint(5_400_000L, 70),
                    HistoryLevelPoint(now, 50),
                ),
            ),
            summary = CycleSummary(capacityMah = 5000.0),
            uids = emptyList(),
            battery = BatteryInfo(level = 50),
            settings = emptyMap(),
        )
        val past = PeriodAnalyzer.analyze(
            snapshot = snapshot,
            selection = PeriodSelection(PeriodKind.CUSTOM, 0L, 1_800_000L),
            latestUnplug = null,
            customStartSnapshot = null,
            customEndSnapshot = null,
            nowMs = now,
        )
        assertNull(past.estimatedEmptyAtMs)

        val current = PeriodAnalyzer.analyze(
            snapshot = snapshot,
            selection = PeriodSelection(PeriodKind.CUSTOM, 5_400_000L, now),
            latestUnplug = null,
            customStartSnapshot = null,
            customEndSnapshot = null,
            nowMs = now,
        )
        assertNotNull(current.estimatedEmptyAtMs)
    }
}
