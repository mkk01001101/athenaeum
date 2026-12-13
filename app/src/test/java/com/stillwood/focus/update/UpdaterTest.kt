package com.stillwood.focus.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun newerVersionsAreFound() {
        assertTrue(Updater.isNewer("v1.3", "1.2"))
        assertTrue(Updater.isNewer("v1.10", "1.9"))
        assertTrue(Updater.isNewer("v2.0", "1.12"))
        assertTrue(Updater.isNewer("v1.2.1", "1.2"))
    }

    @Test fun sameOrOlderIsNotAnUpdate() {
        assertFalse(Updater.isNewer("v1.2", "1.2"))
        assertFalse(Updater.isNewer("v1.2.0", "1.2"))
        assertFalse(Updater.isNewer("v1.1", "1.2"))
        assertFalse(Updater.isNewer("v1.9", "1.10"))
    }
}
