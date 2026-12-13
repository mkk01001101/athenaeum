package com.stillwood.focus.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import com.stillwood.focus.weather.Sky
import com.stillwood.focus.weather.Weather
import com.stillwood.focus.weather.WeatherIssue
import com.stillwood.focus.weather.WeatherNow
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stillwood.focus.data.Session
import com.stillwood.focus.data.stagesFor
import com.stillwood.focus.data.SpeciesCatalog
import com.stillwood.focus.data.Store
import com.stillwood.focus.ui.PlantCanvas
import com.stillwood.focus.ui.StagePlant
import com.stillwood.focus.data.Species
import com.stillwood.focus.ui.drawSprite
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class Period(val label: String) { DAY("Day"), WEEK("Week"), MONTH("Month"), YEAR("Year") }

/** Start (inclusive) and end (exclusive) of the period [offset] steps back from now. */
fun periodRange(p: Period, offset: Int): Pair<Long, Long> {
    val c = Calendar.getInstance().apply {
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val field = when (p) {
        Period.DAY -> Calendar.DAY_OF_YEAR
        Period.WEEK -> { c.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY); Calendar.WEEK_OF_YEAR }
        Period.MONTH -> { c.set(Calendar.DAY_OF_MONTH, 1); Calendar.MONTH }
        Period.YEAR -> { c.set(Calendar.DAY_OF_YEAR, 1); Calendar.YEAR }
    }
    c.add(field, -offset)
    val start = c.timeInMillis
    c.add(field, 1)
    return start to c.timeInMillis
}

fun periodTitle(p: Period, start: Long, end: Long): String {
    val d = Date(start)
    return when (p) {
        Period.DAY -> SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(d)
        Period.WEEK -> SimpleDateFormat("d MMM", Locale.getDefault()).format(d) + " – " +
            SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(end - 1))
        Period.MONTH -> SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(d)
        Period.YEAR -> SimpleDateFormat("yyyy", Locale.getDefault()).format(d)
    }
}

@Composable
fun PeriodPicker(period: Period, offset: Int, onPeriod: (Period) -> Unit, onOffset: (Int) -> Unit) {
    val (start, end) = periodRange(period, offset)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Period.entries.forEachIndexed { i, p ->
            SegmentedButton(
                selected = p == period, onClick = { onPeriod(p); onOffset(0) },
                shape = SegmentedButtonDefaults.itemShape(i, Period.entries.size),
            ) { Text(p.label) }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onOffset(offset + 1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous") }
        Text(periodTitle(period, start, end), Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        IconButton(onClick = { onOffset(offset - 1) }, enabled = offset > 0) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next")
        }
    }
}

@Composable
fun ForestScreen(sleep: Boolean = false) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) { Forest(sleep) }
}

@Composable
fun TimelineScreen() {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) { Timeline() }
}

/** All tags worth filtering by: your current tags plus any older labels still on past sessions. */
fun allTags(sessions: List<Session>, current: List<String>) = (current + sessions.map { it.tag }).distinct()

@Composable
private fun ColumnScope.Forest(sleep: Boolean) {
    val all by Store.sessions.collectAsStateWithLifecycle()
    // the sleep tab shows only sleep sessions; the forest shows everything else
    val real = all.filter { Store.isSleep(it.tag) == sleep }
    var period by remember { mutableStateOf(Period.WEEK) }
    var offset by remember { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    val settings by Store.settings.collectAsStateWithLifecycle()
    val weather by Weather.now.collectAsStateWithLifecycle()
    val issue by Weather.issue.collectAsStateWithLifecycle()
    val tags = allTags(real, settings.tags.filterNot { Store.isSleep(it) })
    // your tag choice is saved, so the forest opens the way you left it (null = every tag)
    val chosen = if (sleep) null else settings.forestTags
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        Store.updateSettings { it.copy(weatherOn = ok) }
    }
    LaunchedEffect(settings.weatherOn) { if (settings.weatherOn) Weather.refresh(ctx) }
    if (!sleep) {
        val n = chosen?.size
        TagPicker(tags, chosen ?: tags.toSet(), if (n == null) "Overview" else if (n == 1) chosen.first() else "$n tags") { sel ->
            Store.updateSettings { it.copy(forestTags = if (sel.size == tags.size) null else sel) }
        }
    }
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(
            selected = settings.weatherOn,
            onClick = {
                if (settings.weatherOn) Store.updateSettings { it.copy(weatherOn = false) }
                else if (Weather.hasPermission(ctx)) Store.updateSettings { it.copy(weatherOn = true) }
                else askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            },
            label = {
                Text(
                    when {
                        !settings.weatherOn -> "Live weather"
                        weather != null -> weather!!.label
                        issue == WeatherIssue.LOCATION_OFF -> "Location is off"
                        issue == WeatherIssue.NETWORK -> "Weather unavailable"
                        else -> "Finding weather…"
                    }
                )
            },
        )
    }
    PeriodPicker(period, offset, { period = it }, { offset = it })
    val (start, end) = periodRange(period, offset)
    val inRange = real.filter { it.start in start until end && (chosen == null || it.tag in chosen) }.sortedBy { it.start }
    val plants = forestPlants(inRange)
    val healthy = plants.count { !it.withered }
    val minutes = inRange.sumOf { it.focusedMin }

    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        Stat("$healthy", "plants grown")
        Stat("${plants.size - healthy}", "withered")
        Stat(fmtMin(minutes), if (sleep) "slept" else "focused")
    }
    val shownWeather = if (settings.weatherOn) weather else null
    // the board fills the width, but never more than the height left below the controls (a sideways tablet)
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.width(minOf(maxWidth, maxHeight * 1.1f))) {
            if (plants.size <= 400) ForestPlot(plants, shownWeather) else ForestGrid(plants)
            if (inRange.isEmpty()) Text("Nothing planted here yet.", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The tag pill (e.g. "Overview ▾"): tap to tick which tags to show. */
@Composable
fun TagPicker(tags: List<String>, selected: Set<String>, label: String, onChosen: (Set<String>) -> Unit) {
    var filtering by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surface)
                .clickable { filtering = true }.padding(horizontal = 22.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("  ▾", fontSize = 16.sp)
        }
    }
    if (filtering) TagFilterDialog(tags, selected, onConfirm = { sel -> onChosen(sel); filtering = false },
        onDismiss = { filtering = false })
}

/** Pick which tags the forest shows. "Deselect all" flips to "Select all" when anything is unticked. */
@Composable
private fun TagFilterDialog(tags: List<String>, initial: Set<String>, onConfirm: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    var sel by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    val all = sel.size == tags.size
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxWidth(0.8f).imePadding().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 14.dp)) {
            Box(Modifier.fillMaxWidth()) {
                Text("Tags", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
                Text(if (all) "Deselect all" else "Select all", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.CenterEnd).clickable { sel = if (all) emptySet() else tags.toSet() })
            }
            // compact search pill
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp).height(38.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    query, { query = it }, Modifier.weight(1f), singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("Search tags", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        inner()
                    },
                )
                Icon(Icons.Default.Search, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(Modifier.heightIn(max = 300.dp).padding(top = 4.dp)) {
                items(tags.filter { it.contains(query.trim(), ignoreCase = true) }) { t ->
                    Row(
                        Modifier.fillMaxWidth().clickable { sel = if (t in sel) sel - t else sel + t }.padding(vertical = 2.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        com.stillwood.focus.ui.TagDot(t, 10)
                        Text(t, Modifier.weight(1f).padding(start = 10.dp), fontSize = 15.sp)
                        Checkbox(t in sel, { sel = if (it) sel + t else sel - t }, Modifier.size(40.dp))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
            }
            Text("${sel.size} tag(s) selected", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onDismiss, Modifier.weight(1f).height(40.dp)) { Text("Cancel", fontSize = 14.sp) }
                Button(onClick = { onConfirm(sel) }, Modifier.weight(1f).height(40.dp), enabled = sel.isNotEmpty()) { Text("Confirm", fontSize = 14.sp) }
            }
        }
    }
}

data class ForestPlant(val key: String, val sp: Species, val stage: Int, val withered: Boolean)

/** A grown session contributes one plant per stage it reached; a withered one leaves a single withered plant. */
fun forestPlants(sessions: List<Session>): List<ForestPlant> = sessions.flatMap { s ->
    val sp = SpeciesCatalog.byId(s.speciesId)
    // every stage the plant grew through, sprout up to the one it reached (a long stopwatch run is saved as one
    // session per 3 hours, so each of those adds its own full set). A withered session leaves one withered plant.
    if (s.success) s.blocks.flatMapIndexed { b, m ->
        (1..stagesFor(m)).map { st -> ForestPlant(if (b == 0) "${s.id}_$st" else "${s.id}_b${b}_$st", sp, st, false) }
    }
    else listOf(ForestPlant("${s.id}_w", sp, s.stages, true))
}

/** Grid size for [n] plants: grows once the lattice is a bit over half full, so there is always room to breathe. */
private fun gridFor(n: Int): Int {
    var c = 4
    while (n > c * c * 0.55f) c++
    return c
}

/**
 * Which cells [n] plants occupy on a [cols]×[cols] lattice: picked in a 2-D low-discrepancy (Halton) order, so any
 * number of plants is spread evenly over the whole patch instead of filling it row by row, and adding a plant keeps
 * the earlier ones where they were.
 */
private fun spreadCells(n: Int, cols: Int): List<Int> {
    fun halton(i: Int, b: Int): Float { var f = 1f; var r = 0f; var k = i; while (k > 0) { f /= b; r += f * (k % b); k /= b }; return r }
    val out = LinkedHashSet<Int>()
    var i = 1
    while (out.size < n && i < 100_000) {
        val c = (halton(i, 2) * cols).toInt().coerceIn(0, cols - 1)
        val r = (halton(i, 3) * cols).toInt().coerceIn(0, cols - 1)
        out += r * cols + c
        i++
    }
    return out.toList()
}

/**
 * An isometric patch of meadow: checkered grass tiles with a soil edge, plants on a square lattice that grows with
 * the count (spread evenly, drawn back-to-front), and the current local weather layered on top.
 */
@Composable
private fun ForestPlot(list: List<ForestPlant>, weather: WeatherNow?) {
    val cols = gridFor(list.size)
    val ctx = LocalContext.current
    val bitmaps = remember(list) { list.associate { it.key to com.stillwood.focus.ui.Sprites.get(ctx, it.sp.id, it.stage) } }
    val sky = weather?.sky
    val night = weather != null && !weather.isDay
    val anim = rememberInfiniteTransition(label = "weather")
    val t by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "t")
    val slow by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(30000, easing = LinearEasing)), label = "slow")

    // Grass colours follow the weather: snowy white, rain-darkened, or dimmed at night
    val (tileA, tileB) = when {
        sky == Sky.SNOW -> Color(0xFFF4F8FC) to Color(0xFFE2ECF5)
        sky == Sky.RAIN || sky == Sky.STORM -> Color(0xFF8CC06C) to Color(0xFF7DB25E)
        else -> Color(0xFFB4DE8E) to Color(0xFFA3D27D)
    }
    Box(Modifier.fillMaxWidth().aspectRatio(1.15f).padding(top = 8.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val top = Offset(w / 2, h * 0.08f)
            val right = Offset(w * 0.98f, h * 0.5f)
            val bottom = Offset(w / 2, h * 0.92f)
            val left = Offset(w * 0.02f, h * 0.5f)
            fun at(u: Float, v: Float) = Offset(
                top.x + (right.x - top.x) * u + (left.x - top.x) * v,
                top.y + (right.y - top.y) * u + (left.y - top.y) * v,
            )
            val depth = h * 0.06f
            // soil sides with a grassy lip
            val side = Path().apply {
                moveTo(left.x, left.y); lineTo(bottom.x, bottom.y); lineTo(right.x, right.y)
                lineTo(right.x, right.y + depth); lineTo(bottom.x, bottom.y + depth); lineTo(left.x, left.y + depth); close()
            }
            drawPath(side, Brush.verticalGradient(listOf(Color(0xFF9C7656), Color(0xFF6E4F38)), left.y, bottom.y + depth))
            val lip = Path().apply {
                moveTo(left.x, left.y); lineTo(bottom.x, bottom.y); lineTo(right.x, right.y)
                lineTo(right.x, right.y + depth * 0.3f); lineTo(bottom.x, bottom.y + depth * 0.3f); lineTo(left.x, left.y + depth * 0.3f); close()
            }
            drawPath(lip, tileB.copy(red = tileB.red * 0.85f, green = tileB.green * 0.9f, blue = tileB.blue * 0.85f))
            // checkered tiles
            for (r in 0 until cols) for (c in 0 until cols) {
                val tile = Path().apply {
                    val a = at(c.toFloat() / cols, r.toFloat() / cols)
                    val b = at((c + 1f) / cols, r.toFloat() / cols)
                    val d = at((c + 1f) / cols, (r + 1f) / cols)
                    val e = at(c.toFloat() / cols, (r + 1f) / cols)
                    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(d.x, d.y); lineTo(e.x, e.y); close()
                }
                drawPath(tile, if ((r + c) % 2 == 0) tileA else tileB)
            }
            // grid lines
            val line = Color.White.copy(alpha = if (sky == Sky.SNOW) 0.6f else 0.28f)
            for (i in 0..cols) {
                val f = i.toFloat() / cols
                drawLine(line, at(f, 0f), at(f, 1f), 1.2f)
                drawLine(line, at(0f, f), at(1f, f), 1.2f)
            }
            // plants spread evenly over the whole lattice, drawn back to front
            val cell = w / cols / 1.15f * 1.6f
            if (list.isNotEmpty()) {
                val cells = spreadCells(list.size, cols)
                list.zip(cells).sortedBy { (_, slot) -> (slot / cols) + (slot % cols) }.forEach { (s, slot) ->
                    val p = at((slot % cols + 0.5f) / cols, (slot / cols + 0.5f) / cols)
                    val bmp = bitmaps[s.key] ?: return@forEach
                    drawSprite(bmp, com.stillwood.focus.ui.Sprites.key(s.sp.id, s.stage), s.withered,
                        topLeft = Offset(p.x - cell / 2, p.y - cell * com.stillwood.focus.ui.GROUND), box = Size(cell, cell))
                }
            }
            drawWeather(weather, night, t, slow, w, h)
        }
    }
}

/** Weather layer: sun glow, drifting clouds, fog, rain, snow, lightning, and a starry tint at night. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWeather(
    weather: WeatherNow?, night: Boolean, t: Float, slow: Float, w: Float, h: Float,
) {
    if (weather == null) return
    val rnd = kotlin.random.Random(7)
    if (night) {
        drawRect(Color(0xFF1B1F4A).copy(alpha = 0.32f))
        if (weather.sky == Sky.CLEAR || weather.sky == Sky.CLOUDY) repeat(26) { i ->
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h * 0.4f
            val tw = 0.4f + 0.6f * kotlin.math.abs(kotlin.math.sin((t + i * 0.13f) * 2 * Math.PI.toFloat()))
            drawCircle(Color.White.copy(alpha = tw * 0.9f), 1.5f + (i % 3), Offset(x, y))
        }
    }
    when (weather.sky) {
        Sky.CLEAR -> if (!night) {
            val sun = Offset(w * 0.86f, h * 0.1f)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF3B0).copy(alpha = 0.85f), Color(0xFFFFE08A).copy(alpha = 0.25f), Color.Transparent), sun, w * 0.45f), w * 0.45f, sun)
            drawCircle(Color(0xFFFFF6CC), w * 0.05f, sun)
        }
        Sky.CLOUDY, Sky.FOG, Sky.RAIN, Sky.STORM, Sky.SNOW -> {
            val dim = when (weather.sky) { Sky.CLOUDY -> 0.08f; Sky.FOG -> 0.05f; Sky.SNOW -> 0.04f; else -> 0.16f }
            drawRect(Color(0xFF465063).copy(alpha = dim))
            // clouds drifting across the top
            val cloud = if (weather.sky == Sky.STORM || weather.sky == Sky.RAIN) Color(0xFF9AA3B2) else Color.White
            repeat(4) { i ->
                val cx = ((slow + i * 0.27f) % 1f) * (w * 1.4f) - w * 0.2f
                val cy = h * (0.06f + (i % 2) * 0.07f)
                val r = w * (0.07f + (i % 3) * 0.015f)
                for ((dx, dy, k) in listOf(Triple(0f, 0f, 1f), Triple(-1.1f, 0.35f, 0.75f), Triple(1.1f, 0.3f, 0.8f), Triple(0.5f, -0.3f, 0.8f))) {
                    drawCircle(cloud.copy(alpha = 0.85f), r * k, Offset(cx + r * dx, cy + r * dy))
                }
            }
        }
    }
    when (weather.sky) {
        Sky.FOG -> repeat(3) { i ->
            val y = h * (0.35f + i * 0.18f)
            val x = ((slow * 2 + i * 0.3f) % 1f) * w
            drawOval(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), Color.Transparent), Offset(x, y), w * 0.6f),
                Offset(x - w * 0.6f, y - h * 0.08f), Size(w * 1.2f, h * 0.16f))
            drawOval(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.45f), Color.Transparent), Offset(x - w, y), w * 0.6f),
                Offset(x - w * 1.6f, y - h * 0.08f), Size(w * 1.2f, h * 0.16f))
        }
        Sky.RAIN, Sky.STORM -> {
            repeat(70) {
                val x0 = rnd.nextFloat() * w
                val speed = 0.8f + rnd.nextFloat() * 0.6f
                val y = ((t * 3f * speed + rnd.nextFloat()) % 1f) * h
                drawLine(Color(0xFFDDE8FF).copy(alpha = 0.7f), Offset(x0 - y * 0.08f, y), Offset(x0 - y * 0.08f - w * 0.01f, y + h * 0.04f), 2f)
            }
            if (weather.sky == Sky.STORM && (t * 4f) % 1f < 0.05f && (t * 1000).toInt() % 3 == 0) {
                drawRect(Color.White.copy(alpha = 0.45f))
            }
        }
        Sky.SNOW -> repeat(55) {
            val x0 = rnd.nextFloat() * w
            val speed = 0.4f + rnd.nextFloat() * 0.5f
            val y = ((t * speed + rnd.nextFloat()) % 1f) * h
            val sway = kotlin.math.sin((y / h + rnd.nextFloat()) * 6.28f) * w * 0.02f
            drawCircle(Color.White.copy(alpha = 0.95f), 2.5f + rnd.nextFloat() * 3.5f, Offset(x0 + sway, y))
        }
        else -> Unit
    }
}

private inline fun androidx.compose.ui.graphics.drawscope.DrawScope.translateTo(
    at: Offset, sz: Size, crossinline block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit,
) {
    val sx = sz.width / size.width
    val sy = sz.height / size.height
    withTransform({ translate(at.x, at.y); scale(sx, sy, Offset.Zero) }) { block() }
}

@Composable
private fun ForestGrid(list: List<ForestPlant>) {
    LazyVerticalGrid(GridCells.Adaptive(56.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        items(list, key = { it.key }) { p ->
            StagePlant(p.sp, p.stage, p.withered, Modifier.aspectRatio(1f))
        }
    }
}

@Composable
fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


@Composable
private fun Timeline() {
    val sessions by Store.sessions.collectAsStateWithLifecycle()
    val dayFmt = remember { SimpleDateFormat("EEE / MMM d", Locale.getDefault()) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val byDay = sessions.sortedByDescending { it.start }.groupBy { dayFmt.format(Date(it.start)) }
    if (byDay.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Your sessions will show up here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val line = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        byDay.forEach { (day, list) ->
            item(key = "d-$day") {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Text(day, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(50)).padding(horizontal = 22.dp, vertical = 6.dp))
                }
            }
            // keys include the position too, so two sessions with the same start time can't clash
            list.forEachIndexed { i, s ->
                val sp = SpeciesCatalog.byId(s.speciesId)
                item(key = "e-${s.id}-$day-$i") {
                    TimelineEvent(
                        time = timeFmt.format(Date(s.end)), line = line,
                        node = if (s.success) "🌳" else "🍂", nodeBg = if (s.success) Color(0xFFE9F6C8) else Color(0xFFEBDDD0),
                        text = if (s.success) "Successfully planted a ${fmtMin(s.focusedMin)} ${sp.name}."
                        else "Your ${sp.name} withered after ${fmtMin(s.focusedMin)}.",
                    ) { SessionCard(s, timeFmt) }
                }
                item(key = "s-${s.id}-$day-$i") {
                    TimelineEvent(time = timeFmt.format(Date(s.start)), line = line, node = "⏳",
                        nodeBg = MaterialTheme.colorScheme.surface, text = "${sp.name} planted.", content = null)
                }
            }
        }
    }
}

/** One stop on the timeline: a node on the vertical line, the time, a sentence, and an optional card. */
@Composable
private fun TimelineEvent(time: String, line: Color, node: String, nodeBg: Color, text: String, content: (@Composable () -> Unit)?) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(Modifier.width(48.dp).fillMaxHeight()) {
            Canvas(Modifier.fillMaxSize()) {
                drawLine(line, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 4.dp.toPx())
            }
            Box(
                Modifier.padding(top = 4.dp).size(40.dp).align(Alignment.TopCenter).background(nodeBg, CircleShape)
                    .border(3.dp, line.copy(alpha = 0.8f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text(node, fontSize = 18.sp) }
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, bottom = 18.dp)) {
            Text(time, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
            Text(text, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 2.dp))
            if (content != null) Box(Modifier.padding(top = 10.dp)) { content() }
        }
    }
}

@Composable
private fun SessionCard(s: Session, timeFmt: SimpleDateFormat) {
    val sp = SpeciesCatalog.byId(s.speciesId)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${timeFmt.format(Date(s.start))} – ${timeFmt.format(Date(s.end))}", fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text("⏳ ${s.focusedMin}", fontSize = 15.sp)
        }
        Box(Modifier.fillMaxWidth().padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(150.dp).background(Color(0xFFF1ECCF), CircleShape), contentAlignment = Alignment.Center) {
                Row(horizontalArrangement = Arrangement.spacedBy((-26).dp), verticalAlignment = Alignment.Bottom) {
                    StagePlant(sp, s.stages, !s.success, Modifier.size(120.dp))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            com.stillwood.focus.ui.TagDot(s.tag)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(s.tag, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (s.title.isNotBlank()) Text(s.title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (s.coins > 0) {
                com.stillwood.focus.ui.CoinIcon(14.dp)
                Text(" +${s.coins}", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
