package com.pildefteri.app.core

import android.content.Context
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object SnapshotCache {
    private const val FILE_NAME = "last_snapshot.bin"
    private const val MAGIC = 0x50445338

    fun save(context: Context, snapshot: DeviceSnapshot) {
        val dir = context.applicationContext.filesDir
        val target = File(dir, FILE_NAME)
        val tmp = File(dir, "$FILE_NAME.tmp")
        DataOutputStream(BufferedOutputStream(FileOutputStream(tmp))).use { out ->
            out.writeInt(MAGIC)
            out.writeLong(snapshot.readAtMs)
            out.writeUTF(snapshot.mode.name)
            writeNullableInt(out, snapshot.readerUid)

            val history = snapshot.history
            writeNullableInt(out, history.memoryUsedKb)
            writeNullableInt(out, history.memoryCapacityKb)
            out.writeInt(history.statePoints.size)
            for (p in history.statePoints) {
                out.writeLong(p.timeMs)
                out.writeBoolean(p.screenOn)
                out.writeBoolean(p.running)
                out.writeBoolean(p.charging)
            }
            out.writeInt(history.levelPoints.size)
            for (p in history.levelPoints) {
                out.writeLong(p.timeMs)
                out.writeInt(p.level)
            }
            out.writeInt(history.chargePoints.size)
            for (p in history.chargePoints) {
                out.writeLong(p.timeMs)
                out.writeInt(p.chargeMah)
            }
            out.writeInt(history.unplugEventsMs.size)
            for (t in history.unplugEventsMs) out.writeLong(t)
            writeFlagPoints(out, history.wifiPoints)
            writeFlagPoints(out, history.mobilePoints)
            writeFlagPoints(out, history.gpsPoints)
            out.writeInt(history.appEvents.size)
            for (e in history.appEvents) {
                out.writeLong(e.timeMs)
                out.writeInt(e.uid)
                out.writeUTF(e.packageName)
                out.writeBoolean(e.foreground)
            }
            out.writeInt(history.topEvents.size)
            for (e in history.topEvents) {
                out.writeLong(e.timeMs)
                out.writeInt(e.uid)
                out.writeUTF(e.packageName)
                out.writeBoolean(e.top)
            }
            out.writeInt(history.wakeEvents.size)
            for (e in history.wakeEvents) {
                out.writeLong(e.timeMs)
                out.writeUTF(e.reason)
                out.writeBoolean(e.fromScreenWake)
            }
            out.writeInt(history.temperaturePoints.size)
            for (p in history.temperaturePoints) {
                out.writeLong(p.timeMs)
                out.writeInt(p.tempTenthsC)
            }
            writeNullableString(out, history.healthStatus)

            val summary = snapshot.summary
            writeNullableLong(out, summary.startClockMs)
            writeNullableDouble(out, summary.capacityMah)
            writeNullableDouble(out, summary.computedDrainMah)
            writeNullableDouble(out, summary.actualDrainMah)
            writeNullableDouble(out, summary.dischargeMah)
            writeNullableDouble(out, summary.screenOffDischargeMah)
            writeNullableDouble(out, summary.screenOnDischargeMah)

            out.writeInt(snapshot.uids.size)
            for (u in snapshot.uids) {
                out.writeInt(u.uid)
                out.writeDouble(u.powerMah)
                writeNullableLong(out, u.fgMs)
                writeNullableLong(out, u.bgMs)
                writeNullableLong(out, u.fgsMs)
                writeNullableLong(out, u.cachedMs)
                writeMap(out, u.components)
                writeMap(out, u.screenOnComponents)
                writeMap(out, u.screenOffComponents)
            }

            val battery = snapshot.battery
            writeNullableInt(out, battery.level)
            writeNullableInt(out, battery.health)
            writeNullableInt(out, battery.temperatureTenthsC)
            writeNullableInt(out, battery.voltageMv)
            writeNullableInt(out, battery.status)
            writeNullableDouble(out, battery.maxCapacityMah)
            writeNullableDouble(out, battery.designCapacityMah)
            writeNullableInt(out, battery.cycleCount)
            writeNullableString(out, battery.healthText)
            writeNullableString(out, battery.technology)

            out.writeInt(snapshot.settings.size)
            for ((key, value) in snapshot.settings) {
                out.writeUTF(key)
                out.writeUTF(value)
            }

            val thermal = snapshot.thermal
            writeNullableInt(out, thermal.status)
            out.writeInt(thermal.readings.size)
            for (r in thermal.readings) {
                out.writeUTF(r.name)
                out.writeInt(r.type)
                out.writeDouble(r.valueC)
            }

            out.writeInt(snapshot.alarms.size)
            for (a in snapshot.alarms) {
                out.writeInt(a.uid)
                out.writeUTF(a.packageName)
                writeNullableString(out, a.name)
                out.writeLong(a.runningMs)
                out.writeInt(a.wakeups)
                out.writeInt(a.alarms)
            }

            out.writeInt(snapshot.modules.size)
            for (m in snapshot.modules) {
                out.writeUTF(m.id)
                out.writeUTF(m.name)
                writeNullableString(out, m.version)
                writeNullableString(out, m.description)
                out.writeBoolean(m.enabled)
            }
            writeWakeLocks(out, snapshot.partialWakeLocks)
            writeWakeLocks(out, snapshot.kernelWakeLocks)
        }
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    }

    fun load(context: Context): DeviceSnapshot? {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists() || file.length() < 16) return null
        return try {
            DataInputStream(BufferedInputStream(FileInputStream(file))).use { input ->
                if (input.readInt() != MAGIC) return null
                val readAtMs = input.readLong()
                val mode = AccessMode.valueOf(input.readUTF())
                val readerUid = readNullableInt(input)

                val memoryUsedKb = readNullableInt(input)
                val memoryCapacityKb = readNullableInt(input)
                val stateCount = input.readInt()
                if (stateCount < 0 || stateCount > 2_000_000) return null
                val statePoints = ArrayList<HistoryStatePoint>(stateCount)
                for (i in 0 until stateCount) {
                    statePoints.add(
                        HistoryStatePoint(
                            timeMs = input.readLong(),
                            screenOn = input.readBoolean(),
                            running = input.readBoolean(),
                            charging = input.readBoolean(),
                        )
                    )
                }
                val levelCount = input.readInt()
                if (levelCount < 0 || levelCount > 2_000_000) return null
                val levelPoints = ArrayList<HistoryLevelPoint>(levelCount)
                for (i in 0 until levelCount) {
                    levelPoints.add(
                        HistoryLevelPoint(
                            timeMs = input.readLong(),
                            level = input.readInt(),
                        )
                    )
                }
                val chargeCount = input.readInt()
                if (chargeCount < 0 || chargeCount > 2_000_000) return null
                val chargePoints = ArrayList<HistoryChargePoint>(chargeCount)
                for (i in 0 until chargeCount) {
                    chargePoints.add(
                        HistoryChargePoint(
                            timeMs = input.readLong(),
                            chargeMah = input.readInt(),
                        )
                    )
                }
                val unplugCount = input.readInt()
                if (unplugCount < 0 || unplugCount > 200_000) return null
                val unplugEvents = ArrayList<Long>(unplugCount)
                for (i in 0 until unplugCount) unplugEvents.add(input.readLong())
                val wifiPoints = readFlagPoints(input)
                val mobilePoints = readFlagPoints(input)
                val gpsPoints = readFlagPoints(input)
                val appEventCount = input.readInt()
                if (appEventCount < 0 || appEventCount > 500_000) return null
                val appEvents = ArrayList<HistoryAppEvent>(appEventCount)
                for (i in 0 until appEventCount) {
                    appEvents.add(
                        HistoryAppEvent(
                            timeMs = input.readLong(),
                            uid = input.readInt(),
                            packageName = input.readUTF(),
                            foreground = input.readBoolean(),
                        )
                    )
                }
                val topEventCount = input.readInt()
                if (topEventCount < 0 || topEventCount > 500_000) return null
                val topEvents = ArrayList<HistoryTopEvent>(topEventCount)
                for (i in 0 until topEventCount) {
                    topEvents.add(
                        HistoryTopEvent(
                            timeMs = input.readLong(),
                            uid = input.readInt(),
                            packageName = input.readUTF(),
                            top = input.readBoolean(),
                        )
                    )
                }
                val wakeEventCount = input.readInt()
                if (wakeEventCount < 0 || wakeEventCount > 500_000) return null
                val wakeEvents = ArrayList<HistoryWakeEvent>(wakeEventCount)
                for (i in 0 until wakeEventCount) {
                    wakeEvents.add(
                        HistoryWakeEvent(
                            timeMs = input.readLong(),
                            reason = input.readUTF(),
                            fromScreenWake = input.readBoolean(),
                        )
                    )
                }
                val tempCount = input.readInt()
                if (tempCount < 0 || tempCount > 2_000_000) return null
                val temperaturePoints = ArrayList<HistoryTempPoint>(tempCount)
                for (i in 0 until tempCount) {
                    temperaturePoints.add(
                        HistoryTempPoint(
                            timeMs = input.readLong(),
                            tempTenthsC = input.readInt(),
                        )
                    )
                }
                val healthStatus = readNullableString(input)

                val summary = CycleSummary(
                    startClockMs = readNullableLong(input),
                    capacityMah = readNullableDouble(input),
                    computedDrainMah = readNullableDouble(input),
                    actualDrainMah = readNullableDouble(input),
                    dischargeMah = readNullableDouble(input),
                    screenOffDischargeMah = readNullableDouble(input),
                    screenOnDischargeMah = readNullableDouble(input),
                )

                val uidCount = input.readInt()
                if (uidCount < 0 || uidCount > 200_000) return null
                val uids = ArrayList<UidEstimate>(uidCount)
                for (i in 0 until uidCount) {
                    uids.add(
                        UidEstimate(
                            uid = input.readInt(),
                            powerMah = input.readDouble(),
                            fgMs = readNullableLong(input),
                            bgMs = readNullableLong(input),
                            fgsMs = readNullableLong(input),
                            cachedMs = readNullableLong(input),
                            components = readMap(input),
                            screenOnComponents = readMap(input),
                            screenOffComponents = readMap(input),
                        )
                    )
                }

                val battery = BatteryInfo(
                    level = readNullableInt(input),
                    health = readNullableInt(input),
                    temperatureTenthsC = readNullableInt(input),
                    voltageMv = readNullableInt(input),
                    status = readNullableInt(input),
                    maxCapacityMah = readNullableDouble(input),
                    designCapacityMah = readNullableDouble(input),
                    cycleCount = readNullableInt(input),
                    healthText = readNullableString(input),
                    technology = readNullableString(input),
                )

                val settingCount = input.readInt()
                if (settingCount < 0 || settingCount > 10_000) return null
                val settings = LinkedHashMap<String, String>()
                for (i in 0 until settingCount) {
                    settings[input.readUTF()] = input.readUTF()
                }

                val thermalStatus = readNullableInt(input)
                val readingCount = input.readInt()
                if (readingCount < 0 || readingCount > 10_000) return null
                val readings = ArrayList<ThermalReading>(readingCount)
                for (i in 0 until readingCount) {
                    readings.add(
                        ThermalReading(
                            name = input.readUTF(),
                            type = input.readInt(),
                            valueC = input.readDouble(),
                        )
                    )
                }

                val alarmCount = input.readInt()
                if (alarmCount < 0 || alarmCount > 10_000) return null
                val alarms = ArrayList<AlarmEntry>(alarmCount)
                for (i in 0 until alarmCount) {
                    alarms.add(
                        AlarmEntry(
                            uid = input.readInt(),
                            packageName = input.readUTF(),
                            name = readNullableString(input),
                            runningMs = input.readLong(),
                            wakeups = input.readInt(),
                            alarms = input.readInt(),
                        )
                    )
                }

                val moduleCount = input.readInt()
                if (moduleCount < 0 || moduleCount > 10_000) return null
                val modules = ArrayList<RootModule>(moduleCount)
                for (i in 0 until moduleCount) {
                    modules.add(
                        RootModule(
                            id = input.readUTF(),
                            name = input.readUTF(),
                            version = readNullableString(input),
                            description = readNullableString(input),
                            enabled = input.readBoolean(),
                        )
                    )
                }
                val partialWakeLocks = readWakeLocks(input)
                val kernelWakeLocks = readWakeLocks(input)

                DeviceSnapshot(
                    readAtMs = readAtMs,
                    mode = mode,
                    readerUid = readerUid,
                    history = HistoryData(
                        memoryUsedKb = memoryUsedKb,
                        memoryCapacityKb = memoryCapacityKb,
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
                    ),
                    summary = summary,
                    uids = uids,
                    battery = battery,
                    settings = settings,
                    thermal = ThermalInfo(
                        status = thermalStatus,
                        readings = readings,
                    ),
                    alarms = alarms,
                    modules = modules,
                    partialWakeLocks = partialWakeLocks,
                    kernelWakeLocks = kernelWakeLocks,
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeNullableInt(out: DataOutputStream, value: Int?) {
        if (value == null) out.writeBoolean(false) else {
            out.writeBoolean(true)
            out.writeInt(value)
        }
    }

    private fun readNullableInt(input: DataInputStream): Int? =
        if (input.readBoolean()) input.readInt() else null

    private fun writeNullableLong(out: DataOutputStream, value: Long?) {
        if (value == null) out.writeBoolean(false) else {
            out.writeBoolean(true)
            out.writeLong(value)
        }
    }

    private fun readNullableLong(input: DataInputStream): Long? =
        if (input.readBoolean()) input.readLong() else null

    private fun writeNullableDouble(out: DataOutputStream, value: Double?) {
        if (value == null) out.writeBoolean(false) else {
            out.writeBoolean(true)
            out.writeDouble(value)
        }
    }

    private fun readNullableDouble(input: DataInputStream): Double? =
        if (input.readBoolean()) input.readDouble() else null

    private fun writeNullableString(out: DataOutputStream, value: String?) {
        if (value == null) out.writeBoolean(false) else {
            out.writeBoolean(true)
            out.writeUTF(value)
        }
    }

    private fun readNullableString(input: DataInputStream): String? =
        if (input.readBoolean()) input.readUTF() else null

    private fun writeWakeLocks(out: DataOutputStream, list: List<WakeLockEntry>) {
        out.writeInt(list.size)
        for (w in list) {
            out.writeUTF(w.name)
            writeNullableInt(out, w.uid)
            out.writeLong(w.runningMs)
            out.writeInt(w.count)
        }
    }

    private fun readWakeLocks(input: DataInputStream): List<WakeLockEntry> {
        val count = input.readInt()
        if (count < 0 || count > 10_000) throw IllegalArgumentException("bad wakelock count")
        val out = ArrayList<WakeLockEntry>(count)
        for (i in 0 until count) {
            out.add(
                WakeLockEntry(
                    name = input.readUTF(),
                    uid = readNullableInt(input),
                    runningMs = input.readLong(),
                    count = input.readInt(),
                )
            )
        }
        return out
    }

    private fun writeFlagPoints(out: DataOutputStream, points: List<HistoryFlagPoint>) {
        out.writeInt(points.size)
        for (p in points) {
            out.writeLong(p.timeMs)
            out.writeBoolean(p.active)
        }
    }

    private fun readFlagPoints(input: DataInputStream): List<HistoryFlagPoint> {
        val count = input.readInt()
        if (count < 0 || count > 500_000) throw IllegalArgumentException("bad flag count")
        val points = ArrayList<HistoryFlagPoint>(count)
        for (i in 0 until count) {
            points.add(HistoryFlagPoint(input.readLong(), input.readBoolean()))
        }
        return points
    }

    private fun writeMap(out: DataOutputStream, map: Map<String, Double>) {
        out.writeInt(map.size)
        for ((key, value) in map) {
            out.writeUTF(key)
            out.writeDouble(value)
        }
    }

    private fun readMap(input: DataInputStream): Map<String, Double> {
        val count = input.readInt()
        if (count < 0 || count > 1_000) return emptyMap()
        val map = LinkedHashMap<String, Double>()
        for (i in 0 until count) {
            map[input.readUTF()] = input.readDouble()
        }
        return map
    }
}
