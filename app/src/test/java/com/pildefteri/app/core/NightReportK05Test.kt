package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class NightReportK05Test {

    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.of(2026, 12, 27)

    private fun at(hour: Int, minute: Int = 0, plusDays: Long = 0): Long =
        day.plusDays(plusDays).atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    private fun snapshot(history: HistoryData, nowMs: Long): DeviceSnapshot = DeviceSnapshot(
        readAtMs = nowMs,
        mode = AccessMode.DIRECT,
        readerUid = 10565,
        history = history,
        summary = CycleSummary(capacityMah = 5000.0),
        uids = emptyList(),
        battery = BatteryInfo(level = 50),
        settings = emptyMap(),
    )

    @Test
    fun screenUseBeforeSleepOnlyDropInsideWindowCounts() {
        val prevNight = at(22, plusDays = -1)
        val sleepStart = at(2)
        val sleepEnd = at(9)
        val now = at(10)
        val history = HistoryData(
            statePoints = listOf(
                HistoryStatePoint(prevNight, screenOn = true, running = true),
                HistoryStatePoint(sleepStart, screenOn = false, running = false),
                HistoryStatePoint(sleepEnd, screenOn = true, running = true),
            ),
            levelPoints = listOf(
                HistoryLevelPoint(prevNight, 80),
                HistoryLevelPoint(prevNight + 2L * 3_600_000L, 55),
                HistoryLevelPoint(at(5), 52),
                HistoryLevelPoint(at(8), 50),
                HistoryLevelPoint(now, 40),
            ),
        )
        val report = NightReportAnalyzer.analyze(snapshot(history, now), now)
        assertNotNull(report)
        assertEquals(sleepStart, report!!.startMs)
        assertEquals(sleepEnd, report.endMs)
        assertEquals(5, report.lostPct)
        assertEquals(5.0 / 7.0, report.pctPerHour, 0.001)
        assertFalse(report.chargedWhileSlept)
    }

    @Test
    fun oneMinuteScreenCheckDoesNotSplitSleepWindow() {
        val sleepStart = at(2)
        val check = at(4)
        val checkEnd = check + 60_000L
        val sleepEnd = at(9)
        val now = at(10)
        val history = HistoryData(
            statePoints = listOf(
                HistoryStatePoint(sleepStart, screenOn = false, running = false),
                HistoryStatePoint(check, screenOn = true, running = true),
                HistoryStatePoint(checkEnd, screenOn = false, running = false),
                HistoryStatePoint(sleepEnd, screenOn = true, running = true),
            ),
            levelPoints = listOf(
                HistoryLevelPoint(sleepStart, 60),
                HistoryLevelPoint(sleepEnd, 56),
            ),
        )
        val report = NightReportAnalyzer.analyze(snapshot(history, now), now)
        assertNotNull(report)
        assertEquals(sleepStart, report!!.startMs)
        assertEquals(sleepEnd, report.endMs)
        assertEquals(7L * 3_600_000L, report.endMs - report.startMs)
        assertEquals(4, report.lostPct)
    }

    @Test
    fun chargingTheWholeSleepSaysChargedWhileYouSlept() {
        val sleepStart = at(2)
        val sleepEnd = at(9)
        val now = at(10)
        val history = HistoryData(
            statePoints = listOf(
                HistoryStatePoint(sleepStart, screenOn = false, running = false, charging = true),
                HistoryStatePoint(sleepEnd, screenOn = true, running = true, charging = false),
            ),
            levelPoints = listOf(
                HistoryLevelPoint(sleepStart, 40),
                HistoryLevelPoint(sleepEnd, 100),
            ),
        )
        val report = NightReportAnalyzer.analyze(snapshot(history, now), now)
        assertNotNull(report)
        assertEquals(sleepStart, report!!.startMs)
        assertEquals(sleepEnd, report.endMs)
        assertTrue(report.chargedWhileSlept)
        assertEquals(0, report.lostPct)
        assertEquals(0.0, report.pctPerHour, 0.0001)
    }

    @Test
    fun noStretchOfThreeHoursGivesNoReport() {
        val offStart = at(2)
        val offEnd = at(4, 30)
        val now = at(10)
        val history = HistoryData(
            statePoints = listOf(
                HistoryStatePoint(offStart, screenOn = false, running = false),
                HistoryStatePoint(offEnd, screenOn = true, running = true),
            ),
            levelPoints = listOf(
                HistoryLevelPoint(offStart, 70),
                HistoryLevelPoint(offEnd, 66),
            ),
        )
        assertNull(NightReportAnalyzer.analyze(snapshot(history, now), now))
    }

    @Test
    fun recentlyWokenSleepIsNotFinishedUntilScreenUsedTenMinutes() {
        val sleepStart = at(2)
        val sleepEnd = at(9)
        val history = HistoryData(
            statePoints = listOf(
                HistoryStatePoint(sleepStart, screenOn = false, running = false),
                HistoryStatePoint(sleepEnd, screenOn = true, running = true),
            ),
            levelPoints = listOf(
                HistoryLevelPoint(sleepStart, 70),
                HistoryLevelPoint(sleepEnd, 65),
            ),
        )
        val fiveMinutesAfter = sleepEnd + 5L * 60_000L
        assertNull(NightReportAnalyzer.analyze(snapshot(history, fiveMinutesAfter), fiveMinutesAfter))
        val fortyMinutesAfter = sleepEnd + 40L * 60_000L
        val later = NightReportAnalyzer.analyze(snapshot(history, fortyMinutesAfter), fortyMinutesAfter)
        assertNotNull(later)
        assertEquals(sleepStart, later!!.startMs)
        assertEquals(sleepEnd, later.endMs)
        assertEquals(5, later.lostPct)
    }

    @Test
    fun topWakeReasonIsMostFrequentKnownReasonAndUnknownIsHidden() {
        val sleepStart = at(2)
        val sleepEnd = at(9)
        val now = at(10)
        val baseHistory = HistoryData(
            statePoints = listOf(
                HistoryStatePoint(sleepStart, screenOn = false, running = false),
                HistoryStatePoint(sleepEnd, screenOn = true, running = true),
            ),
            levelPoints = listOf(
                HistoryLevelPoint(sleepStart, 70),
                HistoryLevelPoint(sleepEnd, 66),
            ),
        )
        val withEvents = baseHistory.copy(
            wakeEvents = listOf(
                HistoryWakeEvent(at(3), "rtc_alarm: wakeup"),
                HistoryWakeEvent(at(3, 30), "rtc_alarm: wakeup"),
                HistoryWakeEvent(at(4), "unknown"),
                HistoryWakeEvent(at(5), "wlan: wake"),
            ),
        )
        val report = NightReportAnalyzer.analyze(snapshot(withEvents, now), now)
        assertNotNull(report)
        assertEquals("Alarm", report!!.topWakeReason)

        val onlyUnknown = baseHistory.copy(
            wakeEvents = listOf(HistoryWakeEvent(at(4), "unknown")),
        )
        val hidden = NightReportAnalyzer.analyze(snapshot(onlyUnknown, now), now)
        assertNotNull(hidden)
        assertNull(hidden!!.topWakeReason)
    }
}
