package com.pildefteri.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProbeParserModulesTest {

    @Test
    fun parsesRootModulesSection() {
        val file = File.createTempFile("pd_probe_", ".txt")
        try {
            file.writeText(
                buildString {
                    appendLine(AccessCoordinator.MARK_UID)
                    appendLine("0")
                    appendLine(AccessCoordinator.MARK_BATTERYSTATS)
                    appendLine("Battery History [Format: 2] (0% used, 0KB used of 0KB):")
                    appendLine("Per-PID Stats:")
                    appendLine(AccessCoordinator.MARK_ALARM)
                    appendLine(AccessCoordinator.MARK_POWER)
                    appendLine(AccessCoordinator.MARK_DEVICEIDLE)
                    appendLine(AccessCoordinator.MARK_BATTERY)
                    appendLine(AccessCoordinator.MARK_THERMAL)
                    appendLine("Thermal Status: 0")
                    appendLine(AccessCoordinator.MARK_SYSFS)
                    appendLine(AccessCoordinator.MARK_MODULES)
                    appendLine("MODULE /data/adb/modules/foo 1")
                    appendLine("id=foo")
                    appendLine("name=Foo Module")
                    appendLine("version=1.2.3")
                    appendLine("description=Test module")
                    appendLine("")
                    appendLine("ENDMODULE")
                    appendLine("MODULE /data/adb/modules/bar 0")
                    appendLine("id=bar")
                    appendLine("name=Bar Module")
                    appendLine("ENDMODULE")
                    appendLine(AccessCoordinator.MARK_SETTINGS)
                }
            )
            val parsed = ProbeParser.parse(file, AccessMode.ROOT, 123_456L)
            val modules = parsed.snapshot.modules
            assertEquals(2, modules.size)
            val foo = modules.first()
            assertEquals("foo", foo.id)
            assertEquals("Foo Module", foo.name)
            assertEquals("1.2.3", foo.version)
            assertEquals("Test module", foo.description)
            assertTrue(foo.enabled)
            val bar = modules[1]
            assertEquals("bar", bar.id)
            assertEquals("Bar Module", bar.name)
            assertEquals(false, bar.enabled)
        } finally {
            file.delete()
        }
    }
}
