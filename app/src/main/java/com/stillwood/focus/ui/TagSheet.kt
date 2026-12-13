package com.stillwood.focus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stillwood.focus.data.Store
import com.stillwood.focus.data.TAG_PALETTE
import kotlinx.coroutines.launch

/** Coloured dot used wherever a tag is shown. */
@Composable
fun TagDot(tag: String, size: Int = 12) {
    Box(Modifier.size(size.dp).background(Color(Store.tagColor(tag)), CircleShape))
}

/**
 * The list of tags as glassy pills: tap a pill to pick it ([selected] gets a white outline), the pencil to edit
 * name/colour or delete, and "+ New tag" at the bottom.
 */
@Composable
fun TagList(selected: String?, onPick: ((String) -> Unit)?, modifier: Modifier = Modifier) {
    val settings by Store.settings.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        settings.tags.forEach { t ->
            val sel = t == selected
            Row(
                Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(30.dp))
                    .background(Color.White.copy(alpha = if (sel) 0.5f else 0.28f))
                    .border(if (sel) 2.5.dp else 1.dp, Color.White.copy(alpha = if (sel) 1f else 0.55f), RoundedCornerShape(30.dp))
                    .then(if (onPick != null) Modifier.clickable { onPick(t) } else Modifier)
                    .padding(start = 22.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TagDot(t, 14)
                Text(t, Modifier.weight(1f).padding(start = 14.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface)
                IconButton(onClick = { editing = t }) {
                    Icon(Icons.Default.Edit, "Edit $t", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        TextButton(onClick = { creating = true }, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)) {
            Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.onSurface)
            Text("  New tag", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface)
        }
    }

    editing?.let { t ->
        TagEditDialog(
            initialName = t, initialColor = Store.tagColor(t), canDelete = settings.tags.size > 1,
            onSave = { name, color -> Store.editTag(t, name, color); editing = null },
            onDelete = { Store.deleteTag(t); editing = null },
            onDismiss = { editing = null },
        )
    }
    if (creating) TagEditDialog(
        initialName = "", initialColor = TAG_PALETTE[settings.tags.size % TAG_PALETTE.size], canDelete = false,
        onSave = { name, color -> Store.addTag(name, color); creating = false; onPick?.invoke(name) },
        onDelete = {}, onDismiss = { creating = false },
    )
}

@Composable
private fun TagEditDialog(
    initialName: String, initialColor: Long, canDelete: Boolean,
    onSave: (String, Long) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit,
) {
    val tags = Store.settings.collectAsStateWithLifecycle().value.tags
    var name by remember { mutableStateOf(initialName) }
    var color by remember { mutableLongStateOf(initialColor) }
    var confirmDelete by remember { mutableStateOf(false) }
    val clean = name.trim()
    val clash = clean != initialName && clean in tags

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialName.isEmpty()) "New tag" else "Edit tag") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    name, { name = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true,
                    isError = clash, supportingText = { if (clash) Text("You already have a tag with that name") },
                )
                Text("Colour", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
                LazyVerticalGrid(GridCells.Fixed(6), Modifier.height(100.dp), userScrollEnabled = false,
                    verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(TAG_PALETTE) { c ->
                        Box(
                            Modifier.aspectRatio(1f).clip(CircleShape).background(Color(c))
                                .border(if (c == color) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                .clickable { color = c },
                            contentAlignment = Alignment.Center,
                        ) { if (c == color) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                    }
                }
                if (canDelete) TextButton(onClick = { confirmDelete = true }, Modifier.padding(top = 4.dp)) {
                    Text("Delete tag", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(clean, color) }, enabled = clean.isNotEmpty() && !clash) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete \"$initialName\"?") },
        text = { Text("It disappears from your tag list. Sessions you already recorded keep their label.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep") } },
    )
}

/** Slide-up tag picker used on the home screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagPickerSheet(selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, dragHandle = null, containerColor = MaterialTheme.colorScheme.surface) {
        Text("Tag", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 4.dp))
        TagList(
            selected,
            onPick = { t -> onPick(t); scope.launch { state.hide() }.invokeOnCompletion { onDismiss() } },
            modifier = Modifier.nestedScroll(KeepSheetOpen).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        )
    }
}

/** Slide-up editor for the session title; the system keyboard opens with it and "Done" closes it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TitleSheet(title: String, onChange: (String) -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun close() { scope.launch { state.hide() }.invokeOnCompletion { onDismiss() } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, dragHandle = null, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 28.dp).imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Session Title", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(20.dp))
            TextField(
                value = title, onValueChange = { onChange(it.take(60)) },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text("e.g., Math Chapter 2") },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { close() }),
            )
        }
    }
}

/**
 * Put on a scrolling list inside a bottom sheet: it soaks up any scroll or fling the list itself doesn't use, so
 * scrolling (even past the top) never drags or closes the sheet. The sheet still closes when dragged by its header.
 */
val KeepSheetOpen = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
    override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset,
        source: androidx.compose.ui.input.nestedscroll.NestedScrollSource) = available
    override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity) = available
}
