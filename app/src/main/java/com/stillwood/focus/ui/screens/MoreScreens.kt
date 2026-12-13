package com.stillwood.focus.ui.screens

import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stillwood.focus.data.GuardWindow
import com.stillwood.focus.data.Store
import com.stillwood.focus.focus.AppWatcher
import com.stillwood.focus.guard.GuardService
import com.stillwood.focus.sound.Ambient
import com.stillwood.focus.ui.SubHeader
import com.stillwood.focus.ui.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------- hub

@Composable
fun SettingsScreen(onOpen: (Screen) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { HubCard("🛡️  Focus rules", "Strict mode, grace period, allow list", "") { onOpen(Screen.RULES) } }
        item { HubCard("⏰  Time Guard", "Block tempting apps during scheduled windows", "") { onOpen(Screen.GUARD) } }
        item { HubCard("🏷️  Tags", "Study, Work, Reading… make your own", "") { onOpen(Screen.TAGS) } }
        item { HubCard("🔄  Sync devices", "Keep your phone and tablet in step over Wi-Fi", "") { onOpen(Screen.SYNC) } }
        item { com.stillwood.focus.ui.UpdatesCard() }
    }
}

@Composable
fun SoundsScreen() {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Ambient sound plays while you focus or breathe. Pick one to start it, tap again to stop.",
                    fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val vol by Ambient.volume.collectAsStateWithLifecycle()
                SoundRow()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Volume", fontSize = 13.sp)
                    Slider(vol, { Ambient.setVolume(it) }, Modifier.padding(start = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun HubCard(title: String, body: String, hint: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            if (hint.isNotEmpty()) Text(hint, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
        }
    }
}

// ---------------------------------------------------------------- breathing

private enum class Pattern(val label: String, val phases: List<Pair<String, Int>>) {
    BOX("Box 4-4-4-4", listOf("Breathe in" to 4, "Hold" to 4, "Breathe out" to 4, "Hold" to 4)),
    RELAX("4-7-8 Relax", listOf("Breathe in" to 4, "Hold" to 7, "Breathe out" to 8)),
    CALM("Coherent 5-5", listOf("Breathe in" to 5, "Breathe out" to 5)),
}

@Composable
fun MindfulScreen(onBack: () -> Unit) {
    var pattern by remember { mutableStateOf(Pattern.BOX) }
    var running by remember { mutableStateOf(false) }
    var phase by remember { mutableIntStateOf(0) }
    var secLeft by remember { mutableIntStateOf(0) }
    var cycles by remember { mutableIntStateOf(0) }
    val scale = remember { Animatable(0.45f) }

    LaunchedEffect(running, pattern) {
        if (!running) { scale.animateTo(0.45f, tween(800)); return@LaunchedEffect }
        phase = 0
        while (true) {
            val (name, secs) = pattern.phases[phase]
            secLeft = secs
            val target = when (name) { "Breathe in" -> 1f; "Breathe out" -> 0.45f; else -> scale.value }
            val anim = launchAnim(scale, target, secs)
            repeat(secs) { delay(1000); secLeft-- }
            anim.join()
            phase = (phase + 1) % pattern.phases.size
            if (phase == 0) cycles++
        }
    }

    // Slow-drifting motes
    val inf = rememberInfiniteTransition(label = "motes")
    val drift by inf.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "d")
    val primary = MaterialTheme.colorScheme.primary
    val soft = MaterialTheme.colorScheme.primaryContainer

    Column(Modifier.fillMaxSize()) {
        SubHeader("Breathe", onBack)
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                for (i in 0 until 18) {
                    val a = drift + i * 0.9f
                    val r = size.minDimension * (0.25f + 0.22f * ((i * 37) % 10) / 10f)
                    drawCircle(soft.copy(alpha = 0.5f), 4.dp.toPx() + (i % 3) * 2.dp.toPx(),
                        Offset(center.x + cos(a + i) * r, center.y + sin(a * 0.7f + i) * r))
                }
                val rad = size.minDimension * 0.36f * scale.value
                drawCircle(soft, rad * 1.18f)
                drawCircle(primary.copy(alpha = 0.85f), rad)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (running) pattern.phases[phase].first else "Ready", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                if (running) Text("$secLeft", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Light)
            }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Cycles completed: $cycles", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pattern.entries.forEach { p ->
                    FilterChip(selected = pattern == p, onClick = { pattern = p; running = false }, label = { Text(p.label, fontSize = 12.sp) })
                }
            }
            SoundRow()
            Spacer(Modifier.height(12.dp))
            Button(onClick = { running = !running }, Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (running) "Pause" else "Begin")
            }
        }
    }
}

private fun kotlinx.coroutines.CoroutineScope.launchAnim(a: Animatable<Float, AnimationVector1D>, target: Float, secs: Int) =
    launch { a.animateTo(target, tween(secs * 1000, easing = FastOutSlowInEasing)) }

// ---------------------------------------------------------------- permissions & app picking

/** Re-reads permission state whenever the screen resumes (the user returns from system settings). */
@Composable
private fun rememberPerms(): Pair<Boolean, Boolean> {
    val ctx = LocalContext.current
    var usage by remember { mutableStateOf(AppWatcher.hasUsageAccess(ctx)) }
    var overlay by remember { mutableStateOf(AppWatcher.hasOverlay(ctx)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                usage = AppWatcher.hasUsageAccess(ctx); overlay = AppWatcher.hasOverlay(ctx)
                GuardService.sync(ctx)
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return usage to overlay
}

@Composable
private fun PermissionRow(title: String, granted: Boolean, why: String, intent: () -> Intent) {
    val ctx = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(why, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (granted) Text("On", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            else Button(onClick = { runCatching { ctx.startActivity(intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) { Text("Grant") }
        }
    }
}

private data class AppInfo(val label: String, val pkg: String, val icon: ImageBitmap?)

private suspend fun loadApps(ctx: Context): List<AppInfo> = withContext(Dispatchers.IO) {
    val pm = ctx.packageManager
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    pm.queryIntentActivities(i, 0)
        .map { it.activityInfo.applicationInfo }
        .distinctBy { it.packageName }
        .filter { it.packageName != ctx.packageName }
        .map { ai ->
            AppInfo(
                pm.getApplicationLabel(ai).toString(), ai.packageName,
                runCatching { pm.getApplicationIcon(ai).toBitmap(72, 72).asImageBitmap() }.getOrNull(),
            )
        }
        .sortedBy { it.label.lowercase() }
}

private fun LazyListScope.appChecklist(apps: List<AppInfo>?, selected: Set<String>, onToggle: (String, Boolean) -> Unit) {
    if (apps == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
    else items(apps, key = { it.pkg }) { a ->
        Row(
            Modifier.fillMaxWidth().clickable { onToggle(a.pkg, a.pkg !in selected) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (a.icon != null) Image(a.icon, null, Modifier.size(36.dp)) else Spacer(Modifier.size(36.dp))
            Text(a.label, Modifier.weight(1f).padding(start = 12.dp))
            Checkbox(a.pkg in selected, { onToggle(a.pkg, it) })
        }
    }
}

// ---------------------------------------------------------------- focus rules

@Composable
fun RulesScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s by Store.settings.collectAsStateWithLifecycle()
    val (usage, _) = rememberPerms()
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    LaunchedEffect(Unit) { apps = loadApps(ctx) }

    Column(Modifier.fillMaxSize()) {
        SubHeader("Focus rules", onBack)
        LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                val withers = com.stillwood.focus.focus.FocusEngine.withersOnLeave(ctx)
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Plant withers if I leave the app", fontWeight = FontWeight.SemiBold)
                            Text("Just for this device. On by default on phones, off on tablets, so a tablet can sit beside you " +
                                "showing the timer while you use other apps. A session shared with your other device still " +
                                "withers if you leave it there and that device has this on.",
                                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(withers, { v -> Store.updateSettings { it.copy(witherOnLeave = v) } })
                    }
                }
            }
            if (com.stillwood.focus.focus.FocusEngine.withersOnLeave(ctx)) item {
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Strict mode", fontWeight = FontWeight.SemiBold)
                            Text("No grace period — leaving the app withers your plant within 2 seconds.",
                                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(s.strictMode, { v -> Store.updateSettings { it.copy(strictMode = v) } })
                    }
                }
            }
            if (!s.strictMode && com.stillwood.focus.focus.FocusEngine.withersOnLeave(ctx)) item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Grace period: ${s.graceSeconds}s", fontWeight = FontWeight.SemiBold)
                        Text("How long you can step out (to answer a notification, say) before your plant withers.",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Slider(s.graceSeconds.toFloat(), { v -> Store.updateSettings { it.copy(graceSeconds = v.toInt()) } },
                            valueRange = 5f..60f, steps = 10)
                    }
                }
            }
            item {
                PermissionRow("Usage access", usage,
                    "Lets Athenaeum see which app you switched to, so allow-listed apps don't kill your plant.") { AppWatcher.usageAccessIntent() }
            }
            item {
                Text("Allow list", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                Text("Time keeps growing while you use these apps (e.g. a dictionary, calculator, or your course app). Turning the screen off is always fine.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!usage) Text("Grant usage access above for the allow list to work.", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            }
            appChecklist(apps, s.allowList) { pkg, on ->
                Store.updateSettings { it.copy(allowList = if (on) it.allowList + pkg else it.allowList - pkg) }
            }
        }
    }
}

// ---------------------------------------------------------------- time guard

private val DAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")

private fun hhmm(m: Int) = "%02d:%02d".format(m / 60, m % 60)

@Composable
fun GuardScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s by Store.settings.collectAsStateWithLifecycle()
    val (usage, overlay) = rememberPerms()
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    LaunchedEffect(Unit) { apps = loadApps(ctx) }
    LaunchedEffect(s.guardWindows, s.blockList) { GuardService.sync(ctx) }

    fun pickWindow() {
        TimePickerDialog(ctx, { _, h1, m1 ->
            TimePickerDialog(ctx, { _, h2, m2 ->
                val w = GuardWindow(System.currentTimeMillis(), h1 * 60 + m1, h2 * 60 + m2, 0b0011111)
                Store.updateSettings { it.copy(guardWindows = it.guardWindows + w) }
            }, (h1 + 2) % 24, m1, true).apply { setTitle("Window ends at") }.show()
        }, 9, 0, true).apply { setTitle("Window starts at") }.show()
    }

    fun updateWindow(w: GuardWindow) = Store.updateSettings { st ->
        st.copy(guardWindows = st.guardWindows.map { if (it.id == w.id) w else it })
    }

    Column(Modifier.fillMaxSize()) {
        SubHeader("Time Guard", onBack)
        LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("During these windows, opening a blocked app sends you to a calm 'not now' screen instead.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }
            item { PermissionRow("Usage access", usage, "Needed to notice when a blocked app opens.") { AppWatcher.usageAccessIntent() } }
            item { PermissionRow("Display over other apps", overlay, "Needed to show the block screen on top.") { AppWatcher.overlayIntent(ctx) } }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Windows", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { pickWindow() }) { Text("+ Add window") }
                }
            }
            if (s.guardWindows.isEmpty()) item {
                Text("No windows yet — e.g. 09:00–12:00 on weekdays.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(s.guardWindows, key = { it.id }) { w ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${hhmm(w.startMin)} – ${hhmm(w.endMin)}", fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f))
                            if (w.isActive()) Text("ACTIVE  ", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Switch(w.enabled, { updateWindow(w.copy(enabled = it)) })
                            IconButton(onClick = { Store.updateSettings { st -> st.copy(guardWindows = st.guardWindows - w) } }) {
                                Icon(Icons.Default.Delete, "Delete")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            DAY_LETTERS.forEachIndexed { i, l ->
                                val on = w.days and (1 shl i) != 0
                                Box(
                                    Modifier.size(34.dp)
                                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(50))
                                        .clickable { updateWindow(w.copy(days = w.days xor (1 shl i))) },
                                    contentAlignment = Alignment.Center,
                                ) { Text(l, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                }
            }
            item { Text("Blocked apps", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)) }
            appChecklist(apps, s.blockList) { pkg, on ->
                Store.updateSettings { it.copy(blockList = if (on) it.blockList + pkg else it.blockList - pkg) }
            }
        }
    }
}

// ---------------------------------------------------------------- tags

@Composable
fun TagsScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        SubHeader("Tags", onBack)
        com.stillwood.focus.ui.TagList(
            selected = null, onPick = null,
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
}
