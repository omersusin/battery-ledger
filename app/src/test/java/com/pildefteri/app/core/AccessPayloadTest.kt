package com.pildefteri.app.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AccessPayloadTest {

    @Test
    fun tinyValidPayloadIsAccepted() {
        val file = File.createTempFile("pd_tiny_", ".txt")
        try {
            file.writeText("Battery History [Format: 2] (0% used, 1KB used of 2KB):\n")
            assertTrue(file.length() < 100_000L)
            assertTrue(hasBatteryPayload(file, 0))
        } finally {
            file.delete()
        }
    }

    @Test
    fun tinyCheckinPayloadIsAccepted() {
        val file = File.createTempFile("pd_checkin_tiny_", ".txt")
        try {
            file.writeText("9,0,i,vers,36,216,CQ2A.260729.002\n")
            assertTrue(hasBatteryPayload(file, 0))
        } finally {
            file.delete()
        }
    }

    @Test
    fun invalidPayloadsAreRejected() {
        val file = File.createTempFile("pd_bad_", ".txt")
        try {
            file.writeText("No battery history in this output.\n")
            assertFalse(hasBatteryPayload(file, 0))
        } finally {
            file.delete()
        }
        val valid = File.createTempFile("pd_valid_", ".txt")
        try {
            valid.writeText("Battery History [Format: 2] (0% used, 1KB used of 2KB):\n")
            assertFalse(hasBatteryPayload(valid, 1))
            assertFalse(hasBatteryPayload(valid, 127))
        } finally {
            valid.delete()
        }
        assertFalse(hasBatteryPayload(File("/nonexistent/pd_missing.txt"), 0))
    }
}
