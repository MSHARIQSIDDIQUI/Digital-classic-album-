package com.classicmoments.studio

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.roundToInt

@Composable
internal fun VideoAudioScreen(media: AlbumMedia, file: File?, mediaCount: Int, busy: Boolean, progress: Int?,
    canCancel: Boolean, error: String?, onSave: (VideoStudioEdit) -> Boolean, onCancel: () -> Unit,
    onRetry: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val inputs = remember(context) { LocalVideoAudioStorage(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var audioName by rememberSaveable(media.id) { mutableStateOf("") }
    var audioLabel by rememberSaveable(media.id) { mutableStateOf("") }
    var volume by rememberSaveable(media.id) { mutableIntStateOf(100) }
    var loop by rememberSaveable(media.id) { mutableStateOf(true) }
    var fadeIn by rememberSaveable(media.id) { mutableLongStateOf(0L) }
    var fadeOut by rememberSaveable(media.id) { mutableLongStateOf(0L) }
    var captionValues by rememberSaveable(media.id) { mutableStateOf(arrayListOf<String>()) }
    var captionDraft by remember { mutableStateOf(false) }
    val captions = VideoStudioEdit.decode(captionValues)
    var importing by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    var submitted by rememberSaveable(media.id) { mutableStateOf(false) }
    val initialCount by rememberSaveable(media.id) { mutableIntStateOf(mediaCount) }
    var videoDuration by remember(file?.path) { mutableStateOf<Long?>(null) }
    var audioDuration by remember(audioName) { mutableStateOf<Long?>(null) }
    val audio = audioName.takeIf { it.isNotEmpty() }?.let(inputs::file)
    val audioEdit = audioName.takeIf { it.isNotEmpty() }?.let { VideoAudioEdit(it, volume, loop, fadeIn, fadeOut) }
    val edit = VideoStudioEdit(audioEdit, captions)
    val settingsError = if (videoDuration != null && (audioEdit == null || audioDuration != null))
        runCatching { edit.validateDuration(videoDuration!!, audioDuration) }.exceptionOrNull()?.message else null
    fun close() {
        if (busy || importing) return
        val name = audioName
        if (name.isNotEmpty()) scope.launch(NonCancellable + Dispatchers.IO) { inputs.delete(name) }
        onClose()
    }
    LaunchedEffect(file?.path, audioName) {
        try {
            val durations = withContext(Dispatchers.IO) {
                VideoTrimEngine.duration(file ?: throw java.io.IOException()) to audio?.let { VideoTrimEngine.duration(it) }
            }
            videoDuration = durations.first; audioDuration = durations.second
        } catch (error: CancellationException) { throw error }
        catch (_: Exception) { importError = "Video or selected audio is unavailable. Choose the audio again or reopen the video." }
    }
    LaunchedEffect(mediaCount, busy) {
        if (submitted && !busy) {
            if (mediaCount > initialCount) close() else submitted = false
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy && !importing) {
            importing = true; importError = null
            scope.launch {
                var imported: AlbumMusic? = null
                var accepted = false
                try {
                    val chosen = withContext(Dispatchers.IO) {
                        inputs.pruneOldInputs()
                        inputs.importAudio(uri.toString()).also { imported = it }
                    }
                    val previous = audioName
                    audioName = chosen.fileName; audioLabel = chosen.displayName; accepted = true
                    if (previous.isNotEmpty()) withContext(NonCancellable) { inputs.delete(previous) }
                } catch (error: CancellationException) { throw error }
                catch (_: Exception) { importError = "Could not load audio. Choose a supported audio file up to 50 MB and check free storage." }
                finally {
                    if (!accepted) withContext(NonCancellable) { imported?.let { inputs.delete(it.fileName) } }
                    importing = false
                }
            }
        }
    }
    val editable = !busy && !importing && !submitted
    val saveBlockReason = when {
        busy -> "An export or album operation is in progress."
        importing -> "Wait for the selected audio to finish copying."
        submitted -> "Waiting for the export to start."
        error != null -> "Retry loading the album before saving."
        importError != null -> importError
        videoDuration == null -> "Reading video duration. If this does not finish, close and reopen the video."
        captionDraft -> "Tap Add caption or Apply caption below the caption settings, or Clear caption draft before saving."
        !edit.hasChanges -> "Add a caption or choose replacement audio to enable saving."
        audioEdit != null && audio?.isFile != true -> "The selected audio is unavailable. Choose audio again or Keep original sound."
        audioEdit != null && audioDuration == null -> "Reading selected audio. If this does not finish, choose audio again."
        settingsError != null -> settingsError
        else -> null
    }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Video editor", style = MaterialTheme.typography.headlineSmall)
                    TextButton(enabled = !busy && !importing, onClick = { close() }) { Text("Close video editor") }
                }
                VideoAudioPreview(file, audio, edit, videoDuration, audioDuration, editable && settingsError == null, Modifier.weight(1f).fillMaxWidth())
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                    Text("Add timed captions, optionally replace audio, then save a new MP4. Original sound is kept until you choose replacement audio. Your source and album soundtrack stay unchanged.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(enabled = editable, modifier = Modifier.fillMaxWidth(), onClick = {
                        try { picker.launch(arrayOf("audio/*")) }
                        catch (_: Exception) { importError = "No audio picker is available." }
                    }) { Text(if (audioName.isEmpty()) "Choose audio" else "Change audio") }
                    if (audioName.isNotEmpty()) {
                        Text("Selected: $audioLabel", maxLines = 2)
                        TextButton(enabled = editable, onClick = {
                            val previous = audioName; audioName = ""; audioLabel = ""; importError = null
                            scope.launch(NonCancellable) { inputs.delete(previous) }
                        }) { Text("Keep original sound") }
                    } else Text("Using original video sound", style = MaterialTheme.typography.bodySmall)
                    if (audioName.isEmpty() && importError != null) TextButton(enabled = editable, onClick = { importError = null }) { Text("Keep original sound") }
                    if (importing) Text("Copying audio…")
                    (error ?: importError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (error != null) TextButton(enabled = !busy, onClick = onRetry) { Text("Retry loading") }
                    if (audioEdit != null) {
                    Text("Audio volume: $volume%")
                    Slider(volume.toFloat(), { volume = it.roundToInt().coerceIn(0, 100) }, enabled = editable,
                        valueRange = 0f..100f, modifier = Modifier.testTag("video-audio-volume"))
                    Row {
                        Switch(checked = loop, onCheckedChange = { loop = it }, enabled = editable, modifier = Modifier.testTag("video-audio-loop"))
                        Text("Loop shorter audio", Modifier.padding(12.dp))
                    }
                    Text(if (loop) "Short audio repeats until the video ends. Longer audio is cut to the video length."
                        else "Short audio plays once, then the video continues silently. Longer audio is cut to the video length.",
                        style = MaterialTheme.typography.bodySmall)
                    Text("Fade in: ${fadeIn / 1000f} s")
                    Slider(fadeIn.toFloat(), { fadeIn = (it / 500).roundToInt() * 500L }, enabled = editable,
                        valueRange = 0f..5000f, steps = 9, modifier = Modifier.testTag("video-audio-fade-in"))
                    Text("Fade out: ${fadeOut / 1000f} s")
                    Slider(fadeOut.toFloat(), { fadeOut = (it / 500).roundToInt() * 500L }, enabled = editable,
                        valueRange = 0f..5000f, steps = 9, modifier = Modifier.testTag("video-audio-fade-out"))
                    Text("Fades use the finished video's timeline, across repeats. If audio plays once, fade-out ends with that audio. Combined fades must fit its audible duration.", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    VideoCaptionControls(captions, videoDuration, editable,
                        onChange = { captionValues = VideoStudioEdit.encode(it) }, onDraft = { captionDraft = it })
                    settingsError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text("Preview starts from the beginning. Captions are burned into the saved video and cannot be switched off. No speech recognition or automatic captions.", style = MaterialTheme.typography.bodySmall)
                    Text("Keep the app open while exporting. To use a trimmed section, open its saved copy first.", style = MaterialTheme.typography.bodySmall)
                }
                if (busy) {
                    Text(if (canCancel) progress?.let { "Exporting: $it%" } ?: "Preparing export…" else "Saving to album…")
                    if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                    TextButton(enabled = canCancel, onClick = onCancel) { Text("Cancel export") }
                }
                if (!busy) saveBlockReason?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("video-save-guidance"))
                }
                Button(enabled = editable && saveBlockReason == null,
                    modifier = Modifier.fillMaxWidth(), onClick = { submitted = onSave(edit) }) { Text("Save edited video") }
            }
        }
    }
}
