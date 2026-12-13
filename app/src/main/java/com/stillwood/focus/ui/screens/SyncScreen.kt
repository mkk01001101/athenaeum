package com.stillwood.focus.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stillwood.focus.sync.Nearby
import com.stillwood.focus.sync.Sync
import java.text.DateFormat
import java.util.Date

/** Pair with your other device once, then keep both in sync over your Wi-Fi. */
@Composable
fun SyncScreen() {
    val ui by Sync.ui.collectAsStateWithLifecycle()
    LocalNetworkPermission()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            "Your phone and tablet share sessions, forest, coins, plants and tags. They talk to each other directly over " +
                "your Wi-Fi: no account, and nothing leaves your devices.",
            fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val peer = ui.peer
        if (peer == null) Pairing(ui.code, ui.nearby, ui.address, ui.busy) else Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Paired with ${peer.name}", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text(
                    if (ui.lastSync > 0) "Last synced ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ui.lastSync))}"
                    else "Not synced yet",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val here = ui.nearby.any { it.id == peer.id }
                Text(
                    if (here) "${peer.name} is open on this Wi-Fi." else "Open Athenaeum on ${peer.name} (same Wi-Fi) and it'll sync by itself.",
                    fontSize = 13.sp,
                )
                Button(onClick = { Sync.syncNow() }, enabled = !ui.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (ui.busy) "Syncing…" else "Sync now")
                }
                ManualAddress("Can't find it? Sync by address", ui.busy, needsCode = false) { host, port, _ -> Sync.syncWith(host, port) }
                TextButton(onClick = { Sync.unpair() }) { Text("Unpair") }
            }
        }
        if (ui.status.isNotEmpty()) Text(ui.status, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
        if (ui.address.isNotEmpty()) Text("This device: ${Sync.deviceName} · ${ui.address}", fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Pairing(code: String?, nearby: List<Nearby>, address: String, busy: Boolean) {
    var entering by remember { mutableStateOf<Nearby?>(null) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Pair a device", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            if (code != null) {
                Text("On your other device, open Settings → Sync devices, pick this device and type:", fontSize = 14.sp)
                Text(code.chunked(3).joinToString(" "), fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp,
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary)
                if (address.isNotEmpty()) Text("Or connect by address: $address", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { Sync.cancelCode() }) { Text("Cancel") }
            } else {
                Text("1. On one device, tap Show pairing code.", fontSize = 14.sp)
                Text("2. On the other, pick it below and type the code.", fontSize = 14.sp)
                OutlinedButton(onClick = { Sync.showCode() }, modifier = Modifier.fillMaxWidth()) { Text("Show pairing code") }
                Text("Devices on this Wi-Fi", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                if (nearby.isEmpty()) Text("Looking… open Athenaeum on the other device.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                nearby.forEach { n ->
                    Row(Modifier.fillMaxWidth().clickable { entering = n }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("📱  ${n.name}", Modifier.weight(1f))
                        Text("Pair", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                }
                ManualAddress("Not listed? Pair by address", busy, needsCode = true) { host, port, c -> Sync.pairWith(host, port, c) }
            }
        }
    }
    entering?.let { n ->
        var typed by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { entering = null },
            title = { Text("Pair with ${n.name}") },
            text = {
                Column {
                    Text("Type the code shown on ${n.name}.")
                    OutlinedTextField(typed, { typed = it.filter(Char::isDigit).take(6) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = { TextButton(enabled = typed.length == 6 && !busy, onClick = { Sync.pairWith(n.host, n.port, typed); entering = null }) { Text("Pair") } },
            dismissButton = { TextButton(onClick = { entering = null }) { Text("Cancel") } },
        )
    }
}

/** Typing the other device's address by hand, for networks where devices can't see each other. */
@Composable
private fun ManualAddress(label: String, busy: Boolean, needsCode: Boolean, go: (String, Int, String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var addr by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    TextButton(onClick = { open = !open }) { Text(label) }
    if (!open) return
    OutlinedTextField(addr, { addr = it.trim() }, label = { Text("Address, e.g. 192.168.1.20:47231") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
    if (needsCode) OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6) }, label = { Text("Code") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
    val host = addr.substringBeforeLast(':', addr)
    val port = addr.substringAfterLast(':', "").toIntOrNull() ?: com.stillwood.focus.sync.SyncProtocol.PORT
    Button(onClick = { go(host, port, code) }, enabled = !busy && host.isNotBlank() && (!needsCode || code.length == 6), modifier = Modifier.fillMaxWidth()) {
        Text(if (needsCode) "Pair" else "Sync")
    }
}

/**
 * Newer Android versions may ask before an app talks to other devices on the local network. If this one has that
 * permission, ask for it here.
 */
@Composable
private fun LocalNetworkPermission() {
    val ctx = LocalContext.current
    val perm = "android.permission.ACCESS_LOCAL_NETWORK"
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        val exists = Build.VERSION.SDK_INT >= 36 && runCatching { ctx.packageManager.getPermissionInfo(perm, 0) }.isSuccess
        if (exists && ContextCompat.checkSelfPermission(ctx, perm) != PackageManager.PERMISSION_GRANTED) runCatching { ask.launch(perm) }
    }
}
