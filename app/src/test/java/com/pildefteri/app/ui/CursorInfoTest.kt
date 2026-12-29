package com.pildefteri.app.ui

import com.pildefteri.app.core.HistoryData
import com.pildefteri.app.core.HistoryLevelPoint
import com.pildefteri.app.core.HistoryStatePoint
import com.pildefteri.app.core.HistoryTopEvent
import com.pildefteri.app.core.HistoryWakeEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun testAppLabel(uid: Int, packageName: String): String? =
    if (packageName == "com.instagram.android") "Instagram" else null

class CursorInfoTest {

    @Test
    fun screenOnShowsTopApp() {
        val history = HistoryData(
            statePoints = listOf(HistoryStatePoint(0L, screenOn = true, running = true)),
            levelPoints = listOf(HistoryLevelPoint(0L, 80)),
            topEvents = listOf(
                HistoryTopEvent(1_000L, 10123, "com.instagram.android", top = true),
            ),
        )
        val info = cursorInfoAt(history, 5_000L, ::testAppLabel)
        assertEquals(CursorState.SCREEN_ON, info.state)
        assertEquals("80%", info.levelText)
        assertEquals("Instagram", info.appText)
        assertEquals("Screen on · Instagram", info.stateLine)
    }

    @Test
    fun screenOnWithoutTopAppStillShowsState() {
        val history = HistoryData(
            statePoints = listOf(HistoryStatePoint(0L, screenOn = true, running = true)),
        )
        val info = cursorInfoAt(history, 5_000L, ::testAppLabel)
        assertEquals(CursorState.SCREEN_ON, info.state)
        assertNull(info.appText)
        assertEquals("Screen on", info.stateLine)
        assertTrue(info.stateLine?.contains("Unknown") != true)
    }

    @Test
    fun awakeScreenOffShowsWakeReasonWithin60s() {
        val history = HistoryData(
            statePoints = listOf(
                HistoryStatePoint(0L, screenOn = false, running = false),
                HistoryStatePoint(60_000L, screenOn = false, running = true),
            ),
            wakeEvents = listOf(HistoryWakeEvent(59_000L, "rtc_alarm: wakeup")),
            levelPoints = listOf(HistoryLevelPoint(0L, 80)),
        )
        val info = cursorInfoAt(history, 90_000L, ::testAppLabel)
        assertEquals(CursorState.AWAKE, info.state)
        assertEquals("Alarm", info.wakeText)
        assertEquals("Awake · Alarm", info.stateLine)
    }

    @Test
    fun awakeReasonIsOmittedOutside60sOrWhenUnknown() {
        val history = HistoryData(
            statePoints = listOf(HistoryStatePoint(0L, screenOn = false, running = true)),
            wakeEvents = listOf(HistoryWakeEvent(0L, "unknown")),
        )
        val far = cursorInfoAt(history, 120_000L, ::testAppLabel)
        assertEquals("Awake", far.stateLine)
        assertNull(far.wakeText)
        val unknown = cursorInfoAt(history, 1_000L, ::testAppLabel)
        assertNull(unknown.wakeText)
        assertEquals("Awake", unknown.stateLine)
    }

    @Test
    fun deepSleepIsItsOwnState() {
        val history = HistoryData(
            statePoints = listOf(HistoryStatePoint(0L, screenOn = false, running = false)),
            levelPoints = listOf(HistoryLevelPoint(0L, 64)),
        )
        val info = cursorInfoAt(history, 10_000L, ::testAppLabel)
        assertEquals(CursorState.DEEP_SLEEP, info.state)
        assertEquals("Deep sleep", info.stateLine)
        assertNull(info.appText)
        assertNull(info.wakeText)
    }

    @Test
    fun chargingCoversState() {
        val history = HistoryData(
            statePoints = listOf(
                HistoryStatePoint(0L, screenOn = false, running = false),
                HistoryStatePoint(10_000L, screenOn = true, running = true, charging = true),
            ),
        )
        val info = cursorInfoAt(history, 20_000L, ::testAppLabel)
        assertEquals(CursorState.CHARGING, info.state)
        assertEquals("Charging", info.stateLine)
    }

    @Test
    fun missingHistoryOmitsUnknownText() {
        val info = cursorInfoAt(HistoryData(), 5_000L, ::testAppLabel)
        assertNull(info.state)
        assertNull(info.stateLine)
        assertNull(info.levelText)
        assertTrue(info.timeText.isNotBlank())
    }
}
