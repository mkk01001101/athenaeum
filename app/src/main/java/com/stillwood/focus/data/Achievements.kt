package com.stillwood.focus.data

import java.util.Calendar

/** One badge: [progress] out of [goal], worth [reward] coins the first time it's reached. */
data class Achievement(
    val id: String, val title: String, val desc: String, val emoji: String, val color: Long,
    val progress: Int, val goal: Int, val reward: Int, val unit: (Int) -> String = { "$it" },
) {
    val done get() = progress >= goal
}

object Achievements {
    private fun hoursLabel(h: Int) = if (h >= 24 && h % 24 == 0) "${h / 24}d" else "${h}h"

    /**
     * Every achievement with your current progress. Rewards grow with how much they ask of you: a first plant is a
     * small thank-you, a month of total focus or a 30-day streak pays out big.
     */
    fun all(everything: List<Session>, owned: Set<Int>): List<Achievement> {
        // sleep is tracked on its own and never counts toward achievements
        val sessions = everything.filterNot { Store.isSleep(it.tag) }
        val hours = (sessions.filter { it.success }.sumOf { it.plannedMin } / 60.0).toInt()
        val best = bestStreak(sessions)
        // plants grown counts every stage in your forest, the same way the forest does
        val grown = sessions.filter { it.success }.sumOf { s -> s.blocks.sumOf { stagesFor(it) } }
        val longest = sessions.filter { it.success }.maxOfOrNull { it.plannedMin } ?: 0
        val seasonalAll = SpeciesCatalog.all.count { it.seasonal }
        val seasonal = owned.count { SpeciesCatalog.byId(it).seasonal }
        val legendary = owned.count { SpeciesCatalog.byId(it).legendary }
        val stopwatchMin = sessions.filter { it.success && it.stopwatch }.maxOfOrNull { it.plannedMin } ?: 0
        val buyable = SpeciesCatalog.all.count { !it.legendary }
        // long-term counts: days with any healthy plant (no streak needed), sessions finished, full 3-hour plants
        val daysActive = sessions.filter { it.success }.map { dayOf(it.start) }.toSet().size
        val finished = sessions.count { it.success }
        val ancients = sessions.filter { it.success }.sumOf { s -> s.blocks.count { it >= MAX_MINUTES } }
        val gold = 0xFFE8B84A; val green = 0xFF4FA36A; val violet = 0xFF8C6BC8; val blue = 0xFF5B8DD9; val pink = 0xFFE48AB0
        return listOf(
            Achievement("first", "First Sprout", "Grow your first plant", "🌱", green, grown.coerceAtMost(1), 1, 25),
            Achievement("h4", "Novice Planter", "Total focused time reaches 4 hours", "👒", pink, hours, 4, 50, ::hoursLabel),
            Achievement("h72", "Apprentice Planter", "Total focused time reaches 3 days", "🪏", green, hours, 72, 400, ::hoursLabel),
            Achievement("h168", "Adept Planter", "Total focused time reaches 7 days", "🪴", green, hours, 168, 800, ::hoursLabel),
            Achievement("h360", "Expert Planter", "Total focused time reaches 15 days", "💧", blue, hours, 360, 1500, ::hoursLabel),
            Achievement("h720", "Green Thumb", "Total focused time reaches 30 days", "🌳", green, hours, 720, 3000, ::hoursLabel),
            Achievement("h1000", "Thousand Hours", "Total focused time reaches 1,000 hours", "🌲", green, hours, 1000, 5000, ::hoursLabel),
            Achievement("h2500", "Deep Roots", "Total focused time reaches 2,500 hours", "🫚", green, hours, 2500, 10000, ::hoursLabel),
            Achievement("h5000", "Old Growth", "Total focused time reaches 5,000 hours", "🌳", gold, hours, 5000, 20000, ::hoursLabel),
            Achievement("h10000", "Master Gardener", "Total focused time reaches 10,000 hours", "🏆", gold, hours, 10000, 50000, ::hoursLabel),
            Achievement("s3", "3 Days in a Row", "Grow healthy plants 3 days in a row", "📅", gold, best, 3, 75),
            Achievement("s7", "7 Days in a Row", "Grow healthy plants 7 days in a row", "🗓️", gold, best, 7, 250),
            Achievement("s30", "30 Days in a Row", "Grow healthy plants 30 days in a row", "🏅", gold, best, 30, 1500),
            Achievement("s100", "100 Days in a Row", "Grow healthy plants 100 days in a row", "💯", gold, best, 100, 4000),
            Achievement("s365", "A Whole Year", "Grow healthy plants every day for a year", "🎆", gold, best, 365, 15000),
            Achievement("d100", "Regular", "Grow healthy plants on 100 different days (no streak needed)", "📆", blue, daysActive, 100, 1500),
            Achievement("d365", "Seasoned", "Grow healthy plants on 365 different days", "🍂", blue, daysActive, 365, 6000),
            Achievement("n500", "Steady Hands", "Finish 500 sessions", "✋", violet, finished, 500, 2000),
            Achievement("n1000", "Unshakeable", "Finish 1,000 sessions", "🪨", violet, finished, 1000, 5000),
            Achievement("marathon", "Marathon", "Finish a full 3-hour session", "⏳", violet, longest, MAX_MINUTES, 200) { "${it}m" },
            Achievement("anc25", "Ancient Grove", "Grow 25 ancient plants (3 hours each)", "🗿", violet, ancients, 25, 1500),
            Achievement("anc100", "Ancient Forest", "Grow 100 ancient plants", "🏯", violet, ancients, 100, 5000),
            Achievement("open", "Open-Ended", "Stopwatch for at least an hour", "⏱️", violet, stopwatchMin, 60, 50) { "${it}m" },
            Achievement("grove", "Grove", "Grow 50 plants", "🌲", green, grown, 50, 150),
            Achievement("forester", "Forester", "Grow 250 plants", "🏞️", green, grown, 250, 600),
            Achievement("woodland", "Woodland", "Grow 1,000 plants", "🌄", green, grown, 1000, 2500),
            Achievement("wildwood", "Wildwood", "Grow 5,000 plants", "🗺️", green, grown, 5000, 8000),
            Achievement("botanist", "Botanist", "Collect 10 species", "🔍", blue, owned.size, 10, 150),
            Achievement("collector", "Collector", "Collect 30 species", "📚", blue, owned.size, 30, 500),
            Achievement("arboretum", "Arboretum", "Collect every plant you can buy", "🏛️", blue, owned.size, buyable, 5000),
            Achievement("season1", "In Season", "Collect a seasonal plant", "🌸", pink, seasonal, 1, 75),
            Achievement("seasonAll", "All Year Round", "Collect every seasonal plant", "🗓️", pink, seasonal, seasonalAll, 500),
            Achievement("legend", "Living Legend", "Earn a legendary tree", "👑", gold, legendary, 1, 500),
        )
    }

    private fun dayOf(t: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = t }
        return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    }

    /** Longest run of consecutive days with at least one healthy plant. */
    fun bestStreak(sessions: List<Session>): Int {
        val days = sessions.filter { it.success }.map {
            val c = Calendar.getInstance().apply { timeInMillis = it.start }
            Calendar.getInstance().apply { clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
        }.toSortedSet()
        var best = 0
        var run = 0
        var prev = Long.MIN_VALUE
        for (d in days) {
            // tolerate DST shifts: consecutive days are 23–25 h apart
            run = if (prev != Long.MIN_VALUE && d - prev in 82_800_000L..90_000_000L) run + 1 else 1
            best = maxOf(best, run)
            prev = d
        }
        return best
    }
}
