package com.classicmoments.studio

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun CreativePromptScreen(album: Album, initialSourceId: String?, mediaFile: (AlbumMedia) -> File?,
    busy: Boolean, error: String?, onImportResult: (String) -> Unit, onRetry: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val references = remember(context) { CreativeReferenceStorage(context.applicationContext) }
    var sourceId by rememberSaveable(album.id) { mutableStateOf(initialSourceId ?: album.media.firstOrNull()?.id) }
    var referenceName by rememberSaveable(album.id) { mutableStateOf("") }
    var referenceMime by rememberSaveable(album.id) { mutableStateOf("") }
    var referenceMode by rememberSaveable(album.id) { mutableStateOf("file") }
    var referenceLink by rememberSaveable(album.id) { mutableStateOf("") }
    var goalName by rememberSaveable(album.id) { mutableStateOf(CreativeGoal.STYLE.name) }
    var videoOutput by rememberSaveable(album.id) { mutableStateOf(false) }
    var formatName by rememberSaveable(album.id) { mutableStateOf(CreativeFormat.ORIGINAL.name) }
    var seconds by rememberSaveable(album.id) { mutableIntStateOf(5) }
    var details by rememberSaveable(album.id) { mutableStateOf("") }
    var subjects by rememberSaveable(album.id) { mutableStateOf("") }
    var showPrompt by rememberSaveable(album.id) { mutableStateOf(false) }
    var choosingSource by remember { mutableStateOf(false) }
    var previewKind by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var pickingOriginal by rememberSaveable(album.id) { mutableStateOf(false) }
    var waitingImport by rememberSaveable(album.id) { mutableStateOf(false) }
    var importWasBusy by remember { mutableStateOf(false) }
    var countBeforeImport by rememberSaveable(album.id) { mutableIntStateOf(album.media.size) }
    val source = album.media.find { it.id == sourceId }
    val original = source?.let(mediaFile)
    val reference = referenceName.takeIf { it.isNotEmpty() }?.let { runCatching { CreativeReference(it, referenceMime) }.getOrNull() }
    val referenceFile = reference?.let(references::file)
    val video = source?.isVideo == true || videoOutput
    val goal = CreativeGoal.entries.firstOrNull { it.name == goalName } ?: CreativeGoal.STYLE
    val format = CreativeFormat.entries.firstOrNull { it.name == formatName } ?: CreativeFormat.ORIGINAL
    val fileMode = referenceMode == "file"
    val linkValid = CreativePrompt.validReferenceLink(referenceLink)
    val referenceReady = if (fileMode) referenceFile?.isFile == true else details.isNotBlank() && linkValid
    val draft = CreativePrompt(if (goal == CreativeGoal.MOTION && !video) CreativeGoal.STYLE else goal, video, seconds, format, details, subjects, if (!fileMode && linkValid) referenceLink.trim() else "")
    val prompt = if (referenceReady) draft.build(source?.isVideo == true, fileMode && reference?.isVideo == true, fileMode) else ""
    val editable = !busy && !working
    val ready = editable && source != null && original?.isFile == true && referenceReady
    fun close() {
        job?.cancel()
        referenceFile?.let { scope.launch(NonCancellable + Dispatchers.IO) { it.delete() } }
        onClose()
    }
    fun work(action: suspend () -> Unit) {
        if (!editable) return
        working = true; message = null
        job = scope.launch {
            try { action() }
            catch (canceled: CancellationException) { throw canceled }
            catch (_: OutOfMemoryError) { message = "Not enough memory. Choose a smaller reference and try again." }
            catch (failure: Exception) { message = failure.message?.take(220) ?: "Could not complete this action. Try again." }
            finally { working = false }
        }
    }
    val referencePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && editable) work {
            var staged: File? = null; var accepted = false
            try {
                val next = references.importReference(uri).also { staged = references.file(it) }
                val previous = referenceFile
                referenceName = next.fileName; referenceMime = next.mimeType; accepted = true
                message = "Reference ready. Customize your direction, then copy the prompt."
                if (previous != null && previous != staged) withContext(NonCancellable + Dispatchers.IO) { previous.delete() }
            } finally { if (!accepted) withContext(NonCancellable + Dispatchers.IO) { staged?.delete() } }
        }
    }
    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && editable) {
            countBeforeImport = album.media.size; importWasBusy = false; pickingOriginal = true; waitingImport = true
            message = "Adding the selected original to this album..."
            onImportResult(uri.toString())
        }
    }
    val resultPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && editable) {
            countBeforeImport = album.media.size; importWasBusy = false; pickingOriginal = false; waitingImport = true; message = "Import requested. Keep the app open until copying finishes."
            onImportResult(uri.toString())
        }
    }
    LaunchedEffect(waitingImport, busy, album.media.size, error) {
        if (waitingImport) {
            if (busy) importWasBusy = true
            else if (album.media.size > countBeforeImport) {
                if (pickingOriginal) {
                    sourceId = album.media.last().id
                    message = "Gallery original added to this album and selected. Its gallery file is unchanged."
                } else message = "Finished result added to this album as a new private copy."
                pickingOriginal = false; waitingImport = false
            } else if (error != null || importWasBusy) {
                message = "No new file was added. Check the album error or choose the file again."; waitingImport = false
            }
        }
    }
    fun share(kind: String) {
        if (!ready || (!fileMode && kind != "original")) return
        work {
            val intent = CreativePromptActions.share(context, source, original, if (fileMode) reference else null, if (fileMode) referenceFile else null, prompt, kind)
            context.startActivity(Intent.createChooser(intent, "Share creative inputs"))
            message = "Share sheet opened. Copy the prompt separately if the receiving app ignores attached text."
        }
    }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Creative Prompt Studio", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = { close() }) { Text("Close studio") }
                }
                LazyColumn(Modifier.weight(1f).testTag("creative-controls"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Text("YOUR FILE. YOUR INSPIRATION.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        Text("Bring a reference image/video, or describe an effect with an optional post link. Prepare a tailored prompt, create in your chosen AI tool, then bring the result back.")
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CreativeInputCard("1. Your original", source?.displayName ?: "Choose a memory", original, Modifier.weight(1f)) { previewKind = "original" }
                            CreativeInputCard("2. Your reference", if (!fileMode) "Your description / link" else if (reference == null) "Photo or video" else if (reference.isVideo) "Video reference" else "Image reference",
                                referenceFile?.takeIf { fileMode && it.isFile }, Modifier.weight(1f), emptyLabel = if (fileMode) "Choose a file" else "Describe the effect below") { previewKind = "reference" }
                        }
                        Text(if (fileMode) "Original and reference previews only. These are not generated results." else "Original preview only. Post links are not opened or analyzed here.", style = MaterialTheme.typography.bodySmall)
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(enabled = editable, onClick = { choosingSource = true }, modifier = Modifier.fillMaxWidth()) { Text("Choose from album") }
                            OutlinedButton(enabled = editable && error == null, onClick = {
                                try { galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
                                catch (_: Exception) { message = "No gallery picker is available." }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Choose from gallery") }
                            Text("A gallery original is added to this album as a private copy and selected here. The gallery file stays unchanged.", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = fileMode, enabled = editable, onClick = { referenceMode = "file" },
                                    label = { Text("File reference") }, modifier = Modifier.weight(1f))
                                FilterChip(selected = !fileMode, enabled = editable, onClick = { referenceMode = "description" },
                                    label = { Text("Link or description") }, modifier = Modifier.weight(1f))
                            }
                            if (fileMode) Button(enabled = editable, onClick = {
                                try { referencePicker.launch(arrayOf("image/*", "video/*")) }
                                catch (_: Exception) { message = "No file picker is available." }
                            }, modifier = Modifier.fillMaxWidth()) { Text(if (referenceName.isEmpty()) "Choose reference image or video" else "Change reference image or video") }
                            if (!fileMode) {
                                OutlinedTextField(referenceLink, { if (it.length <= 2048) referenceLink = it },
                                    label = { Text("Reference link (optional)") }, placeholder = { Text("https://...") },
                                    enabled = editable, singleLine = true, isError = !linkValid,
                                    supportingText = { Text(if (linkValid) "The link is included as text; this app does not open or analyze it." else "Enter a complete http or https link.") },
                                    modifier = Modifier.fillMaxWidth().testTag("creative-link"))
                                Text("Describe the visible effect below. Private or login-only posts may be inaccessible to your AI tool; a link alone is not enough.", style = MaterialTheme.typography.bodySmall)
                            }
                            if (referenceName.isNotEmpty()) TextButton(enabled = editable, onClick = {
                                val previous = referenceFile; referenceName = ""; referenceMime = ""; message = null
                                previous?.let { scope.launch(NonCancellable + Dispatchers.IO) { it.delete() } }
                            }) { Text("Clear file reference") }
                            if (fileMode) Text("Download a reference first, then choose it from Downloads or another folder. Images: up to 50 MB; videos: up to 500 MB. A temporary private reference copy is used. Image copies are capped at 2048px; video copies keep their original format.", style = MaterialTheme.typography.bodySmall)
                            if (fileMode && referenceName.isNotEmpty() && referenceFile?.isFile != true) Text("Reference is missing. Choose it again.", color = MaterialTheme.colorScheme.error)
                            if (source != null && original?.isFile != true) Text("Original copy is missing. Import it again or choose another memory.", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Creative direction", style = MaterialTheme.typography.titleLarge)
                            CreativeGoal.entries.forEach { option ->
                                FilterChip(selected = draft.goal == option, enabled = editable, onClick = {
                                    goalName = option.name; if (option == CreativeGoal.MOTION) videoOutput = true; message = null
                                }, label = { Text(option.label) })
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(video, { videoOutput = it; if (!it && goal == CreativeGoal.MOTION) goalName = CreativeGoal.STYLE.name },
                                    enabled = editable && source?.isVideo != true, modifier = Modifier.testTag("creative-video-output"))
                                Text(if (video) "Create a video" else "Create an image", Modifier.padding(start = 12.dp))
                            }
                            if (source?.isVideo == true) Text("A video original uses video output.", style = MaterialTheme.typography.bodySmall)
                            if (video) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(5, 8).forEach { duration -> FilterChip(selected = seconds == duration, enabled = editable,
                                    onClick = { seconds = duration }, label = { Text("${duration}s") }) }
                            }
                            CreativeFormat.entries.forEach { option -> FilterChip(selected = format == option, enabled = editable,
                                onClick = { formatName = option.name }, label = { Text(option.label) }) }
                            OutlinedTextField(details, { if (it.length <= 400) details = it }, label = { Text(if (fileMode) "Describe the desired look or action" else "Describe the effect (required)") },
                                placeholder = { Text("What should we borrow from the reference?") }, enabled = editable,
                                supportingText = { Text("${details.length}/400") }, modifier = Modifier.fillMaxWidth().testTag("creative-details"))
                            OutlinedTextField(subjects, { if (it.length <= 120) subjects = it }, label = { Text("Subjects to keep (optional)") },
                                placeholder = { Text("For example: both horses, all family members") }, enabled = editable,
                                modifier = Modifier.fillMaxWidth().testTag("creative-subjects"))
                            TextButton(onClick = { showPrompt = !showPrompt }) { Text(if (showPrompt) "Hide prompt" else "Review prompt") }
                            if (showPrompt) SelectionContainer { Text(prompt, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("creative-prompt")) }
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Create in your AI tool", style = MaterialTheme.typography.titleLarge)
                            GeneratorGuidePanel(source?.isVideo == true, video, fileMode && reference?.isVideo == true)
                            listOf("1. Copy the prompt.", if (fileMode) "2. Attach your original FIRST and reference SECOND in a compatible AI tool." else "2. Attach your original in a compatible AI tool. The prompt includes your description and optional link.",
                                "3. Paste the prompt and generate there.", "4. Download the finished image or video, then import it here.").forEach { Text(it) }
                            Text("Some tools ignore shared prompt text or do not accept both files together. Use the separate share buttons or attach saved copies manually. Video references need a tool that supports video input. Trim large videos first if your tool requires it.", style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(enabled = ready, onClick = { share("original") }, modifier = Modifier.fillMaxWidth()) { Text("Share original + prompt") }
                            OutlinedButton(enabled = ready && fileMode, onClick = { share("reference") }, modifier = Modifier.fillMaxWidth()) { Text("Share reference + prompt") }
                            OutlinedButton(enabled = ready && fileMode, onClick = { share("both") }, modifier = Modifier.fillMaxWidth()) { Text("Share both files + prompt") }
                            Text("No generation happens inside this studio. Your selected tool controls results, limits and charges. Nothing is uploaded by this screen; sharing gives the chosen app access to the selected copies. Use references you have permission to use.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                (error ?: message)?.let { Text(it, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodySmall) }
                if (error != null) TextButton(enabled = editable, onClick = onRetry) { Text("Retry loading") }
                if (working || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Button(enabled = ready, modifier = Modifier.fillMaxWidth(), onClick = {
                    try { CreativePromptActions.copy(context, prompt); message = if (fileMode) "Prompt copied. Attach original first, reference second in your AI tool." else "Prompt copied. Attach your original in your AI tool; the description and optional link are included." }
                    catch (_: Exception) { message = "Could not copy the prompt. Use Review prompt to select the text." }
                }) { Text("Copy professional prompt") }
                OutlinedButton(enabled = editable && error == null, modifier = Modifier.fillMaxWidth(), onClick = {
                    try { resultPicker.launch(arrayOf("image/*", "video/*")) }
                    catch (_: Exception) { message = "No result picker is available." }
                }) { Text("Import finished result") }
            }
        }
        val preview = (if (previewKind == "original") original else if (previewKind == "reference") referenceFile else null)?.takeIf { it.isFile }
        if (preview != null) Dialog(onDismissRequest = { previewKind = "" }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (previewKind == "original") "Original preview" else "Reference preview", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { previewKind = "" }) { Text("Close preview") }
                    }
                    val isVideo = if (previewKind == "original") source?.isVideo == true else reference?.isVideo == true
                    if (isVideo) VideoPlayer(preview, Modifier.fillMaxWidth().weight(1f))
                    else AsyncImage(preview, contentDescription = "Full image preview", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
        if (choosingSource) AlertDialog(onDismissRequest = { choosingSource = false }, title = { Text("Choose original memory") }, text = {
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(album.media, key = { it.id }) { item ->
                    Row(Modifier.fillMaxWidth().selectable(item.id == sourceId, role = Role.RadioButton) {
                        sourceId = item.id; choosingSource = false; message = null
                    }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(item.id == sourceId, null)
                        Text("${if (item.isVideo) "Video" else "Photo"}: ${item.displayName}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { choosingSource = false }) { Text("Done") } })
    }
}

@Composable
private fun CreativeInputCard(title: String, caption: String, file: File?, modifier: Modifier, emptyLabel: String = "Choose a file", onPreview: () -> Unit) {
    Card(modifier) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                if (file?.isFile == true) AsyncImage(file, contentDescription = title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                else Text(emptyLabel, style = MaterialTheme.typography.bodySmall)
            }
            Text(caption, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            TextButton(enabled = file?.isFile == true, onClick = onPreview) { Text(if (title.startsWith("1.")) "Preview original" else "Preview reference") }
        }
    }
}
