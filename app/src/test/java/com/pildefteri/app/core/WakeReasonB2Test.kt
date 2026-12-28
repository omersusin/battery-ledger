package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WakeReasonB2Test {

    @Test
    fun backgroundWakesAreRankedByScreenOffTimeSeparatelyFromUnlocks() {
        val snapshot = DeviceSnapshot(
            readAtMs = 10_800_000L,
            mode = AccessMode.DIRECT,
            readerUid = 10565,
            history = HistoryData(
                statePoints = listOf(
                    HistoryStatePoint(0L, screenOn = false, running = false),
                    HistoryStatePoint(3_600_000L, screenOn = true, running = true),
                    HistoryStatePoint(3_900_000L, screenOn = false, running = false),
                    HistoryStatePoint(7_200_000L, screenOn = false, running = true),
                    HistoryStatePoint(9_000_000L, screenOn = false, running = false),
                ),
                wakeEvents = listOf(
                    HistoryWakeEvent(3_600_000L, "android.policy:POWER", fromScreenWake = true),
                    HistoryWakeEvent(7_200_000L, "70 ipa", fromScreenWake = false),
                ),
            ),
            summary = CycleSummary(),
            uids = emptyList(),
            battery = BatteryInfo(level = 80),
            settings = emptyMap(),
        )
        val result = SleepAnalyzer.analyze(snapshot, 0L, 10_800_000L)
        assertTrue(result.causes.isNotEmpty())
        assertEquals("Mobile network", result.causes.first().label)
        assertEquals(30L * 60_000L, result.causes.first().awakeMs)
        assertEquals(1, result.causes.first().count)
        assertFalse(result.causes.any { it.label == "Power button" })
        assertTrue(result.screenOnCauses.isNotEmpty())
        assertEquals("Power button", result.screenOnCauses.first().label)
        assertEquals(5L * 60_000L, result.screenOnCauses.first().awakeMs)
    }

    @Test
    fun oneMapperUsedForAbortUnknownAndHardwareReasons() {
        assertEquals("Suspend abort", WakeReasonMapper.label("Abort: Pending Wakeup Sources: foo"))
        assertEquals("Unknown", WakeReasonMapper.label("unknown"))
        assertEquals("Unknown", WakeReasonMapper.label(null))
        assertEquals("Mobile network", WakeReasonMapper.label("70 ipa"))
        assertEquals("Other hardware wake", WakeReasonMapper.label("288 smp2p_3"))
        assertEquals("Alarm", WakeReasonMapper.label("260 pm8xxx_rtc_alarm"))
        assertEquals("Charger plugged in", WakeReasonMapper.label("android.server.power:PLUGGED:true"))
        assertEquals("Power button", SleepAnalyzer.wakeLabel("android.policy:POWER"))
    }

    @Test
    fun parserKeepsWakeReasonOnlyLinesIncludingAbortAndUnknown() {
        val file = File.createTempFile("pd_probe_wake_", ".txt")
        try {
            file.writeText(
                buildString {
                    appendLine(AccessCoordinator.MARK_UID)
                    appendLine("10565")
                    appendLine(AccessCoordinator.MARK_BATTERYSTATS)
                    appendLine("Battery History [Format: 2] (0% used, 0KB used of 0KB):")
                    appendLine("  12-22 10:41:55.583 040 wake_reason=0:\"Abort: Pending Wakeup Sources: foo\"")
                    appendLine("  12-22 10:42:00.000 040 wake_reason=0:\"unknown\"")
                    appendLine("  12-22 10:42:05.000 040 wake_reason=0:\"70 ipa\"")
                    appendLine("Per-PID Stats:")
                }
            )
            val parsed = ProbeParser.parse(file, AccessMode.DIRECT, 1_000L)
            val reasons = parsed.snapshot.history.wakeEvents.map { it.reason }
            assertEquals(3, reasons.size)
            assertEquals("Suspend abort", WakeReasonMapper.label(reasons[0]))
            assertEquals("Unknown", WakeReasonMapper.label(reasons[1]))
            assertEquals("Mobile network", WakeReasonMapper.label(reasons[2]))
        } finally {
            file.delete()
        }
    }
}
