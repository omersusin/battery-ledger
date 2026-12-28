package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomAppSnapshotA6Test {

    @Test
    fun showsRealSnapshotTimesWhenWithin15Minutes() {
        val now = 7_200_000L
        val start = 2_400_000L
        val baseline = stored(ts = start - 600_000L, uids = mapOf(12345 to 5.0))
        val snapshot = snapshot(now)
        val analysis = analyze(snapshot, start, now, baseline, null)
        assertTrue(analysis.appsKnown)
        assertEquals(1, analysis.allApps.size)
        assertEquals(baseline.ts, analysis.appDataStartMs)
        assertEquals(now, analysis.appDataEndMs)
        assertNull(analysis.note)
    }

    @Test
    fun startSnapshotMoreThan15MinutesAwayIsUnknown() {
        val now = 7_200_000L
        val start = 2_400_000L
        val baseline = stored(ts = start - 16L * 60_000L, uids = mapOf(12345 to 5.0))
        val analysis = analyze(snapshot(now), start, now, baseline, null)
        assertFalse(analysis.appsKnown)
        assertTrue(analysis.allApps.isEmpty())
        assertNull(analysis.appDataStartMs)
        assertNotNull(analysis.note)
        assertTrue(analysis.note!!.contains("more than 15 minutes"))
    }

    @Test
    fun endSnapshotMoreThan15MinutesAwayIsUnknown() {
        val now = 7_200_000L
        val start = 0L
        val end = 3_600_000L
        val baseline = stored(ts = start, uids = mapOf(12345 to 5.0))
        val endSnap = stored(ts = end - 20L * 60_000L, uids = mapOf(12345 to 9.0))
        val analysis = analyze(snapshot(now), start, end, baseline, endSnap)
        assertFalse(analysis.appsKnown)
        assertNull(analysis.appDataEndMs)
        assertTrue(analysis.note!!.contains("selected end"))
    }

    private fun analyze(
        snapshot: DeviceSnapshot,
        start: Long,
        end: Long,
        baseline: StoredSnapshot,
        endSnap: StoredSnapshot?,
    ): PeriodAnalysis = PeriodAnalyzer.analyze(
        snapshot = snapshot,
        selection = PeriodSelection(PeriodKind.CUSTOM, start, end),
        latestUnplug = null,
        customStartSnapshot = baseline,
        customEndSnapshot = endSnap,
        nowMs = snapshot.readAtMs,
    )

    private fun snapshot(now: Long): DeviceSnapshot = DeviceSnapshot(
        readAtMs = now,
        mode = AccessMode.DIRECT,
        readerUid = 10565,
        history = HistoryData(),
        summary = CycleSummary(startClockMs = 0L, capacityMah = 5000.0),
        uids = listOf(UidEstimate(uid = 12345, powerMah = 10.0)),
        battery = BatteryInfo(level = 80),
        settings = emptyMap(),
    )

    private fun stored(ts: Long, uids: Map<Int, Double>): StoredSnapshot = StoredSnapshot(
        ts = ts,
        kind = SnapshotStore.KIND_OPEN,
        batteryLevel = 90,
        cycleStartMs = 0L,
        computedDrainMah = null,
        capacityMah = 5000.0,
        uids = uids,
        screenOffUids = emptyMap(),
    )
}
