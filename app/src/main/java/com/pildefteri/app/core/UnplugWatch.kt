package com.pildefteri.app.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.pildefteri.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

const val UNPLUG_CONFIRM_MS = 60_000L

object UnplugDiagnostics {
    private const val TAG = "PilDefteriUnplug"
    private const val FILE_NAME = "unplug_watch.log"
    private const val MAX_BYTES = 64 * 1024

    fun log(context: Context, message: String) {
        Log.i(TAG, message)
        append(context, "I $message")
    }

    fun warn(context: Context, message: String) {
        Log.w(TAG, message)
        append(context, "W $message")
    }

    private fun append(context: Context, line: String) {
        try {
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            if (file.exists() && file.length() > MAX_BYTES) {
                val tail = file.readText().takeLast(MAX_BYTES / 2)
                file.writeText(tail)
            }
            file.appendText("${System.currentTimeMillis()} $line\n")
        } catch (_: Throwable) {
        }
    }
}

object UnplugWatchScheduler {
    const val JOB_ID = 4107

    fun schedule(context: Context) {
        val app = context.applicationContext
        val scheduler = app.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        if (scheduler.getPendingJob(JOB_ID) != null) return
        val job = JobInfo.Builder(
            JOB_ID,
            ComponentName(app, UnplugJobService::class.java),
        )
            .setRequiresCharging(true)
            .setPersisted(true)
            .build()
        val result = try {
            scheduler.schedule(job)
        } catch (t: Throwable) {
            UnplugDiagnostics.warn(app, "charging job schedule failed: ${t.javaClass.simpleName}")
            JobScheduler.RESULT_FAILURE
        }
        UnplugDiagnostics.log(app, "charging job scheduled result=$result")
    }
}

class UnplugJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        UnplugDiagnostics.log(this, "charging job started")
        UnplugWatchService.start(applicationContext)
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean {
        UnplugDiagnostics.log(this, "charging job stopped reason=${params.stopReason}")
        return false
    }
}

class UnplugWatchService : Service() {

    private var receiverRegistered = false
    private var batteryReceiverRegistered = false
    private var chargeLevelAlertSent = false
    private var tempAlertSent = false
    private var latestStartId = 0
    private var capturing = false
    private var disconnectSeq = 0L
    private var pendingSnapshotTs: Long? = null
    private var captureJob: Job? = null
    private var confirmJob: Job? = null
    private lateinit var scope: CoroutineScope

    private val disconnectReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_DISCONNECTED -> onPowerDisconnected()
                Intent.ACTION_POWER_CONNECTED -> onPowerConnected("broadcast")
            }
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handleBatteryChanged(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Charging watcher",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Keeps a local snapshot ready when the charger is unplugged"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            manager.createNotificationChannel(channel)
        }
        val notification = buildNotification("Watching for unplug to save a snapshot")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_POWER_CONNECTED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(disconnectReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(disconnectReceiver, filter)
        }
        receiverRegistered = true
        val sticky = try {
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
            null
        }
        batteryReceiverRegistered = true
        if (sticky != null) handleBatteryChanged(sticky)
        UnplugDiagnostics.log(this, "charging watcher started")
    }

    private fun handleBatteryChanged(intent: Intent) {
        try {
            val settings = ChargeAlertStore.load(applicationContext)
            val levelRaw = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val levelPct = if (levelRaw >= 0) (levelRaw * 100 / scale) else null
            val tempRaw = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            val tempC = if (tempRaw != Int.MIN_VALUE && tempRaw > -400) tempRaw / 10.0 else null
            val charging = isChargingNow()
            if (ChargeAlertEvaluator.shouldNotifyChargeLevel(levelPct, charging, settings, chargeLevelAlertSent)) {
                chargeLevelAlertSent = true
                postAlert(
                    applicationContext,
                    ALERT_CHARGE_LEVEL_ID,
                    "Battery reached ${levelPct ?: settings.chargeLevelPct}%",
                    "Charging reached your ${settings.chargeLevelPct}% alert level.",
                )
            }
            if (ChargeAlertEvaluator.shouldNotifyHighTemp(tempC, charging, settings, tempAlertSent)) {
                tempAlertSent = true
                postAlert(
                    applicationContext,
                    ALERT_TEMP_ID,
                    "Battery is hot",
                    "Battery temperature is ${"%.1f".format(java.util.Locale.US, tempC)}°C, above your ${settings.tempThresholdC}°C alert.",
                )
            }
        } catch (_: Throwable) {
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        val charging = isChargingNow()
        UnplugDiagnostics.log(this, "service startId=$startId charging=$charging")
        if (charging) {
            // A new charging job start means the charger is active again. Any
            // pending unplug confirmation or in-flight capture is a charger flap.
            onPowerConnected("service start")
        }
        return START_NOT_STICKY
    }

    private fun isChargingNow(): Boolean {
        val battery = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        return battery?.isCharging == true
    }

    private fun buildNotification(text: String): Notification =
        Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_unplug)
            .setContentTitle("Battery Ledger")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()

    private fun updateNotification(text: String) {
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            manager.notify(NOTIFICATION_ID, buildNotification(text))
        } catch (_: Throwable) {
        }
    }

    private fun onPowerConnected(source: String) {
        chargeLevelAlertSent = false
        tempAlertSent = false
        val hadPending = confirmJob != null || pendingSnapshotTs != null
        confirmJob?.cancel()
        confirmJob = null
        pendingSnapshotTs = null
        if (hadPending) {
            scope.launch(Dispatchers.IO) {
                runCatching { SnapshotStore(applicationContext).deletePendingUnplug() }
            }
        }
        if (!capturing) {
            updateNotification("Watching for unplug to save a snapshot")
        }
        UnplugDiagnostics.log(this, "power connected source=$source capturing=$capturing")
    }

    private fun onPowerDisconnected() {
        disconnectSeq++
        UnplugDiagnostics.log(
            this,
            "power disconnected seq=$disconnectSeq capturing=$capturing charging=${isChargingNow()}",
        )
        confirmJob?.cancel()
        confirmJob = null
        if (pendingSnapshotTs != null) {
            pendingSnapshotTs = null
            scope.launch(Dispatchers.IO) {
                runCatching { SnapshotStore(applicationContext).deletePendingUnplug() }
            }
        }
        updateNotification("Unplugged: confirming snapshot in 60 s")
        if (!capturing) {
            startCaptureLoop()
        }
    }

    private fun startCaptureLoop() {
        if (capturing) return
        capturing = true
        captureJob = scope.launch(Dispatchers.IO) {
            try {
                var attempts = 0
                while (true) {
                    val seqAtStart = disconnectSeq
                    val repository = BatteryRepository(
                        applicationContext,
                        AccessCoordinator(applicationContext),
                    )
                    val ts = try {
                        repository.capturePendingUnplugSnapshot()
                    } catch (t: Throwable) {
                        UnplugDiagnostics.warn(
                            applicationContext,
                            "capture threw ${t.javaClass.simpleName}",
                        )
                        null
                    }
                    val charging = isChargingNow()
                    val seqChanged = seqAtStart != disconnectSeq
                    if (seqChanged || charging) {
                        if (ts != null) repository.discardPendingUnplug()
                        pendingSnapshotTs = null
                        UnplugDiagnostics.log(
                            applicationContext,
                            "capture discarded seqChanged=$seqChanged charging=$charging saved=${ts != null}",
                        )
                        if (charging) {
                            withContext(Dispatchers.Main.immediate) {
                                updateNotification("Watching for unplug to save a snapshot")
                            }
                            break
                        }
                        continue
                    }
                    if (ts == null) {
                        attempts++
                        if (attempts >= 3) {
                            UnplugDiagnostics.warn(
                                applicationContext,
                                "capture failed attempts=$attempts",
                            )
                            UnplugWatchScheduler.schedule(applicationContext)
                            withContext(Dispatchers.Main.immediate) {
                                stopSelf(latestStartId)
                            }
                            break
                        }
                        delay(5_000)
                        continue
                    }
                    pendingSnapshotTs = ts
                    UnplugDiagnostics.log(
                        applicationContext,
                        "pending unplug snapshot saved ts=$ts; confirming in ${UNPLUG_CONFIRM_MS} ms",
                    )
                    withContext(Dispatchers.Main.immediate) {
                        scheduleConfirmation(ts)
                    }
                    break
                }
            } finally {
                capturing = false
                captureJob = null
            }
        }
    }

    private fun scheduleConfirmation(ts: Long) {
        val triggerStartId = latestStartId
        confirmJob?.cancel()
        confirmJob = scope.launch {
            delay(UNPLUG_CONFIRM_MS)
            confirmJob = null
            val charging = isChargingNow()
            val store = SnapshotStore(applicationContext)
            if (charging) {
                pendingSnapshotTs = null
                withContext(Dispatchers.IO) {
                    runCatching { store.deletePendingUnplug() }
                }
                updateNotification("Watching for unplug to save a snapshot")
                UnplugDiagnostics.log(this@UnplugWatchService, "confirm skipped: charging")
                return@launch
            }
            val promoted = withContext(Dispatchers.IO) {
                runCatching { store.promotePendingUnplug(ts) }.getOrDefault(0)
            }
            pendingSnapshotTs = null
            if (promoted > 0) {
                val level = withContext(Dispatchers.IO) {
                    runCatching { store.latestUnplug()?.batteryLevel }.getOrNull()
                }
                val now = System.currentTimeMillis()
                val previous = DisconnectAlertStore.load(applicationContext)
                val decision = DisconnectAlertPolicy.onConfirmedUnplug(previous, now)
                DisconnectAlertStore.save(applicationContext, decision.next)
                if (decision.warn) {
                    postDisconnectAlert(applicationContext, level)
                }
            }
            UnplugDiagnostics.log(
                this@UnplugWatchService,
                "unplug confirmed promoted=$promoted ts=$ts",
            )
            UnplugWatchScheduler.schedule(applicationContext)
            stopSelf(triggerStartId)
        }
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(disconnectReceiver)
            } catch (_: Throwable) {
            }
            receiverRegistered = false
        }
        if (batteryReceiverRegistered) {
            try {
                unregisterReceiver(batteryReceiver)
            } catch (_: Throwable) {
            }
            batteryReceiverRegistered = false
        }
        if (::scope.isInitialized) {
            scope.cancel()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        UnplugWatchScheduler.schedule(applicationContext)
        UnplugDiagnostics.log(this, "charging watcher stopped")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "unplug_watch"
        private const val NOTIFICATION_ID = 4107
        private const val ALERT_CHANNEL_ID = "disconnect_alerts"
        private const val ALERT_NOTIFICATION_ID = 4108
        private const val ALERT_CHARGE_LEVEL_ID = 4109
        private const val ALERT_TEMP_ID = 4110
        private const val CHARGE_ALERT_CHANNEL_ID = "charge_alerts"

        private fun postAlert(context: Context, id: Int, title: String, text: String) {
            try {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val channel = NotificationChannel(
                        CHARGE_ALERT_CHANNEL_ID,
                        "Charging alerts",
                        NotificationManager.IMPORTANCE_HIGH,
                    ).apply {
                        description = "Charge level and high temperature alerts"
                        setShowBadge(true)
                    }
                    manager.createNotificationChannel(channel)
                }
                val intent = Intent(context, com.pildefteri.app.MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pending = PendingIntent.getActivity(
                    context,
                    id,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val notification = Notification.Builder(context, CHARGE_ALERT_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_unplug)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setContentIntent(pending)
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_STATUS)
                    .build()
                manager.notify(id, notification)
            } catch (_: Throwable) {
            }
        }

        private fun postDisconnectAlert(context: Context, level: Int?) {
            try {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val channel = NotificationChannel(
                        ALERT_CHANNEL_ID,
                        "Charging alerts",
                        NotificationManager.IMPORTANCE_HIGH,
                    ).apply {
                        description = "Warns when the charger disconnects"
                        setShowBadge(true)
                    }
                    manager.createNotificationChannel(channel)
                }
                val intent = Intent(context, com.pildefteri.app.MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pending = PendingIntent.getActivity(
                    context,
                    ALERT_NOTIFICATION_ID,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val text = if (level != null) {
                    "Battery is $level%. Tap to open Battery Ledger."
                } else {
                    "Tap to open Battery Ledger."
                }
                val notification = Notification.Builder(context, ALERT_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_unplug)
                    .setContentTitle("Charger disconnected")
                    .setContentText(text)
                    .setContentIntent(pending)
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_STATUS)
                    .build()
                manager.notify(ALERT_NOTIFICATION_ID, notification)
            } catch (_: Throwable) {
            }
        }

        fun start(context: Context) {
            val app = context.applicationContext
            try {
                app.startForegroundService(Intent(app, UnplugWatchService::class.java))
                UnplugDiagnostics.log(app, "foreground service start requested")
            } catch (t: Throwable) {
                UnplugDiagnostics.warn(
                    app,
                    "foreground service start failed: ${t.javaClass.simpleName}: ${t.message}",
                )
            }
        }
    }
}
