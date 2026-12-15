package com.stillwood.focus.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stillwood.focus.data.Session
import com.stillwood.focus.data.Store
import java.util.Calendar

private val TAG_COLORS = listOf(
    Color(0xFF2F7A4A), Color(0xFFE0A03A), Color(0xFF3BA7A0), Color(0xFF8C6BC8),
    Color(0xFFF08A7E), Color(0xFF8A5A3B), Color(0xFF5B8DD9), Color(0xFFD9482B),
)

@Composable
fun StatsScreen(sleep: Boolean = false) {
    val everything by Store.sessions.collectAsStateWithLifecycle()
    val settings by Store.settings.collectAsStateWithLifecycle()
    // Stats lists every tag, Sleep included, but starts with everything except sleep ticked
    val tags = allTags(everything, settings.tags)
    val default = tags.filterNot { Store.isSleep(it) }.toSet()
    var chosen by remember { mutableStateOf<Set<String>?>(null) } // null = the default (all but sleep)
    val selected = chosen ?: default
    val sessions = if (sleep) everything.filter { Store.isSleep(it.tag) } else everything.filter { it.tag in selected }
    var period by remember { mutableStateOf(Period.WEEK) }
    var offset by remember { mutableIntStateOf(0) }
    val (start, end) = periodRange(period, offset)
    val list = sessions.filter { it.start in start until end }
    // a day counts the part of each session inside it, matching its hour bars
    val focused = if (period == Period.DAY) sessions.sumOf { minutesIn(it, start, end) } else list.sumOf { it.focusedMin }
    val rate = if (list.isEmpty()) 0 else list.count { it.success } * 100 / list.size
    // sleep: total per night, only counting days you actually slept (by the day you started)
    val nights = list.filter { it.focusedMin > 0 }.groupBy { dayKey(it.start) }.values.map { n -> n.sumOf { it.focusedMin } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (!sleep) TagPicker(tags, selected, when {
            chosen == null -> "Overview"
            selected.size == tags.size -> "All tags"
            selected.size == 1 -> selected.first()
            else -> "${selected.size} tags"
        }) { sel -> chosen = if (sel == default) null else sel }
        Spacer(Modifier.height(12.dp))
        PeriodPicker(period, offset, { period = it }, { offset = it })

        Card {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat(fmtMin(focused), if (sleep) "slept" else "focused")
                if (sleep) {
                    Stat("${nights.size}", if (nights.size == 1) "night" else "nights")
                    Stat(fmtMin(if (nights.isEmpty()) 0 else nights.sum() / nights.size), "average")
                } else {
                    Stat("${list.size}", "sessions")
                    Stat("$rate%", "success")
                }
                Stat("${streak(sessions)}d", "streak")
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(if (sleep) "Sleep time" else "Focus time", fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        val buckets = buckets(period, start, list, sessions)
        // tap a bar to see that day's sessions; tap it again to close
        var picked by remember(period, offset, selected) { mutableStateOf<Int?>(null) }
        BarChart(buckets, picked) { i -> picked = if (picked == i) null else i }
        picked?.let { i -> DayBreakdown(period, buckets[i], if (period == Period.DAY) sessions else list, sleep) }

        if (sleep) {
            Spacer(Modifier.height(20.dp))
            Card {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Stat(fmtMin(nights.maxOrNull() ?: 0), "longest night")
                    Stat(fmtMin(nights.minOrNull() ?: 0), "shortest night")
                }
            }
        }
        if (!sleep) {
        Spacer(Modifier.height(20.dp))
        Text("By tag", fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        val byTag = list.filter { it.focusedMin > 0 }.groupBy { it.tag }
            .mapValues { (_, v) -> v.sumOf { it.focusedMin } }.toList().sortedByDescending { it.second }
        if (byTag.isEmpty()) Text("No focus time in this period.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        val max = byTag.maxOfOrNull { it.second } ?: 1
        byTag.forEach { (tag, min) ->
            val color = Color(Store.tagColor(tag))
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tag, Modifier.width(84.dp), fontSize = 14.sp)
                Box(Modifier.weight(1f).height(18.dp)) {
                    Box(
                        Modifier.fillMaxHeight().fillMaxWidth(min.toFloat() / max)
                            .background(color, RoundedCornerShape(9.dp))
                    )
                }
                Text(fmtMin(min), Modifier.width(72.dp).padding(start = 8.dp), fontSize = 13.sp)
            }
        }
        }

        Spacer(Modifier.height(20.dp))
        Card {
            Column(Modifier.padding(16.dp)) {
                Text("All time", fontWeight = FontWeight.SemiBold)
                if (!sleep && chosen == null) nextMilestone()?.let { m ->
                    val h = Store.totalFocusHours()
                    Spacer(Modifier.height(8.dp))
                    Text("Next prize: ${m.title} at ${m.hours}h (+${m.coins} coins)", fontSize = 13.sp)
                    LinearProgressIndicator(progress = { (h / m.hours).toFloat() }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Stat("%.1fh".format(sessions.filter { it.success }.sumOf { it.focusedMin } / 60.0), if (sleep) "slept" else "grown")
                    Stat("${sessions.count { it.success }}", "plants")
                    Stat("${sessions.count { !it.success }}", "withered")
                }
            }
        }
    }
}

/** One bar: its axis [label], total minutes, and the time span [from] until [to] it covers. */
private data class Bucket(val label: String, val min: Int, val from: Long, val to: Long)

/**
 * Minutes of [s] that fall between [from] and [to]. A session is spread evenly over the time it ran, so a 7-hour sleep
 * fills each hour it covers instead of piling into the hour it began (time spent paused is spread out with it).
 */
internal fun minutesIn(s: Session, from: Long, to: Long): Int {
    val span = s.end - s.start
    if (span <= 0) return if (s.start in from until to) s.focusedMin else 0
    val overlap = minOf(s.end, to) - maxOf(s.start, from)
    if (overlap <= 0) return 0
    return Math.round(s.focusedMin * overlap.toDouble() / span).toInt()
}

/** Days are drawn hour by hour from every session that overlaps them ([all]); longer periods by the day a session began. */
private fun buckets(p: Period, start: Long, list: List<Session>, all: List<Session>): List<Bucket> {
    val c = Calendar.getInstance().apply { timeInMillis = start }
    val (n, field, label) = when (p) {
        Period.DAY -> Triple(24, Calendar.HOUR_OF_DAY) { i: Int -> if (i % 6 == 0) "$i" else "" }
        Period.WEEK -> Triple(7, Calendar.DAY_OF_YEAR) { i: Int -> listOf("M", "T", "W", "T", "F", "S", "S")[i] }
        Period.MONTH -> Triple(c.getActualMaximum(Calendar.DAY_OF_MONTH), Calendar.DAY_OF_YEAR) { i: Int ->
            if (i == 0 || (i + 1) % 5 == 0) "${i + 1}" else ""
        }
        Period.YEAR -> Triple(12, Calendar.MONTH) { i: Int -> "JFMAMJJASOND"[i].toString() }
    }
    val edges = (0..n).map { i ->
        Calendar.getInstance().apply { timeInMillis = start; add(field, i) }.timeInMillis
    }
    return (0 until n).map { i ->
        val min = if (p == Period.DAY) all.sumOf { minutesIn(it, edges[i], edges[i + 1]) }
        else list.filter { it.start >= edges[i] && it.start < edges[i + 1] }.sumOf { it.focusedMin }
        Bucket(label(i), min, edges[i], edges[i + 1])
    }
}

@Composable
private fun BarChart(data: List<Bucket>, picked: Int?, onPick: (Int) -> Unit) {
    // a day's bars are hours: a full bar is a full hour
    val max = if (data.size == 24) 60 else (data.maxOfOrNull { it.min } ?: 0).coerceAtLeast(30)
    val barColor = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column {
        Canvas(Modifier.fillMaxWidth().height(140.dp).pointerInput(data.size) {
            detectTapGestures { pos -> onPick((pos.x / (size.width.toFloat() / data.size)).toInt().coerceIn(0, data.size - 1)) }
        }) {
            val slot = size.width / data.size
            val bw = (slot * 0.65f).coerceAtMost(28.dp.toPx())
            data.forEachIndexed { i, b ->
                val x = i * slot + (slot - bw) / 2
                val on = picked == null || picked == i
                drawRoundRect(if (picked == i) barColor.copy(alpha = 0.18f) else track, Offset(x, 0f), Size(bw, size.height), CornerRadius(bw / 2))
                val bh = size.height * b.min / max
                if (b.min > 0) drawRoundRect(if (on) barColor else barColor.copy(alpha = 0.4f),
                    Offset(x, size.height - bh), Size(bw, bh), CornerRadius(bw / 2))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            data.forEachIndexed { i, b ->
                Text(b.label, Modifier.weight(1f), fontSize = 10.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = if (picked == i) barColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (picked == i) FontWeight.Bold else null)
            }
        }
        Text(if (picked == null) "Peak: ${fmtMin(data.maxOfOrNull { it.min } ?: 0)} · tap a bar for details"
            else "Peak: ${fmtMin(data.maxOfOrNull { it.min } ?: 0)}", fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The sessions behind one bar, earliest first. */
@Composable
private fun DayBreakdown(period: Period, b: Bucket, list: List<Session>, sleep: Boolean) {
    // an hour lists every session running in it; a day, week or month bar the ones that began in it
    val inBar = (if (period == Period.DAY) list.filter { it.start < b.to && it.end > b.from }
        else list.filter { it.start >= b.from && it.start < b.to }).sortedBy { it.start }
    val time = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault())
    val title = when (period) {
        Period.DAY -> java.text.SimpleDateFormat("h a", java.util.Locale.getDefault()).let { "${it.format(java.util.Date(b.from))} – ${it.format(java.util.Date(b.to))}" }
        Period.YEAR -> java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(b.from))
        else -> java.text.SimpleDateFormat("EEEE, MMM d", java.util.Locale.getDefault()).format(java.util.Date(b.from))
    }
    Spacer(Modifier.height(12.dp))
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text(fmtMin(b.min), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            if (inBar.isEmpty()) Text(if (sleep) "No sleep logged." else "No sessions.", Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            inBar.forEachIndexed { i, s ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.stillwood.focus.ui.StagePlant(com.stillwood.focus.data.SpeciesCatalog.byId(s.speciesId), s.stages, !s.success,
                        Modifier.size(44.dp), ground = false)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            com.stillwood.focus.ui.TagDot(s.tag, 9)
                            Text(s.title.ifBlank { s.tag }, Modifier.padding(start = 6.dp), fontWeight = FontWeight.Medium, fontSize = 15.sp,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        Text("${time.format(java.util.Date(s.start))} – ${time.format(java.util.Date(s.end))}" +
                            (if (s.title.isNotBlank()) " · ${s.tag}" else "") + (if (!s.success) " · withered" else ""),
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(fmtMin(s.focusedMin), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }
    }
}

/** Consecutive days (ending today or yesterday) with at least one healthy plant. */
private fun streak(sessions: List<Session>): Int {
    val days = sessions.filter { it.success }.map { dayKey(it.start) }.toSet()
    val c = Calendar.getInstance()
    if (dayKey(c.timeInMillis) !in days) c.add(Calendar.DAY_OF_YEAR, -1)
    var n = 0
    while (dayKey(c.timeInMillis) in days) { n++; c.add(Calendar.DAY_OF_YEAR, -1) }
    return n
}

private fun dayKey(t: Long): Int {
    val c = Calendar.getInstance().apply { timeInMillis = t }
    return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
}
