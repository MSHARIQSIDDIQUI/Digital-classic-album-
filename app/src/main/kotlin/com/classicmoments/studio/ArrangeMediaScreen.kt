package com.classicmoments.studio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.classicmoments.albums.Album
import com.classicmoments.albums.AlbumMedia
import java.io.File

@Composable
fun ArrangeMediaScreen(album: Album, busy: Boolean, error: String?, mediaFile: (AlbumMedia) -> File?,
    onSave: (List<String>) -> Boolean, onRetry: () -> Unit, onClose: () -> Unit) {
    var order by rememberSaveable(album.id) { mutableStateOf<List<String>>(album.media.map { it.id }) }
    var submitted by rememberSaveable(album.id) { mutableStateOf(false) }
    var discarding by rememberSaveable { mutableStateOf(false) }
    val persisted = album.media.map { it.id }
    val valid = order.size == persisted.size && order.toSet() == persisted.toSet()
    val changed = order != persisted
    val byId = album.media.associateBy { it.id }
    LaunchedEffect(submitted, busy, error, persisted) {
        if (submitted && !busy) {
            if (error == null && order == persisted) onClose()
            else if (error != null || !valid) submitted = false
        }
    }
    fun close() { if (!busy && !submitted) { if (changed) discarding = true else onClose() } }
    fun move(index: Int, delta: Int) {
        val destination = index + delta
        if (busy || submitted || !valid || destination !in order.indices) return
        order = order.toMutableList().apply { add(destination, removeAt(index)) }.toList()
    }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BackHandler { close() }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Arrange media", style = MaterialTheme.typography.headlineSmall)
                Text(album.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                Text("Move items into your story sequence, then save. Your selected cover stays unchanged.",
                    style = MaterialTheme.typography.bodySmall)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!valid) Text("Album contents changed. Close and reopen arrangement before saving.", color = MaterialTheme.colorScheme.error)
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetry, enabled = !busy) { Text("Retry loading") }
                }
                LazyColumn(Modifier.weight(1f).testTag("arrange-list"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(order, key = { _, id -> id }) { index, id ->
                        byId[id]?.let { media ->
                            Card(Modifier.fillMaxWidth().testTag("order-row-$id")) {
                                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    AsyncImage(model = mediaFile(media), contentDescription = media.displayName,
                                        contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("Item ${index + 1} of ${order.size}", style = MaterialTheme.typography.labelLarge,
                                            modifier = Modifier.testTag("position-$id"))
                                        Text(media.displayName, maxLines = 2)
                                        Text(if (media.isVideo) "Video" else "Photo", style = MaterialTheme.typography.bodySmall)
                                        if (album.coverMediaId == id) Text("Album cover", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                Row(Modifier.padding(horizontal = 8.dp)) {
                                    TextButton(onClick = { move(index, -1) }, enabled = !busy && !submitted && valid && index > 0,
                                        modifier = Modifier.testTag("earlier-$id").semantics {
                                            contentDescription = "Move ${media.displayName}, item ${index + 1}, earlier"
                                        }) { Text("Move earlier") }
                                    TextButton(onClick = { move(index, 1) }, enabled = !busy && !submitted && valid && index < order.lastIndex,
                                        modifier = Modifier.testTag("later-$id").semantics {
                                            contentDescription = "Move ${media.displayName}, item ${index + 1}, later"
                                        }) { Text("Move later") }
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { close() }, enabled = !busy && !submitted) { Text("Cancel arrangement") }
                    Button(enabled = !busy && !submitted && error == null && changed && valid, onClick = {
                        submitted = onSave(order.toList())
                    }) { Text("Save order") }
                }
            }
        }
        if (discarding) AlertDialog(onDismissRequest = { discarding = false }, title = { Text("Discard order changes?") },
            text = { Text("The saved album sequence will stay unchanged.") },
            confirmButton = { TextButton(onClick = { discarding = false; onClose() }) { Text("Discard changes") } },
            dismissButton = { TextButton(onClick = { discarding = false }) { Text("Keep arranging") } })
    }
}
