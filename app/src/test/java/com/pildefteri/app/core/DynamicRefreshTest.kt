package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicRefreshTest {

    private val minute = 60_000L

    @Test
    fun statusParserReadsLevelChargingAndConnected() {
        val charging = LiveBatteryStatusParser.fromValues(
            levelRaw = 72,
            scale = 100,
            status = 2,
            plugged = 1,
            atMs = 5_000L,
        )
        assertEquals(72, charging?.levelPct)
        assertTrue(charging?.charging == true)
        assertTrue(charging?.connected == true)
        assertEquals(5_000L, charging?.atMs)

        val discharging = LiveBatteryStatusParser.fromValues(
            levelRaw = 55,
            scale = 200,
            status = 3,
            plugged = 0,
            atMs = 6_000L,
        )
        assertEquals(27, discharging?.levelPct)
        assertFalse(discharging?.charging == true)
        assertFalse(discharging?.connected == true)

        val full = LiveBatteryStatusParser.fromValues(100, 100, status = 5, plugged = 2, atMs = 1L)
        assertTrue(full?.charging == true)
        assertTrue(full?.connected == true)

        val missing = LiveBatteryStatusParser.fromValues(-1, -1, -1, 0, 1L)
        assertNull(missing)
    }

    @Test
    fun liveTailExtendsOngoingDropAndCurve() {
        val base = baseAnalysis()
        val live = LiveBatteryStatus(levelPct = 67, charging = false, connected = false, atMs = 12 * minute)
        val overlaid = LivePeriodOverlay.withLiveTail(base, snapshotReadAtMs = 10 * minute, live = live)!!
        assertEquals(12 * minute, overlaid.endMs)
        assertEquals(67, overlaid.endLevel)
        assertEquals(13, overlaid.dropPct)
        assertEquals(3, overlaid.levelSeries.size)
        assertEquals(67, overlaid.levelSeries.last().level)
        assertEquals(12 * minute, overlaid.levelSeries.last().timeMs)
        assertEquals(2, overlaid.stateSegments.size)
        assertEquals(PowerState.SCREEN_ON, overlaid.stateSegments.last().state)
        assertEquals(10 * minute, overlaid.stateSegments.last().startMs)
        assertEquals(12 * minute, overlaid.stateSegments.last().endMs)
    }

    @Test
    fun liveTailIsIgnoredWhenChargingOrStaleOrNotOngoing() {
        val base = baseAnalysis()
        val live = LiveBatteryStatus(levelPct = 67, charging = false, connected = false, atMs = 12 * minute)
        assertEquals(base, LivePeriodOverlay.withLiveTail(base, 10 * minute, live.copy(charging = true)))
        assertEquals(base, LivePeriodOverlay.withLiveTail(base, 10 * minute, live.copy(atMs = 30 * minute)))
        assertEquals(base, LivePeriodOverlay.withLiveTail(base, 10 * minute, live.copy(levelPct = 75)))
        val ended = base.copy(endedAtPlugIn = true)
        assertSame(ended, LivePeriodOverlay.withLiveTail(ended, 10 * minute, live))
        val charging = base.copy(isCharging = true)
        assertSame(charging, LivePeriodOverlay.withLiveTail(charging, 10 * minute, live))
        assertEquals(base, LivePeriodOverlay.withLiveTail(base, snapshotReadAtMs = 20 * minute, live = live.copy(atMs = 25 * minute)))
    }

    @Test
    fun liveTailDoesNotExtendPastCustomPeriodEndedLongAgo() {
        val base = baseAnalysis().copy(endMs = 5 * minute, kind = PeriodKind.CUSTOM)
        val live = LiveBatteryStatus(levelPct = 67, charging = false, connected = false, atMs = 12 * minute)
        assertEquals(base, LivePeriodOverlay.withLiveTail(base, snapshotReadAtMs = 10 * minute, live = live))
    }

    private fun baseAnalysis(): PeriodAnalysis = PeriodAnalysis(
        kind = PeriodKind.UNPLUGGED,
        startMs = 0L,
        endMs = 10 * minute,
        startLevel = 80,
        endLevel = 70,
        dropPct = 10,
        screenOnMs = 10 * minute,
        awakeScreenOffMs = 0L,
        deepSleepMs = 0L,
        screenOnBatteryPct = null,
        awakeScreenOffBatteryPct = null,
        deepSleepBatteryPct = null,
        majorityState = PowerState.SCREEN_ON,
        levelSeries = listOf(
            HistoryLevelPoint(0L, 80),
            HistoryLevelPoint(10 * minute, 70),
        ),
        stateSegments = listOf(
            StateSegment(0L, 10 * minute, PowerState.SCREEN_ON),
        ),
        appsKnown = false,
        topApps = emptyList(),
        screenOffTopApp = null,
        screenOffAppsKnown = false,
    )
}
