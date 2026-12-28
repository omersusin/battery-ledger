package com.pildefteri.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.pildefteri.app.core.AccessCoordinator
import com.pildefteri.app.core.AccessMode
import com.pildefteri.app.core.BatteryRepository
import com.pildefteri.app.core.UnplugWatchScheduler
import com.pildefteri.app.ui.PilDefteriApp
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    private val coordinator by lazy { AccessCoordinator(applicationContext) }
    private val repository by lazy { BatteryRepository(applicationContext, coordinator) }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            coordinator.onShizukuPermissionResult(grantResult == PackageManager.PERMISSION_GRANTED)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        Shizuku.addRequestPermissionResultListener(permissionListener)
        UnplugWatchScheduler.schedule(applicationContext)
        requestNotificationPermissionOnce()
        requestBatteryExemptionOnce()

        val forceMode = intent.getStringExtra("force_mode")?.let { raw ->
            when (raw.lowercase()) {
                "root" -> AccessMode.ROOT
                "shizuku" -> AccessMode.SHIZUKU
                "direct" -> AccessMode.DIRECT
                else -> null
            }
        }
        val fontScaleOverride = if (intent.hasExtra("font_scale")) {
            intent.getFloatExtra("font_scale", 0f).takeIf { it > 0f }
        } else null

        setContent {
            val density = LocalDensity.current
            val effectiveDensity = remember(density, fontScaleOverride) {
                if (fontScaleOverride != null) {
                    Density(density.density, fontScaleOverride)
                } else {
                    density
                }
            }
            CompositionLocalProvider(LocalDensity provides effectiveDensity) {
                PilDefteriApp(
                    repository = repository,
                    coordinator = coordinator,
                    forceMode = forceMode,
                )
            }
        }
    }

    private fun requestNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        if (prefs.getBoolean("asked_notifications", false)) return
        prefs.edit().putBoolean("asked_notifications", true).apply()
        window.decorView.post {
            try {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } catch (_: Throwable) {
            }
        }
    }

    private fun requestBatteryExemptionOnce() {
        val power = getSystemService(PowerManager::class.java) ?: return
        if (power.isIgnoringBatteryOptimizations(packageName)) return
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        if (prefs.getBoolean("asked_battery_exemption", false)) return
        prefs.edit().putBoolean("asked_battery_exemption", true).apply()
        window.decorView.post {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:$packageName"),
                    )
                )
            } catch (_: Throwable) {
                try {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (_: Throwable) {
                }
            }
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onDestroy()
    }
}
