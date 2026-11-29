package com.classicmoments.studio

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.classicmoments.albums.AlbumMedia
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

@Composable
internal fun AudioExtractionScreen(media: AlbumMedia, source: File?, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var resultName by rememberSaveable(media.id) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Int?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val result = resultName.takeIf { it.isNotEmpty() }?.let { AudioExtraction.file(context, it) }?.takeIf { it.isFile }
    fun close() {
        if (busy || saving) return
        result?.let { scope.launch(NonCancellable + Dispatchers.IO) { it.delete() } }
        onClose()
    }
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { answer ->
        val uri = answer.data?.data
        if (answer.resultCode == Activity.RESULT_OK && uri != null && result != null) {
            saving = true; message = null
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        try { PhotoExport.write(context, result, uri) }
                        catch (error: Exception) {
                            runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
                            throw error
                        }
                    }
                    message = "Audio saved. In Video editor, choose this M4A file from the folder you selected."
                } catch (error: CancellationException) { throw error }
                catch (_: Exception) { message = "Could not save audio. Check the destination and try again." }
                finally { saving = false }
            }
        }
    }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                Text("Extract audio", style = MaterialTheme.typography.headlineSmall)
                TextButton(enabled = !busy && !saving, onClick = { close() }) { Text("Close extraction") }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(media.displayName, style = MaterialTheme.typography.titleMedium)
                    Text("Extract this video's sound into an M4A file. Listen to the result, then save it to a folder such as Downloads. Your video stays unchanged.")
                    Text("To use only a section, open a saved trimmed copy first. M4A output is limited to 50 MB. You can choose the saved M4A later in Video editor.")
                    Text("Keep this screen open until extraction finishes. If interrupted, tap Extract audio file again. Save your M4A before closing.", style = MaterialTheme.typography.bodySmall)
                    message?.let { Text(it) }
                    if (result != null) {
                        Text("M4A ready · ${result.length() / 1024} KB")
                        ExtractedAudioPreview(result, enabled = !saving)
                    } else if (resultName.isNotEmpty()) Text("Temporary audio is unavailable. Extract it again.")
                }
                if (busy) {
                    Text(progress?.let { "Extracting: $it%" } ?: "Preparing audio…")
                    if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator(progress = { (progress ?: 0) / 100f }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = { job?.cancel() }) { Text("Cancel extraction") }
                }
                if (saving) Text("Saving audio…")
                if (result == null) Button(enabled = !busy && !saving && source?.isFile == true, modifier = Modifier.fillMaxWidth(), onClick = {
                    busy = true; progress = null; message = null
                    job = scope.launch {
                        var generated: File? = null
                        var accepted = false
                        try {
                            val extracted = AudioExtraction.extract(context.applicationContext, source!!) { progress = it }
                                .also { generated = it }
                            resultName = extracted.name; accepted = true
                            message = "Audio extracted. Listen, then save your M4A file."
                        } catch (error: CancellationException) { message = "Extraction canceled. Video unchanged."; throw error }
                        catch (error: AudioExtractionException) { message = error.message }
                        catch (_: Exception) { message = "Could not extract audio. Check storage and video support, then try again." }
                        finally {
                            if (!accepted) withContext(NonCancellable + Dispatchers.IO) { generated?.delete() }
                            busy = false
                        }
                    }
                }) { Text("Extract audio file") }
                else Button(enabled = !saving, modifier = Modifier.fillMaxWidth(), onClick = {
                    try {
                        destination.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE); type = "audio/mp4"
                            putExtra(Intent.EXTRA_TITLE, "ClassicMoments_${UUID.randomUUID()}.m4a")
                        })
                    } catch (_: Exception) { message = "No folder picker is available." }
                }) { Text("Save M4A audio") }
            }
        }
    }
}
