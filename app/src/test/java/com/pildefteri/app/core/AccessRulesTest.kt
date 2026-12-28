package com.pildefteri.app.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessRulesTest {
    @Test
    fun shizukuAcceptsShellAndRootServers() {
        assertTrue(AccessRules.isShizukuReaderUid(2000))
        assertTrue(AccessRules.isShizukuReaderUid(0))
    }

    @Test
    fun shizukuRejectsRegularAppUidAndMissingUid() {
        assertFalse(AccessRules.isShizukuReaderUid(10565))
        assertFalse(AccessRules.isShizukuReaderUid(null))
    }

    @Test
    fun rootAcceptsOnlyRootUid() {
        assertTrue(AccessRules.isRootReaderUid(0))
        assertFalse(AccessRules.isRootReaderUid(2000))
        assertFalse(AccessRules.isRootReaderUid(null))
    }
}
