package com.pildefteri.app.ui

import com.pildefteri.app.core.HistoryStatePoint
import com.pildefteri.app.core.PowerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrentSleepTimelineTest {

    private val hour = 3_600_000L

    @Test
    fun timelineClipsToSleepWindowAndKeepsStateOrder() {
        val start = 2 * hour
        val end = 9 * hour
        val points = listOf(
            HistoryStatePoint(1 * hour, screenOn = false, running = false),
            HistoryStatePoint(3 * hour, screenOn = false, running = true),
            HistoryStatePoint(3 * hour + 10 * 60_000L, screenOn = true, running = true),
            HistoryStatePoint(3 * hour + 11 * 60_000L, screenOn = false, running = false),
            HistoryStatePoint(10 * hour, screenOn = true, running = true),
        )
        val segments = sleepTimelineSegments(points, start, end)
        assertEquals(4, segments.size)
        assertEquals(PowerState.DEEP_SLEEP, segments[0].state)
        assertEquals(start, segments[0].startMs)
        assertEquals(3 * hour, segments[0].endMs)
        assertEquals(PowerState.AWAKE_SCREEN_OFF, segments[1].state)
        assertEquals(3 * hour, segments[1].startMs)
        assertEquals(3 * hour + 10 * 60_000L, segments[1].endMs)
        assertEquals(PowerState.SCREEN_ON, segments[2].state)
        assertEquals(3 * hour + 10 * 60_000L, segments[2].startMs)
        assertEquals(3 * hour + 11 * 60_000L, segments[2].endMs)
        assertEquals(PowerState.DEEP_SLEEP, segments[3].state)
        assertEquals(3 * hour + 11 * 60_000L, segments[3].startMs)
        assertEquals(end, segments[3].endMs)
    }

    @Test
    fun chargingGapIsLeftOutAndAdjacentStatesMerge() {
        val points = listOf(
            HistoryStatePoint(0L, screenOn = false, running = false),
            HistoryStatePoint(3 * hour, screenOn = false, running = false, charging = true),
            HistoryStatePoint(4 * hour, screenOn = false, running = false),
            HistoryStatePoint(10 * hour, screenOn = true, running = true),
        )
        val segments = sleepTimelineSegments(points, 0L, 8 * hour)
        assertEquals(2, segments.size)
        assertEquals(PowerState.DEEP_SLEEP, segments[0].state)
        assertEquals(0L, segments[0].startMs)
        assertEquals(3 * hour, segments[0].endMs)
        assertEquals(PowerState.DEEP_SLEEP, segments[1].state)
        assertEquals(4 * hour, segments[1].startMs)
        assertEquals(8 * hour, segments[1].endMs)
        assertTrue(segments.none { it.startMs == 3 * hour })
    }

    @Test
    fun emptyOrReversedWindowGivesNoSegments() {
        assertTrue(sleepTimelineSegments(emptyList(), 0L, hour).isEmpty())
        assertTrue(
            sleepTimelineSegments(
                listOf(HistoryStatePoint(0L, screenOn = false, running = false)),
                hour,
                0L,
            ).isEmpty()
        )
    }
}
