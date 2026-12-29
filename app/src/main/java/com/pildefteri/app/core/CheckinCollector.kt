package com.pildefteri.app.core

/**
 * Streaming parser for `dumpsys batterystats -c` (checkin) output.
 *
 * Checkin is emitted by the battery stats service as compact CSV lines. This parser
 * keeps only the history events and summary fields the app needs, avoiding the slow
 * text-format `awk` pipeline over the full 35 MB dump.
 */
internal class CheckinCollector {

    data class Result(
        val history: HistoryData,
        val summary: CycleSummary,
        val kernelWakeLocks: List<WakeLockEntry>,
        val partialWakeLocks: List<WakeLockEntry>,
    )

    private data class HspEntry(val uid: Int, val service: String)

    private val hsp = HashMap<Int, HspEntry>()

    private val statePoints = ArrayList<HistoryStatePoint>()
    private val levelPoints = ArrayList<HistoryLevelPoint>()
    private val chargePoints = ArrayList<HistoryChargePoint>()
    private val unplugEvents = ArrayList<Long>()
    private val wifiPoints = ArrayList<HistoryFlagPoint>()
    private val mobilePoints = ArrayList<HistoryFlagPoint>()
    private val gpsPoints = ArrayList<HistoryFlagPoint>()
    private val appEvents = ArrayList<HistoryAppEvent>()
    private val topEvents = ArrayList<HistoryTopEvent>()
    private val wakeEvents = ArrayList<HistoryWakeEvent>()
    private val temperaturePoints = ArrayList<HistoryTempPoint>()
    private var healthStatus: String? = null

    private val kernelWakeLocks = ArrayList<WakeLockEntry>()
    private val partialWakeLocks = ArrayList<WakeLockEntry>()

    private var currentTimeMs = 0L
    private var screenOn = false
    private var running = false
    private var plugged = false
    private var wifiOn = false
    private var mobileOn = false
    private var gpsOn = false
    private var stateInitialized = false
    private var signalInitialized = false
    private var lastLevel: Int? = null

    private var summaryStartClockMs: Long? = null
    private var summaryCapacityMah: Double? = null
    private var summaryComputedDrainMah: Double? = null
    private var summaryActualDrainMah: Double? = null
    private var summaryDischargeMah: Double? = null
    private var summaryScreenOffDischargeMah: Double? = null
    private var summaryScreenOnDischargeMah: Double? = null

    fun consume(line: String) {
        if (line.startsWith("9,h,")) {
            parseHistoryLine(line)
            return
        }
        if (line.startsWith("9,hsp,")) {
            parseStringPool(line)
            return
        }
        if (line.startsWith("9,0,l,bt,")) {
            parseBatteryLine(line)
            return
        }
        if (line.startsWith("9,0,l,dc,")) {
            parseDischargeLine(line)
            return
        }
        if (line.startsWith("9,0,l,pws,")) {
            parsePowerSummaryLine(line)
            return
        }
        if (line.startsWith("9,0,l,kwl,")) {
            parseKernelWakeLock(line)
            return
        }
        if (line.startsWith("9,") && line.contains(",l,wl,")) {
            parseWakelock(line)
        }
    }

    fun result(): Result {
        val history = HistoryData(
            statePoints = statePoints,
            levelPoints = levelPoints,
            chargePoints = chargePoints,
            unplugEventsMs = unplugEvents,
            wifiPoints = wifiPoints,
            mobilePoints = mobilePoints,
            gpsPoints = gpsPoints,
            appEvents = appEvents,
            topEvents = topEvents,
            wakeEvents = wakeEvents,
            temperaturePoints = temperaturePoints,
            healthStatus = healthStatus,
        )
        val summary = CycleSummary(
            startClockMs = summaryStartClockMs,
            capacityMah = summaryCapacityMah,
            computedDrainMah = summaryComputedDrainMah,
            actualDrainMah = summaryActualDrainMah,
            dischargeMah = summaryDischargeMah,
            screenOffDischargeMah = summaryScreenOffDischargeMah,
            screenOnDischargeMah = summaryScreenOnDischargeMah,
        )
        kernelWakeLocks.sortByDescending { it.runningMs }
        partialWakeLocks.sortByDescending { it.runningMs }
        return Result(
            history = history,
            summary = summary,
            kernelWakeLocks = kernelWakeLocks.take(50),
            partialWakeLocks = partialWakeLocks.take(110),
        )
    }

    private fun parseStringPool(line: String) {
        val first = line.indexOf(',', 6)
        if (first < 0) return
        val second = line.indexOf(',', first + 1)
        if (second < 0) return
        val index = line.substring(6, first).toIntOrNull() ?: return
        val uid = line.substring(first + 1, second).toIntOrNull() ?: return
        var service = line.substring(second + 1)
        if (service.length >= 2 && service[0] == '"' && service[service.length - 1] == '"') {
            service = service.substring(1, service.length - 1)
        }
        hsp[index] = HspEntry(uid, service)
    }

    private fun parseBatteryLine(line: String) {
        val f = line.split(',')
        f.getOrNull(9)?.toLongOrNull()?.let { if (it > 0) summaryStartClockMs = it }
        f.getOrNull(12)?.toDoubleOrNull()?.let { if (it > 0) summaryCapacityMah = it }
    }

    private fun parseDischargeLine(line: String) {
        val f = line.split(',')
        val discharge = f.getOrNull(8)?.toDoubleOrNull()
        val screenOff = f.getOrNull(9)?.toDoubleOrNull()
        if (discharge != null) summaryDischargeMah = discharge
        if (screenOff != null) summaryScreenOffDischargeMah = screenOff
        if (discharge != null && screenOff != null) {
            summaryScreenOnDischargeMah = (discharge - screenOff).coerceAtLeast(0.0)
        }
    }

    private fun parsePowerSummaryLine(line: String) {
        val f = line.split(',')
        f.getOrNull(4)?.toDoubleOrNull()?.let { if (it > 0) summaryCapacityMah = it }
        f.getOrNull(5)?.toDoubleOrNull()?.let { summaryComputedDrainMah = it }
        f.getOrNull(6)?.toDoubleOrNull()?.let { summaryActualDrainMah = it }
    }

    private fun parseKernelWakeLock(line: String) {
        val q1 = line.indexOf('"', 10)
        if (q1 < 0) return
        val q2 = line.lastIndexOf('"')
        if (q2 <= q1) return
        val name = line.substring(q1 + 1, q2)
        val rest = line.substring(q2 + 1).split(',')
        val totalMs = rest.getOrNull(1)?.toLongOrNull() ?: return
        val count = rest.getOrNull(2)?.toIntOrNull() ?: 0
        if (name.isNotEmpty() && totalMs > 0) {
            kernelWakeLocks.add(
                WakeLockEntry(name = name, uid = null, runningMs = totalMs, count = count)
            )
        }
    }

    private fun parseWakelock(line: String) {
        val tag = line.indexOf(",l,wl,", 2)
        if (tag < 0) return
        val uid = line.substring(2, line.indexOf(',', 2)).toIntOrNull() ?: return
        val nameStart = tag + 6
        val nameEnd = line.indexOf(',', nameStart)
        if (nameEnd < 0) return
        val name = line.substring(nameStart, nameEnd)
        val vals = line.substring(nameEnd + 1).split(',')
        if (vals.size < 12) return
        val label = vals[7]
        if (label != "p") return
        val totalMs = vals[6].toLongOrNull() ?: return
        val count = vals[8].toIntOrNull() ?: 0
        if (name.isNotEmpty() && totalMs > 0) {
            partialWakeLocks.add(
                WakeLockEntry(name = name, uid = uid, runningMs = totalMs, count = count)
            )
        }
    }

    private fun parseHistoryLine(line: String) {
        val len = line.length
        val pos = 4
        val comma = line.indexOf(',', pos)
        val timeEnd = if (comma < 0) len else comma
        var colon = -1
        var i = pos
        while (i < timeEnd) {
            if (line[i] == ':') {
                colon = i
                break
            }
            i++
        }
        if (colon >= 0) {
            val rest = line.substring(colon + 1, timeEnd)
            if (rest.startsWith("TIME:")) {
                rest.substring(5).toLongOrNull()?.let { currentTimeMs = it }
            } else if (rest.startsWith("RESET:TIME:")) {
                rest.substring(11).toLongOrNull()?.let { currentTimeMs = it }
            } else {
                parseLongRange(line, pos, colon)?.let { currentTimeMs += it }
            }
        } else {
            parseLongRange(line, pos, timeEnd)?.let { currentTimeMs += it }
        }
        if (comma < 0 || comma + 1 >= len) return
        val eventsStart = comma + 1

        var screenSign = 0
        var runSign = 0
        var wifiSign = 0
        var mobileSign = 0
        var gpsSign = 0
        var plugPlusPos = -1
        var plugMinusPos = -1
        var plugNone = false
        var hasFg = false
        var hasTop = false
        var hasWake = false
        var newLevel: Int? = null
        var tempVal: Int? = null
        var chargeVal: Int? = null
        var healthVal: String? = null

        val noQuotes = line.indexOf('"', eventsStart) < 0
        var p = eventsStart
        while (p < len) {
            val end: Int
            if (noQuotes) {
                val next = line.indexOf(',', p)
                end = if (next < 0) len else next
            } else {
                var e = p
                var inQuote = false
                while (e < len) {
                    val ch = line[e]
                    if (ch == '"') {
                        inQuote = !inQuote
                    } else if (ch == ',' && !inQuote) {
                        break
                    }
                    e++
                }
                end = e
            }
            val c0 = line[p]
            val tokenLen = end - p
            if (c0 == '+' || c0 == '-') {
                if (tokenLen == 2) {
                    when (line[p + 1]) {
                        'S' -> screenSign = if (c0 == '+') 1 else -1
                        'r' -> runSign = if (c0 == '+') 1 else -1
                        'W' -> wifiSign = if (c0 == '+') 1 else -1
                        'g' -> gpsSign = if (c0 == '+') 1 else -1
                    }
                } else if (tokenLen == 3) {
                    val a = line[p + 1]
                    val b = line[p + 2]
                    if (a == 'B' && b == 'P') {
                        if (c0 == '+') plugPlusPos = p else plugMinusPos = p
                    } else if (a == 'P' && b == 'r') {
                        mobileSign = if (c0 == '+') 1 else -1
                    }
                } else if (tokenLen >= 5) {
                    val c1 = line[p + 1]
                    if (c1 == 'E' && line[p + 4] == '=') {
                        val c2 = line[p + 2]
                        if (c2 == 'f' && line[p + 3] == 'g') {
                            hasFg = true
                            val h = resolveRange(line, p + 5, end)
                            if (h != null) {
                                appEvents.add(
                                    HistoryAppEvent(
                                        timeMs = currentTimeMs,
                                        uid = h.uid,
                                        packageName = h.service,
                                        foreground = c0 == '+',
                                    )
                                )
                            }
                        } else if (c2 == 't' && line[p + 3] == 'p') {
                            hasTop = true
                            val h = resolveRange(line, p + 5, end)
                            if (h != null) {
                                topEvents.add(
                                    HistoryTopEvent(
                                        timeMs = currentTimeMs,
                                        uid = h.uid,
                                        packageName = h.service,
                                        top = c0 == '+',
                                    )
                                )
                            }
                        }
                    }
                }
            } else if (c0 == 'B' && tokenLen >= 3) {
                when (line[p + 1]) {
                    'l' -> if (line[p + 2] == '=') newLevel = parseIntRange(line, p + 3, end)
                    't' -> if (line[p + 2] == '=') tempVal = parseIntRange(line, p + 3, end)
                    'c' -> if (tokenLen >= 5 && line[p + 2] == 'c' && line[p + 3] == '=') {
                        chargeVal = parseIntRange(line, p + 4, end)
                    }
                    'h' -> if (tokenLen >= 4 && line[p + 2] == '=') {
                        healthVal = healthWord(line[p + 3])
                    }
                    'p' -> if (tokenLen == 4 && line[p + 2] == '=' && line[p + 3] == 'n') {
                        plugNone = true
                    }
                }
            } else if (c0 == 'E' && tokenLen >= 4 && line[p + 1] == 's' && line[p + 2] == 'w' && line[p + 3] == '=') {
                hasWake = true
                val reason = resolveRange(line, p + 4, end)?.service.orEmpty()
                if (reason.isNotEmpty()) {
                    wakeEvents.add(
                        HistoryWakeEvent(
                            timeMs = currentTimeMs,
                            reason = reason,
                            fromScreenWake = true,
                        )
                    )
                }
            } else if (c0 == 'w' && tokenLen >= 3 && line[p + 1] == 'r' && line[p + 2] == '=') {
                hasWake = true
                val reason = resolveRange(line, p + 3, end)?.service?.trim().orEmpty()
                if (reason.isNotEmpty()) {
                    wakeEvents.add(
                        HistoryWakeEvent(
                            timeMs = currentTimeMs,
                            reason = reason,
                            fromScreenWake = false,
                        )
                    )
                }
            }
            p = end + 1
        }

        val plugPlus = if (plugNone) -1 else plugPlusPos
        val plugMinus = plugMinusPos
        var stateChanged = false
        if (screenSign != 0) {
            val newScreen = screenSign > 0
            if (newScreen != screenOn) {
                screenOn = newScreen
                stateChanged = true
            }
        }
        if (runSign != 0) {
            val newRunning = runSign > 0
            if (newRunning != running) {
                running = newRunning
                stateChanged = true
            }
        }
        var plugChanged = false
        if (plugPlus >= 0 || plugMinus >= 0) {
            val newPlugged = plugPlus > plugMinus
            if (newPlugged != plugged) {
                if (!newPlugged) unplugEvents.add(currentTimeMs)
                plugged = newPlugged
                stateChanged = true
            }
            plugChanged = true
        }
        val newWifi = if (wifiSign != 0) wifiSign > 0 else wifiOn
        val newMobile = if (mobileSign != 0) mobileSign > 0 else mobileOn
        val newGps = if (gpsSign != 0) gpsSign > 0 else gpsOn
        val signalsChanged = newWifi != wifiOn || newMobile != mobileOn || newGps != gpsOn
        val levelChanged = newLevel != null && newLevel != lastLevel
        val t = if (stateChanged || !stateInitialized || levelChanged || plugChanged ||
            signalsChanged || !signalInitialized || hasFg || hasTop || hasWake
        ) {
            currentTimeMs
        } else null
        if (t != null) {
            if (!signalInitialized) {
                wifiPoints.add(HistoryFlagPoint(t, newWifi))
                mobilePoints.add(HistoryFlagPoint(t, newMobile))
                gpsPoints.add(HistoryFlagPoint(t, newGps))
                signalInitialized = true
            } else if (signalsChanged) {
                if (newWifi != wifiOn) wifiPoints.add(HistoryFlagPoint(t, newWifi))
                if (newMobile != mobileOn) mobilePoints.add(HistoryFlagPoint(t, newMobile))
                if (newGps != gpsOn) gpsPoints.add(HistoryFlagPoint(t, newGps))
            }
            wifiOn = newWifi
            mobileOn = newMobile
            gpsOn = newGps
        }
        if (t != null && (!stateInitialized || stateChanged)) {
            statePoints.add(HistoryStatePoint(t, screenOn, running, plugged))
            stateInitialized = true
        }
        val level = newLevel
        if (level != null && level != lastLevel) {
            levelPoints.add(HistoryLevelPoint(t ?: currentTimeMs, level))
            lastLevel = level
        }
        val extraTime = t ?: currentTimeMs
        tempVal?.let { temperaturePoints.add(HistoryTempPoint(extraTime, it)) }
        healthVal?.let { healthStatus = it }
        chargeVal?.let { chargePoints.add(HistoryChargePoint(extraTime, it)) }
    }

    private fun resolveRange(line: String, start: Int, end: Int): HspEntry? {
        var i = start
        while (i < end) {
            if (line[i] == ':') break
            i++
        }
        if (i < end) {
            val uid = parseUidRange(line, start, i)
            var rs = i + 1
            var re = end
            if (re - rs >= 2 && line[rs] == '"' && line[re - 1] == '"') {
                rs++
                re--
            }
            return HspEntry(uid, line.substring(rs, re))
        }
        val idx = parseIntRange(line, start, end) ?: return null
        return hsp[idx]
    }

    private fun parseUidRange(line: String, start: Int, end: Int): Int {
        if (start < end && line[start] == 'u') {
            var a = start + 1
            while (a < end && line[a] != 'a') a++
            if (a in (start + 2) until (end - 1)) {
                val user = parseIntRange(line, start + 1, a) ?: return -1
                val app = parseIntRange(line, a + 1, end) ?: return -1
                return user * 100000 + 10000 + app
            }
        }
        return parseIntRange(line, start, end) ?: -1
    }

    private fun parseIntRange(line: String, start: Int, end: Int): Int? {
        val v = parseLongRange(line, start, end) ?: return null
        if (v > Int.MAX_VALUE || v < Int.MIN_VALUE) return null
        return v.toInt()
    }

    private fun parseLongRange(line: String, start: Int, end: Int): Long? {
        if (start >= end) return null
        var i = start
        var neg = false
        if (line[i] == '-') {
            neg = true
            i++
            if (i >= end) return null
        }
        var value = 0L
        while (i < end) {
            val d = line[i] - '0'
            if (d < 0 || d > 9) return null
            value = value * 10 + d
            i++
        }
        return if (neg) -value else value
    }

    private fun healthWord(c: Char): String = when (c) {
        'g' -> "good"
        'h' -> "overheat"
        'd' -> "dead"
        'v' -> "over-voltage"
        'f' -> "failure"
        'c' -> "cold"
        else -> "unknown"
    }
}
