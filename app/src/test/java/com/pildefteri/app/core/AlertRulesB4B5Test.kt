package com.pildefteri.app.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertRulesB4B5Test {

    @Test
    fun chargeLevelAndTemperatureAlertsOnlyWhileChargingOnce() {
        val settings = ChargeAlertSettings()
        assertTrue(ChargeAlertEvaluator.shouldNotifyChargeLevel(80, true, settings, false))
        assertFalse(ChargeAlertEvaluator.shouldNotifyChargeLevel(79, true, settings, false))
        assertFalse(ChargeAlertEvaluator.shouldNotifyChargeLevel(80, false, settings, false))
        assertFalse(ChargeAlertEvaluator.shouldNotifyChargeLevel(80, true, settings, true))
        assertFalse(ChargeAlertEvaluator.shouldNotifyChargeLevel(80, true, settings.copy(chargeLevelEnabled = false), false))

        assertTrue(ChargeAlertEvaluator.shouldNotifyHighTemp(45.0, true, settings, false))
        assertFalse(ChargeAlertEvaluator.shouldNotifyHighTemp(44.9, true, settings, false))
        assertFalse(ChargeAlertEvaluator.shouldNotifyHighTemp(45.0, false, settings, false))
        assertFalse(ChargeAlertEvaluator.shouldNotifyHighTemp(45.0, true, settings, true))
        assertFalse(ChargeAlertEvaluator.shouldNotifyHighTemp(45.0, true, settings.copy(tempEnabled = false), false))
    }

    @Test
    fun disconnectWarningOnlyOnRepeatedDisconnectsOncePerWindow() {
        val minute = 60_000L
        var state = DisconnectAlertState()
        var result = DisconnectAlertPolicy.onConfirmedUnplug(state, 0L)
        assertFalse(result.warn)
        state = result.next

        result = DisconnectAlertPolicy.onConfirmedUnplug(state, 2 * minute)
        assertTrue(result.warn)
        state = result.next

        result = DisconnectAlertPolicy.onConfirmedUnplug(state, 4 * minute)
        assertFalse(result.warn)
        state = result.next

        result = DisconnectAlertPolicy.onConfirmedUnplug(state, 15 * minute)
        assertFalse(result.warn)
        state = result.next

        result = DisconnectAlertPolicy.onConfirmedUnplug(state, 16 * minute)
        assertTrue(result.warn)
    }
}
