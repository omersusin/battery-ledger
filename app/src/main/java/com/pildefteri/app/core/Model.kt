package com.pildefteri.app.core

enum class PowerState {
    SCREEN_ON,
    AWAKE_SCREEN_OFF,
    DEEP_SLEEP,
}

data class HistoryStatePoint(
    val timeMs: Long,
    val screenOn: Boolean,
    val running: Boolean,
    val charging: Boolean = false,
)

data class HistoryLevelPoint(
    val timeMs: Long,
    val level: Int,
)

data class HistoryChargePoint(
    val timeMs: Long,
    val chargeMah: Int,
)

data class HistoryFlagPoint(
    val timeMs: Long,
    val active: Boolean,
)

data class HistoryAppEvent(
    val timeMs: Long,
    val uid: Int,
    val packageName: String,
    val foreground: Boolean,
)

data class HistoryWakeEvent(
    val timeMs: Long,
    val reason: String,
    val fromScreenWake: Boolean = false,
)

data class HistoryTempPoint(
    val timeMs: Long,
    val tempTenthsC: Int,
)

data class ThermalReading(
    val name: String,
    val type: Int,
    val valueC: Double,
)

data class ThermalInfo(
    val status: Int? = null,
    val readings: List<ThermalReading> = emptyList(),
)

data class AlarmEntry(
    val uid: Int,
    val packageName: String,
    val name: String? = null,
    val runningMs: Long,
    val wakeups: Int,
    val alarms: Int,
)

data class RootModule(
    val id: String,
    val name: String,
    val version: String? = null,
    val description: String? = null,
    val enabled: Boolean = true,
)

data class WakeLockEntry(
    val name: String,
    val uid: Int? = null,
    val runningMs: Long,
    val count: Int,
)

data class HistoryTopEvent(
    val timeMs: Long,
    val uid: Int,
    val packageName: String,
    val top: Boolean,
)

data class HistoryData(
    val memoryUsedKb: Int? = null,
    val memoryCapacityKb: Int? = null,
    val statePoints: List<HistoryStatePoint> = emptyList(),
    val levelPoints: List<HistoryLevelPoint> = emptyList(),
    val chargePoints: List<HistoryChargePoint> = emptyList(),
    val unplugEventsMs: List<Long> = emptyList(),
    val wifiPoints: List<HistoryFlagPoint> = emptyList(),
    val mobilePoints: List<HistoryFlagPoint> = emptyList(),
    val gpsPoints: List<HistoryFlagPoint> = emptyList(),
    val appEvents: List<HistoryAppEvent> = emptyList(),
    val topEvents: List<HistoryTopEvent> = emptyList(),
    val wakeEvents: List<HistoryWakeEvent> = emptyList(),
    val temperaturePoints: List<HistoryTempPoint> = emptyList(),
    val healthStatus: String? = null,
)

data class CycleSummary(
    val startClockMs: Long? = null,
    val capacityMah: Double? = null,
    val computedDrainMah: Double? = null,
    val actualDrainMah: Double? = null,
    val dischargeMah: Double? = null,
    val screenOffDischargeMah: Double? = null,
    val screenOnDischargeMah: Double? = null,
)

data class UidEstimate(
    val uid: Int,
    val powerMah: Double,
    val fgMs: Long? = null,
    val bgMs: Long? = null,
    val fgsMs: Long? = null,
    val cachedMs: Long? = null,
    val components: Map<String, Double> = emptyMap(),
    val screenOnComponents: Map<String, Double> = emptyMap(),
    val screenOffComponents: Map<String, Double> = emptyMap(),
) {
    val screenOnMah: Double get() = screenOnComponents.values.sum()
    val screenOffMah: Double get() = screenOffComponents.values.sum()
}

data class BatteryInfo(
    val level: Int? = null,
    val health: Int? = null,
    val temperatureTenthsC: Int? = null,
    val voltageMv: Int? = null,
    val status: Int? = null,
    val maxCapacityMah: Double? = null,
    val designCapacityMah: Double? = null,
    val cycleCount: Int? = null,
    val healthText: String? = null,
    val technology: String? = null,
)

data class DeviceSnapshot(
    val readAtMs: Long,
    val mode: AccessMode,
    val readerUid: Int?,
    val history: HistoryData,
    val summary: CycleSummary,
    val uids: List<UidEstimate>,
    val battery: BatteryInfo,
    val settings: Map<String, String>,
    val thermal: ThermalInfo = ThermalInfo(),
    val alarms: List<AlarmEntry> = emptyList(),
    val modules: List<RootModule> = emptyList(),
    val partialWakeLocks: List<WakeLockEntry> = emptyList(),
    val kernelWakeLocks: List<WakeLockEntry> = emptyList(),
)

data class ParsedProbe(
    val readerUid: Int?,
    val snapshot: DeviceSnapshot,
)
