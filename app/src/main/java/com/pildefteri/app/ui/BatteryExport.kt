package com.pildefteri.app.ui

import android.content.Context
import com.pildefteri.app.core.AppActivityAnalyzer
import com.pildefteri.app.core.BatteryHealthSummary
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.HeatSummary
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.UpdateImpactSummary
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object BatteryExport {

    private val iso = DateTimeFormatter.ISO_OFFSET_DATE_TIME
    private val zone = ZoneId.systemDefault()

    fun csv(
        context: Context,
        snapshot: DeviceSnapshot,
        analysis: PeriodAnalysis?,
        health: BatteryHealthSummary,
        heat: HeatSummary,
        updates: UpdateImpactSummary,
    ): String {
        val out = StringBuilder()
        out.append("metric,value\n")
        fun row(key: String, value: Any?) {
            out.append(csv(key)).append(',').append(csv(value?.toString())).append('\n')
        }
        row("exported_at", iso.format(Instant.now().atZone(zone)))
        row("period_kind", analysis?.kind?.name)
        row("start_ms", analysis?.startMs)
        row("end_ms", analysis?.endMs)
        row("start_level", analysis?.startLevel)
        row("end_level", analysis?.endLevel)
        row("drop_pct", analysis?.dropPct)
        row("screen_on_ms", analysis?.screenOnMs)
        row("awake_screen_off_ms", analysis?.awakeScreenOffMs)
        row("deep_sleep_ms", analysis?.deepSleepMs)
        row("screen_on_share_pct", analysis?.screenOnBatteryPct)
        row("awake_screen_off_share_pct", analysis?.awakeScreenOffBatteryPct)
        row("deep_sleep_share_pct", analysis?.deepSleepBatteryPct)
        row("apps_known", analysis?.appsKnown)
        row("health_status", health.statusText)
        row("learned_capacity_mah", health.learnedCapacityMah)
        row("design_capacity_mah", health.designCapacityMah)
        row("capacity_vs_design_pct", health.healthPct)
        row("cycle_count", health.cycleCount)
        row("battery_now_c", heat.batteryNowC)
        row("period_min_c", heat.periodMinC)
        row("period_avg_c", heat.periodAvgC)
        row("period_max_c", heat.periodMaxC)
        row("time_at_or_above_40_c_ms", heat.timeAbove40Ms)
        out.append('\n')
        out.append("uid,label,estimated_power_mah,share_percent,estimated_screen_off_mah,foreground_ms,open_count\n")
        val start = analysis?.startMs
        val end = analysis?.endMs
        if (analysis != null && analysis.appsKnown) {
            val activity = AppActivityAnalyzer.analyze(snapshot, start, end, analysis.kind)
            val totalPower = analysis.allApps.sumOf { it.powerMah }
            for (app in analysis.allApps) {
                val label = appLabel(context, app.uid)
                val share = if (totalPower > 0.0) {
                    (app.powerMah / totalPower * 100.0)
                } else null
                val act = activity[app.uid]
                out.append(app.uid).append(',')
                out.append(csv(label)).append(',')
                out.append(String.format(Locale.US, "%.3f", app.powerMah)).append(',')
                out.append(share?.let { String.format(Locale.US, "%.2f", it) } ?: "").append(',')
                out.append(String.format(Locale.US, "%.3f", app.screenOffMah)).append(',')
                out.append(act?.foregroundMs ?: "").append(',')
                out.append(act?.openCount ?: "").append('\n')
            }
        }
        return out.toString()
    }

    fun json(
        context: Context,
        snapshot: DeviceSnapshot,
        analysis: PeriodAnalysis?,
        health: BatteryHealthSummary,
        heat: HeatSummary,
        updates: UpdateImpactSummary,
    ): String {
        val root = JSONObject()
        root.put("exported_at", iso.format(Instant.now().atZone(zone)))
        val period = JSONObject()
        period.put("kind", analysis?.kind?.name ?: JSONObject.NULL)
        period.put("start_ms", analysis?.startMs ?: JSONObject.NULL)
        period.put("end_ms", analysis?.endMs ?: JSONObject.NULL)
        period.put("start_level", analysis?.startLevel ?: JSONObject.NULL)
        period.put("end_level", analysis?.endLevel ?: JSONObject.NULL)
        period.put("drop_pct", analysis?.dropPct ?: JSONObject.NULL)
        period.put("screen_on_ms", analysis?.screenOnMs ?: JSONObject.NULL)
        period.put("awake_screen_off_ms", analysis?.awakeScreenOffMs ?: JSONObject.NULL)
        period.put("deep_sleep_ms", analysis?.deepSleepMs ?: JSONObject.NULL)
        period.put("screen_on_share_pct", analysis?.screenOnBatteryPct ?: JSONObject.NULL)
        period.put("awake_screen_off_share_pct", analysis?.awakeScreenOffBatteryPct ?: JSONObject.NULL)
        period.put("deep_sleep_share_pct", analysis?.deepSleepBatteryPct ?: JSONObject.NULL)
        period.put("apps_known", analysis?.appsKnown ?: false)
        period.put("note", analysis?.note ?: JSONObject.NULL)
        root.put("period", period)

        val healthObj = JSONObject()
        healthObj.put("status", health.statusText ?: JSONObject.NULL)
        healthObj.put("learned_capacity_mah", health.learnedCapacityMah ?: JSONObject.NULL)
        healthObj.put("design_capacity_mah", health.designCapacityMah ?: JSONObject.NULL)
        healthObj.put("capacity_vs_design_pct", health.healthPct ?: JSONObject.NULL)
        healthObj.put("cycle_count", health.cycleCount ?: JSONObject.NULL)
        root.put("health", healthObj)

        val heatObj = JSONObject()
        heatObj.put("battery_now_c", heat.batteryNowC ?: JSONObject.NULL)
        heatObj.put("warmest_now_name", heat.warmestNowName ?: JSONObject.NULL)
        heatObj.put("warmest_now_c", heat.warmestNowC ?: JSONObject.NULL)
        heatObj.put("thermal_status", heat.thermalStatus ?: JSONObject.NULL)
        heatObj.put("period_min_c", heat.periodMinC ?: JSONObject.NULL)
        heatObj.put("period_avg_c", heat.periodAvgC ?: JSONObject.NULL)
        heatObj.put("period_max_c", heat.periodMaxC ?: JSONObject.NULL)
        heatObj.put("time_at_or_above_40_c_ms", heat.timeAbove40Ms ?: JSONObject.NULL)
        root.put("heat", heatObj)

        val apps = JSONArray()
        val start = analysis?.startMs
        val end = analysis?.endMs
        if (analysis != null && analysis.appsKnown) {
            val activity = AppActivityAnalyzer.analyze(snapshot, start, end, analysis.kind)
            val totalPower = analysis.allApps.sumOf { it.powerMah }
            for (app in analysis.allApps) {
                val obj = JSONObject()
                obj.put("uid", app.uid)
                obj.put("label", appLabel(context, app.uid))
                obj.put("estimated_power_mah", app.powerMah)
                obj.put("share_percent", if (totalPower > 0.0) app.powerMah / totalPower * 100.0 else JSONObject.NULL)
                obj.put("estimated_screen_off_mah", app.screenOffMah)
                val act = activity[app.uid]
                obj.put("foreground_ms", act?.foregroundMs ?: JSONObject.NULL)
                obj.put("open_count", act?.openCount ?: JSONObject.NULL)
                apps.put(obj)
            }
        }
        root.put("apps", apps)

        val updateArr = JSONArray()
        for (row in updates.rows) {
            val obj = JSONObject()
            obj.put("package", row.packageName)
            obj.put("label", row.label)
            obj.put("version", row.versionName ?: JSONObject.NULL)
            obj.put("last_update_ms", row.lastUpdateMs)
            obj.put("before_rate_mah_per_hour", row.beforeRateMahPerHour ?: JSONObject.NULL)
            obj.put("after_rate_mah_per_hour", row.afterRateMahPerHour ?: JSONObject.NULL)
            obj.put("change_pct", row.changePct ?: JSONObject.NULL)
            obj.put("unknown_reason", row.unknownReason ?: JSONObject.NULL)
            updateArr.put(obj)
        }
        root.put("update_impact", updateArr)

        val levels = JSONArray()
        analysis?.levelSeries?.forEach { p ->
            val a = JSONArray()
            a.put(p.timeMs)
            a.put(p.level)
            levels.put(a)
        }
        root.put("level_series", levels)

        val temps = JSONArray()
        if (start != null && end != null) {
            for (p in snapshot.history.temperaturePoints) {
                if (p.timeMs in start..end) {
                    val a = JSONArray()
                    a.put(p.timeMs)
                    a.put(p.tempTenthsC)
                    temps.put(a)
                }
            }
        }
        root.put("temperature_points", temps)
        return root.toString(2)
    }

    private fun csv(value: String?): String {
        val s = value ?: ""
        return if (s.contains(',') || s.contains('"') || s.contains('\n') || s.contains('\r')) {
            "\"" + s.replace("\"", "\"\"") + "\""
        } else s
    }
}
