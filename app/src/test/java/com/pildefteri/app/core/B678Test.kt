package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class B678Test {

    @Test
    fun chargingCableTestCountsPriorDisconnectsAndIncludesOngoingSession() {
        val minute = 60_000L
        val snapshot = DeviceSnapshot(
            readAtMs = 45 * minute,
            mode = AccessMode.DIRECT,
            readerUid = 10565,
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(0L, false, false, charging = false),
                    HistoryStatePoint(1 * minute, true, true, charging = true),
                    HistoryStatePoint(3 * minute, false, false, charging = false),
                    HistoryStatePoint(4 * minute, true, true, charging = true),
                    HistoryStatePoint(40 * minute, false, false, charging = false),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(1 * minute, 50),
                    HistoryLevelPoint(3 * minute, 52),
                    HistoryLevelPoint(4 * minute, 52),
                    HistoryLevelPoint(40 * minute, 80),
                ),
            ),
            summary = CycleSummary(capacityMah = 4500.0),
            uids = emptyList(),
            battery = BatteryInfo(level = 80),
            settings = emptyMap(),
        )
        val summary = ChargingSpeedAnalyzer.analyze(snapshot)
        val session = summary.sessions.single()
        assertEquals(4 * minute, session.startMs)
        assertEquals(40 * minute, session.endMs)
        assertEquals(36 * minute, session.durationMs)
        assertEquals(1, session.disconnectCount)
        assertTrue(!session.ongoing)

        val ongoingSnapshot = snapshot.copy(
            readAtMs = 12 * minute,
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(0L, false, false, charging = false),
                    HistoryStatePoint(10 * minute, true, true, charging = true),
                ),
                levelPoints = listOf(
                    HistoryLevelPoint(10 * minute, 50),
                    HistoryLevelPoint(12 * minute, 51),
                ),
            ),
        )
        val ongoing = ChargingSpeedAnalyzer.analyze(ongoingSnapshot).sessions.single()
        assertTrue(ongoing.ongoing)
        assertEquals(0, ongoing.disconnectCount)
    }

    @Test
    fun liveReaderUsesFreshBatteryValuesAndFallsBackWhenInvalid() {
        val fallback = LiveBattery(30.0, 3.8, 500.0, 1900.0, false)
        val live = LiveBatteryReader.fromValues(
            tempTenthsC = 350,
            voltageMv = 4000,
            currentUa = -1_500_000,
            charging = true,
            fallback = fallback,
        )
        assertEquals(35.0, live.temperatureC!!, 0.001)
        assertEquals(4.0, live.voltageV!!, 0.001)
        assertEquals(1500.0, live.currentMa!!, 0.001)
        assertEquals(6000.0, live.powerMw!!, 0.001)
        assertTrue(live.charging)

        val fallbackLive = LiveBatteryReader.fromValues(
            tempTenthsC = null,
            voltageMv = null,
            currentUa = Int.MIN_VALUE,
            charging = false,
            fallback = fallback,
        )
        assertEquals(30.0, fallbackLive.temperatureC!!, 0.001)
        assertEquals(500.0, fallbackLive.currentMa!!, 0.001)
        assertEquals(1900.0, fallbackLive.powerMw!!, 0.001)
    }

    @Test
    fun widgetScreenOnTodayClipsToCurrentDay() {
        val zone = ZoneId.systemDefault()
        val noon = LocalDate.of(2026, 12, 26).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val midnight = LocalDate.of(2026, 12, 26).atStartOfDay(zone).toInstant().toEpochMilli()
        val prevEvening = LocalDate.of(2026, 12, 25).atTime(23, 0).atZone(zone).toInstant().toEpochMilli()
        val snapshot = DeviceSnapshot(
            readAtMs = noon,
            mode = AccessMode.DIRECT,
            readerUid = 10565,
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(prevEvening, true, true),
                    HistoryStatePoint(midnight - 30 * 60_000L, false, true),
                    HistoryStatePoint(midnight + 2 * 3_600_000L, true, true),
                    HistoryStatePoint(midnight + 3 * 3_600_000L, false, true),
                    HistoryStatePoint(noon - 30 * 60_000L, true, true),
                ),
            ),
            summary = CycleSummary(),
            uids = emptyList(),
            battery = BatteryInfo(level = 70),
            settings = emptyMap(),
        )
        assertEquals(90L * 60_000L, BatteryWidgetProvider.screenOnTodayMs(snapshot))
    }
}
