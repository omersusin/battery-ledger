package com.pildefteri.app.core

import kotlin.math.roundToInt

data class AppComponentShare(
    val key: String,
    val label: String,
    val mah: Double,
    val percent: Int,
)

data class AppBreakdown(
    val components: List<AppComponentShare>,
    val likelyReason: String?,
    val totalMah: Double,
)

object AppBreakdownAnalyzer {

    fun aggregate(componentsByUid: Map<Int, Map<String, Double>>, uids: List<Int>): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        for (uid in uids) {
            val components = componentsByUid[uid] ?: continue
            for ((key, value) in components) {
                if (value > 0.0) out[key] = (out[key] ?: 0.0) + value
            }
        }
        return out
    }

    fun analyze(components: Map<String, Double>): AppBreakdown {
        val positive = components.filterValues { it > 0.0 }
        val total = positive.values.sum()
        if (total <= 0.0) return AppBreakdown(emptyList(), null, 0.0)
        val shares = positive.entries
            .sortedByDescending { it.value }
            .map { (key, value) ->
                AppComponentShare(
                    key = key,
                    label = label(key),
                    mah = value,
                    percent = (value / total * 100.0).roundToInt().coerceIn(0, 100),
                )
            }
        val top = shares.firstOrNull()?.key
        return AppBreakdown(
            components = shares,
            likelyReason = top?.let { reason(it) },
            totalMah = total,
        )
    }

    fun label(key: String): String = when (key) {
        "screen" -> "Screen"
        "cpu" -> "CPU"
        "wifi" -> "Wi-Fi"
        "mobile_radio" -> "Mobile network"
        "wakelock" -> "Wakelocks"
        "audio" -> "Audio"
        "video" -> "Video"
        "camera" -> "Camera"
        "flashlight" -> "Flashlight"
        "sensors" -> "Sensors"
        "gps", "gnss" -> "Location"
        "bluetooth" -> "Bluetooth"
        "phone", "radio" -> "Phone radio"
        "nfc" -> "NFC"
        "ir" -> "Infrared"
        else -> key.replaceFirstChar { it.uppercase() }
    }

    private fun reason(key: String): String = when (key) {
        "screen" -> "Screen use"
        "cpu" -> "CPU use"
        "wifi" -> "Wi-Fi use"
        "mobile_radio" -> "Mobile network use"
        "wakelock" -> "Wakelocks"
        "audio" -> "Audio use"
        "video" -> "Video use"
        "camera" -> "Camera use"
        "sensors" -> "Sensor use"
        "gps", "gnss" -> "Location use"
        "bluetooth" -> "Bluetooth use"
        "phone", "radio" -> "Phone radio use"
        else -> "${label(key)} use"
    }
}
