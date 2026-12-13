package com.stillwood.focus.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.automirrored.filled.List
import com.stillwood.focus.R
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stillwood.focus.data.Store
import com.stillwood.focus.focus.FocusEngine
import com.stillwood.focus.focus.FocusState
import com.stillwood.focus.ui.screens.*

// Light lavender backgrounds with green accents — the app always uses it.
// Built around lavender #A185DE: a lighter version for the background, paler tints for surfaces, deep violet accents.
private val LightColors = lightColorScheme(
    primary = Color(0xFF7A5EC6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6DCFA),
    onPrimaryContainer = Color(0xFF26174A),
    secondary = Color(0xFF9A84D6),
    secondaryContainer = Color(0xFFA88FE0),
    onSecondaryContainer = Color(0xFF1F1240),
    tertiary = Color(0xFFD9932B),
    background = Color(0xFFBDAAE8),
    onBackground = Color(0xFF1F1733),
    surface = Color(0xFFDCD1F5),
    onSurface = Color(0xFF1F1733),
    surfaceVariant = Color(0xFFCBBBEE),
    onSurfaceVariant = Color(0xFF55497A),
    surfaceContainerLow = Color(0xFFD9CDF4),
    surfaceContainer = Color(0xFFD5C8F2),
    surfaceContainerHigh = Color(0xFFD1C3F1),
    surfaceContainerHighest = Color(0xFFCCBDEF),
    outline = Color(0xFF9F8DC9),
    outlineVariant = Color(0xFFB3A3DA),
    error = Color(0xFFB3362A),
)

@Composable
fun StillwoodTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LightColors, content = content)
}

/** Every screen. Those with [inMenu] appear in the side menu, in this order. */
enum class Screen(val title: String, val icon: ImageVector, val inMenu: Boolean = true, val ownHeader: Boolean = false) {
    FOCUS("Focus", Icons.Default.Home),
    FOREST("Forest", Icons.Default.DateRange),
    STATS("Stats", Icons.Default.Info),
    SLEEP("Sleep", MoonIcon),
    TIMELINE("Timeline", Icons.AutoMirrored.Filled.List),
    ACHIEVEMENTS("Achievements", Icons.Default.Star),
    SEEDS("Seeds & prizes", Icons.Default.ShoppingCart),
    GUARD("Time Guard", Icons.Default.Lock, ownHeader = true),
    MINDFUL("Mindful Space", Icons.Default.Favorite, ownHeader = true),
    SOUNDS("Soundscapes", Icons.Default.PlayArrow),
    SETTINGS("Settings", Icons.Default.Settings),
    RULES("Focus rules", Icons.Default.Settings, inMenu = false, ownHeader = true),
    TAGS("Tags", Icons.Default.Settings, inMenu = false, ownHeader = true),
    SYNC("Sync devices", Icons.Default.Refresh, inMenu = false),
}

/** A crescent moon for the Sleep tab (the core icon set has none). */
val MoonIcon: ImageVector by lazy {
    ImageVector.Builder("Moon", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(androidx.compose.ui.graphics.vector.PathParser().parsePathString(
            "M12.3,3 A9,9 0 1,0 21,12.7 A7,7 0 1,1 12.3,3 Z").toNodes(), fill = androidx.compose.ui.graphics.SolidColor(Color.Black))
    }.build()
}

/** Sleep sessions get their own forest and stats, switched with two tabs at the top. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepScreen() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
            listOf("Forest", "Stats").forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
            }
        }
        Box(Modifier.weight(1f).padding(top = 8.dp)) {
            if (tab == 0) ForestScreen(sleep = true) else StatsScreen(sleep = true)
        }
    }
}

/** Phones stay upright; tablets (smallest side 600dp or more) can turn either way. */
fun android.app.Activity.lockPortraitOnPhones() {
    if (resources.configuration.smallestScreenWidthDp < 600)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
}

class MainActivity : ComponentActivity() {
    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockPortraitOnPhones()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { StillwoodTheme { Root() } }
        // While a plant is growing, the focus screen shows over the lock screen when you wake the phone
        lifecycleScope.launch {
            FocusEngine.state.collect { setShowWhenLocked(it is FocusState.Running) }
        }
    }
}

@Composable
private fun Root() {
    var screen by rememberSaveable { mutableStateOf(Screen.FOCUS) }
    val focus by FocusEngine.state.collectAsStateWithLifecycle()
    val coins by Store.coins.collectAsStateWithLifecycle()
    val locked = focus is FocusState.Running
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    // While a plant is growing, the rest of the app is off-limits — only the timer is shown.
    LaunchedEffect(locked) { if (locked) { screen = Screen.FOCUS; drawer.close() } }
    // offers a newer version from GitHub (never while a plant is growing)
    UpdatePrompt(sessionRunning = locked)
    val parent = when (screen) { Screen.RULES, Screen.TAGS, Screen.SYNC -> Screen.SETTINGS; else -> Screen.FOCUS }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(enabled = !drawer.isOpen && screen != Screen.FOCUS) { screen = parent }
    // While focusing, Back does nothing (leaving the app would wither the plant)
    BackHandler(enabled = locked) { }

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !locked && (screen == Screen.FOCUS || drawer.isOpen),
        drawerContent = {
            ModalDrawerSheet(Modifier.width(290.dp), drawerContainerColor = Color.White) {
              Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                DrawerHeader(coins)
                Screen.entries.filter { it.inMenu }.forEach { s ->
                    NavigationDrawerItem(
                        label = { Text(s.title) },
                        icon = { Icon(s.icon, null) },
                        selected = s == screen,
                        onClick = { screen = s; scope.launch { drawer.close() } },
                        modifier = Modifier.padding(horizontal = 12.dp).height(50.dp),
                    )
                }
              }
            }
        },
    ) {
        Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
            // while focusing, the focus scene runs edge to edge (it pads itself away from the system bars)
            Box(Modifier.padding(if (locked) androidx.compose.foundation.layout.PaddingValues(0.dp) else pad).fillMaxSize()) {
                if (screen == Screen.FOCUS) {
                    FocusScreen(onBreak = { screen = Screen.MINDFUL })
                    if (!locked) {
                        MenuButton(Modifier.align(Alignment.TopStart).padding(6.dp)) { scope.launch { drawer.open() } }
                        CoinPill(coins, Modifier.align(Alignment.TopEnd).padding(12.dp))
                    }
                } else Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) { Column(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
                    // pages shrink above the keyboard, so the box you're typing in scrolls into view
                    // on a tablet, pages keep a comfortable reading width in the middle of the screen
                    if (!screen.ownHeader) SubHeader(screen.title) { screen = parent }
                    Box(Modifier.weight(1f)) {
                        when (screen) {
                            Screen.FOREST -> ForestScreen()
                            Screen.TIMELINE -> TimelineScreen()
                            Screen.STATS -> StatsScreen()
                            Screen.SLEEP -> SleepScreen()
                            Screen.ACHIEVEMENTS -> AchievementsScreen()
                            Screen.SEEDS -> ShopScreen()
                            Screen.GUARD -> GuardScreen(onBack = { screen = parent })
                            Screen.MINDFUL -> MindfulScreen(onBack = { screen = parent })
                            Screen.SOUNDS -> SoundsScreen()
                            Screen.SETTINGS -> SettingsScreen(onOpen = { screen = it })
                            Screen.RULES -> RulesScreen(onBack = { screen = parent })
                            Screen.TAGS -> TagsScreen(onBack = { screen = parent })
                            Screen.SYNC -> SyncScreen()
                            Screen.FOCUS -> Unit
                        }
                    }
                } }
            }
        }
    }
}

@Composable
private fun DrawerHeader(coins: Int) {
    val sessions by Store.sessions.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            painterResource(R.drawable.cat_photo), null,
            Modifier.size(72.dp).clip(CircleShape).border(3.dp, MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentScale = ContentScale.Crop,
        )
        Text("Athenaeum", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
        val h = sessions.filter { it.success && !Store.isSleep(it.tag) }.sumOf { it.plannedMin } / 60.0
        Text("%.1f hours grown".format(h), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        CoinPill(coins, Modifier.padding(top = 10.dp), tinted = true)
    }
    HorizontalDivider(Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
fun CoinPill(coins: Int, modifier: Modifier = Modifier, tinted: Boolean = false) {
    Row(
        modifier.background(if (tinted) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.stillwood.focus.ui.CoinIcon(16.dp)
        Spacer(Modifier.width(6.dp))
        Text("$coins", fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SubHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

/** Two rounded purple bars, the lower one shorter. */
@Composable
private fun MenuButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val purple = MaterialTheme.colorScheme.primary
    IconButton(onClick = onClick, modifier = modifier) {
        androidx.compose.foundation.Canvas(Modifier.size(26.dp, 18.dp)) {
            val stroke = 3.2.dp.toPx()
            val y1 = stroke / 2 + 2.dp.toPx()
            val y2 = size.height - stroke / 2 - 2.dp.toPx()
            drawLine(purple, androidx.compose.ui.geometry.Offset(stroke / 2, y1),
                androidx.compose.ui.geometry.Offset(size.width * 0.8f, y1), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(purple, androidx.compose.ui.geometry.Offset(stroke / 2, y2),
                androidx.compose.ui.geometry.Offset(size.width * 0.5f, y2), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}
