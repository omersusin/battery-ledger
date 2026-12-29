package com.pildefteri.app.core

import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object ProbeParser {

    private val historyRegex = Regex(
        """^\s*(\d{2})-(\d{2}) (\d{2}):(\d{2}):(\d{2})\.(\d+)\s+(\d{3})(.*)$"""
    )
    private val historyHeaderRegex = Regex(
        """Battery History \[Format: \d+\] \((\d+)% used, (\d+)KB used of (\d+)KB"""
    )
    private val fgEventRegex = Regex("""(?:^|\s)([+-])fg=(u\d+a\d+|\d+):"([^"]*)"""")
    private val topEventRegex = Regex("""(?:^|\s)([+-])top=(u\d+a\d+|\d+):"([^"]*)"""")
    private val screenWakeRegex = Regex("""(?:^|\s)screenwake=(?:u\d+a\d+|\d+):"([^"]*)"""")
    private val wakeReasonRegex = Regex("""(?:^|\s)wake_reason=(?:u\d+a\d+|\d+):"([^"]*)"""")
    private val tempRegex = Regex("""(?:^|\s)temp=(-?\d+)""")
    private val healthRegex = Regex("""(?:^|\s)health=([a-zA-Z_]+)""")
    private val chargeRegex = Regex("""(?:^|\s)charge=(-?\d+)""")
    private val thermalReadingRegex = Regex(
        """Temperature\{mValue=([-0-9.]+), mType=(\d+), mName=([^,]+), mStatus=\d+\}"""
    )
    private val alarmTopRegex = Regex(
        """^\+\s*(\S+)\s+running,\s+(\d+)\s+wakeups,\s+(\d+)\s+alarms:\s+(u\d+a\d+|\d+):(.+)$"""
    )
    private val kernelWakeLockRegex = Regex("""^Kernel Wake lock (.+): (.+) \((\d+) times\)""")
    private val partialWakeLockRegex = Regex("""^Wake lock (u\d+a\d+|\d+) (.+): (.+) \((\d+) times\)""")
    private val uidLineRegex = Regex(
        """^UID\s+(u\d+a\d+|\d+):\s+([0-9]+(?:\.[0-9]+)?)(.*)$"""
    )
    private val componentRegex = Regex(
        """([a-zA-Z_]+(?::[a-zA-Z_]+)?)=([0-9]+(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?)"""
    )
    private val epuTotalsRegex = Regex(
        """Capacity:\s*([0-9]+(?:\.[0-9]+)?),\s*Computed drain:\s*([0-9]+(?:\.[0-9]+)?),\s*actual drain:\s*([0-9]+(?:\.[0-9]+)?)"""
    )
    private val numberRegex = Regex("""[0-9]+(?:\.[0-9]+)?""")
    private val clockFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss", Locale.US)
    private val localTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)
    private val zone = ZoneId.systemDefault()

    private val topLevelComponents = setOf(
        "screen", "cpu", "wifi", "audio", "video", "camera", "flashlight",
        "sensors", "mobile_radio", "wakelock", "gps", "gnss", "bluetooth",
        "phone", "radio", "nfc", "ir",
    )

    private enum class BsSection { HISTORY, SUMMARY, EPU, OTHER }
    private enum class Section {
        PREAMBLE, UID, BATTERYSTATS, CHECKIN, USAGE, ALARM, POWER, DEVICEIDLE,
        BATTERY, THERMAL, SYSFS, MODULES, SETTINGS,
    }

    private class UidBuilder(val uid: Int, val powerMah: Double) {
        var fgMs: Long? = null
        var bgMs: Long? = null
        var fgsMs: Long? = null
        var cachedMs: Long? = null
        val components = LinkedHashMap<String, Double>()
        val screenOn = LinkedHashMap<String, Double>()
        val screenOff = LinkedHashMap<String, Double>()

        fun build(): UidEstimate = UidEstimate(
            uid = uid,
            powerMah = powerMah,
            fgMs = fgMs,
            bgMs = bgMs,
            fgsMs = fgsMs,
            cachedMs = cachedMs,
            components = components.toMap(),
            screenOnComponents = screenOn.toMap(),
            screenOffComponents = screenOff.toMap(),
        )
    }

    fun parse(file: File, mode: AccessMode, readAtMs: Long): ParsedProbe {
        var readerUid: Int? = null
        var section = Section.PREAMBLE
        var bsSection = BsSection.HISTORY
        var sawCheckin = false
        val checkin = CheckinCollector()

        var historyMemoryUsed: Int? = null
        var historyMemoryCapacity: Int? = null
        val statePoints = ArrayList<HistoryStatePoint>()
        val levelPoints = ArrayList<HistoryLevelPoint>()
        val chargePoints = ArrayList<HistoryChargePoint>()
        val unplugEvents = ArrayList<Long>()
        val wifiPoints = ArrayList<HistoryFlagPoint>()
        val mobilePoints = ArrayList<HistoryFlagPoint>()
        val gpsPoints = ArrayList<HistoryFlagPoint>()
        val appEvents = ArrayList<HistoryAppEvent>()
        val topEvents = ArrayList<HistoryTopEvent>()
        val wakeEvents = ArrayList<HistoryWakeEvent>()
        val temperaturePoints = ArrayList<HistoryTempPoint>()
        var healthStatus: String? = null
        var screenOn = false
        var running = false
        var plugged = false
        var wifiOn = false
        var mobileOn = false
        var gpsOn = false
        var stateInitialized = false
        var signalInitialized = false
        var lastLevel: Int? = null

        var summaryStartClockMs: Long? = null
        var summaryCapacityMah: Double? = null
        var computedDrainMah: Double? = null
        var actualDrainMah: Double? = null
        var dischargeMah: Double? = null
        var screenOffDischargeMah: Double? = null
        var screenOnDischargeMah: Double? = null

        val uids = ArrayList<UidEstimate>()
        var currentUid: UidBuilder? = null

        var battery = BatteryInfo()
        val settings = LinkedHashMap<String, String>()
        var thermalStatus: Int? = null
        val thermalCached = ArrayList<ThermalReading>()
        val thermalCurrent = ArrayList<ThermalReading>()
        val partialWakeLocks = ArrayList<WakeLockEntry>()
        val kernelWakeLocks = ArrayList<WakeLockEntry>()
        var inCachedTemps = false
        var inCurrentTemps = false
        val alarms = ArrayList<AlarmEntry>()
        var inTopAlarms = false
        var lastAlarmIndex = -1
        val modules = ArrayList<RootModule>()
        var modulePath: String? = null
        var moduleEnabled = true
        var moduleId: String? = null
        var moduleName: String? = null
        var moduleVersion: String? = null
        var moduleDescription: String? = null

        val now = LocalDate.now(zone)
        val monthDayFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS", Locale.US)
        var lastHistoryTimeCacheKey: String? = null
        var lastHistoryTimeMs: Long? = null

        fun historyTimeMs(m: MatchResult): Long {
            val key = "${m.groupValues[1]}-${m.groupValues[2]} ${m.groupValues[3]}:${m.groupValues[4]}:${m.groupValues[5]}.${m.groupValues[6]}"
            if (key == lastHistoryTimeCacheKey && lastHistoryTimeMs != null) return lastHistoryTimeMs!!
            val month = m.groupValues[1].toInt()
            val day = m.groupValues[2].toInt()
            val hour = m.groupValues[3].toInt()
            val minute = m.groupValues[4].toInt()
            val second = m.groupValues[5].toInt()
            val millis = m.groupValues[6].padEnd(3, '0').take(3).toInt()
            var year = now.year
            var dt = LocalDateTime.of(year, month, day, hour, minute, second, millis * 1_000_000)
            if (dt.isAfter(now.atStartOfDay().plusDays(2))) {
                year -= 1
                dt = LocalDateTime.of(year, month, day, hour, minute, second, millis * 1_000_000)
            }
            val ms = dt.atZone(zone).toInstant().toEpochMilli()
            lastHistoryTimeCacheKey = key
            lastHistoryTimeMs = ms
            return ms
        }

        fun finalizeUid() {
            currentUid?.let { uids.add(it.build()) }
            currentUid = null
        }

        fun parseSummaryLine(trimmed: String) {
            when {
                trimmed.startsWith("Estimated battery capacity:") -> {
                    summaryCapacityMah = numberRegex.find(trimmed)?.value?.toDoubleOrNull()
                }
                trimmed.startsWith("Start clock time:") -> {
                    val value = trimmed.substringAfter(':').trim()
                    summaryStartClockMs = runCatching {
                        LocalDateTime.parse(value, clockFormatter).atZone(zone).toInstant().toEpochMilli()
                    }.getOrNull()
                }
                trimmed.startsWith("Discharge:") -> {
                    dischargeMah = numberRegex.find(trimmed)?.value?.toDoubleOrNull()
                }
                trimmed.startsWith("Screen off discharge:") -> {
                    screenOffDischargeMah = numberRegex.find(trimmed)?.value?.toDoubleOrNull()
                }
                trimmed.startsWith("Screen on discharge:") -> {
                    screenOnDischargeMah = numberRegex.find(trimmed)?.value?.toDoubleOrNull()
                }
                trimmed.startsWith("Kernel Wake lock ") -> {
                    val m = kernelWakeLockRegex.find(trimmed)
                    if (m != null) {
                        val duration = parseDuration(m.groupValues[2])
                        val count = m.groupValues[3].toIntOrNull()
                        if (duration != null && count != null) {
                            kernelWakeLocks.add(
                                WakeLockEntry(
                                    name = m.groupValues[1].trim(),
                                    uid = null,
                                    runningMs = duration,
                                    count = count,
                                )
                            )
                        }
                    }
                }
                trimmed.startsWith("Wake lock ") -> {
                    val m = partialWakeLockRegex.find(trimmed)
                    if (m != null) {
                        val uid = parseUid(m.groupValues[1])
                        val duration = parseDuration(m.groupValues[3])
                        val count = m.groupValues[4].toIntOrNull()
                        if (uid >= 0 && duration != null && count != null) {
                            partialWakeLocks.add(
                                WakeLockEntry(
                                    name = m.groupValues[2].trim(),
                                    uid = uid,
                                    runningMs = duration,
                                    count = count,
                                )
                            )
                        }
                    }
                }
            }
        }

        fun parseUidLine(trimmed: String): UidBuilder? {
            val m = uidLineRegex.matchEntire(trimmed)
            if (m != null) {
                val uid = parseUid(m.groupValues[1])
                val power = m.groupValues[2].toDoubleOrNull() ?: return null
                val rest = m.groupValues[3]
                val builder = UidBuilder(uid, power)
                builder.fgMs = durationAfterLabel(rest, "fg")
                builder.bgMs = durationAfterLabel(rest, "bg")
                builder.fgsMs = durationAfterLabel(rest, "fgs")
                builder.cachedMs = durationAfterLabel(rest, "cached")
                return builder
            }
            return null
        }

        fun parseEpuLine(rawLine: String) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("Capacity:")) {
                val m = epuTotalsRegex.find(trimmed)
                if (m != null) {
                    summaryCapacityMah = m.groupValues[1].toDoubleOrNull()
                    computedDrainMah = m.groupValues[2].toDoubleOrNull()
                    actualDrainMah = m.groupValues[3].toDoubleOrNull()
                }
            } else {
                val newUid = parseUidLine(trimmed)
                if (newUid != null) {
                    finalizeUid()
                    currentUid = newUid
                } else {
                    val builder = currentUid
                    if (builder != null && trimmed.contains('=')) {
                        when {
                            trimmed.startsWith("(on battery, screen on)") -> {
                                builder.screenOn.putAll(mergeComponents(builder.screenOn, trimmed))
                            }
                            trimmed.startsWith("(on battery, screen off/doze)") -> {
                                builder.screenOff.putAll(mergeComponents(builder.screenOff, trimmed))
                            }
                            !trimmed.startsWith("(") -> {
                                builder.components.putAll(mergeComponents(builder.components, trimmed))
                            }
                        }
                    }
                }
            }
        }

        fun parseOpenBatteryStatsLine(rawLine: String) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("Kernel Wake lock ") || trimmed.startsWith("Wake lock ")) {
                val km = kernelWakeLockRegex.find(trimmed)
                if (km != null) {
                    val duration = parseDuration(km.groupValues[2])
                    val count = km.groupValues[3].toIntOrNull()
                    if (duration != null && count != null) {
                        kernelWakeLocks.add(
                            WakeLockEntry(
                                name = km.groupValues[1].trim(),
                                uid = null,
                                runningMs = duration,
                                count = count,
                            )
                        )
                    }
                    return
                }
                val pm = partialWakeLockRegex.find(trimmed)
                if (pm != null) {
                    val uid = parseUid(pm.groupValues[1])
                    val duration = parseDuration(pm.groupValues[3])
                    val count = pm.groupValues[4].toIntOrNull()
                    if (uid >= 0 && duration != null && count != null) {
                        partialWakeLocks.add(
                            WakeLockEntry(
                                name = pm.groupValues[2].trim(),
                                uid = uid,
                                runningMs = duration,
                                count = count,
                            )
                        )
                    }
                    return
                }
            }
            if (!trimmed.startsWith("Per-PID Stats:") && bsSection == BsSection.HISTORY) {
                val m = historyRegex.matchEntire(rawLine)
                if (m != null) {
                    val level = m.groupValues[7].toIntOrNull()
                    val rest = m.groupValues[8]
                    var stateChanged = false
                    val screenPos = lastTokenPosition(rest, listOf("+screen", "-screen"))
                    if (screenPos >= 0) {
                        val newScreen = screenPos == lastTokenPosition(rest, listOf("+screen")) ||
                            lastTokenPosition(rest, listOf("+screen")) > lastTokenPosition(rest, listOf("-screen"))
                        if (newScreen != screenOn) {
                            screenOn = newScreen
                            stateChanged = true
                        }
                    }
                    val runPlus = lastTokenPosition(rest, listOf("+running"))
                    val runMinus = lastTokenPosition(rest, listOf("-running"))
                    if (runPlus >= 0 || runMinus >= 0) {
                        val newRunning = runPlus > runMinus
                        if (newRunning != running) {
                            running = newRunning
                            stateChanged = true
                        }
                    }
                    val plugNone = rest.contains("plug=none")
                    val plugPlus = if (plugNone) -1 else lastTokenPosition(rest, listOf("+plugged"))
                    val plugMinus = lastTokenPosition(rest, listOf("-plugged"))
                    var plugChanged = false
                    if (plugPlus >= 0 || plugMinus >= 0) {
                        val newPlugged = plugPlus > plugMinus
                        if (newPlugged != plugged) {
                            if (!newPlugged) unplugEvents.add(historyTimeMs(m))
                            plugged = newPlugged
                            stateChanged = true
                        }
                        plugChanged = true
                    }

                    var newWifi = wifiOn
                    if (rest.contains("+wifi") || rest.contains("-wifi")) {
                        val plus = lastTokenPosition(rest, listOf("+wifi"))
                        val minus = lastTokenPosition(rest, listOf("-wifi"))
                        if (plus >= 0 || minus >= 0) newWifi = plus > minus
                    }
                    var newMobile = mobileOn
                    if (rest.contains("+mobile_radio") || rest.contains("-mobile_radio")) {
                        val plus = lastTokenPosition(rest, listOf("+mobile_radio"))
                        val minus = lastTokenPosition(rest, listOf("-mobile_radio"))
                        if (plus >= 0 || minus >= 0) newMobile = plus > minus
                    }
                    var newGps = gpsOn
                    if (rest.contains("+gps") || rest.contains("-gps")) {
                        val plus = lastTokenPosition(rest, listOf("+gps"))
                        val minus = lastTokenPosition(rest, listOf("-gps"))
                        if (plus >= 0 || minus >= 0) newGps = plus > minus
                    }
                    val signalsChanged = newWifi != wifiOn || newMobile != mobileOn || newGps != gpsOn

                    val hasFg = rest.contains("fg=")
                    val hasTop = rest.contains("top=")
                    val hasWake = rest.contains("screenwake=") || rest.contains("wake_reason=")
                    val t = if (stateChanged || !stateInitialized || level != lastLevel || plugChanged ||
                        signalsChanged || !signalInitialized || hasFg || hasTop || hasWake
                    ) {
                        historyTimeMs(m)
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
                        if (hasFg) {
                            for (fm in fgEventRegex.findAll(rest)) {
                                val uid = parseUid(fm.groupValues[2])
                                if (uid >= 0) {
                                    appEvents.add(
                                        HistoryAppEvent(
                                            timeMs = t,
                                            uid = uid,
                                            packageName = fm.groupValues[3],
                                            foreground = fm.groupValues[1] == "+",
                                        )
                                    )
                                }
                            }
                        }
                        if (hasTop) {
                            for (tm in topEventRegex.findAll(rest)) {
                                val uid = parseUid(tm.groupValues[2])
                                if (uid >= 0) {
                                    topEvents.add(
                                        HistoryTopEvent(
                                            timeMs = t,
                                            uid = uid,
                                            packageName = tm.groupValues[3],
                                            top = tm.groupValues[1] == "+",
                                        )
                                    )
                                }
                            }
                        }
                        if (rest.contains("screenwake=")) {
                            for (wm in screenWakeRegex.findAll(rest)) {
                                wakeEvents.add(HistoryWakeEvent(t, wm.groupValues[1], fromScreenWake = true))
                            }
                        }
                        if (rest.contains("wake_reason=")) {
                            for (wm in wakeReasonRegex.findAll(rest)) {
                                val reason = wm.groupValues[1].trim()
                                if (reason.isNotEmpty()) {
                                    wakeEvents.add(HistoryWakeEvent(t, reason, fromScreenWake = false))
                                }
                            }
                        }
                    }
                    if (t != null && (!stateInitialized || stateChanged)) {
                        statePoints.add(HistoryStatePoint(t, screenOn, running, plugged))
                        stateInitialized = true
                    }
                    if (level != null && level != lastLevel) {
                        val time = t ?: historyTimeMs(m)
                        levelPoints.add(HistoryLevelPoint(time, level))
                        lastLevel = level
                    }
                    val tempMatch = tempRegex.find(rest)
                    val healthMatch = healthRegex.find(rest)
                    val chargeMatch = chargeRegex.find(rest)
                    if (tempMatch != null || healthMatch != null || chargeMatch != null) {
                        val extraTime = t ?: historyTimeMs(m)
                        if (tempMatch != null) {
                            val tenths = tempMatch.groupValues[1].toIntOrNull()
                            if (tenths != null) {
                                temperaturePoints.add(HistoryTempPoint(extraTime, tenths))
                            }
                        }
                        if (healthMatch != null) {
                            val health = healthMatch.groupValues[1].trim().lowercase(Locale.US)
                            if (health.isNotEmpty()) healthStatus = health
                        }
                        if (chargeMatch != null) {
                            val mah = chargeMatch.groupValues[1].toIntOrNull()
                            if (mah != null) {
                                chargePoints.add(HistoryChargePoint(extraTime, mah))
                            }
                        }
                    }
                    return
                }
            }
            when (trimmed) {
                "Per-PID Stats:" -> {
                    bsSection = BsSection.OTHER
                    return
                }
                "Statistics since last charge:" -> {
                    bsSection = BsSection.SUMMARY
                    return
                }
                "Estimated power use (mAh):" -> {
                    bsSection = BsSection.EPU
                    return
                }
                "Per-app mobile ms per packet:" -> {
                    finalizeUid()
                    bsSection = BsSection.OTHER
                    return
                }
            }
            when (bsSection) {
                BsSection.HISTORY -> {
                    if (historyMemoryUsed == null) {
                        val m = historyHeaderRegex.find(rawLine)
                        if (m != null) {
                            historyMemoryUsed = m.groupValues[2].toIntOrNull()
                            historyMemoryCapacity = m.groupValues[3].toIntOrNull()
                        }
                    }
                }
                BsSection.SUMMARY -> parseSummaryLine(trimmed)
                BsSection.EPU -> parseEpuLine(trimmed)
                BsSection.OTHER -> Unit
            }
        }

        file.bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (raw in lines) {
                val line = raw.trimEnd('\r')
                when (line) {
                    AccessCoordinator.MARK_UID -> {
                        section = Section.UID
                        continue
                    }
                    AccessCoordinator.MARK_BATTERYSTATS -> {
                        finalizeUid()
                        section = Section.BATTERYSTATS
                        bsSection = BsSection.HISTORY
                        continue
                    }
                    AccessCoordinator.MARK_CHECKIN -> {
                        finalizeUid()
                                        sawCheckin = true
                        section = Section.CHECKIN
                        continue
                    }
                    AccessCoordinator.MARK_USAGE -> {
                        finalizeUid()
                        section = Section.USAGE
                        continue
                    }
                    AccessCoordinator.MARK_ALARM -> {
                        finalizeUid()
                        section = Section.ALARM
                        continue
                    }
                    AccessCoordinator.MARK_POWER -> {
                        section = Section.POWER
                        continue
                    }
                    AccessCoordinator.MARK_DEVICEIDLE -> {
                        section = Section.DEVICEIDLE
                        continue
                    }
                    AccessCoordinator.MARK_BATTERY -> {
                        section = Section.BATTERY
                        continue
                    }
                    AccessCoordinator.MARK_THERMAL -> {
                        section = Section.THERMAL
                        continue
                    }
                    AccessCoordinator.MARK_SYSFS -> {
                        section = Section.SYSFS
                        continue
                    }
                    AccessCoordinator.MARK_MODULES -> {
                        section = Section.MODULES
                        continue
                    }
                    AccessCoordinator.MARK_SETTINGS -> {
                        section = Section.SETTINGS
                        continue
                    }
                }
                when (section) {
                    Section.UID -> if (readerUid == null) readerUid = line.trim().toIntOrNull()
                    Section.BATTERYSTATS -> parseOpenBatteryStatsLine(line)
                    Section.CHECKIN -> checkin.consume(line)
                    Section.USAGE -> parseEpuLine(line)
                    Section.BATTERY -> {
                        val t = line.trim()
                        when {
                            t.startsWith("level:") -> battery = battery.copy(level = t.substringAfter(':').trim().toIntOrNull())
                            t.startsWith("health:") -> battery = battery.copy(health = t.substringAfter(':').trim().toIntOrNull())
                            t.startsWith("temperature:") -> battery = battery.copy(temperatureTenthsC = t.substringAfter(':').trim().toIntOrNull())
                            t.startsWith("voltage:") -> battery = battery.copy(voltageMv = t.substringAfter(':').trim().toIntOrNull())
                            t.startsWith("status:") -> battery = battery.copy(status = t.substringAfter(':').trim().toIntOrNull())
                            t.startsWith("Maximum capacity:") -> {
                                val mah = t.substringAfter(':').trim().toDoubleOrNull()
                                if (mah != null) battery = battery.copy(maxCapacityMah = mah / 1000.0)
                            }
                            t.startsWith("Design capacity:") -> {
                                val mah = t.substringAfter(':').trim().toDoubleOrNull()
                                if (mah != null) battery = battery.copy(designCapacityMah = mah / 1000.0)
                            }
                            t.startsWith("technology:") -> {
                                val tech = t.substringAfter(':').trim()
                                if (tech.isNotEmpty()) battery = battery.copy(technology = tech)
                            }
                        }
                    }
                    Section.THERMAL -> {
                        val t = line.trim()
                        when {
                            t.startsWith("Thermal Status:") -> {
                                thermalStatus = t.substringAfter(':').trim().toIntOrNull()
                            }
                            t.startsWith("Cached temperatures:") -> {
                                inCachedTemps = true
                                inCurrentTemps = false
                            }
                            t.startsWith("Current temperatures from HAL:") -> {
                                inCachedTemps = false
                                inCurrentTemps = true
                            }
                            t.startsWith("Current cooling devices from HAL:") ||
                                t.startsWith("HAL Ready:") ||
                                t.startsWith("Temperature static thresholds") -> {
                                inCachedTemps = false
                                inCurrentTemps = false
                            }
                            inCachedTemps || inCurrentTemps -> {
                                val m = thermalReadingRegex.find(t)
                                if (m != null) {
                                    val reading = ThermalReading(
                                        name = m.groupValues[3].trim(),
                                        type = m.groupValues[2].toIntOrNull() ?: -1,
                                        valueC = m.groupValues[1].toDoubleOrNull() ?: 0.0,
                                    )
                                    if (inCurrentTemps) thermalCurrent.add(reading) else thermalCached.add(reading)
                                }
                            }
                        }
                    }
                    Section.SYSFS -> {
                        val idx = line.indexOf('=')
                        if (idx > 0) {
                            val key = line.substring(0, idx).trim()
                            val value = line.substring(idx + 1).trim()
                            when (key) {
                                "cycle_count" -> value.toIntOrNull()?.let {
                                    battery = battery.copy(cycleCount = it)
                                }
                                "charge_full" -> value.toDoubleOrNull()?.let {
                                    battery = battery.copy(maxCapacityMah = it / 1000.0)
                                }
                                "charge_full_design" -> value.toDoubleOrNull()?.let {
                                    battery = battery.copy(designCapacityMah = it / 1000.0)
                                }
                                "health" -> if (value.isNotEmpty()) {
                                    battery = battery.copy(healthText = value)
                                }
                            }
                        }
                    }
                    Section.ALARM -> {
                        val t = line.trim()
                        if (t == "Top Alarms:") {
                            inTopAlarms = true
                        } else if (inTopAlarms) {
                            when {
                                t.startsWith("Alarm Stats:") || t.startsWith("Pending alarms") -> {
                                    inTopAlarms = false
                                }
                                t.startsWith("+") -> {
                                    val m = alarmTopRegex.matchEntire(t)
                                    if (m != null) {
                                        val uid = parseUid(m.groupValues[4])
                                        if (uid >= 0) {
                                            val running = parseDuration(m.groupValues[1]) ?: 0L
                                            alarms.add(
                                                AlarmEntry(
                                                    uid = uid,
                                                    packageName = m.groupValues[5].trim(),
                                                    name = null,
                                                    runningMs = running,
                                                    wakeups = m.groupValues[2].toIntOrNull() ?: 0,
                                                    alarms = m.groupValues[3].toIntOrNull() ?: 0,
                                                )
                                            )
                                            lastAlarmIndex = alarms.size - 1
                                        }
                                    }
                                }
                                t.startsWith("*") && lastAlarmIndex >= 0 -> {
                                    alarms[lastAlarmIndex] = alarms[lastAlarmIndex].copy(name = t)
                                }
                            }
                        }
                    }
                    Section.MODULES -> {
                        val t = line.trim()
                        when {
                            t.startsWith("MODULE ") -> {
                                val parts = t.split(" ")
                                modulePath = parts.getOrNull(1)
                                moduleEnabled = parts.getOrNull(2) != "0"
                                moduleId = null
                                moduleName = null
                                moduleVersion = null
                                moduleDescription = null
                            }
                            t == "ENDMODULE" -> {
                                val id = moduleId ?: modulePath?.substringAfterLast('/') ?: "unknown"
                                modules.add(
                                    RootModule(
                                        id = id,
                                        name = moduleName ?: id,
                                        version = moduleVersion,
                                        description = moduleDescription,
                                        enabled = moduleEnabled,
                                    )
                                )
                                modulePath = null
                            }
                            t.startsWith("id=") -> moduleId = t.substringAfter('=').trim()
                            t.startsWith("name=") -> moduleName = t.substringAfter('=').trim()
                            t.startsWith("version=") -> moduleVersion = t.substringAfter('=').trim()
                            t.startsWith("description=") -> moduleDescription = t.substringAfter('=').trim()
                        }
                    }
                    Section.SETTINGS -> {
                        val idx = line.indexOf('=')
                        if (idx > 0) {
                            val key = line.substring(0, idx).trim()
                            val value = line.substring(idx + 1).trim()
                            if (key.isNotEmpty()) settings[key] = value
                        }
                    }
                    else -> Unit
                }
            }
        }
        finalizeUid()
        val checkinResult = if (sawCheckin) checkin.result() else null

        val history = if (checkinResult != null) {
            checkinResult.history
        } else {
            HistoryData(
                memoryUsedKb = historyMemoryUsed,
                memoryCapacityKb = historyMemoryCapacity,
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
        }
        val summary = if (checkinResult != null) {
            val cp = checkinResult.summary
            CycleSummary(
                startClockMs = cp.startClockMs ?: summaryStartClockMs,
                capacityMah = summaryCapacityMah ?: cp.capacityMah,
                computedDrainMah = computedDrainMah ?: cp.computedDrainMah,
                actualDrainMah = actualDrainMah ?: cp.actualDrainMah,
                dischargeMah = cp.dischargeMah ?: dischargeMah,
                screenOffDischargeMah = cp.screenOffDischargeMah ?: screenOffDischargeMah,
                screenOnDischargeMah = cp.screenOnDischargeMah ?: screenOnDischargeMah,
            )
        } else {
            CycleSummary(
                startClockMs = summaryStartClockMs,
                capacityMah = summaryCapacityMah,
                computedDrainMah = computedDrainMah,
                actualDrainMah = actualDrainMah,
                dischargeMah = dischargeMah,
                screenOffDischargeMah = screenOffDischargeMah,
                screenOnDischargeMah = screenOnDischargeMah,
            )
        }
        val snapshot = DeviceSnapshot(
            readAtMs = readAtMs,
            mode = mode,
            readerUid = readerUid,
            history = history,
            summary = summary,
            uids = uids,
            battery = battery,
            settings = settings,
            thermal = ThermalInfo(
                status = thermalStatus,
                readings = if (thermalCurrent.isNotEmpty()) thermalCurrent else thermalCached,
            ),
            alarms = alarms,
            modules = modules,
            partialWakeLocks = checkinResult?.partialWakeLocks ?: partialWakeLocks,
            kernelWakeLocks = checkinResult?.kernelWakeLocks ?: kernelWakeLocks,
        )
        return ParsedProbe(readerUid = readerUid, snapshot = snapshot)
    }

    private fun parseUid(raw: String): Int {
        if (raw.startsWith("u")) {
            val m = Regex("""u(\d+)a(\d+)""").matchEntire(raw) ?: return -1
            val user = m.groupValues[1].toInt()
            val appId = m.groupValues[2].toInt()
            return user * 100000 + 10000 + appId
        }
        return raw.toInt()
    }

    private fun mergeComponents(
        existing: Map<String, Double>,
        line: String,
    ): Map<String, Double> {
        val merged = LinkedHashMap(existing)
        for (m in componentRegex.findAll(line)) {
            val key = m.groupValues[1]
            if (key.contains(':')) continue
            if (key !in topLevelComponents) continue
            val value = m.groupValues[2].toDoubleOrNull() ?: continue
            merged[key] = (merged[key] ?: 0.0) + value
        }
        return merged
    }

    private fun durationAfterLabel(text: String, label: String): Long? {
        val idx = text.indexOf("$label:")
        if (idx < 0) return null
        val open = text.indexOf('(', idx)
        if (open < 0) return null
        val close = text.indexOf(')', open)
        if (close < 0) return null
        return parseDuration(text.substring(open + 1, close))
    }

    private fun parseDuration(text: String): Long? {
        var found = false
        var total = 0L
        Regex("""(\d+)d""").find(text)?.let { total += it.groupValues[1].toLong() * 86_400_000L; found = true }
        Regex("""(\d+)h""").find(text)?.let { total += it.groupValues[1].toLong() * 3_600_000L; found = true }
        Regex("""(\d+)m(?!s)""").find(text)?.let { total += it.groupValues[1].toLong() * 60_000L; found = true }
        Regex("""(\d+)s""").find(text)?.let { total += it.groupValues[1].toLong() * 1_000L; found = true }
        Regex("""(\d+)ms""").find(text)?.let { total += it.groupValues[1].toLong(); found = true }
        return if (found) total else null
    }

    private fun lastTokenPosition(text: String, tokens: List<String>): Int {
        var best = -1
        var bestToken = ""
        for (tok in tokens) {
            val pos = lastOccurrenceOfToken(text, tok)
            if (pos > best) {
                best = pos
                bestToken = tok
            }
        }
        return if (best >= 0) {
            if (tokens.size == 1) best else best
        } else -1
    }

    private fun lastOccurrenceOfToken(text: String, token: String): Int {
        var from = 0
        var result = -1
        while (true) {
            val idx = text.indexOf(token, from)
            if (idx < 0) break
            val before = idx == 0 || text[idx - 1] == ' '
            val end = idx + token.length
            val after = end == text.length || text[end] == ' '
            if (before && after) result = idx
            from = idx + 1
        }
        return result
    }
}
