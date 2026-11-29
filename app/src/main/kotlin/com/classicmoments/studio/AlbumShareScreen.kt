package com.classicmoments.studio

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.classicmoments.albums.Album
import com.classicmoments.albums.AlbumMedia
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun AlbumShareScreen(album: Album, mediaFile: (AlbumMedia) -> File?, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable(album.id) { mutableStateOf(arrayListOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val chosen = album.media.filter { it.id in selected }
    Dialog(onDismissRequest = { job?.cancel(); onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Share album memories", style = MaterialTheme.typography.headlineSmall)
                Text("Choose photos/videos or select all. Recipients can open the files without this app. Their app may limit attachment counts, sizes or formats.")
                Row {
                    TextButton(enabled = !busy, onClick = { selected = ArrayList(album.media.map { it.id }) }) { Text("Select all") }
                    TextButton(enabled = !busy, onClick = { selected = arrayListOf() }) { Text("Clear selection") }
                }
                Text("${chosen.size} selected")
                LazyColumn(Modifier.weight(1f)) {
                    items(album.media, key = { it.id }) { media ->
                        val checked = media.id in selected
                        Row(Modifier.fillMaxWidth().toggleable(checked, enabled = !busy, role = Role.Checkbox) {
                            selected = ArrayList(selected).apply { if (it) add(media.id) else remove(media.id) }
                        }.padding(vertical = 12.dp)) {
                            Checkbox(checked, onCheckedChange = null)
                            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                Text(media.displayName)
                                Text(if (media.isVideo) "Video" else "Photo", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Preparing copies...") }
                message?.let { Text(it) }
                Button(enabled = chosen.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                    val snapshot = chosen.toList()
                    busy = true; message = null
                    job = scope.launch {
                        try {
                            val files = snapshot.map { it to (mediaFile(it) ?: error("A selected private copy is missing.")) }
                            val intent = AlbumShare.prepare(context, files)
                            context.startActivity(Intent.createChooser(intent, "Share selected memories"))
                            message = "Share sheet opened. Complete sending in the receiving app."
                        } catch (error: CancellationException) { throw error }
                        catch (error: Exception) { message = error.message ?: "Cannot prepare sharing. Try fewer files." }
                        finally { busy = false }
                    }
                }) { Text("Share selected (${chosen.size})") }
                TextButton(onClick = { job?.cancel(); onClose() }) { Text(if (busy) "Cancel" else "Close sharing") }
            }
        }
    }
}
