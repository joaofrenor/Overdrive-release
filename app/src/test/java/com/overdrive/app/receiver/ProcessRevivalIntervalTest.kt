package com.overdrive.app.receiver

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Cadence contract for the revival alarm chain. The properties a careless edit would
 * break: driving must never be relaxed by the parked knob, the default parked value
 * must be byte-identical to the shipping 5-min cadence, and a corrupt config value
 * must neither spin the chain hot (sub-minute) nor push recovery out by hours.
 */
class ProcessRevivalIntervalTest {

    private val fiveMinutes = 5 * 60 * 1000L

    @Test
    fun interactiveAlwaysUsesTheFixedCadence() {
        assertEquals(fiveMinutes, ProcessRevivalReceiver.revivalIntervalMs(true, 30))
        assertEquals(fiveMinutes, ProcessRevivalReceiver.revivalIntervalMs(true, 1))
    }

    @Test
    fun parkedDefaultMatchesShippingCadence() {
        assertEquals(fiveMinutes, ProcessRevivalReceiver.revivalIntervalMs(false, 5))
    }

    @Test
    fun parkedUsesConfiguredMinutes() {
        assertEquals(30 * 60 * 1000L, ProcessRevivalReceiver.revivalIntervalMs(false, 30))
    }

    @Test
    fun corruptConfigValuesAreClamped() {
        assertEquals(60 * 1000L, ProcessRevivalReceiver.revivalIntervalMs(false, 0))
        assertEquals(60 * 1000L, ProcessRevivalReceiver.revivalIntervalMs(false, -7))
        assertEquals(60 * 60 * 1000L, ProcessRevivalReceiver.revivalIntervalMs(false, 999))
    }
}
