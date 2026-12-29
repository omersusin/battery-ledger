package com.pildefteri.app.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import org.json.JSONObject

internal const val SNAPSHOT_RETENTION_MS = 90L * 24L * 60L * 60L * 1000L

internal fun snapshotRetentionCutoff(nowMs: Long): Long = nowMs - SNAPSHOT_RETENTION_MS

data class StoredSnapshot(
    val ts: Long,
    val kind: String,
    val batteryLevel: Int?,
    val cycleStartMs: Long?,
    val computedDrainMah: Double?,
    val capacityMah: Double?,
    val uids: Map<Int, Double>,
    val screenOffUids: Map<Int, Double>,
)

class SnapshotStore(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    "pd_snapshots.db",
    null,
    DATABASE_VERSION,
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE (
                ts INTEGER NOT NULL,
                kind TEXT NOT NULL,
                battery_level INTEGER,
                cycle_start INTEGER,
                computed_drain REAL,
                capacity REAL,
                uids TEXT NOT NULL,
                screen_off_uids TEXT NOT NULL,
                PRIMARY KEY (ts, kind)
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun insert(snapshot: DeviceSnapshot, kind: String) {
        val uidMap = LinkedHashMap<Int, Double>()
        val screenOffMap = LinkedHashMap<Int, Double>()
        for (u in snapshot.uids) {
            uidMap[u.uid] = u.powerMah
            if (u.screenOffMah > 0.0) screenOffMap[u.uid] = u.screenOffMah
        }
        val values = ContentValues().apply {
            put("ts", snapshot.readAtMs)
            put("kind", kind)
            put("battery_level", snapshot.battery.level ?: snapshot.history.levelPoints.lastOrNull()?.level)
            put("cycle_start", snapshot.summary.startClockMs)
            put("computed_drain", snapshot.summary.computedDrainMah)
            put("capacity", snapshot.summary.capacityMah)
            put("uids", encodeMap(uidMap))
            put("screen_off_uids", encodeMap(screenOffMap))
        }
        writableDatabase.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        val cutoff = snapshotRetentionCutoff(snapshot.readAtMs)
        val deleted = deleteOlderThan(cutoff)
        Log.i(TAG, "prune cutoff=$cutoff deleted=$deleted rows=${count()}")
    }

    /** Deletes rows older than [cutoffMs]; the newest unplug row is always kept. */
    internal fun deleteOlderThan(cutoffMs: Long): Int =
        writableDatabase.delete(
            TABLE,
            "ts < ? AND NOT (kind = ? AND ts = (SELECT MAX(ts) FROM $TABLE WHERE kind = ?))",
            arrayOf(cutoffMs.toString(), KIND_UNPLUG, KIND_UNPLUG),
        )

    fun latestUnplug(): StoredSnapshot? = queryOne(
        selection = "kind = ? AND cycle_start IS NOT NULL AND uids != '{}'",
        args = arrayOf(KIND_UNPLUG),
    )

    fun latestAtOrBefore(ts: Long): StoredSnapshot? = queryOne(
        selection = "ts <= ?",
        args = arrayOf(ts.toString()),
    )

    fun latest(): StoredSnapshot? = queryOne(selection = null, args = null)

    fun snapshotsInCycle(cycleStartMs: Long): List<StoredSnapshot> {
        val out = ArrayList<StoredSnapshot>()
        readableDatabase.query(
            TABLE,
            COLUMNS,
            "cycle_start = ? AND uids != '{}'",
            arrayOf(cycleStartMs.toString()),
            null,
            null,
            "ts ASC",
        ).use { c ->
            while (c.moveToNext()) {
                out.add(readRow(c))
            }
        }
        return out
    }

    fun promotePendingUnplug(upToTs: Long): Int {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL(
                "INSERT OR REPLACE INTO $TABLE " +
                    "(ts, kind, battery_level, cycle_start, computed_drain, capacity, uids, screen_off_uids) " +
                    "SELECT ts, ?, battery_level, cycle_start, computed_drain, capacity, uids, screen_off_uids " +
                    "FROM $TABLE WHERE kind = ? AND ts <= ?",
                arrayOf<Any>(KIND_UNPLUG, KIND_PENDING_UNPLUG, upToTs),
            )
            val deleted = db.delete(
                TABLE,
                "kind = ? AND ts <= ?",
                arrayOf(KIND_PENDING_UNPLUG, upToTs.toString()),
            )
            db.setTransactionSuccessful()
            return deleted
        } finally {
            db.endTransaction()
        }
    }

    fun deletePendingUnplug(): Int =
        writableDatabase.delete(TABLE, "kind = ?", arrayOf(KIND_PENDING_UNPLUG))

    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE", null).use { c ->
        if (c.moveToFirst()) c.getInt(0) else 0
    }

    private fun queryOne(selection: String?, args: Array<String>?): StoredSnapshot? {
        val where = if (selection == null) null else "$selection"
        val order = "ts DESC, CASE kind WHEN 'unplug' THEN 0 ELSE 1 END"
        readableDatabase.query(
            TABLE,
            COLUMNS,
            where,
            args,
            null,
            null,
            order,
            "1",
        ).use { c ->
            if (!c.moveToFirst()) return null
            return readRow(c)
        }
    }

    private fun readRow(c: android.database.Cursor): StoredSnapshot = StoredSnapshot(
        ts = c.getLong(0),
        kind = c.getString(1),
        batteryLevel = if (c.isNull(2)) null else c.getInt(2),
        cycleStartMs = if (c.isNull(3)) null else c.getLong(3),
        computedDrainMah = if (c.isNull(4)) null else c.getDouble(4),
        capacityMah = if (c.isNull(5)) null else c.getDouble(5),
        uids = decodeMap(c.getString(6)),
        screenOffUids = decodeMap(c.getString(7)),
    )

    private fun encodeMap(map: Map<Int, Double>): String {
        val jo = JSONObject()
        for ((k, v) in map) {
            jo.put(k.toString(), v)
        }
        return jo.toString()
    }

    private fun decodeMap(text: String?): Map<Int, Double> {
        if (text.isNullOrBlank()) return emptyMap()
        return try {
            val jo = JSONObject(text)
            val out = LinkedHashMap<Int, Double>()
            val it = jo.keys()
            while (it.hasNext()) {
                val key = it.next()
                val uid = key.toIntOrNull() ?: continue
                val value = jo.optDouble(key, 0.0)
                if (!value.isNaN()) out[uid] = value
            }
            out
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    companion object {
        private const val TAG = "PilDefteriStore"
        const val KIND_UNPLUG = "unplug"
        const val KIND_PENDING_UNPLUG = "unplug_pending"
        const val KIND_OPEN = "open"
        private const val TABLE = "snapshots"
        private const val DATABASE_VERSION = 1
        private val COLUMNS = arrayOf(
            "ts", "kind", "battery_level", "cycle_start",
            "computed_drain", "capacity", "uids", "screen_off_uids",
        )
    }
}
