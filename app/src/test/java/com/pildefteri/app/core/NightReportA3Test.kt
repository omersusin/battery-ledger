package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class NightReportA3Test {

    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.of(2026, 12, 26)

    @Test
    fun beforeSixAmDoesNotReportCurrentUnfinishedNight() {
        val now = day.atTime(2, 0).atZone(zone).toInstant().toEpochMilli()
        val snapshot = baseSnapshot(history = HistoryData())
        assertNull(NightReportAnalyzer.analyze(snapshot, now))
    }

    @Test
    fun screenUseWinsFromDrainEvenWhenAwakeTimeIsLonger() {
        val nightStart = day.minusDays(1).atTime(22, 0).atZone(zone).toInstant().toEpochMilli()
        val deepTo3 = nightStart + hours(5)
        val awakeTo5 = nightStart + hours(7)
        val screenTo530 = nightStart + hours(7) + 30L * 60_000L
        val nightEnd = nightStart + hours(8)
        val snapshot = baseSnapshot(
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(nightStart, screenOn = false, running = false),
                    HistoryStatePoint(deepTo3, screenOn = false, running = true),
                    HistoryStatePoint(awakeTo5, screenOn = true, running = true),
                    HistoryStatePoint(screenTo530, screenOn = false, running = false),
                ),
                chargePoints = listOf(
                    HistoryChargePoint(nightStart, 4500),
                    HistoryChargePoint(deepTo3, 4380),
                    HistoryChargePoint(awakeTo5, 4280),
                    HistoryChargePoint(screenTo530, 3905),
                    HistoryChargePoint(nightEnd, 3885),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(nightStart, 100),
                    HistoryLevelPoint(nightEnd, 80),
                ),
            ),
            battery = BatteryInfo(level = 80),
        )
        val now = day.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
        val report = NightReportAnalyzer.analyze(snapshot, now)
        assertNotNull(report)
        assertEquals("screen use", report!!.likelyCause)
        assertEquals(20, report.lostPct)
    }

    @Test
    fun highSleepDrainIsNotCalledScreenUse() {
        val nightStart = day.minusDays(1).atTime(22, 0).atZone(zone).toInstant().toEpochMilli()
        val screenStart = nightStart + hours(7) + 30L * 60_000L
        val nightEnd = nightStart + hours(8)
        val snapshot = baseSnapshot(
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(nightStart, screenOn = false, running = false),
                    HistoryStatePoint(screenStart, screenOn = true, running = true),
                ),
                chargePoints = listOf(
                    HistoryChargePoint(nightStart, 4500),
                    HistoryChargePoint(screenStart, 3750),
                    HistoryChargePoint(nightEnd, 3375),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(nightStart, 100),
                    HistoryLevelPoint(nightEnd, 80),
                ),
            ),
            battery = BatteryInfo(level = 80),
        )
        val now = day.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
        val report = NightReportAnalyzer.analyze(snapshot, now)
        assertNotNull(report)
        assertEquals("sleep drain", report!!.likelyCause)
    }

    private fun hours(n: Int): Long = n * 3_600_000L

    private fun baseSnapshot(
        history: HistoryData,
        battery: BatteryInfo = BatteryInfo(level = 80),
    ): DeviceSnapshot = DeviceSnapshot(
        readAtMs = day.atTime(8, 0).atZone(zone).toInstant().toEpochMilli(),
        mode = AccessMode.DIRECT,
        readerUid = 10565,
        history = history,
        summary = CycleSummary(capacityMah = 5000.0),
        uids = emptyList(),
        battery = battery,
        settings = emptyMap(),
    )
}
