package com.classicmoments.studio

import android.app.Activity
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.classicmoments.albums.AlbumMedia
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun PhotoExportActions(media: AlbumMedia, file: File?, enabled: Boolean) {
    MediaExportActions(media, file, enabled)
}

@Composable
internal fun MediaExportActions(media: AlbumMedia, file: File?, enabled: Boolean) {
    val kind = if (media.isVideo) "video" else "photo"
    val title = if (media.isVideo) "Video" else "Photo"
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember(media.id) { mutableStateOf(false) }
    var message by remember(media.id) { mutableStateOf<String?>(null) }
    var failed by remember(media.id) { mutableStateOf(false) }
    fun perform(success: String, action: suspend () -> Unit) {
        if (busy) return
        busy = true; message = null; failed = false
        scope.launch {
            try { action(); message = success }
            catch (error: CancellationException) { throw error }
            catch (_: Exception) { failed = true; message = "$title export failed. Check storage and try again." }
            finally { busy = false }
        }
    }
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri != null && file != null) perform("$title saved to the selected folder.") {
                withContext(Dispatchers.IO) {
                    try { if (media.isVideo) VideoExport.write(context, file, uri) else PhotoExport.write(context, file, uri) }
                    catch (error: Exception) {
                        runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
                        throw error
                    }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(modifier = Modifier.weight(1f), enabled = enabled && !busy && file?.isFile == true, onClick = {
            if (Build.VERSION.SDK_INT >= 29) perform("Saved to ${if (media.isVideo) "Movies" else "Pictures"}/Classic Moments Studio.") {
                withContext(Dispatchers.IO) {
                    if (media.isVideo) VideoExport.saveToGallery(context, file!!, media) else PhotoExport.saveToGallery(context, file!!, media)
                }
            } else {
                try {
                    destination.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE); type = media.mimeType
                        putExtra(Intent.EXTRA_TITLE, PhotoExport.name(media))
                    })
                } catch (_: Exception) { failed = true; message = "No folder picker is available." }
            }
        }) { Text(if (Build.VERSION.SDK_INT >= 29) "Save to gallery" else "Save $kind") }
        OutlinedButton(modifier = Modifier.weight(1f), enabled = enabled && !busy && file?.isFile == true, onClick = {
            perform("Share sheet opened.") {
                val intent = withContext(Dispatchers.IO) {
                    if (media.isVideo) VideoExport.share(context, file!!, media) else PhotoExport.share(context, file!!, media)
                }
                context.startActivity(Intent.createChooser(intent, "Share $kind"))
            }
        }) { Text("Share $kind") }
    }
    if (busy) Text("Preparing $kind…", style = MaterialTheme.typography.bodySmall)
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall,
        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
}
