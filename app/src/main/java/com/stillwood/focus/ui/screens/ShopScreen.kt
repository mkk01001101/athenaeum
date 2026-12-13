package com.stillwood.focus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import com.stillwood.focus.data.MILESTONES
import com.stillwood.focus.ui.StagePlant
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import com.stillwood.focus.ui.PlantCanvas

private enum class Filter(val label: String) { ALL("All"), TREES("Trees"), SHRUBS("Shrubs"), FLOWERS("Flowers"), SEASONAL("Seasonal"), MILESTONE("Milestone"), LEGENDARY("Legendary"), OWNED("Owned") }

@Composable
fun ShopScreen() {
    // Recompose on coin / ownership / session changes
    val coins by Store.coins.collectAsStateWithLifecycle()
    val owned by Store.owned.collectAsStateWithLifecycle()
    Store.sessions.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(Filter.ALL) }
    var selected by remember { mutableStateOf<Species?>(null) }

    val list = SpeciesCatalog.all.filter { it.id in owned || it.inSeason() }.filter {
        when (filter) {
            Filter.ALL -> true
            Filter.TREES -> it.category == Category.TREE
            Filter.SHRUBS -> it.category == Category.SHRUB
            Filter.FLOWERS -> it.category == Category.FLOWER
            Filter.SEASONAL -> it.seasonal
            Filter.MILESTONE -> it.palette.milestone && !it.legendary
            Filter.LEGENDARY -> it.legendary
            Filter.OWNED -> it.id in owned
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        Text("${owned.size} of ${SpeciesCatalog.all.size} species collected", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Filter.entries) { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) }) }
        }
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(
            GridCells.Adaptive(104.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { PrizeLadder() }
            items(list, key = { it.id }) { sp ->
                val u = Store.unlockState(sp)
                Column(
                    Modifier.background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp))
                        .clickable { selected = sp }.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val dim = u is Unlock.OutOfSeason || (u is Unlock.Milestone && !u.reached)
                    PlantCanvas(sp, 1f, false, Modifier.size(80.dp).alpha(if (dim) 0.45f else 1f))
                    Text(sp.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
                    if (u is Unlock.Buy) CoinAmount(u.price, 12)
                    else Text(
                        unlockLabel(u), fontSize = 11.sp,
                        color = if (u is Unlock.Owned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    selected?.let { sp ->
        val u = Store.unlockState(sp)
        AlertDialog(
            onDismissRequest = { selected = null },
            icon = { PlantCanvas(sp, 1f, false, Modifier.size(120.dp)) },
            title = { Text(sp.name) },
            text = {
                Text(
                    when (u) {
                        Unlock.Owned -> "Already in your collection. Pick it on the Focus screen."
                        is Unlock.Buy -> if (u.affordable) "Unlock for ${u.price} coins? You have $coins."
                        else "Costs ${u.price} coins — you have $coins. Keep focusing!"
                        is Unlock.OutOfSeason -> "A limited seasonal species. Available ${u.label} each year."
                        is Unlock.Milestone -> if (sp.legendary) "A legendary prize — granted automatically when you reach ${u.hoursNeeded} hours of healthy focus (you have %.1f).".format(Store.totalFocusHours())
                        else if (u.reached) "You've focused ${u.hoursNeeded}+ hours. Claim it!"
                        else "Grow ${u.hoursNeeded} hours of healthy focus to unlock (you have %.1f).".format(Store.totalFocusHours())
                    },
                    textAlign = TextAlign.Center,
                )
            },
            confirmButton = {
                val canGet = (u is Unlock.Buy && u.affordable) || (u is Unlock.Milestone && u.reached)
                if (canGet) TextButton(onClick = { Store.acquire(sp); selected = null }) {
                    Text(if (u is Unlock.Buy) "Unlock" else "Claim")
                } else TextButton(onClick = { selected = null }) { Text("OK") }
            },
            dismissButton = {
                if (u is Unlock.Buy && u.affordable) TextButton(onClick = { selected = null }) { Text("Not now") }
            },
        )
    }
}

private fun unlockLabel(u: Unlock) = when (u) {
    Unlock.Owned -> "Owned"
    is Unlock.Buy -> "${u.price} coins"
    is Unlock.OutOfSeason -> "Season: ${u.label}"
    is Unlock.Milestone -> if (u.reached) "Claim!" else "${u.hoursNeeded}h focus"
}

/** Big prizes for total focus hours: coin jackpots and legendary trees. */
@Composable
private fun PrizeLadder() {
    val claimed by Store.claimedMilestones.collectAsStateWithLifecycle()
    val hours = Store.totalFocusHours()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("🏆 Focus prizes", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("You've grown %.1f hours of healthy focus.".format(hours), fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            MILESTONES.forEach { m ->
                val got = m.hours in claimed
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        if (m.speciesId != null) StagePlant(SpeciesCatalog.byId(m.speciesId), com.stillwood.focus.data.MAX_STAGE, false,
                            Modifier.fillMaxSize().alpha(if (got) 1f else 0.5f), ground = false)
                        else Text(if (got) "🏆" else "🔒", fontSize = 24.sp)
                    }
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("${m.hours} h · ${m.title}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (m.speciesId != null) Text("Legendary tree + ", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            CoinAmount(m.coins, 12)
                        }
                        if (!got) LinearProgressIndicator(
                            progress = { (hours / m.hours).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                    }
                    if (got) Text("Won", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

/** Coin symbol followed by the amount, e.g. ● 250. */
@Composable
fun CoinAmount(amount: Int, size: Int = 13) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        com.stillwood.focus.ui.CoinIcon(size.dp)
        Text(" $amount", fontSize = size.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
