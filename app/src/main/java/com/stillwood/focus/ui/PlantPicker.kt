package com.stillwood.focus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stillwood.focus.data.Category
import com.stillwood.focus.data.Species
import com.stillwood.focus.data.SpeciesCatalog
import com.stillwood.focus.data.Store
import com.stillwood.focus.data.Store.Unlock
import kotlinx.coroutines.launch

/** A labelled group of plants in the menu. [total]/[ownedCount] describe the whole colour family. */
private data class Section(val key: String, val title: String, val blurb: String, val plants: List<Species>, val ownedCount: Int, val total: Int)

/** A menu section: its title, a one-line description, and the plant groups it gathers together. */
private class Shelf(val title: String, val blurb: String, vararg val groups: String)

/** Real plants go in with the plants they're most like; everything else goes by its own group. */
private val REAL_HOME = mapOf(
    500 to "Woodland", 501 to "Woodland", 511 to "Woodland", 513 to "Woodland", 514 to "Woodland", 515 to "Woodland", 516 to "Woodland",
    502 to "Garden", 503 to "Garden", 504 to "Garden", 505 to "Garden", 510 to "Garden",
    506 to "Desert", 512 to "Rainforest",
)
private val GROUP_HOME = mapOf("Orchard & woodland" to "Woodland", "Alpine" to "Garden")
private fun shelfGroup(sp: Species) = REAL_HOME[sp.id] ?: GROUP_HOME[sp.group] ?: sp.group

/** The sections of the plant menu, in order. Related plant groups share a section to keep the list short. */
private val SHELVES = listOf(
    Shelf("Woodland & Orchard", "Oaks, pines, maples, cherry blossom and fruit trees", "Woodland"),
    Shelf("Garden & Meadow", "Sunflowers, roses, lavender, berries and tough alpine flowers", "Garden"),
    Shelf("Desert & Jungle", "Succulents, strange dry-land trees and giant rainforest leaves", "Desert", "Rainforest"),
    Shelf("Prehistoric & Carnivorous", "Living fossils, and plants that catch their own dinner", "Prehistoric", "Carnivorous"),
    Shelf("Water & Ocean", "Waterfalls, bubbles, tides, coral, kelp and pearls", "Water", "Ocean"),
    Shelf("Fire & Storm", "Embers and flame, lightning, tornadoes, hail and rainbows", "Fire", "Weather"),
    Shelf("Magic Plants", "Crystals, clockwork, dragons and storms", "Fantastical & magic"),
    Shelf("Alchemy & Perfume", "Flasks, elixirs, perfume bottles, rosewater and incense", "Alchemy", "Perfumery"),
    Shelf("Dream & Shadow", "Clouds, mist and sleepy blossoms, midnight leaves and eclipses", "Dream", "Shadow"),
    Shelf("Celestial & Cosmic", "Starlight, moonbeams, gyroscopes, orbits and floating stones", "Celestial", "Cosmic"),
    Shelf("Music Plants", "Treble clefs, gramophones, harps, chimes and gongs", "Music"),
    Shelf("Time & Travel", "Hourglasses, sundials and clocks, compasses, maps and lighthouses", "Time", "Navigation"),
    Shelf("Sweets & Bakery", "Lollipops, chocolate and jellybeans, sourdough, croissants and pastries", "Candy", "Bakery"),
    Shelf("Electric & Digital", "Magnets, Tesla coils, neon, pixels and circuits", "Electric", "Digital"),
    Shelf("Glass & Gems", "Prisms, stained glass, chandeliers, gold, pearls and jewels", "Prism", "Glass", "Jewels"),
    Shelf("Playroom", "Toys, puppets, carousels, yarn and patchwork", "Toys", "Theatre", "Textile"),
    Shelf("Books & Photographs", "Ink, quills and old books, cameras, film and scrapbooks", "Scholar", "Photography"),
    Shelf("Clay & Stone", "Porcelain, kintsugi, terracotta, cottages, cathedrals and bridges", "Ceramics", "Architecture"),
    Shelf("Cat Plants", "Every one comes with a sleepy cat or two", "Cat plants"),
    Shelf("Legendary", "Prizes for your total hours of focus", "Legendary"),
)

/**
 * Slide-up sheet listing every species. Owned ones are picked with a tap; others can be bought right here.
 * Drag the top edge down (or tap outside) to close.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlantPickerSheet(selectedId: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val coins by Store.coins.collectAsStateWithLifecycle()
    val owned by Store.owned.collectAsStateWithLifecycle()
    Store.sessions.collectAsStateWithLifecycle() // milestone progress
    val gridState = rememberLazyGridState()
    var buying by remember { mutableStateOf<Species?>(null) }
    val gridHeight = (LocalConfiguration.current.screenHeightDp * 0.56f).dp

    fun pickAndClose(id: Int) {
        onPick(id)
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    // Your plants on top, then every colour family in catalogue order (owned ones are already shown above)
    val sections = buildList {
        // in the order you got them
        val mine = owned.mapNotNull { id -> SpeciesCatalog.all.firstOrNull { it.id == id } }
        add(Section("mine", "Your Plants", "Tap one to plant it", mine, mine.size, mine.size))
        // seasonal plants you don't own only show up while they're in season
        // every group a shelf doesn't name still gets its own section at the end
        val shelved = SHELVES.flatMap { it.groups.toList() }.toSet()
        val shelves = SHELVES + SpeciesCatalog.all.map { shelfGroup(it) }.distinct().filter { it !in shelved }.map { Shelf(it, "", it) }
        shelves.forEach { shelf ->
            val all = SpeciesCatalog.all.filter { shelfGroup(it) in shelf.groups }
            // cheapest first (legendary prizes by the focus hours they need)
            val rest = all.filter { it.id !in owned && it.inSeason() }.sortedWith(compareBy({ it.price }, { it.milestoneHours }))
            if (rest.isNotEmpty()) add(
                Section(shelf.title, shelf.title, shelf.blurb, rest, all.count { it.id in owned }, all.count { it.id in owned || it.inSeason() })
            )
        }
    }
    // Grid index of each section header, for the jump chips
    val headerIndex = buildMap {
        var i = 0
        sections.forEach { sec -> put(sec.key, i); i += 1 + sec.plants.size }
    }

    var filter by remember { mutableStateOf(PickFilter.ALL) }
    var filterMenu by remember { mutableStateOf(false) }
    // My Plants first, then everything else in groups separated by thin dividers (like a shop shelf)
    val more = sections.drop(1).map { sec -> sec.copy(plants = sec.plants.filter { filter.matches(it, coins) }) }.filter { it.plants.isNotEmpty() }
    val mine = sections.first()
    val firstMoreIndex = 1 + mine.plants.size // after the My Plants spacer + its items
    val title by remember { derivedStateOf { if (gridState.firstVisibleItemIndex >= firstMoreIndex) "More Plants" else "My Plants" } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        // only the header closes the sheet when dragged down; the grid below scrolls freely
        Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 22.dp, bottom = 6.dp)) {
            CoinPill(coins, Modifier.align(Alignment.CenterStart), tinted = true)
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
            Box(Modifier.align(Alignment.CenterEnd)) {
                IconButton(onClick = { filterMenu = true },
                    modifier = Modifier.background(if (filter == PickFilter.ALL) Color.Transparent else MaterialTheme.colorScheme.primaryContainer, CircleShape)) {
                    FilterIcon(MaterialTheme.colorScheme.onSurface)
                }
                DropdownMenu(expanded = filterMenu, onDismissRequest = { filterMenu = false }) {
                    PickFilter.entries.forEach { f ->
                        DropdownMenuItem(
                            text = { Text(f.label, fontWeight = if (f == filter) FontWeight.Bold else FontWeight.Normal) },
                            onClick = { filter = f; filterMenu = false; scope.launch { gridState.scrollToItem(firstMoreIndex.coerceAtMost(firstMoreIndex)) } },
                        )
                    }
                }
            }
        }
        LazyVerticalGrid(
            GridCells.Fixed(3),
            Modifier.fillMaxWidth().height(gridHeight).nestedScroll(KeepSheetOpen).thinScrollbar(gridState),
            state = gridState,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "top", span = { GridItemSpan(maxLineSpan) }) { SectionLabel(mine) }
            items(mine.plants, key = { "m${it.id}" }) { sp -> PlantCell(sp, sp.id == selectedId) { pickAndClose(sp.id) } }
            more.forEach { sec ->
                item(key = "div-${sec.key}", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        SectionLabel(sec)
                    }
                }
                items(sec.plants, key = { it.id }) { sp -> PlantCell(sp, false) { buying = sp } }
            }
            if (more.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Nothing here for this filter right now.", textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
            }
        }
    }

    buying?.let { sp ->
        val u = Store.unlockState(sp)
        val canGet = (u is Unlock.Buy && u.affordable) || (u is Unlock.Milestone && u.reached && !sp.legendary)
        AlertDialog(
            onDismissRequest = { buying = null },
            icon = { PlantCanvas(sp, 1f, false, Modifier.size(140.dp)) },
            title = { Text(sp.name) },
            text = {
                Text(
                    when (u) {
                        Unlock.Owned -> ""
                        is Unlock.Buy -> if (u.affordable) "Unlock for ${u.price} coins? You have $coins."
                        else "Costs ${u.price} coins — you have $coins. Keep focusing!"
                        is Unlock.OutOfSeason -> "A limited seasonal plant, available ${u.label} each year."
                        is Unlock.Milestone -> if (sp.legendary) "A legendary prize, given automatically at ${u.hoursNeeded} hours of focus."
                        else if (u.reached) "You've focused ${u.hoursNeeded}+ hours. It's yours to claim!"
                        else "Unlocks at ${u.hoursNeeded} hours of focus (you have %.1f).".format(Store.totalFocusHours())
                    },
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                if (canGet) Button(onClick = { if (Store.acquire(sp)) { buying = null; pickAndClose(sp.id) } }) {
                    Text(if (u is Unlock.Buy) "Buy for ${u.price}" else "Claim")
                } else TextButton(onClick = { buying = null }) { Text("OK") }
            },
            dismissButton = { if (canGet) TextButton(onClick = { buying = null }) { Text("Not now") } },
        )
    }
}

private enum class PickFilter(val label: String) {
    ALL("All plants"), TREES("Trees"), SHRUBS("Shrubs & succulents"), FLOWERS("Flowers"), SEASONAL("In season now"), AFFORDABLE("I can afford");

    fun matches(sp: Species, coins: Int) = when (this) {
        ALL -> true
        TREES -> sp.category == Category.TREE
        SHRUBS -> sp.category == Category.SHRUB
        FLOWERS -> sp.category == Category.FLOWER
        SEASONAL -> sp.seasonal
        AFFORDABLE -> !sp.palette.milestone && sp.price <= coins
    }
}

/** Three stacked lines, shortest at the bottom. */
@Composable
private fun FilterIcon(col: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(22.dp, 16.dp)) {
        val s = 2.dp.toPx()
        listOf(1f, 0.68f, 0.36f).forEachIndexed { i, f ->
            val y = s / 2 + i * (size.height - s) / 2
            val x0 = size.width * (1f - f) / 2
            drawLine(col, androidx.compose.ui.geometry.Offset(x0, y), androidx.compose.ui.geometry.Offset(size.width - x0, y), s, androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

/** One plant in the grid: picture, name, and its price or status underneath. */
@Composable
private fun PlantCell(sp: Species, selected: Boolean, onClick: () -> Unit) {
    val u = Store.unlockState(sp)
    Column(
        Modifier.clip(RoundedCornerShape(18.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlantCanvas(sp, 1f, false, Modifier.size(84.dp).alpha(if (u is Unlock.Owned) 1f else 0.8f))
        Text(sp.name, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 15.sp, modifier = Modifier.padding(top = 2.dp))
        when (u) {
            Unlock.Owned -> if (selected) Text("Selected", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            is Unlock.Buy -> Row(verticalAlignment = Alignment.CenterVertically) {
                CoinIcon(12.dp)
                Text(" ${u.price}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = if (u.affordable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            is Unlock.OutOfSeason -> Text(u.label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            is Unlock.Milestone -> Text(if (u.reached) "Claim!" else "🔒 ${u.hoursNeeded}h focus", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A section's title with how many of it you own, and its one-line description. */
@Composable
private fun SectionLabel(sec: Section) {
    Column(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(sec.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (sec.key != "mine") Text("${sec.ownedCount}/${sec.total} owned", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (sec.blurb.isNotEmpty()) Text(sec.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A slim bar on the right edge showing how far through the list you are. */
private fun Modifier.thinScrollbar(state: androidx.compose.foundation.lazy.grid.LazyGridState): Modifier = drawWithContent {
    drawContent()
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo
    if (total == 0 || visible.isEmpty() || visible.size >= total) return@drawWithContent
    // how far down: the first visible row, plus how much of it has scrolled off
    val first = visible.first()
    val rowH = first.size.height.coerceAtLeast(1)
    val pos = (state.firstVisibleItemIndex + state.firstVisibleItemScrollOffset.toFloat() / rowH) / total
    val frac = visible.size.toFloat() / total
    val thumbH = (size.height * frac).coerceAtLeast(28.dp.toPx())
    val y = ((size.height - thumbH) * (pos / (1f - frac).coerceAtLeast(0.0001f))).coerceIn(0f, size.height - thumbH)
    val w = 3.dp.toPx()
    drawRoundRect(
        androidx.compose.ui.graphics.Color(0x66574A7A),
        topLeft = androidx.compose.ui.geometry.Offset(size.width - w - 2.dp.toPx(), y),
        size = androidx.compose.ui.geometry.Size(w, thumbH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2),
    )
}
