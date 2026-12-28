package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProbeParserPlugA7Test {

    @Test
    fun stateDumpWithPlugNoneDoesNotSetChargingOrFalseUnplug() {
        val file = File.createTempFile("pd_probe_plug_", ".txt")
        try {
            file.writeText(
                buildString {
                    appendLine(AccessCoordinator.MARK_UID)
                    appendLine("10565")
                    appendLine(AccessCoordinator.MARK_BATTERYSTATS)
                    appendLine("Battery History [Format: 2] (0% used, 0KB used of 0KB):")
                    appendLine("  12-23 08:23:39.434 098 status=discharging health=good plug=none temp=283 volt=4451 charge=4279 +running +screen +plugged")
                    appendLine("  12-23 08:23:39.434 098 -plugged +cellular_high_tx_power")
                    appendLine("  12-23 08:23:39.434 098 -screen +screen")
                    appendLine("  12-24 00:28:49.318 091 status=charging plug=ac +plugged")
                    appendLine("  12-24 00:28:54.147 091 status=discharging plug=none -plugged -charging")
                    appendLine("Per-PID Stats:")
                    appendLine(AccessCoordinator.MARK_SETTINGS)
                }
            )
            val parsed = ProbeParser.parse(file, AccessMode.DIRECT, 1_000L)
            val states = parsed.snapshot.history.statePoints
            assertEquals(3, states.size)
            assertFalse(states.first().charging)
            assertTrue(states[1].charging)
            assertFalse(states[2].charging)
            assertEquals(1, states.count { it.charging })
            assertEquals(1, parsed.snapshot.history.unplugEventsMs.size)
            assertEquals(states[2].timeMs, parsed.snapshot.history.unplugEventsMs.single())
        } finally {
            file.delete()
        }
    }

    @Test
    fun plugNoneFullStateDumpDoesNotCreateUnplug() {
        val file = File.createTempFile("pd_probe_plug2_", ".txt")
        try {
            file.writeText(
                buildString {
                    appendLine(AccessCoordinator.MARK_UID)
                    appendLine("10565")
                    appendLine(AccessCoordinator.MARK_BATTERYSTATS)
                    appendLine("Battery History [Format: 2] (0% used, 0KB used of 0KB):")
                    appendLine("  12-26 05:56:26.563 100 status=full plug=none temp=189 charge=4505 +running +plugged")
                    appendLine("  12-26 05:56:26.563 100 -plugged")
                    appendLine("Per-PID Stats:")
                }
            )
            val parsed = ProbeParser.parse(file, AccessMode.DIRECT, 2_000L)
            val states = parsed.snapshot.history.statePoints
            assertTrue(states.none { it.charging })
            assertTrue(parsed.snapshot.history.unplugEventsMs.isEmpty())
        } finally {
            file.delete()
        }
    }
}
