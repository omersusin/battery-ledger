package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class ProbeParserWakeLocksB1Test {

    @Test
    fun parsesKernelAndPartialWakeLocksFromSummary() {
        val file = File.createTempFile("pd_probe_wl_", ".txt")
        try {
            file.writeText(
                buildString {
                    appendLine(AccessCoordinator.MARK_UID)
                    appendLine("10565")
                    appendLine(AccessCoordinator.MARK_BATTERYSTATS)
                    appendLine("Battery History [Format: 2] (0% used, 0KB used of 0KB):")
                    appendLine("  12-26 17:00:00.000 050 +running")
                    appendLine("Per-PID Stats:")
                    appendLine("Statistics since last charge:")
                    appendLine("  Start clock time: 2026-12-26-08-17-17")
                    appendLine("  All kernel wake locks:")
                    appendLine("  Kernel Wake lock PowerManagerService.WakeLocks: 18m 31s 562ms (635 times) realtime")
                    appendLine("  Kernel Wake lock soc:qcom,pmic_glink:qcom,battery_charger: 1s 260ms (25 times) realtime")
                    appendLine("  All partial wake locks:")
                    appendLine("  Wake lock u0a254 Checkin Service: 6m 58s 607ms (2 times) max=240010 actual=480020 realtime")
                    appendLine("  Wake lock 1000 AnyMotionDetector: 1m 33s 944ms (13 times) max=10212 actual=104417 realtime")
                    appendLine("  Wake lock 1000 GnssVisibilityControl realtime")
                    appendLine("  All wakeup reasons:")
                    appendLine("  Wakeup reason 288 smp2p_3: 1h 31m 43s 622ms (129 times) realtime")
                    appendLine(AccessCoordinator.MARK_SETTINGS)
                }
            )
            val parsed = ProbeParser.parse(file, AccessMode.DIRECT, 1_000L)
            val kernel = parsed.snapshot.kernelWakeLocks
            assertEquals(2, kernel.size)
            assertEquals("PowerManagerService.WakeLocks", kernel[0].name)
            assertNull(kernel[0].uid)
            assertEquals(18L * 60_000L + 31_000L + 562L, kernel[0].runningMs)
            assertEquals(635, kernel[0].count)
            assertEquals("soc:qcom,pmic_glink:qcom,battery_charger", kernel[1].name)
            assertEquals(1_260L, kernel[1].runningMs)
            assertEquals(25, kernel[1].count)

            val partial = parsed.snapshot.partialWakeLocks
            assertEquals(2, partial.size)
            assertEquals(10_254, partial[0].uid)
            assertEquals("Checkin Service", partial[0].name)
            assertEquals(6L * 60_000L + 58_000L + 607L, partial[0].runningMs)
            assertEquals(2, partial[0].count)
            assertEquals(1000, partial[1].uid)
            assertEquals("AnyMotionDetector", partial[1].name)
            assertEquals(93_944L, partial[1].runningMs)
            assertEquals(13, partial[1].count)
        } finally {
            file.delete()
        }
    }

    @Test
    fun parsesDurationWithDays() {
        val file = File.createTempFile("pd_probe_days_", ".txt")
        try {
            file.writeText(
                buildString {
                    appendLine(AccessCoordinator.MARK_UID)
                    appendLine("10565")
                    appendLine(AccessCoordinator.MARK_BATTERYSTATS)
                    appendLine("Battery History [Format: 2] (0% used, 0KB used of 0KB):")
                    appendLine("  12-26 17:00:00.000 050 +running")
                    appendLine("Per-PID Stats:")
                    appendLine("Statistics since last charge:")
                    appendLine("  All kernel wake locks:")
                    appendLine("  Kernel Wake lock LongLock: 1d 2h 3m 4s 5ms (2 times) realtime")
                    appendLine(AccessCoordinator.MARK_SETTINGS)
                }
            )
            val parsed = ProbeParser.parse(file, AccessMode.DIRECT, 1_000L)
            val lock = parsed.snapshot.kernelWakeLocks.single()
            assertEquals(93_784_005L, lock.runningMs)
            assertEquals(2, lock.count)
        } finally {
            file.delete()
        }
    }
}
