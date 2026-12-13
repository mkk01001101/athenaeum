package com.stillwood.focus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stillwood.focus.data.Achievements
import com.stillwood.focus.data.Session
import com.stillwood.focus.data.SpeciesCatalog
import com.stillwood.focus.data.Store

@Composable
fun AchievementsScreen() {
    val sessions by Store.sessions.collectAsStateWithLifecycle()
    val owned by Store.owned.collectAsStateWithLifecycle()
    val list = remember(sessions, owned) { Achievements.all(sessions, owned) }
    val earned = list.count { it.done }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("$earned of ${list.size} earned", color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator(progress = { earned / list.size.toFloat() }, Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        // earned first, then closest to done
        items(list.sortedWith(compareBy({ !it.done }, { -it.progress.toFloat() / it.goal }))) { a ->
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(20.dp)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(64.dp)
                        .background(
                            if (a.done) Brush.radialGradient(listOf(Color(a.color).copy(alpha = 0.35f), Color(a.color)))
                            else Brush.radialGradient(listOf(Color(0xFFEDEAF2), Color(0xFFC9C3D3))), CircleShape,
                        )
                        .border(3.dp, if (a.done) Color.White else Color(0xFFDAD5E2), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text(a.emoji, fontSize = 30.sp, modifier = Modifier.alpha(if (a.done) 1f else 0.35f)) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("${a.desc} (${a.unit(a.progress.coerceAtMost(a.goal))}/${a.unit(a.goal)})",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!a.done) LinearProgressIndicator(
                        progress = { (a.progress / a.goal.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
                // the reward: earned ones show it as collected
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        com.stillwood.focus.ui.CoinIcon(14.dp)
                        Text(" ${a.reward}", fontWeight = FontWeight.Bold, fontSize = 14.sp,
                            color = if (a.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    }
                    if (a.done) Text("✓ earned", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
            }
        }
    }
}

