package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class NightReportA3Test {

    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.of(2026, 12, 26)

    private fun at(hour: Int, minute: Int = 0, plusDays: Long = 0): Long =
        day.plusDays(plusDays).atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun finishedSleepBeforeSixAmIsReported() {
        val sleepStart = at(22, plusDays = -1)
        val sleepEnd = at(4)
        val now = at(4, 20)
        val snapshot = baseSnapshot(
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(sleepStart, screenOn = false, running = false),
                    HistoryStatePoint(sleepEnd, screenOn = true, running = true),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(sleepStart, 100),
                    HistoryLevelPoint(sleepEnd, 94),
                ),
            ),
            nowMs = now,
        )
        val report = NightReportAnalyzer.analyze(snapshot, now)
        assertNotNull(report)
        assertEquals(sleepStart, report!!.startMs)
        assertEquals(sleepEnd, report.endMs)
        assertEquals(6, report.lostPct)
    }

    @Test
    fun ongoingSleepIsNotReported() {
        val sleepStart = at(23, plusDays = -1)
        val now = at(2)
        val snapshot = baseSnapshot(
            history = HistoryData(
                statePoints = listOf(HistoryStatePoint(sleepStart, screenOn = false, running = false)),
                levelPoints = listOf(
                    HistoryLevelPoint(sleepStart, 90),
                    HistoryLevelPoint(now, 86),
                ),
            ),
            nowMs = now,
        )
        assertNull(NightReportAnalyzer.analyze(snapshot, now))
    }

    @Test
    fun sleepWindowEndsWhenScreenIsUsedAgain() {
        val sleepStart = at(22, plusDays = -1)
        val screenAt5 = at(5)
        val screenOff530 = at(5, 30)
        val now = at(8)
        val snapshot = baseSnapshot(
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(sleepStart, screenOn = false, running = false),
                    HistoryStatePoint(at(3), screenOn = false, running = true),
                    HistoryStatePoint(screenAt5, screenOn = true, running = true),
                    HistoryStatePoint(screenOff530, screenOn = false, running = false),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(sleepStart, 100),
                    HistoryLevelPoint(screenAt5, 80),
                    HistoryLevelPoint(now, 80),
                ),
            ),
            nowMs = now,
        )
        val report = NightReportAnalyzer.analyze(snapshot, now)
        assertNotNull(report)
        assertEquals(sleepStart, report!!.startMs)
        assertEquals(screenAt5, report.endMs)
        assertEquals(20, report.lostPct)
        assertFalse(report.chargedWhileSlept)
        assertNull(report.topWakeReason)
    }

    @Test
    fun longSleepBeforeMorningUseIsReported() {
        val sleepStart = at(22, plusDays = -1)
        val screenStart = at(5, 30)
        val now = at(8)
        val snapshot = baseSnapshot(
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(sleepStart, screenOn = false, running = false),
                    HistoryStatePoint(screenStart, screenOn = true, running = true),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(sleepStart, 100),
                    HistoryLevelPoint(screenStart, 80),
                    HistoryLevelPoint(now, 80),
                ),
            ),
            nowMs = now,
        )
        val report = NightReportAnalyzer.analyze(snapshot, now)
        assertNotNull(report)
        assertEquals(sleepStart, report!!.startMs)
        assertEquals(screenStart, report.endMs)
        assertEquals(20, report.lostPct)
        assertEquals(20.0 / 7.5, report.pctPerHour, 0.001)
        assertFalse(report.chargedWhileSlept)
        assertNull(report.topWakeReason)
    }

    private fun baseSnapshot(
        history: HistoryData,
        nowMs: Long,
        battery: BatteryInfo = BatteryInfo(level = 80),
    ): DeviceSnapshot = DeviceSnapshot(
        readAtMs = nowMs,
        mode = AccessMode.DIRECT,
        readerUid = 10565,
        history = history,
        summary = CycleSummary(capacityMah = 5000.0),
        uids = emptyList(),
        battery = battery,
        settings = emptyMap(),
    )
}
