package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage4AnalyzersTest {

    @Test
    fun topEventsCountOpensAndClipScreenTimeToScreenOn() {
        val snapshot = baseSnapshot(
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(0L, screenOn = true, running = true),
                    HistoryStatePoint(600_000L, screenOn = false, running = true),
                    HistoryStatePoint(2_400_000L, screenOn = true, running = true),
                    HistoryStatePoint(3_000_000L, screenOn = false, running = true),
                    HistoryStatePoint(3_200_000L, screenOn = true, running = true),
                ),
                topEvents = listOf(
                    HistoryTopEvent(120_000L, 10001, "com.example.app", top = true),
                    HistoryTopEvent(480_000L, 10001, "com.example.app", top = false),
                    HistoryTopEvent(540_000L, 10001, "com.example.app", top = true),
                    HistoryTopEvent(2_700_000L, 10001, "com.example.app", top = false),
                    HistoryTopEvent(3_240_000L, 10001, "com.example.app", top = true),
                    HistoryTopEvent(3_360_000L, 10001, "com.example.app", top = false),
                ),
            ),
        )
        val result = AppActivityAnalyzer.analyze(snapshot, 0L, 3_600_000L)
        val activity = result[10001]
        assertNotNull(activity)
        assertEquals(14L * 60_000L, activity!!.foregroundMs)
        assertEquals(3, activity.openCount)
    }

    @Test
    fun backgroundMusicWithScreenOffAddsNoScreenTime() {
        val snapshot = baseSnapshot(
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(0L, screenOn = false, running = true),
                    HistoryStatePoint(3_600_000L, screenOn = false, running = true),
                ),
                topEvents = listOf(
                    HistoryTopEvent(600_000L, 10002, "com.example.music", top = true),
                    HistoryTopEvent(2_400_000L, 10002, "com.example.music", top = false),
                ),
            ),
        )
        val result = AppActivityAnalyzer.analyze(snapshot, 0L, 3_600_000L)
        val activity = result[10002]
        assertEquals(0L, activity?.foregroundMs ?: 0L)
        assertEquals(0, activity?.openCount ?: 0)
    }

    @Test
    fun liveBatteryConvertsHalCurrentAndPower() {
        val snapshot = baseSnapshot(
            thermal = ThermalInfo(
                status = 0,
                readings = listOf(
                    ThermalReading("battery", 2, 35.0),
                    ThermalReading("vbat", 6, 3.8),
                    ThermalReading("ibat", 7, 0.5),
                ),
            ),
        )
        val live = LiveBatteryAnalyzer.analyze(snapshot)
        assertEquals(35.0, live.temperatureC!!, 0.001)
        assertEquals(3.8, live.voltageV!!, 0.001)
        assertEquals(500.0, live.currentMa!!, 0.001)
        assertEquals(1900.0, live.powerMw!!, 0.001)
    }

    @Test
    fun chargingSpeedComputesGainAndRate() {
        val snapshot = baseSnapshot(
            readAtMs = 3_600_000L,
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(0L, screenOn = false, running = false, charging = false),
                    HistoryStatePoint(600_000L, screenOn = true, running = true, charging = true),
                    HistoryStatePoint(2_400_000L, screenOn = false, running = false, charging = false),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(600_000L, 50),
                    HistoryLevelPoint(2_400_000L, 60),
                ),
            ),
            summary = CycleSummary(capacityMah = 4500.0),
        )
        val summary = ChargingSpeedAnalyzer.analyze(snapshot)
        val session = summary.sessions.single()
        assertEquals(30L * 60_000L, session.durationMs)
        assertEquals(10, session.gainPct)
        assertEquals(20.0, session.ratePctPerHour!!, 0.001)
        assertEquals(450.0, session.addedMah!!, 0.001)
        assertFalse(session.ongoing)
    }

    @Test
    fun unusualUseFlagsHigherScreenOffDrain() {
        val analysis = baseAnalysis(
            screenOnMs = 3_600_000L,
            awakeOffMs = 7_200_000L,
            deepMs = 7_200_000L,
            screenOnPct = 10,
            awakePct = 30,
            deepPct = 60,
            dropPct = 10,
        )
        val result = UnusualUseAnalyzer.analyze(analysis)
        assertTrue(result.enoughData)
        assertTrue(result.highScreenOffRate)
        assertEquals(10.0 / 5.0, result.overallRatePctPerHour!!, 0.001)
        assertEquals(1.0, result.screenOnRatePctPerHour!!, 0.001)
        assertEquals(2.25, result.screenOffRatePctPerHour!!, 0.001)
    }

    private fun baseSnapshot(
        history: HistoryData = HistoryData(),
        readAtMs: Long = 1_800_000L,
        summary: CycleSummary = CycleSummary(),
        thermal: ThermalInfo = ThermalInfo(),
    ): DeviceSnapshot = DeviceSnapshot(
        readAtMs = readAtMs,
        mode = AccessMode.DIRECT,
        readerUid = 10565,
        history = history,
        summary = summary,
        uids = emptyList(),
        battery = BatteryInfo(),
        settings = emptyMap(),
        thermal = thermal,
    )

    private fun baseAnalysis(
        screenOnMs: Long,
        awakeOffMs: Long,
        deepMs: Long,
        screenOnPct: Int,
        awakePct: Int,
        deepPct: Int,
        dropPct: Int,
    ): PeriodAnalysis = PeriodAnalysis(
        kind = PeriodKind.CUSTOM,
        startMs = 0L,
        endMs = 100_000_000L,
        startLevel = 80,
        endLevel = 70,
        dropPct = dropPct,
        screenOnMs = screenOnMs,
        awakeScreenOffMs = awakeOffMs,
        deepSleepMs = deepMs,
        screenOnBatteryPct = screenOnPct,
        awakeScreenOffBatteryPct = awakePct,
        deepSleepBatteryPct = deepPct,
        majorityState = null,
        levelSeries = emptyList(),
        stateSegments = emptyList(),
        appsKnown = false,
        topApps = emptyList(),
        screenOffTopApp = null,
        screenOffAppsKnown = false,
    )
}
