package com.classicmoments.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.classicmoments.albums.Album
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun AlbumBackupScreen(album: Album?, state: AlbumState, onWrite: (String, String) -> Boolean,
    onRestore: (String) -> Boolean, onCancel: () -> Unit, onOpen: (String) -> Unit, onClose: () -> Unit) {
    var targetAlbumId by rememberSaveable { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val status = state.backup
    val enabled = !state.busy && state.error == null
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val id = targetAlbumId; targetAlbumId = null
        if (uri != null && id != null && !onWrite(id, uri.toString())) message = "Could not start backup. Check the album status and try again."
    }
    val source = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !onRestore(uri.toString())) message = "Could not start restore. Retry loading your albums first."
    }
    Dialog(onDismissRequest = { if (!state.busy) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        DisposableEffect(view, state.busy) {
            val previous = view.keepScreenOn; if (state.busy) view.keepScreenOn = true
            onDispose { view.keepScreenOn = previous }
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Backup & restore", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    TextButton(enabled = !state.busy, onClick = onClose) { Text("Close backup") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("KEEP A COPY OF YOUR MEMORIES", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text("A portable backup includes the album's saved photos, videos, music, order, cover and presentation settings.")
                    if (album != null) Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(album.title, style = MaterialTheme.typography.titleLarge)
                            Text("${album.media.size} media files" + if (album.music != null) " and album music" else "")
                            Text("Save a .cmsalbum.zip file outside app storage, such as Downloads, an external drive or a document provider you trust.")
                            Button(enabled = enabled, modifier = Modifier.fillMaxWidth(), onClick = {
                                targetAlbumId = album.id; message = null
                                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
                                try { destination.launch("ClassicMoments_$stamp.cmsalbum.zip") }
                                catch (_: Exception) { targetAlbumId = null; message = "No backup destination picker is available." }
                            }) { Text("Save album backup") }
                        }
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Restore as a new album", style = MaterialTheme.typography.titleLarge)
                            Text("Choose a Classic Moments backup. Files and checksums are verified before a separate album is saved. Existing albums are kept.")
                            OutlinedButton(enabled = enabled, modifier = Modifier.fillMaxWidth(), onClick = {
                                message = null
                                try { source.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
                                catch (_: Exception) { message = "No backup file picker is available." }
                            }) { Text("Choose backup to restore") }
                        }
                    }
                    Text("Keep this app open while copying. Restore needs temporary space for the backup file plus its restored media. Process interruption is not resumable; retry from the original backup.", style = MaterialTheme.typography.bodySmall)
                    Text("Backups are not password protected. They contain private media and should be stored somewhere you trust. Temporary editing drafts, generator references and unfinished captures are not included.", style = MaterialTheme.typography.bodySmall)
                    Text("Format limits: 10,000 media items, 32 GB of album data, 500 MB per media file and 50 MB of music. These protect backup processing and do not set your album capacity.", style = MaterialTheme.typography.bodySmall)
                    Text("If export is canceled or fails, an incomplete file can remain with providers that do not support deletion. Remove that file before retrying.", style = MaterialTheme.typography.bodySmall)
                }
                if (state.busy) {
                    Text(status.progress?.phase ?: status.operation ?: "Preparing backup...")
                    val fraction = status.progress?.fraction
                    if (fraction != null) {
                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                        Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                    } else LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(enabled = status.canCancel, onClick = onCancel) { Text("Cancel operation") }
                }
                (message ?: status.message ?: state.error)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                status.restoredAlbumId?.let { id -> Button(enabled = !state.busy, modifier = Modifier.fillMaxWidth(), onClick = { onOpen(id) }) { Text("Open restored album") } }
            }
        }
    }
}
