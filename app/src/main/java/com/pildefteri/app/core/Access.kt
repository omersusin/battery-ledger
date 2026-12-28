package com.pildefteri.app.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File

data class StopAppResult(
    val ok: Boolean,
    val message: String? = null,
)

data class AccessOutcome(
    val mode: AccessMode,
    val readerUid: Int? = null,
    val outputFile: File? = null,
    val grantText: String? = null,
    val errorMessage: String? = null,
) {
    val ok: Boolean get() = mode != AccessMode.NONE && errorMessage == null
}

class AccessCoordinator(private val context: Context) {

    private val appContext = context.applicationContext
    private var permissionDeferred: CompletableDeferred<Boolean>? = null

    private val packageName: String get() = appContext.packageName

    private val directPermissions = listOf(
        "android.permission.DUMP",
        "android.permission.BATTERY_STATS",
        "android.permission.PACKAGE_USAGE_STATS",
        "android.permission.INTERACT_ACROSS_USERS",
    )

    fun permissionState(permission: String): Boolean =
        appContext.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun directPermissionSummary(): String =
        directPermissions.joinToString(",") { perm ->
            "${perm.substringAfterLast('.')}=${if (permissionState(perm)) 1 else 0}"
        }

    fun hasDirectRead(): Boolean =
        permissionState("android.permission.DUMP") &&
            permissionState("android.permission.BATTERY_STATS") &&
            permissionState("android.permission.INTERACT_ACROSS_USERS")

    fun hasAllDirect(): Boolean = directPermissions.all { permissionState(it) }

    fun shizukuRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun shizukuPermissionGranted(): Boolean = try {
        !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun onShizukuPermissionResult(granted: Boolean) {
        permissionDeferred?.complete(granted)
    }

    private suspend fun ensureShizukuPermission(): Boolean {
        if (!shizukuRunning()) return false
        if (shizukuPermissionGranted()) return true
        return try {
            withContext(Dispatchers.Main.immediate) {
                if (Shizuku.isPreV11()) return@withContext false
                if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                    return@withContext true
                }
                val deferred = CompletableDeferred<Boolean>()
                permissionDeferred = deferred
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST)
                deferred.await()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Shizuku permission request failed: ${t.javaClass.simpleName}")
            false
        } finally {
            permissionDeferred = null
        }
    }

    suspend fun loadForBackground(): AccessOutcome? = withContext(Dispatchers.IO) {
        val outFile = File(appContext.cacheDir, "pd_bg_probe.txt")
        try {
            when {
                hasDirectRead() -> readDirect(outFile).takeIf { it.ok }
                shizukuRunning() && shizukuPermissionGranted() ->
                    readViaShizuku(outFile).takeIf { it.ok }
                else -> null
            }
        } catch (t: Throwable) {
            Log.w(TAG, "background load failed: ${t.javaClass.simpleName}")
            null
        }
    }

    suspend fun stopApp(packageName: String): StopAppResult = withContext(Dispatchers.IO) {
        val quoted = "'" + packageName.replace("'", "'\\''") + "'"
        val script = "/system/bin/am force-stop --user 0 $quoted"
        val outFile = File(appContext.cacheDir, "pd_stop.txt")
        val rootOutcome = try {
            val process = ProcessSupport.startRoot(script)
            ProcessSupport.run(process, outFile)
        } catch (_: Throwable) {
            null
        } finally {
            outFile.delete()
        }
        if (rootOutcome != null && rootOutcome.exitCode == 0) {
            return@withContext StopAppResult(true)
        }
        if (shizukuRunning() && shizukuPermissionGranted()) {
            try {
                val process = ProcessSupport.startShizuku(script)
                val outcome = ProcessSupport.run(process, outFile)
                outFile.delete()
                if (outcome.exitCode == 0) return@withContext StopAppResult(true)
            } catch (_: Throwable) {
            }
        }
        StopAppResult(
            ok = false,
            message = "Stopping an app needs root or a running Shizuku service.",
        )
    }

    suspend fun load(forceMode: AccessMode? = null): AccessOutcome = withContext(Dispatchers.IO) {
        val outFile = File(appContext.cacheDir, "pd_probe.txt")
        var grantText: String? = null
        try {
            if (forceMode == AccessMode.NONE) {
                return@withContext AccessOutcome(
                    AccessMode.NONE,
                    errorMessage = "No data source selected."
                )
            }

            if ((forceMode == null || forceMode == AccessMode.DIRECT) && hasDirectRead()) {
                val outcome = readDirect(outFile)
                if (outcome.ok) return@withContext outcome
                if (forceMode == AccessMode.DIRECT) return@withContext outcome
            }

            if (forceMode == AccessMode.DIRECT) {
                return@withContext AccessOutcome(
                    AccessMode.NONE,
                    errorMessage = "Direct data permissions have not been granted yet."
                )
            }

            val shizukuRunning = shizukuRunning()
            if (shizukuRunning && (forceMode == null || forceMode == AccessMode.SHIZUKU)) {
                val allowed = ensureShizukuPermission()
                if (allowed) {
                    val outcome = readViaShizuku(outFile)
                    if (outcome.ok) {
                        grantText = grantOwnPermissionsViaShizuku()
                        return@withContext outcome.copy(grantText = grantText)
                    }
                    if (forceMode == AccessMode.SHIZUKU) {
                        return@withContext outcome
                    }
                    Log.i(TAG, "Shizuku read failed; trying root fallback")
                } else if (forceMode == AccessMode.SHIZUKU) {
                    return@withContext AccessOutcome(
                        AccessMode.NONE,
                        errorMessage = "Shizuku permission was not granted. Allow it and try again."
                    )
                }
            }

            if (forceMode == AccessMode.SHIZUKU) {
                return@withContext AccessOutcome(
                    AccessMode.NONE,
                    errorMessage = "Shizuku is not running. Start it with wireless debugging and try again."
                )
            }

            val rootOutcome = readViaRoot(outFile)
            if (rootOutcome.ok) {
                grantText = "read via root; permissions granted for direct reads"
            }
            return@withContext rootOutcome.copy(grantText = grantText)
        } catch (t: Throwable) {
            Log.w(TAG, "load failed: ${t.javaClass.simpleName}")
            AccessOutcome(
                AccessMode.NONE,
                errorMessage = "Could not read battery data. Check root or Shizuku access."
            )
        }
    }

    private fun readDirect(outFile: File): AccessOutcome {
        val process = ProcessSupport.startDirect(readScript())
        val outcome = ProcessSupport.run(process, outFile)
        val uid = readMarkerUid(outFile)
        val valid = outcome.exitCode == 0 && uid != null && hasBatteryPayload(outFile)
        logResult(AccessMode.DIRECT, uid, outFile.length(), outcome.exitCode, valid)
        return if (valid) {
            AccessOutcome(AccessMode.DIRECT, uid, outFile)
        } else {
            AccessOutcome(
                AccessMode.NONE,
                readerUid = uid,
                errorMessage = "Could not read data directly. Some permissions may be missing."
            )
        }
    }

    private fun readViaRoot(outFile: File): AccessOutcome {
        val script = buildString {
            append(grantScript())
            append('\n')
            append(readScript())
        }
        val process = try {
            ProcessSupport.startRoot(script)
        } catch (t: Throwable) {
            Log.w(TAG, "root start failed: ${t.javaClass.simpleName}: ${t.message}")
            return AccessOutcome(
                AccessMode.NONE,
                errorMessage = "Could not start root access. Add Battery Ledger in the KernelSU manager or use Shizuku."
            )
        }
        val outcome = ProcessSupport.run(process, outFile)
        val uid = readMarkerUid(outFile)
        val valid = outcome.exitCode == 0 && AccessRules.isRootReaderUid(uid) && hasBatteryPayload(outFile)
        logResult(AccessMode.ROOT, uid, outFile.length(), outcome.exitCode, valid)
        return if (valid) {
            AccessOutcome(AccessMode.ROOT, uid, outFile)
        } else {
            Log.i(TAG, "root outcome exit=${outcome.exitCode} uid=$uid stderr=${outcome.stderr.take(160)}")
            AccessOutcome(
                AccessMode.NONE,
                readerUid = uid,
                errorMessage = "Add Battery Ledger in the KernelSU manager or use Shizuku."
            )
        }
    }

    private fun readViaShizuku(outFile: File): AccessOutcome {
        val process = try {
            ProcessSupport.startShizuku(readScript())
        } catch (t: Throwable) {
            Log.w(TAG, "shizuku start failed: ${t.javaClass.simpleName}")
            return AccessOutcome(
                AccessMode.NONE,
                errorMessage = "Could not connect to Shizuku. Is Shizuku running?"
            )
        }
        val outcome = ProcessSupport.run(process, outFile)
        val uid = readMarkerUid(outFile)
        val valid = outcome.exitCode == 0 && AccessRules.isShizukuReaderUid(uid) && hasBatteryPayload(outFile)
        logResult(AccessMode.SHIZUKU, uid, outFile.length(), outcome.exitCode, valid)
        return if (valid) {
            AccessOutcome(AccessMode.SHIZUKU, uid, outFile)
        } else {
            AccessOutcome(
                AccessMode.NONE,
                readerUid = uid,
                errorMessage = if (uid != null && !AccessRules.isShizukuReaderUid(uid)) {
                    "Shizuku is not running with the expected privileged ID (0 or 2000)."
                } else {
                    "Could not read battery data through Shizuku."
                }
            )
        }
    }

    private suspend fun grantOwnPermissionsViaShizuku(): String? {
        return try {
            val outFile = File(appContext.cacheDir, "pd_grant.txt")
            val process = ProcessSupport.startShizuku(grantScript())
            val outcome = ProcessSupport.run(process, outFile)
            val text = outFile.readText().take(1_000)
            outFile.delete()
            Log.i(
                TAG,
                "shizuku grant exit=${outcome.exitCode} direct=${directPermissionSummary()} text=$text"
            )
            text
        } catch (t: Throwable) {
            Log.w(TAG, "shizuku grant failed: ${t.javaClass.simpleName}")
            null
        }
    }

    private fun logResult(
        mode: AccessMode,
        uid: Int?,
        bytes: Long,
        exitCode: Int,
        valid: Boolean,
    ) {
        Log.i(
            TAG,
            "mode=${mode.name} readerUid=$uid bytes=$bytes exit=$exitCode valid=$valid direct=${directPermissionSummary()}"
        )
    }

    private fun hasBatteryPayload(file: File): Boolean {
        if (!file.exists() || file.length() < 100_000) return false
        var found = false
        file.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.startsWith("Battery History [Format:")) {
                    found = true
                    break
                }
            }
        }
        return found
    }

    private fun readMarkerUid(file: File): Int? {
        if (!file.exists()) return null
        var takeNext = false
        file.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (takeNext) {
                    return line.trim().toIntOrNull()
                }
                if (line == MARK_UID) takeNext = true
                if (line == MARK_BATTERYSTATS) return null
                if (line == MARK_ALARM) return null
            }
        }
        return null
    }

    private fun grantScript(): String = """
        pkg='$packageName'
        for p in DUMP BATTERY_STATS PACKAGE_USAGE_STATS INTERACT_ACROSS_USERS; do
          printf '%s=' "${'$'}p"
          /system/bin/pm grant "${'$'}pkg" "android.permission.${'$'}p" 2>&1
          printf ' rc=%s\n' "${'$'}?"
        done
        /system/bin/cmd appops set "${'$'}pkg" GET_USAGE_STATS allow 2>&1
        printf 'appops rc=%s\n' "${'$'}?"
    """.trimIndent()

    companion object {
        private const val TAG = "PilDefteriAccess"
        const val SHIZUKU_PERMISSION_REQUEST = 4107
        const val MARK_UID = "__PD_UID__"
        const val MARK_BATTERYSTATS = "__PD_BATTERYSTATS__"
        const val MARK_ALARM = "__PD_ALARM__"
        const val MARK_POWER = "__PD_POWER__"
        const val MARK_DEVICEIDLE = "__PD_DEVICEIDLE__"
        const val MARK_BATTERY = "__PD_BATTERY__"
        const val MARK_THERMAL = "__PD_THERMAL__"
        const val MARK_SYSFS = "__PD_SYSFS__"
        const val MARK_MODULES = "__PD_MODULES__"
        const val MARK_SETTINGS = "__PD_SETTINGS__"

        fun readScript(): String = """
            printf '\n$MARK_UID\n'
            /system/bin/id -u
            printf '\n$MARK_BATTERYSTATS\n'
            /system/bin/dumpsys -t 60 batterystats 2>/dev/null | /system/bin/awk '
            /^Battery History \[Format:/ { print; inhist=1; next }
            /^Per-PID Stats:/ { inhist=0; next }
            inhist {
              keep = 0
              if (${'$'}3 ~ /^[0-9][0-9][0-9]${'$'}/) {
                lvl = ${'$'}3 + 0
                if (!have_last || lvl != last) keep = 1
                last = lvl
                have_last = 1
              }
              if (${'$'}0 ~ /(^|[ \t])[-+](screen|running|plugged|wifi|mobile_radio|gps)([ \t]|${'$'})/) keep = 1
              if (${'$'}0 ~ /(^|[ \t])[-+]fg=/) keep = 1
              if (${'$'}0 ~ /(^|[ \t])[-+]top=/) keep = 1
              if (${'$'}0 ~ /(^|[ \t])screenwake=/) keep = 1
              if (${'$'}0 ~ /(^|[ \t])wake_reason=/) keep = 1
              if (${'$'}0 ~ /(^|[ \t])temp=/) keep = 1
              if (${'$'}0 ~ /(^|[ \t])health=/) keep = 1
              if (${'$'}0 ~ /(^|[ \t])charge=/) keep = 1
              if (keep) print
              next
            }
            /^[ \t]*Estimated power use \(mAh\):/ { print; inepu=1; insum=0; next }
            /^[ \t]*Statistics since last charge:/ { print; insum=1; next }
            /^[ \t]*(All kernel wake locks:|All partial wake locks:|All wakeup reasons:|Kernel Wake lock |Wake lock |Wakeup reason )/ { print; next }
            insum {
              if (${'$'}0 ~ /^[ \t]*(Start clock time:|Estimated battery capacity:|Discharge:|Screen off discharge:|Screen on discharge:)/) print
              next
            }
            inepu {
              print
              if (${'$'}0 ~ /^[ \t]*Per-app mobile ms per packet:/) inepu=0
              next
            }
            '
            printf '\n$MARK_ALARM\n'
            /system/bin/dumpsys alarm
            printf '\n$MARK_POWER\n'
            /system/bin/dumpsys power
            printf '\n$MARK_DEVICEIDLE\n'
            /system/bin/dumpsys deviceidle
            printf '\n$MARK_BATTERY\n'
            /system/bin/dumpsys battery
            printf '\n$MARK_THERMAL\n'
            /system/bin/dumpsys thermalservice 2>/dev/null
            printf '\n$MARK_SYSFS\n'
            for f in cycle_count charge_full charge_full_design health; do
              v=${'$'}(cat /sys/class/power_supply/battery/${'$'}f 2>/dev/null)
              [ -n "${'$'}v" ] && printf '%s=%s\n' "${'$'}f" "${'$'}v"
            done
            printf '\n$MARK_MODULES\n'
            for d in /data/adb/modules/*; do
              if [ -f "${'$'}d/module.prop" ]; then
                if [ -f "${'$'}d/disable" ] || [ -f "${'$'}d/remove" ]; then en=0; else en=1; fi
                printf 'MODULE %s %s\n' "${'$'}d" "${'$'}en"
                cat "${'$'}d/module.prop" 2>/dev/null
                printf '\nENDMODULE\n'
              fi
            done
            printf '\n$MARK_SETTINGS\n'
            /system/bin/dumpsys settings 2>/dev/null | /system/bin/awk '
            {
              n = ""; v = "";
              for (i = 1; i <= NF; i++) {
                if (${'$'}i ~ /^name:/) n = substr(${'$'}i, 6)
                if (${'$'}i ~ /^value:/) v = substr(${'$'}i, 7)
              }
              if (n == "screen_brightness" || n == "screen_brightness_mode" || n == "screen_off_timeout" || n == "peak_refresh_rate" || n == "min_refresh_rate" || n == "low_power" || n == "adaptive_battery_management_enabled" || n == "cached_apps_freezer" || n == "adaptive_sleep" || n == "app_standby_enabled") {
                if (!(n in seen)) { print n "=" v; seen[n] = 1 }
              }
            }
            '
            printf 'sdk=%s\n' "${'$'}(/system/bin/getprop ro.build.version.sdk)"
        """.trimIndent()
    }
}
