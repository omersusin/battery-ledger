package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppBreakdownB3Test {

    @Test
    fun aggregatesComponentsAndNamesLikelyReason() {
        val aggregated = AppBreakdownAnalyzer.aggregate(
            mapOf(
                10001 to mapOf("screen" to 6.0, "cpu" to 2.0),
                10002 to mapOf("cpu" to 7.0, "wifi" to 1.0, "wakelock" to 0.5),
            ),
            listOf(10001, 10002),
        )
        assertEquals(9.0, aggregated["cpu"]!!, 0.001)
        assertEquals(6.0, aggregated["screen"]!!, 0.001)
        assertEquals(1.0, aggregated["wifi"]!!, 0.001)

        val breakdown = AppBreakdownAnalyzer.analyze(aggregated)
        assertEquals(16.5, breakdown.totalMah, 0.001)
        assertEquals("CPU", breakdown.components.first().label)
        assertEquals(55, breakdown.components.first().percent)
        assertEquals("CPU use", breakdown.likelyReason)
        assertTrue(breakdown.components.any { it.label == "Wi-Fi" })
    }

    @Test
    fun labelsAndEmptyBreakdownAreHonest() {
        assertEquals("Mobile network", AppBreakdownAnalyzer.label("mobile_radio"))
        assertEquals("Wakelocks", AppBreakdownAnalyzer.label("wakelock"))
        val empty = AppBreakdownAnalyzer.analyze(emptyMap())
        assertTrue(empty.components.isEmpty())
        assertNull(empty.likelyReason)
        assertEquals(0.0, empty.totalMah, 0.001)
    }
}
