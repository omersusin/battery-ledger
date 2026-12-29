package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SnapshotStoreRetentionTest {

    @Test
    fun retentionWindowIsNinetyDays() {
        assertEquals(90L * 24L * 60L * 60L * 1000L, SNAPSHOT_RETENTION_MS)
        val now = 1_800_000_000_000L
        assertEquals(now - SNAPSHOT_RETENTION_MS, snapshotRetentionCutoff(now))
    }
}
