package com.pildefteri.app.ui

import com.pildefteri.app.core.AccessMode
import com.pildefteri.app.core.BatteryInfo
import com.pildefteri.app.core.CycleSummary
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.HistoryChargePoint
import com.pildefteri.app.core.HistoryData
import com.pildefteri.app.core.HistoryLevelPoint
import com.pildefteri.app.core.HistoryStatePoint
import com.pildefteri.app.core.PeriodAnalyzer
import com.pildefteri.app.core.PeriodKind
import com.pildefteri.app.core.PeriodSelection
import com.pildefteri.app.core.PowerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadlineDrainA2Test {

    @Test
    fun mostlyUsesDrainNotTimeMajority() {
        val screenStart = 3L * 3_600_000L
        val screenEnd = 3L * 3_600_000L + 1_800_000L
        val end = 4L * 3_600_000L
        val snapshot = DeviceSnapshot(
            readAtMs = end,
            mode = AccessMode.DIRECT,
            readerUid = 10565,
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(0L, screenOn = false, running = false),
                    HistoryStatePoint(screenStart, screenOn = true, running = true),
                    HistoryStatePoint(screenEnd, screenOn = false, running = false),
                ),
                chargePoints = listOf(
                    HistoryChargePoint(0L, 4500),
                    HistoryChargePoint(screenStart, 4380),
                    HistoryChargePoint(screenEnd, 4005),
                    HistoryChargePoint(end, 3985),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(0L, 100),
                    HistoryLevelPoint(end, 80),
                ),
            ),
            summary = CycleSummary(capacityMah = 5000.0),
            uids = emptyList(),
            battery = BatteryInfo(level = 80),
            settings = emptyMap(),
        )
        val analysis = PeriodAnalyzer.analyze(
            snapshot = snapshot,
            selection = PeriodSelection(PeriodKind.CUSTOM, 0L, end),
            latestUnplug = null,
            customStartSnapshot = null,
            customEndSnapshot = null,
            nowMs = end,
        )
        assertEquals(PowerState.DEEP_SLEEP, analysis.majorityState)
        assertEquals(PowerState.SCREEN_ON, analysis.majorityDrainState)
        assertEquals(375.0, analysis.screenOnDrainMah!!, 1.0)
        assertEquals(140.0, analysis.deepSleepDrainMah!!, 1.0)
        val headline = headlineText(analysis)
        assertEquals("20% used, mostly with the screen on.", headline)
        assertTrue(headline.contains("mostly with the screen on"))
    }
}
