package com.overdrive.app.ui.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contract for the stat-first liveness decision that lets SentryDaemon skip its
 * `dumpsys activity services` fork. The failure mode a careless edit would introduce is
 * treating a MISSING file (File.lastModified() == 0) or a stale mtime as "alive" — either
 * would suppress the dumpsys confirmation and with it the sidecar restart path entirely.
 */
class LocationSidecarHeartbeatTest {

    private val now = 1_700_000_000_000L

    @Test
    fun missingFileIsNeverFresh() {
        // File.lastModified() returns 0 for a missing file (legacy install / first boot):
        // must fall through to the dumpsys probe, never short-circuit to "alive".
        assertFalse(LocationSidecarHeartbeat.isFresh(0L, now))
        assertFalse(LocationSidecarHeartbeat.isFresh(-1L, now))
    }

    @Test
    fun freshHeartbeatShortCircuits() {
        assertTrue(LocationSidecarHeartbeat.isFresh(now, now))
        assertTrue(
            LocationSidecarHeartbeat.isFresh(
                now - LocationSidecarHeartbeat.STALE_AFTER_MS, now
            )
        )
    }

    @Test
    fun staleHeartbeatFallsBackToProbe() {
        assertFalse(
            LocationSidecarHeartbeat.isFresh(
                now - LocationSidecarHeartbeat.STALE_AFTER_MS - 1, now
            )
        )
    }

    @Test
    fun staleThresholdSurvivesParkedSenderCadence() {
        // Writer touches at most every MIN_TOUCH_INTERVAL_MS, and the parked sender tick
        // (10 s) can add most of another interval before the next touch lands. The stale
        // threshold must comfortably exceed one worst-case touch gap or a healthy parked
        // sidecar would flap into the dumpsys path.
        assertTrue(
            LocationSidecarHeartbeat.STALE_AFTER_MS >=
                2 * LocationSidecarHeartbeat.MIN_TOUCH_INTERVAL_MS
        )
    }
}
