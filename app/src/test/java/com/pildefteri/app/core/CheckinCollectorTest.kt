package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CheckinCollectorTest {

    @Test
    fun parsesCheckinHistorySummaryAndUsageDetails() {
        val file = File.createTempFile("pd_checkin_", ".txt")
        try {
            file.writeText(
                buildString {
                    appendLine(AccessCoordinator.MARK_UID)
                    appendLine("10565")
                    appendLine(AccessCoordinator.MARK_CHECKIN)
                    appendLine("9,0,i,vers,36,216,CQ2A.260729.002")
                    appendLine("9,hsp,0,10211,\"com.example.app\"")
                    appendLine("9,h,0:TIME:1700000000000")
                    appendLine("9,h,0,Bl=80,Bs=d,Bh=g,Bp=n,Bt=300,Bcc=3000,+r,+S,+W")
                    appendLine("9,h,1000,+BP,Bl=79,Bcc=2900,Bt=310,+Efg=0,wr=0:\"Abort: test, comma\"")
                    appendLine("9,h,500,-S,+Etp=u0a212:\"com.inline.app\",Esw=u0a596:\"inline:reason, comma\",-Efg=0")
                    appendLine("9,h,500,-BP")
                    appendLine("9,0,l,bt,0,0,0,0,0,1700000000000,0,0,4500,0,0,0")
                    appendLine("9,0,l,dc,10,20,5,1,1000,100,0,0,0,0")
                    appendLine("9,0,l,pws,4500,900,900,950")
                    appendLine("9,0,l,kwl,\"KernelLock\",1234,5,-1,-1")
                    appendLine("9,1000,l,wl,MyLock,0,f,0,0,0,0,500,p,2,0,100,700,700,bp,1,0,100,700,700,0,w,0,0,0,0")
                    appendLine(AccessCoordinator.MARK_USAGE)
                    appendLine("Estimated power use (mAh):")
                    appendLine("  Capacity: 4500, Computed drain: 900, actual drain: 900")
                    appendLine("UID u0a212: 12.5 fg: 0.1 (1m) bg: 0.2 (2m) fgs: 0.0 (0ms) cached: 0.3 (3m)")
                    appendLine("  screen=10.0 wifi=2.5")
                    appendLine("  (on battery, screen on) screen=10.0")
                    appendLine("  (on battery, screen off/doze) screen=0.0")
                }
            )
            val parsed = ProbeParser.parse(file, AccessMode.DIRECT, 1_700_000_100_000L)
            val snapshot = parsed.snapshot
            val history = snapshot.history

            assertEquals(10565, parsed.readerUid)
            assertEquals(4, history.statePoints.size)
            assertEquals(listOf(1700000000000L, 1700000001000L, 1700000001500L, 1700000002000L),
                history.statePoints.map { it.timeMs })
            assertTrue(history.statePoints[0].screenOn)
            assertTrue(history.statePoints[0].running)
            assertFalse(history.statePoints[0].charging)
            assertTrue(history.statePoints[1].charging)
            assertFalse(history.statePoints[2].screenOn)
            assertFalse(history.statePoints[3].charging)
            assertEquals(listOf(1700000002000L), history.unplugEventsMs)

            assertEquals(listOf(80, 79), history.levelPoints.map { it.level })
            assertEquals(listOf(300, 310), history.temperaturePoints.map { it.tempTenthsC })
            assertEquals(listOf(3000, 2900), history.chargePoints.map { it.chargeMah })
            assertEquals("good", history.healthStatus)
            assertTrue(history.wifiPoints.first().active)

            assertEquals(2, history.appEvents.size)
            assertEquals(10211, history.appEvents[0].uid)
            assertEquals("com.example.app", history.appEvents[0].packageName)
            assertTrue(history.appEvents[0].foreground)
            assertEquals(1700000001000L, history.appEvents[0].timeMs)
            assertFalse(history.appEvents[1].foreground)

            val top = history.topEvents.single()
            assertEquals(10212, top.uid)
            assertEquals("com.inline.app", top.packageName)
            assertTrue(top.top)

            assertEquals(2, history.wakeEvents.size)
            assertEquals("Abort: test, comma", history.wakeEvents[0].reason)
            assertFalse(history.wakeEvents[0].fromScreenWake)
            assertEquals("inline:reason, comma", history.wakeEvents[1].reason)
            assertTrue(history.wakeEvents[1].fromScreenWake)

            val summary = snapshot.summary
            assertEquals(1700000000000L, summary.startClockMs)
            assertEquals(4500.0, summary.capacityMah!!, 0.001)
            assertEquals(900.0, summary.computedDrainMah!!, 0.001)
            assertEquals(900.0, summary.actualDrainMah!!, 0.001)
            assertEquals(1000.0, summary.dischargeMah!!, 0.001)
            assertEquals(100.0, summary.screenOffDischargeMah!!, 0.001)
            assertEquals(900.0, summary.screenOnDischargeMah!!, 0.001)

            assertEquals(1, snapshot.kernelWakeLocks.size)
            assertEquals("KernelLock", snapshot.kernelWakeLocks[0].name)
            assertEquals(1234L, snapshot.kernelWakeLocks[0].runningMs)
            assertEquals(5, snapshot.kernelWakeLocks[0].count)
            assertEquals(1, snapshot.partialWakeLocks.size)
            assertEquals(1000, snapshot.partialWakeLocks[0].uid)
            assertEquals("MyLock", snapshot.partialWakeLocks[0].name)
            assertEquals(500L, snapshot.partialWakeLocks[0].runningMs)
            assertEquals(2, snapshot.partialWakeLocks[0].count)

            val uid = snapshot.uids.single()
            assertEquals(10212, uid.uid)
            assertEquals(12.5, uid.powerMah, 0.001)
            assertEquals(60_000L, uid.fgMs)
            assertEquals(120_000L, uid.bgMs)
            assertEquals(180_000L, uid.cachedMs)
            assertEquals(10.0, uid.components["screen"]!!, 0.001)
            assertEquals(2.5, uid.components["wifi"]!!, 0.001)
            assertEquals(10.0, uid.screenOnMah, 0.001)
            assertNull(uid.screenOnComponents["wifi"])
        } finally {
            file.delete()
        }
    }

    @Test
    fun ignoresNegativeClockDeltaAndPlugNoneSnapshot() {
        val file = File.createTempFile("pd_checkin_edge_", ".txt")
        try {
            file.writeText(
                buildString {
                    appendLine(AccessCoordinator.MARK_UID)
                    appendLine("10565")
                    appendLine(AccessCoordinator.MARK_CHECKIN)
                    appendLine("9,h,0:TIME:1700000000000")
                    appendLine("9,h,0,Bl=98,Bs=d,Bh=g,Bp=n,+r,+S,+BP")
                    appendLine("9,h,-87,Bl=98")
                    appendLine("9,h,100,Bl=97")
                }
            )
            val parsed = ProbeParser.parse(file, AccessMode.DIRECT, 1_700_000_100_000L)
            val history = parsed.snapshot.history
            assertTrue(history.statePoints.none { it.charging })
            assertTrue(history.unplugEventsMs.isEmpty())
            assertEquals(listOf(98, 97), history.levelPoints.map { it.level })
            assertEquals(1700000000000L, history.levelPoints.first().timeMs)
        } finally {
            file.delete()
        }
    }
}
