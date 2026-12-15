package com.stillwood.focus.ui.screens

import com.stillwood.focus.data.Session
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsHoursTest {
    private val h = 3_600_000L
    private fun sleep(from: Long, to: Long, min: Int) = Session(from, from, to, min, 1, "Sleep", true, 0, true, "")

    @Test fun aLongSleepFillsEveryHourItCovers() {
        // 9:45 to 17:00, 435 minutes
        val s = sleep(9 * h + 45 * 60_000, 17 * h, 435)
        assertEquals(15, minutesIn(s, 9 * h, 10 * h))
        assertEquals(60, minutesIn(s, 12 * h, 13 * h))
        assertEquals(0, minutesIn(s, 17 * h, 18 * h))
        assertEquals(435, (0 until 24).sumOf { minutesIn(s, it * h, (it + 1) * h) })
    }

    @Test fun pausesAreSpreadOut() {
        // 2 hours on the clock, 60 minutes counted
        val s = sleep(0, 2 * h, 60)
        assertEquals(30, minutesIn(s, 0, h))
    }
}
