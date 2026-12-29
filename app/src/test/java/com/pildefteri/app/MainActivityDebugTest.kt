package com.pildefteri.app

import android.content.pm.ApplicationInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainActivityDebugTest {

    @Test
    fun debugSwitchesRequireDebuggableFlag() {
        assertFalse(debugSwitchesEnabled(0))
        assertFalse(debugSwitchesEnabled(ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))
        assertTrue(debugSwitchesEnabled(ApplicationInfo.FLAG_DEBUGGABLE))
        assertTrue(debugSwitchesEnabled(ApplicationInfo.FLAG_DEBUGGABLE or ApplicationInfo.FLAG_SYSTEM))
    }
}
