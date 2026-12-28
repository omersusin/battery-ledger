package com.pildefteri.app.core

import java.util.Locale

object WakeReasonMapper {

    fun label(raw: String?): String {
        if (raw == null) return "Unknown"
        val r = raw.trim().lowercase(Locale.US)
        if (r.isEmpty() || r == "unknown") return "Unknown"
        return when {
            r.contains("plugged:true") -> "Charger plugged in"
            r.contains("plugged:false") -> "Charger unplugged"
            r.contains("power") -> "Power button"
            r.contains("biometric") -> "Biometric unlock"
            r.contains("fingerprint") || r.contains("fpc") -> "Fingerprint"
            r.contains("camera_gesture") -> "Camera gesture"
            r.startsWith("abort:") -> "Suspend abort"
            r.contains("rtc_alarm") || r.contains("alarmtimer") || r.contains("alarm") -> "Alarm"
            r.contains("ipa") -> "Mobile network"
            r.contains("smp2p") -> "Other hardware wake"
            r.contains("wlan") || r.contains("wifi") -> "Wi-Fi"
            else -> "Other"
        }
    }
}
