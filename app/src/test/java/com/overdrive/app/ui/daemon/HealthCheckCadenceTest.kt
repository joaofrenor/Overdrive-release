package com.overdrive.app.ui.daemon

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Cadence contract for the daemon health check. Pins the same properties as the
 * revival-alarm test: driving is never relaxed by the parked knob, the default parked
 * value matches the shipping 30 s cadence exactly, and corrupt config values are
 * clamped to a sane band.
 */
class HealthCheckCadenceTest {

    private val thirtySeconds = 30_000L

    @Test
    fun interactiveAlwaysUsesTheFixedCadence() {
        assertEquals(thirtySeconds, DaemonStartupManager.healthCheckDelayMs(true, 300))
        assertEquals(thirtySeconds, DaemonStartupManager.healthCheckDelayMs(true, 30))
    }

    @Test
    fun parkedDefaultMatchesShippingCadence() {
        assertEquals(thirtySeconds, DaemonStartupManager.healthCheckDelayMs(false, 30))
    }

    @Test
    fun parkedUsesConfiguredSeconds() {
        assertEquals(120_000L, DaemonStartupManager.healthCheckDelayMs(false, 120))
    }

    @Test
    fun corruptConfigValuesAreClamped() {
        assertEquals(thirtySeconds, DaemonStartupManager.healthCheckDelayMs(false, 0))
        assertEquals(thirtySeconds, DaemonStartupManager.healthCheckDelayMs(false, -5))
        assertEquals(600_000L, DaemonStartupManager.healthCheckDelayMs(false, 99_999))
    }
}
