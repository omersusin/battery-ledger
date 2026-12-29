package com.pildefteri.app.core

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LoadResult(
    val access: AccessOutcome,
    val snapshot: DeviceSnapshot? = null,
    val parseFailed: Boolean = false,
)

class BatteryRepository(
    context: android.content.Context,
    private val coordinator: AccessCoordinator,
) {
    private val appContext = context.applicationContext
    val store = SnapshotStore(appContext)

    suspend fun load(forceMode: AccessMode? = null): LoadResult {
        val t0 = android.os.SystemClock.elapsedRealtime()
        val access = coordinator.load(forceMode)
        val t1 = android.os.SystemClock.elapsedRealtime()
        val file = access.outputFile
        if (!access.ok || file == null) {
            Log.i(TAG, "load timing shell=${t1 - t0}ms failed")
            return LoadResult(access)
        }
        val parsed = withContext(Dispatchers.IO) {
            runCatching {
                ProbeParser.parse(file, access.mode, System.currentTimeMillis())
            }.onFailure {
                Log.w(TAG, "parse failed: ${it.javaClass.simpleName}")
            }.getOrNull()
        }
        val t2 = android.os.SystemClock.elapsedRealtime()
        file.delete()
        if (parsed == null) {
            Log.i(TAG, "load timing shell=${t1 - t0}ms parse=${t2 - t1}ms parseFailed")
            return LoadResult(access, parseFailed = true)
        }
        val snapshot = parsed.snapshot.copy(
            mode = access.mode,
            readerUid = access.readerUid ?: parsed.readerUid,
        )
        withContext(Dispatchers.IO) {
            try {
                store.insert(snapshot, SnapshotStore.KIND_OPEN)
            } catch (t: Throwable) {
                Log.w(TAG, "snapshot store failed: ${t.javaClass.simpleName}")
            }
            try {
                SnapshotCache.save(appContext, snapshot)
            } catch (t: Throwable) {
                Log.w(TAG, "snapshot cache save failed: ${t.javaClass.simpleName}")
            }
            try {
                BatteryWidgetProvider.updateAll(appContext, snapshot)
            } catch (t: Throwable) {
                Log.w(TAG, "widget update failed: ${t.javaClass.simpleName}")
            }
        }
        val t3 = android.os.SystemClock.elapsedRealtime()
        Log.i(
            TAG,
            "load timing shell=${t1 - t0}ms parse=${t2 - t1}ms store=${t3 - t2}ms total=${t3 - t0}ms",
        )
        return LoadResult(access, snapshot)
    }

    suspend fun loadCachedSnapshot(): DeviceSnapshot? = withContext(Dispatchers.IO) {
        runCatching { SnapshotCache.load(appContext) }.getOrNull()
    }

    fun loadCachedSnapshotNow(): DeviceSnapshot? =
        runCatching { SnapshotCache.load(appContext) }.getOrNull()

    suspend fun capturePendingUnplugSnapshot(): Long? = withContext(Dispatchers.IO) {
        val access = coordinator.loadForBackground() ?: return@withContext null
        val file = access.outputFile ?: return@withContext null
        val parsed = runCatching {
            ProbeParser.parse(file, access.mode, System.currentTimeMillis())
        }.getOrNull()
        file.delete()
        if (parsed == null) return@withContext null
        val snapshot = parsed.snapshot.copy(
            mode = access.mode,
            readerUid = access.readerUid ?: parsed.readerUid,
        )
        if (snapshot.uids.isEmpty() || snapshot.summary.startClockMs == null) {
            Log.w(
                TAG,
                "invalid unplug snapshot discarded: uids=${snapshot.uids.size} cycle=${snapshot.summary.startClockMs}",
            )
            return@withContext null
        }
        return@withContext try {
            store.insert(snapshot, SnapshotStore.KIND_PENDING_UNPLUG)
            Log.i(
                TAG,
                "pending unplug snapshot saved level=${snapshot.battery.level} cycle=${snapshot.summary.startClockMs} uids=${snapshot.uids.size}",
            )
            snapshot.readAtMs
        } catch (t: Throwable) {
            Log.w(TAG, "pending unplug snapshot store failed: ${t.javaClass.simpleName}")
            null
        }
    }

    suspend fun discardPendingUnplug() = withContext(Dispatchers.IO) {
        runCatching { store.deletePendingUnplug() }
        Unit
    }

    suspend fun snapshotsInCycle(cycleStartMs: Long?): List<StoredSnapshot> = withContext(Dispatchers.IO) {
        if (cycleStartMs == null) return@withContext emptyList()
        runCatching { store.snapshotsInCycle(cycleStartMs) }.getOrDefault(emptyList())
    }

    suspend fun analyze(snapshot: DeviceSnapshot, selection: PeriodSelection): PeriodAnalysis =
        withContext(Dispatchers.IO) {
            val charging = PeriodAnalyzer.isCurrentlyCharging(snapshot)
            if (charging) {
                runCatching { store.deletePendingUnplug() }
            } else {
                runCatching {
                    store.promotePendingUnplug(System.currentTimeMillis() - UNPLUG_CONFIRM_MS)
                }
            }
            val unplug = store.latestUnplug()
            var unplugEnd: StoredSnapshot? = null
            if (charging && selection.kind == PeriodKind.UNPLUGGED) {
                val start = unplug?.ts ?: snapshot.history.unplugEventsMs.lastOrNull()
                if (start != null) {
                    val plugInMs = PeriodAnalyzer.findPlugInAfter(snapshot, start)
                    if (plugInMs != null) {
                        unplugEnd = store.latestAtOrBefore(plugInMs)
                    }
                }
            }
            val customStart = selection.customStartMs?.let { store.latestAtOrBefore(it) }
            val customEnd = selection.customEndMs?.let { end ->
                if (end >= snapshot.readAtMs - CUSTOM_NOW_TOLERANCE_MS) null
                else store.latestAtOrBefore(end)
            }
            PeriodAnalyzer.analyze(
                snapshot = snapshot,
                selection = selection,
                latestUnplug = unplug,
                customStartSnapshot = customStart,
                customEndSnapshot = customEnd,
                nowMs = System.currentTimeMillis(),
                unplugEndSnapshot = unplugEnd,
            )
        }

    companion object {
        private const val TAG = "PilDefteriData"
        const val CUSTOM_NOW_TOLERANCE_MS = 120_000L
    }
}
