package com.stillwood.focus.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import com.stillwood.focus.ui.PlantPickerSheet
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stillwood.focus.data.MAX_MINUTES
import com.stillwood.focus.data.MILESTONES
import com.stillwood.focus.data.Species
import com.stillwood.focus.data.SpeciesCatalog
import com.stillwood.focus.data.Store
import com.stillwood.focus.data.coinsFor
import com.stillwood.focus.data.stageGrowth
import com.stillwood.focus.data.stagesFor
import com.stillwood.focus.focus.FocusEngine
import com.stillwood.focus.focus.FocusState
import com.stillwood.focus.sound.Ambient
import com.stillwood.focus.sound.Soundscape
import com.stillwood.focus.ui.PlantCanvas
import com.stillwood.focus.ui.StagePlant
import com.stillwood.focus.ui.TimeRuler
import com.stillwood.focus.ui.TagDot
import com.stillwood.focus.ui.TagPickerSheet
import com.stillwood.focus.ui.TitleSheet
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.delay
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures

@Composable
fun FocusScreen(onBreak: () -> Unit) {
    val st by FocusEngine.state.collectAsStateWithLifecycle()
    if (st == FocusState.Idle) { IdleView(); return }
    (st as? FocusState.Running)?.let { RunningView(it); return }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (val s = st) {
            is FocusState.Running -> RunningView(s)
            is FocusState.Done -> DoneView(s, onBreak)
            FocusState.Idle -> Unit
        }
    }
}

/**
 * A glassy bubble holding a floating island (grassy top, rounded soil underside) with the plant standing on it.
 * [plant] draws the plant in a box whose bottom-centre sits on the island's surface.
 */
@Composable
private fun PlantStage(
    modifier: Modifier = Modifier.size(260.dp),
    onClick: (() -> Unit)? = null,
    onPlaced: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
    plant: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(
        modifier.then(if (onPlaced != null) Modifier.onGloballyPositioned { onPlaced(it.boundsInRoot()) } else Modifier).clip(CircleShape).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.TopCenter,
    ) {
        val b = maxWidth
        val ctx = LocalContext.current
        val island = remember { com.stillwood.focus.ui.Sprites.island(ctx) }
        Canvas(Modifier.fillMaxSize()) { drawBubbleAndIsland(island) }
        val p = b * 0.6f
        // plant boxes stand their plant on the ground line (GROUND of their height); put that on the island's grass
        plant(Modifier.size(p).offset(y = b * ISLAND_GROUND - p * com.stillwood.focus.ui.GROUND))
        Canvas(Modifier.fillMaxSize()) { drawBubbleShine() }
    }
}

/**
 * Hands the home screen's layout to the focusing screen when you press Start Focus, so the plant can float down from
 * the bubble and the bubble can swell and fade away.
 */
private object StartIntro {
    /** The bubble's bounds on screen, kept up to date by the home screen. */
    var bubble: androidx.compose.ui.geometry.Rect? = null
    /** The stage the home bubble was showing. */
    var homeStage = 1
    private var pending = false
    fun arm(stage: Int) { homeStage = stage; pending = true }
    /** The bubble bounds if a start transition is due (once only). */
    fun take(): androidx.compose.ui.geometry.Rect? = if (pending) { pending = false; bubble } else null
}

/** Where the island's grass surface sits, as a fraction of the bubble's width from its top. */
private const val ISLAND_GROUND = 0.62f

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBubbleAndIsland(island: androidx.compose.ui.graphics.ImageBitmap) {
    val w = size.width
    val c = Offset(w / 2, w / 2)
    val r = w / 2
    // bubble body: slightly lighter than the page, with a soft glowing rim
    drawCircle(
        Brush.radialGradient(
            0f to Color.White.copy(alpha = 0.16f), 0.72f to Color.White.copy(alpha = 0.12f),
            0.9f to Color(0xFFFFFBEA).copy(alpha = 0.45f), 0.97f to Color(0xFFFFFBEA).copy(alpha = 0.8f),
            1f to Color.White.copy(alpha = 0.55f),
            center = c, radius = r,
        ), r, c,
    )
    // the floating island: its grass surface centre (25% down the image) sits on the ground line
    val iw = w * 0.8f
    val ih = iw * island.height / island.width
    val top = w * ISLAND_GROUND - ih * 0.25f
    drawImage(island, androidx.compose.ui.unit.IntOffset.Zero, androidx.compose.ui.unit.IntSize(island.width, island.height),
        androidx.compose.ui.unit.IntOffset((c.x - iw / 2).toInt(), top.toInt()), androidx.compose.ui.unit.IntSize(iw.toInt(), ih.toInt()),
        filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBubbleShine() {
    val w = size.width
    val c = Offset(w / 2, w / 2)
    val r = w / 2
    // glossy crescent near the top-right edge
    val outer = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c - Offset(r * 0.9f, r * 0.9f), androidx.compose.ui.geometry.Size(r * 1.8f, r * 1.8f))) }
    val inner = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c - Offset(r * 0.95f, r * 0.82f), androidx.compose.ui.geometry.Size(r * 1.8f, r * 1.8f))) }
    val band = Path().apply { op(outer, inner, androidx.compose.ui.graphics.PathOperation.Difference) }
    val window = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c + Offset(r * 0.15f, -r * 1.0f), androidx.compose.ui.geometry.Size(r * 0.9f, r * 0.75f))) }
    val crescent = Path().apply { op(band, window, androidx.compose.ui.graphics.PathOperation.Intersect) }
    drawPath(crescent, Color.White.copy(alpha = 0.7f))
    drawCircle(Color.White.copy(alpha = 0.75f), r * 0.045f, c + Offset(r * 0.32f, -r * 0.72f))
}

/** Row of the stage plants a session earns, small to large. */
@Composable
private fun StageRow(sp: Species, stages: Int, withered: Boolean = false, size: Int = 72) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        for (k in 1..stages) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                StagePlant(sp, k, withered, Modifier.size(size.dp))
                Text("Stage $k", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun IdleView() {
    val settings by Store.settings.collectAsStateWithLifecycle()
    val owned by Store.owned.collectAsStateWithLifecycle()
    // 0 on the ruler = stopwatch
    // the timer always starts at 00:00 (stopwatch); drag the ruler to pick a length
    var minutes by remember { mutableIntStateOf(0) }
    val stopwatch = minutes == 0
    var speciesId by remember { mutableIntStateOf(settings.lastSpecies.takeIf { it in owned } ?: SpeciesCatalog.STARTER) }
    var tag by remember { mutableStateOf(settings.lastTag) }
    var title by remember { mutableStateOf("") }
    // a renamed or deleted tag falls back to one that still exists
    LaunchedEffect(settings.tags) { if (tag !in settings.tags) tag = settings.lastTag.takeIf { it in settings.tags } ?: settings.tags.first() }
    val ctx = LocalContext.current
    val sp = SpeciesCatalog.byId(speciesId)
    var picking by remember { mutableStateOf(false) }
    var pickingTag by remember { mutableStateOf(false) }
    var editingTitle by remember { mutableStateOf(false) }
    if (editingTitle) TitleSheet(title, { title = it }, { editingTitle = false })
    if (picking) PlantPickerSheet(speciesId, { speciesId = it }, { picking = false })
    if (pickingTag) TagPickerSheet(tag, { tag = it }, { pickingTag = false })
    var timerSheet by remember { mutableStateOf(false) }
    if (timerSheet) TimerSheet(minutes, { minutes = it }, onDismiss = { timerSheet = false }) {
        timerSheet = false
        StartIntro.arm(if (stopwatch) 1 else stagesFor(minutes))
        FocusEngine.start(ctx, minutes, speciesId, tag, stopwatch, title)
    }
    val purple = MaterialTheme.colorScheme.primary

    val tagAndTitle: @Composable () -> Unit = {
        // tag + session title, left-aligned under the menu button
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).clickable { pickingTag = true }.padding(vertical = 6.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TagDot(tag)
                Text("  $tag  ›", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            }
            Text(
                title.ifBlank { "Add session title…" }, fontSize = 15.sp, maxLines = 1,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (title.isBlank()) 0.5f else 0.9f),
                modifier = Modifier.clickable { editingTitle = true }.padding(start = 4.dp, top = 2.dp, bottom = 4.dp, end = 12.dp),
            )
        }
    }
    // the bubble fills the space it's given, up to a phone-like size so the plant art stays sharp on big screens
    val bubble: @Composable (Modifier) -> Unit = { m ->
        BoxWithConstraints(m, contentAlignment = Alignment.Center) {
            val d = minOf(maxWidth * 0.82f, maxHeight * 0.96f, 440.dp)
            PlantStage(Modifier.size(d), onClick = { picking = true }, onPlaced = { StartIntro.bubble = it }) { pm ->
                // show the biggest stage this length will grow; the stopwatch starts from a sprout
                StagePlant(sp, if (stopwatch) 1 else stagesFor(minutes), false, pm, ground = false)
            }
        }
    }
    val timeAndStart: @Composable () -> Unit = {
        // Swipe the time sideways: it floats up and the ruler ticks fade in; 1.5 s after you let go they fade out
        // and the time settles back down. The button dims while you're scrolling.
        var scrolling by remember { mutableStateOf(false) }
        var ticksShown by remember { mutableStateOf(false) }
        LaunchedEffect(scrolling) {
            if (scrolling) ticksShown = true else { delay(1500); ticksShown = false }
        }
        val lift by animateDpAsState(if (ticksShown) 0.dp else 24.dp, tween(260), label = "lift")
        val ticksAlpha by animateFloatAsState(if (ticksShown) 1f else 0f, tween(if (ticksShown) 220 else 300), label = "ticks")
        val buttonAlpha by animateFloatAsState(if (scrolling) 0.45f else 1f, tween(200), label = "button")
        // the time is a little smaller while you're choosing, and grows back as it settles into place
        val timeScale by animateFloatAsState(if (ticksShown) 0.82f else 1f, tween(260), label = "timeScale")
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.widthIn(max = 480.dp).fillMaxWidth().height(110.dp), contentAlignment = Alignment.TopCenter) {
                TimeRuler(minutes, MAX_MINUTES, { minutes = it }, Modifier.fillMaxSize(),
                    ticksAlpha = ticksAlpha, tickY = 0.82f, onScrolling = { scrolling = it }, onTap = { timerSheet = true })
                Text("%02d:00".format(minutes), fontSize = 52.sp, fontWeight = FontWeight.Light, color = purple, letterSpacing = 5.sp,
                    modifier = Modifier.offset(y = lift).graphicsLayer { scaleX = timeScale; scaleY = timeScale })
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    StartIntro.arm(if (stopwatch) 1 else stagesFor(minutes))
                    FocusEngine.start(ctx, minutes, speciesId, tag, stopwatch, title)
                },
                modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth(0.62f).height(54.dp).alpha(buttonAlpha),
                shape = RoundedCornerShape(27.dp),
            ) { Text("Start Focus", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
        }
    }

    if (wideLandscape()) {
        // tablet on its side: the bubble on the left, everything else on the right
        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
            bubble(Modifier.weight(1f).fillMaxHeight().padding(top = 56.dp, bottom = 16.dp))
            Column(Modifier.weight(1f).fillMaxHeight().padding(top = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.widthIn(max = 480.dp)) { tagAndTitle() }
                Spacer(Modifier.weight(1f))
                timeAndStart()
                Spacer(Modifier.weight(1f))
            }
        }
    } else Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(64.dp)) // room for the menu button and coins
        tagAndTitle()
        bubble(Modifier.weight(1f).fillMaxWidth())
        timeAndStart()
        Spacer(Modifier.height(28.dp))
    }
}

/** A tablet turned sideways (wide and not very tall), where screens lay out side by side. */
@Composable
fun wideLandscape(): Boolean {
    val c = androidx.compose.ui.platform.LocalConfiguration.current
    return c.screenWidthDp > c.screenHeightDp && c.smallestScreenWidthDp >= 600
}

@Composable
private fun StageHints() {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Up to 1 h → stage 1", fontSize = 13.sp)
            Text("Up to 2 h → stages 1 + 2", fontSize = 13.sp)
            Text("Up to 3 h → stages 1 + 2 + 3", fontSize = 13.sp)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp),
        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun SoundRow() {
    val playing by Ambient.playing.collectAsStateWithLifecycle()
    SectionLabel("Soundscape")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(Soundscape.entries) { s ->
            FilterChip(selected = playing == s, onClick = { Ambient.toggle(s) }, label = { Text("${s.emoji} ${s.label}") })
        }
    }
}

/** Which stage the growing plant shows now (see [liveStageFor]). */
private fun liveStage(elapsedMin: Float, targetMin: Int?): Int = com.stillwood.focus.data.liveStageFor(elapsedMin, targetMin)

private fun clock(secs: Long): String =
    if (secs >= 3600) "%d:%02d:%02d".format(secs / 3600, secs % 3600 / 60, secs % 60)
    else "%02d:%02d".format(secs / 60, secs % 60)

/** Shown under the timer while focusing, one at a time. */
private val PHRASES = listOf(
    "In the mines.",
    "Reading the same sentence\nover and over.",
    "Pretending this will be on the exam.",
    "Renting a brain cell.",
    "Highlighting everything, learning nothing.",
    "Currently losing to a diagram.",
    "Stewing in notes.",
    "Studying (allegedly).",
    "One thought per sometimes.",
    "That coffee did nothing, huh.",
)

/** How long the tag, title and buttons stay up after a tap. */
private const val CONTROLS_MS = 10_000L

@Composable
private fun RunningView(s: FocusState.Running) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(250) } }
    val a = s.a
    val paused = a.pausedAt != null
    val elapsedMs = a.elapsedMs(now)
    val elapsedMin = elapsedMs / 60_000f
    val stage = liveStage(elapsedMin, if (a.stopwatch) null else a.plannedMin)
    val sp = SpeciesCatalog.byId(a.speciesId)
    var confirm by remember { mutableStateOf(false) }
    var confirmShort by remember { mutableStateOf(false) }
    val cancelSecs = ((FocusEngine.CANCEL_WINDOW_MS - elapsedMs) / 1000 + 1).coerceAtLeast(0)
    val canCancel = elapsedMs < FocusEngine.CANCEL_WINDOW_MS && !paused
    val muted by Ambient.muted.collectAsStateWithLifecycle()
    val playing by Ambient.playing.collectAsStateWithLifecycle()

    // controls show for 10 s after the session starts or after any tap, then fade away
    var lastTap by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val showControls = paused || now - lastTap < CONTROLS_MS
    val controlsAlpha0 by animateFloatAsState(if (showControls) 1f else 0f, tween(if (showControls) 250 else 450), label = "controls")

    // the start transition: the plant floats down out of the bubble, which swells and fades as the meadow fades in
    val bubbleFrom = remember { StartIntro.take() }
    val homeStage = remember { StartIntro.homeStage }
    val intro = remember { androidx.compose.animation.core.Animatable(if (bubbleFrom != null) 0f else 1f) }
    LaunchedEffect(Unit) { if (intro.value < 1f) intro.animateTo(1f, tween(1400, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    val e = intro.value
    val uiAlpha = ((e - 0.55f) / 0.45f).coerceIn(0f, 1f)
    val controlsAlpha = controlsAlpha0 * uiAlpha
    // the phrase takes the controls' place: it fades in as they fade out
    // it fades in slowly once the controls have gone, and gets out of the way quickly when they come back
    val phraseShown by animateFloatAsState(if (showControls) 0f else 1f, tween(if (showControls) 250 else 1500, delayMillis = if (showControls) 0 else 200), label = "phraseShown")
    val phraseAlpha = phraseShown * uiAlpha
    // "Cancel (n)" stays up (inactive) while it fades out with the controls at the 10 s mark
    val showCancel = canCancel || (elapsedMs < FocusEngine.CANCEL_WINDOW_MS + 600 && !showControls && !paused)
    val island = remember { com.stillwood.focus.ui.Sprites.island(ctx) }
    // shown over the lock screen: a swipe up asks the system to unlock
    val keyguard = remember { ctx.getSystemService(android.app.KeyguardManager::class.java) }
    val onLockScreen = remember(now) { keyguard.isKeyguardLocked }
    val unlock = { (ctx as? android.app.Activity)?.let { keyguard.requestDismissKeyguard(it, null) }; Unit }

    // phrases come in a shuffled order; every one shows once before any repeats, and a new round never starts with
    // the one that just ended the last
    val bag = remember { ArrayDeque(PHRASES.indices.shuffled()) }
    var phrase by remember { mutableIntStateOf(bag.removeFirst()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5 * 60_000L)
            if (bag.isEmpty()) {
                var next = PHRASES.indices.shuffled()
                if (next.first() == phrase && next.size > 1) next = next.drop(1) + next.first()
                bag.addAll(next)
            }
            phrase = bag.removeFirst()
        }
    }

    val white = Color.White
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { lastTap = System.currentTimeMillis() } }
            .pointerInput(onLockScreen) {
                if (!onLockScreen) return@pointerInput
                var dragged = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = { if (dragged < -100.dp.toPx()) unlock() },
                ) { _, dy -> dragged += dy }
            },
    ) {
        DuskMeadow(Modifier.fillMaxSize().alpha(e))
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = maxWidth
            val h = maxHeight
            val groundY = h * 0.56f
            // the plant: about half the screen width on a phone, capped so it fits a sideways tablet and stays sharp
            val plantSize = minOf(w * 0.56f, h * 0.48f, 300.dp)
            // a slightly darker purple disc under the plant that melts into the meadow at its edges
            Canvas(Modifier.fillMaxSize().alpha(e)) {
                val cx = size.width / 2
                val cy = groundY.toPx()
                val rx = plantSize.toPx() * 0.64f
                val ry = rx * 0.42f
                withTransform({ scale(1f, ry / rx, Offset(cx, cy)) }) {
                    drawCircle(
                        Brush.radialGradient(
                            0f to Color(0xFF5E44AA).copy(alpha = 0.55f), 0.4f to Color(0xFF5E44AA).copy(alpha = 0.45f),
                            0.72f to Color(0xFF5E44AA).copy(alpha = 0.2f), 1f to Color(0xFF6A50B4).copy(alpha = 0f),
                            center = Offset(cx, cy), radius = rx,
                        ),
                        rx, Offset(cx, cy),
                    )
                }
            }
            val p = plantSize
            val density = androidx.compose.ui.platform.LocalDensity.current
            // where the plant box was in the home bubble (same layout as PlantStage), and where it ends up
            val toX = (w - p) / 2
            val toY = groundY - p * com.stillwood.focus.ui.GROUND
            var boxSize = p; var boxX = toX; var boxY = toY
            if (bubbleFrom != null && e < 1f) with(density) {
                val b = bubbleFrom.width.toDp()
                val fromP = b * 0.6f
                val fromX = bubbleFrom.left.toDp() + (b - fromP) / 2
                val fromY = bubbleFrom.top.toDp() + b * ISLAND_GROUND - fromP * com.stillwood.focus.ui.GROUND
                boxSize = androidx.compose.ui.unit.lerp(fromP, p, e)
                boxX = androidx.compose.ui.unit.lerp(fromX, toX, e)
                boxY = androidx.compose.ui.unit.lerp(fromY, toY, e)
                // the bubble and its island, swelling and fading out where they were
                Canvas(
                    Modifier.size(b).offset(bubbleFrom.left.toDp(), bubbleFrom.top.toDp())
                        .graphicsLayer { val sc = 1f + 0.55f * e; scaleX = sc; scaleY = sc; alpha = (1f - e * 1.3f).coerceIn(0f, 1f) },
                ) { drawBubbleAndIsland(island); drawBubbleShine() }
            }
            Box(Modifier.size(boxSize).offset(x = boxX, y = boxY)) {
                if (e < 1f && homeStage != stage) StagePlant(sp, homeStage, false, Modifier.fillMaxSize().alpha(1f - e))
                androidx.compose.animation.Crossfade(
                    stage, Modifier.fillMaxSize().alpha(if (homeStage != stage) e else 1f),
                    animationSpec = tween(900), label = "stage",
                ) { st -> StagePlant(sp, st, false, Modifier.fillMaxSize()) }
            }

            // timer and buttons
            Column(Modifier.fillMaxWidth().offset(y = h * 0.70f).alpha(uiAlpha), horizontalAlignment = Alignment.CenterHorizontally) {
                val secs = (if (a.stopwatch) elapsedMs else a.remainingMs(now)) / 1000
                Text(clock(secs), fontSize = 52.sp, fontWeight = FontWeight.Light, color = white, letterSpacing = 5.sp)
                // a stopwatch past 3 hours has already grown ancient plants; a new one is now growing
                val grown = if (a.stopwatch) elapsedMin.toInt() / MAX_MINUTES else 0
                if (grown > 0) Text("$grown ancient ${sp.name}${if (grown == 1) "" else "s"} grown", fontSize = 14.sp,
                    color = white.copy(alpha = 0.85f), modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(if (grown > 0) 18.dp else 28.dp))
                if (showCancel) {
                    TextButton(onClick = { if (canCancel) FocusEngine.cancel() }, enabled = canCancel, modifier = Modifier.alpha(if (canCancel) uiAlpha else controlsAlpha)) {
                        Text("Cancel (${cancelSecs.coerceAtLeast(1)})", fontSize = 17.sp, color = white)
                    }
                } else Row(
                    Modifier.alpha(controlsAlpha),
                    horizontalArrangement = Arrangement.spacedBy(44.dp),
                ) {
                    val on = controlsAlpha > 0.05f
                    RoundControl(enabled = on, onClick = {
                        lastTap = System.currentTimeMillis()
                        when {
                            a.stopwatch && elapsedMin < FocusEngine.STOPWATCH_MIN_MINUTES -> confirmShort = true
                            a.stopwatch -> FocusEngine.finishStopwatch(ctx)
                            else -> confirm = true
                        }
                    }) { StopGlyph() }
                    RoundControl(enabled = on, onClick = {
                        lastTap = System.currentTimeMillis()
                        if (paused) FocusEngine.resume() else FocusEngine.pause()
                    }) { if (paused) PlayGlyph() else PauseGlyph() }
                }
            }
        }
        if (onLockScreen) Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 18.dp).alpha(uiAlpha),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Canvas(Modifier.size(width = 22.dp, height = 10.dp)) {
                drawLine(Color.White.copy(alpha = 0.8f), Offset(0f, size.height), Offset(size.width / 2, 0f), 2.dp.toPx(), StrokeCap.Round)
                drawLine(Color.White.copy(alpha = 0.8f), Offset(size.width / 2, 0f), Offset(size.width, size.height), 2.dp.toPx(), StrokeCap.Round)
            }
            Text("Swipe up to unlock", fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 4.dp))
        }
        // top: the volume button, then the tag, then the title line. The phrase shares the title's line and shows
        // only while the controls are hidden.
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 12.dp)) {
            val soundOn = playing != null && !muted
            IconButton(
                onClick = { lastTap = System.currentTimeMillis(); if (playing == null) { Ambient.setMuted(false); Ambient.play(Soundscape.RAIN) } else Ambient.setMuted(!muted) },
                enabled = controlsAlpha > 0.05f,
                modifier = Modifier.align(Alignment.End).padding(end = 16.dp).alpha(controlsAlpha),
            ) { SpeakerGlyph(soundOn) }
            Row(Modifier.padding(start = 28.dp, top = 6.dp).alpha(controlsAlpha), verticalAlignment = Alignment.CenterVertically) {
                TagDot(a.tag)
                Text("  ${a.tag}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = white)
            }
            Box(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(a.title.ifBlank { "No session title" }, fontSize = 15.sp, maxLines = 1,
                    color = white.copy(alpha = if (a.title.isBlank()) 0.6f else 0.9f),
                    modifier = Modifier.padding(start = 28.dp, end = 28.dp).alpha(controlsAlpha))
                androidx.compose.animation.AnimatedContent(
                    if (paused) -1 else phrase,
                    transitionSpec = {
                        androidx.compose.animation.fadeIn(tween(1500, delayMillis = 1500)) togetherWith androidx.compose.animation.fadeOut(tween(1500))
                    },
                    modifier = Modifier.fillMaxWidth().alpha(phraseAlpha),
                    label = "phrase",
                ) { i ->
                    Text(if (i < 0) "Paused" else PHRASES[i], fontSize = 16.sp, color = white, fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
                }
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Give up?") },
        text = { Text("Your ${sp.name} will wither and stay in your forest as a reminder.") },
        confirmButton = { TextButton(onClick = { confirm = false; FocusEngine.giveUp(ctx) }) { Text("Give up") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Keep growing") } },
    )
    if (confirmShort) AlertDialog(
        onDismissRequest = { confirmShort = false },
        title = { Text("Finish this early?") },
        text = { Text("Under ${FocusEngine.STOPWATCH_MIN_MINUTES} minutes nothing gets planted (and nothing withers).") },
        confirmButton = { TextButton(onClick = { confirmShort = false; FocusEngine.finishStopwatch(ctx) }) { Text("Finish") } },
        dismissButton = { TextButton(onClick = { confirmShort = false }) { Text("Keep going") } },
    )
}

/** A round, frosted button with a thin light rim (stop and pause share it). */
@Composable
private fun RoundControl(enabled: Boolean, onClick: () -> Unit, glyph: @Composable () -> Unit) {
    Box(
        Modifier.size(48.dp)
            .background(Color.White.copy(alpha = 0.2f), CircleShape)
            .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { glyph() }
}

@Composable
private fun StopGlyph() = Canvas(Modifier.size(18.dp)) {
    val s = size.minDimension
    drawRoundRect(Color.White, Offset(s * 0.1f, s * 0.1f), androidx.compose.ui.geometry.Size(s * 0.8f, s * 0.8f),
        androidx.compose.ui.geometry.CornerRadius(s * 0.24f), style = Stroke(s * 0.14f))
}

@Composable
private fun PauseGlyph() = Canvas(Modifier.size(18.dp)) {
    val s = size.minDimension
    for (x in listOf(s * 0.32f, s * 0.68f)) drawLine(Color.White, Offset(x, s * 0.15f), Offset(x, s * 0.85f), s * 0.16f, StrokeCap.Round)
}

@Composable
private fun PlayGlyph() = Canvas(Modifier.size(18.dp)) {
    val s = size.minDimension
    val path = Path().apply { moveTo(s * 0.3f, s * 0.14f); lineTo(s * 0.86f, s * 0.5f); lineTo(s * 0.3f, s * 0.86f); close() }
    drawPath(path, Color.White, style = Stroke(s * 0.12f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}

/** Sound on/off: a soft, rounded speaker with sound waves, or with a slash through it when muted. */
@Composable
private fun SpeakerGlyph(on: Boolean) = Canvas(Modifier.size(26.dp)) {
    val s = size.minDimension
    val c = Color.White
    val st = Stroke(s * 0.085f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
    // body: a rounded box with a cone that bulges gently outwards
    val body = Path().apply {
        moveTo(s * 0.24f, s * 0.38f)
        lineTo(s * 0.32f, s * 0.38f)
        cubicTo(s * 0.38f, s * 0.38f, s * 0.44f, s * 0.24f, s * 0.50f, s * 0.21f)
        quadraticTo(s * 0.55f, s * 0.19f, s * 0.55f, s * 0.25f)
        lineTo(s * 0.55f, s * 0.75f)
        quadraticTo(s * 0.55f, s * 0.81f, s * 0.50f, s * 0.79f)
        cubicTo(s * 0.44f, s * 0.76f, s * 0.38f, s * 0.62f, s * 0.32f, s * 0.62f)
        lineTo(s * 0.24f, s * 0.62f)
        quadraticTo(s * 0.17f, s * 0.62f, s * 0.17f, s * 0.55f)
        lineTo(s * 0.17f, s * 0.45f)
        quadraticTo(s * 0.17f, s * 0.38f, s * 0.24f, s * 0.38f)
        close()
    }
    drawPath(body, c, style = st)
    if (on) {
        drawArc(c, -40f, 80f, false, Offset(s * 0.50f, s * 0.36f), androidx.compose.ui.geometry.Size(s * 0.24f, s * 0.28f), style = st)
        drawArc(c, -45f, 90f, false, Offset(s * 0.48f, s * 0.22f), androidx.compose.ui.geometry.Size(s * 0.42f, s * 0.56f), style = st)
    } else {
        drawLine(c, Offset(s * 0.14f, s * 0.14f), Offset(s * 0.86f, s * 0.86f), s * 0.085f, StrokeCap.Round)
    }
}

/**
 * The focus scene, in the app's lavender: a pale sky that melts into soft tree shapes, rolling purple hills, and a
 * meadow of stylised purple grass tufts that grow taller and darker towards you.
 */
@Composable
private fun DuskMeadow(modifier: Modifier) {
    // tufts are fixed for the screen's lifetime: x 0..1, depth 0..1, lean, blade count, shade
    val tufts = remember {
        val r = java.util.Random(7)
        List(420) { floatArrayOf(r.nextFloat(), Math.pow(r.nextDouble(), 1.15).toFloat(), r.nextFloat() * 2 - 1, (3 + r.nextInt(3)).toFloat(), r.nextFloat()) }
            .sortedBy { it[1] }
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val horizon = h * 0.29f
        // sky, fading softly into the land (no hard line: the hills and haze overlap it)
        drawRect(Brush.verticalGradient(listOf(Color(0xFFB9A6E8), Color(0xFFA690DE), Color(0xFF9D87DA)), 0f, horizon + h * 0.05f))
        // distant tree crowns, pale and soft
        fun crowns(base: Float, height: Float, col: Color, seed: Long) {
            val r = java.util.Random(seed)
            var x = -w * 0.06f
            while (x < w * 1.06f) {
                val cw = w * (0.09f + r.nextFloat() * 0.1f)
                val ch = height * (0.55f + r.nextFloat() * 0.55f)
                drawOval(Brush.verticalGradient(listOf(col, col.copy(alpha = col.alpha * 0.6f)), base - ch, base + ch * 0.4f),
                    Offset(x, base - ch), androidx.compose.ui.geometry.Size(cw, ch * 1.5f))
                x += cw * 0.58f
            }
        }
        crowns(horizon - h * 0.005f, h * 0.085f, Color(0xFF9580D6).copy(alpha = 0.75f), 3)
        crowns(horizon + h * 0.01f, h * 0.06f, Color(0xFF8C76D0).copy(alpha = 0.8f), 11)
        // rolling hills, back to front, each a gentle wave that fades a little at its top
        fun hill(top: Float, amp: Float, waves: Float, phase: Float, colTop: Color, colBottom: Color) {
            val path = Path().apply {
                moveTo(0f, h)
                var x = 0f
                lineTo(0f, top)
                while (x <= w) {
                    val y = top + amp * kotlin.math.sin(x / w * waves * 2f * Math.PI.toFloat() + phase)
                    lineTo(x, y); x += w / 40f
                }
                lineTo(w, h); close()
            }
            drawPath(path, Brush.verticalGradient(listOf(colTop, colBottom), top - amp, top + h * 0.25f))
        }
        hill(horizon + h * 0.015f, h * 0.012f, 1.3f, 0.6f, Color(0xFFA08ADB), Color(0xFF9A84D8))
        hill(horizon + h * 0.05f, h * 0.018f, 0.9f, 2.2f, Color(0xFF9C86DA), Color(0xFF9680D7))
        hill(horizon + h * 0.10f, h * 0.022f, 0.7f, 4.0f, Color(0xFF9E88DB), Color(0xFF927AD5))
        // mist that softens where the sky meets the land
        drawRect(Brush.verticalGradient(listOf(Color(0xFFC9B9F0).copy(alpha = 0f), Color(0xFFC9B9F0).copy(alpha = 0.35f), Color(0xFFC9B9F0).copy(alpha = 0f)),
            horizon - h * 0.06f, horizon + h * 0.09f), Offset(0f, horizon - h * 0.06f), androidx.compose.ui.geometry.Size(w, h * 0.15f))
        // grass tufts: a few curved blades each, small and pale far away, taller and deeper purple up close
        val land = horizon + h * 0.06f
        for (t in tufts) {
            val depth = t[1]
            val bx = t[0] * w
            val by = land + (h - land) * depth
            val bh = (6f + depth * 16f) * density
            val shade = t[4]
            val dark = Color(0xFF7458BE); val light = Color(0xFFB7A2EE)
            val base = androidx.compose.ui.graphics.lerp(light, dark, (0.25f + depth * 0.6f + (shade - 0.5f) * 0.2f).coerceIn(0f, 1f))
            val col = base.copy(alpha = 0.55f + depth * 0.35f)
            val n = t[3].toInt()
            val sw = (0.9f + depth * 1.1f) * density
            for (i in 0 until n) {
                val spread = (i - (n - 1) / 2f) / n
                val tipX = bx + (spread * 1.1f + t[2] * 0.35f) * bh
                val tipY = by - bh * (0.75f + 0.25f * (1f - kotlin.math.abs(spread) * 2f))
                val blade = Path().apply {
                    moveTo(bx + spread * sw * 3f, by)
                    quadraticTo(bx + spread * bh * 0.3f, by - bh * 0.55f, tipX, tipY)
                }
                drawPath(blade, if (i % 2 == 0) col else col.copy(alpha = col.alpha * 0.8f), style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
private fun DoneView(d: FocusState.Done, onBreak: () -> Unit) {
    val s = d.session
    val sp = SpeciesCatalog.byId(s.speciesId)
    Spacer(Modifier.height(36.dp))
    Text(if (s.success) "Well grown!" else "Your plant withered", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(20.dp))
    if (s.success) {
        val plants = d.plants
        val totalMin = plants.sumOf { it.plannedMin }
        // every plant this session adds to the forest: each stage it grew through, for each 3-hour block
        val added = plants.flatMap { p -> (1..p.stages).toList() }
        val size = when { added.size <= 3 -> 110.dp; added.size <= 8 -> 84.dp; added.size <= 18 -> 64.dp; else -> 52.dp }
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.Center, verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) { added.forEach { st -> StagePlant(sp, st, false, Modifier.size(size)) } }
        Text("${added.size} plant${if (added.size == 1) "" else "s"} added to your forest", fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(16.dp))
        Text(if (s.title.isNotBlank()) "${s.title} · ${fmtMin(totalMin)}" else "${fmtMin(totalMin)} of ${s.tag}", fontSize = 18.sp, textAlign = TextAlign.Center)
        if (!com.stillwood.focus.data.Store.isSleep(s.tag)) Text("+${plants.sumOf { it.coins }} coins", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
        // the 3-hour bonus, if this session reached any 3-hour marks
        val bonus = plants.withIndex().filter { it.value.plannedMin >= com.stillwood.focus.data.MAX_MINUTES }
            .sumOf { com.stillwood.focus.data.threeHourBonus(it.index) }
        if (bonus > 0 && !com.stillwood.focus.data.Store.isSleep(s.tag)) Text("including a +$bonus bonus for every 3 hours", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        d.prizes.forEach { m -> PrizeCard(m.hours, m.title, m.coins, m.speciesId) }
        Spacer(Modifier.height(24.dp))
        Button(onClick = { FocusEngine.dismiss(); onBreak() }, Modifier.fillMaxWidth()) { Text("Take a mindful break") }
    } else {
        PlantStage { m -> StagePlant(sp, s.stages, true, m, ground = false) }
        Spacer(Modifier.height(20.dp))
        Text(d.reason, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val keptAncients = d.plants.filter { it.success }
        if (keptAncients.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                keptAncients.forEach { StagePlant(sp, it.stages, false, Modifier.size(84.dp)) }
            }
            Text("You keep the ${keptAncients.size} ancient ${sp.name}${if (keptAncients.size == 1) "" else "s"} you'd already grown" +
                (if (keptAncients.sumOf { it.coins } > 0) " (+${keptAncients.sumOf { it.coins }} coins). " else ". ") + "Only the one still growing withered.",
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        } else Text("You still focused for ${fmtMin(s.focusedMin)}. It stays in your forest — try again.", textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
    }
    OutlinedButton(onClick = { FocusEngine.dismiss() }, Modifier.fillMaxWidth()) { Text("Plant another") }
}

@Composable
private fun PrizeCard(hours: Int, title: String, coins: Int, speciesId: Int?) {
    Card(
        Modifier.fillMaxWidth().padding(top = 16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3C4), contentColor = Color(0xFF4A3B12)),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (speciesId != null) StagePlant(SpeciesCatalog.byId(speciesId), com.stillwood.focus.data.MAX_STAGE, false, Modifier.size(84.dp))
            else Text("🏆", fontSize = 48.sp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("$hours hours of focus!", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(if (speciesId != null) "Legendary tree unlocked: $title" else "Title earned: $title")
                Text("+$coins bonus coins", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

fun fmtMin(m: Int): String = if (m >= 60) "${m / 60}h ${if (m % 60 > 0) "${m % 60}m" else ""}".trim() else "$m min"

/** The next prize still ahead, for progress displays. */
fun nextMilestone() = MILESTONES.firstOrNull { it.hours > Store.totalFocusHours() }

/**
 * Opened by tapping the time: pick a length on a bigger ruler (0 = stopwatch), switch Deep focus on or off, and start.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimerSheet(minutes: Int, onMinutes: (Int) -> Unit, onDismiss: () -> Unit, onStart: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val settings by Store.settings.collectAsStateWithLifecycle()
    val stopwatch = minutes == 0
    val ink = Color(0xFF2A1F45)
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheetState, dragHandle = null,
        containerColor = Color.Transparent, shape = RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xFFEDE5FF), Color(0xFFD9CCF7), Color(0xFFCDBDF2))), RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp))
                .border(1.5.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp))
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(30.dp))
            Text(if (stopwatch) "Stopwatch" else "Timer", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ink)
            Spacer(Modifier.height(16.dp))
            Text(if (stopwatch) "Start from zero and count up" else "Set a duration and count down",
                fontSize = 17.sp, color = ink.copy(alpha = 0.7f))
            Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                if (stopwatch) Canvas(Modifier.size(40.dp)) {
                    val s = size.minDimension
                    val c = Offset(s / 2, s * 0.58f)
                    drawCircle(ink, s * 0.36f, c, style = Stroke(s * 0.12f))
                    drawLine(ink, Offset(s * 0.36f, s * 0.08f), Offset(s * 0.64f, s * 0.08f), s * 0.11f, StrokeCap.Round)
                    drawLine(ink, c, Offset(s / 2, c.y - s * 0.18f), s * 0.12f, StrokeCap.Round)
                } else Text("$minutes minute${if (minutes == 1) "" else "s"}", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = ink)
            }
            TimeRuler(minutes, MAX_MINUTES, onMinutes, Modifier.fillMaxWidth().height(64.dp), spacingDp = 22.dp, tickScale = 1.6f)
            Spacer(Modifier.height(36.dp))
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF5A3FA0).copy(alpha = 0.1f), RoundedCornerShape(28.dp)).padding(horizontal = 22.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Deep focus", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = ink)
                    Text("Only apps on your Allow List can be used during focus.", fontSize = 15.sp, color = ink.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.width(12.dp))
                Switch(settings.strictMode, { on -> Store.updateSettings { it.copy(strictMode = on) } })
            }
            Spacer(Modifier.height(40.dp))
            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shape = RoundedCornerShape(32.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = ink),
            ) { Text("Start Focus", fontSize = 19.sp, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.height(24.dp))
        }
    }
}
