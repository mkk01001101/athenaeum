package com.stillwood.focus.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stillwood.focus.data.Store
import com.stillwood.focus.update.Release
import com.stillwood.focus.update.UpdatePhase
import com.stillwood.focus.update.Updater
import kotlinx.coroutines.launch

/** Settings card: the on/off switch, "Check now", and what the last check found. */
@Composable
fun UpdatesCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by Store.settings.collectAsStateWithLifecycle()
    val result by Updater.lastResult.collectAsStateWithLifecycle()
    val available by Updater.available.collectAsStateWithLifecycle()
    var checking by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Check for updates", fontWeight = FontWeight.SemiBold)
                    Text("When you open the app, look on GitHub for a newer version. " +
                        "You're on ${Updater.installedVersion(ctx)}.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(settings.updateCheck, { v -> Store.updateSettings { it.copy(updateCheck = v) } })
            }
            result?.let { Text(it, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
            Row(Modifier.padding(top = 8.dp)) {
                OutlinedButton(enabled = !checking, onClick = {
                    checking = true
                    scope.launch { Updater.check(ctx, force = true); checking = false }
                }) { Text(if (checking) "Checking…" else "Check now") }
                if (available != null) {
                    Spacer(Modifier.padding(4.dp))
                    OutlinedButton(onClick = { scope.launch { Updater.install(ctx, available!!) } }) {
                        Text("Update to ${available!!.version.trimStart('v')}")
                    }
                }
            }
        }
    }
}

/**
 * Checks on opening (when switched on) and offers a newer version. Never shown, and never installs, while a plant is
 * growing: installing restarts the app.
 */
@Composable
fun UpdatePrompt(sessionRunning: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by Store.settings.collectAsStateWithLifecycle()
    val available by Updater.available.collectAsStateWithLifecycle()
    val phase by Updater.phase.collectAsStateWithLifecycle()
    // whenever the app opens or you come back to it (the check itself waits 30 minutes between looks)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (settings.updateCheck) scope.launch { Updater.check(ctx) } }
    if (sessionRunning) return

    when (val p = phase) {
        is UpdatePhase.Downloading, UpdatePhase.Installing -> AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Updating Athenaeum") },
            text = {
                Column {
                    Text(if (p is UpdatePhase.Downloading) "Downloading…" else "Handing over to Android's installer…")
                    Spacer(Modifier.height(12.dp))
                    if (p is UpdatePhase.Downloading) LinearProgressIndicator({ p.progress }, Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
        )
        UpdatePhase.NeedsPermission -> AlertDialog(
            onDismissRequest = { Updater.clearError() },
            title = { Text("One-time permission") },
            text = { Text("To install updates, Android needs you to allow Athenaeum to install apps. Turn on \"Allow from this source\", then come back and tap Update again.") },
            confirmButton = { TextButton({ Updater.clearError(); Updater.openPermission(ctx) }) { Text("Open settings") } },
            dismissButton = { TextButton({ Updater.clearError() }) { Text("Not now") } },
        )
        is UpdatePhase.Failed -> AlertDialog(
            onDismissRequest = { Updater.clearError() },
            title = { Text("Update didn't install") },
            text = { Text(p.message) },
            confirmButton = { TextButton({ Updater.clearError() }) { Text("OK") } },
        )
        UpdatePhase.Idle -> available?.let { rel -> OfferDialog(rel, onUpdate = { scope.launch { Updater.install(ctx, rel) } }, onLater = { Updater.later(ctx) }) }
    }
}

@Composable
private fun OfferDialog(rel: Release, onUpdate: () -> Unit, onLater: () -> Unit) {
    // the release notes' bullet points, without markdown
    val notes = rel.notes.lines().map { it.trim() }.filter { it.startsWith("- ") }
        .map { "• " + it.removePrefix("- ").replace("**", "") }.take(6).joinToString("\n")
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text("Athenaeum ${rel.version.trimStart('v')} is available") },
        text = {
            Column {
                if (notes.isNotEmpty()) Text(notes, fontSize = 13.sp)
                Text("Your forest, coins and settings stay as they are.", fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
            }
        },
        confirmButton = { TextButton(onUpdate) { Text("Update") } },
        dismissButton = { TextButton(onLater) { Text("Later") } },
    )
}
