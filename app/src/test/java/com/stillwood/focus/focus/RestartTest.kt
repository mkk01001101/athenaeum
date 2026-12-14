package com.stillwood.focus.focus

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RestartTest {
    private val now = 1_000_000_000L

    @Test fun shuttingDownIsNotLeaving() {
        // left (the shutdown) 2 minutes ago, phone back on for 1 minute
        assertTrue(FocusEngine.restartedSinceLeaving(now - 120_000, now, 60_000))
    }

    @Test fun leavingAfterTheBootStillCounts() {
        // phone on for an hour, left the app 30 seconds ago
        assertFalse(FocusEngine.restartedSinceLeaving(now - 30_000, now, 3_600_000))
        assertFalse(FocusEngine.restartedSinceLeaving(null, now, 60_000))
    }
}
