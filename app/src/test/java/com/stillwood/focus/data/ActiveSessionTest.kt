package com.stillwood.focus.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ActiveSessionTest {
    private val min = 60_000L

    @Test fun aPauseInProgressIsNotFocusTime() {
        // studied 60 min, paused, stopped 2.5 hours later
        val a = ActiveSession(0, Long.MAX_VALUE, 180, 1, "Study", stopwatch = true, pausedAt = 60 * min)
        assertEquals(60 * min, a.elapsedMs(210 * min))
    }

    @Test fun earlierPausesAreLeftOut() {
        val a = ActiveSession(0, Long.MAX_VALUE, 180, 1, "Study", stopwatch = true, pausedMs = 30 * min)
        assertEquals(60 * min, a.elapsedMs(90 * min))
    }
}
