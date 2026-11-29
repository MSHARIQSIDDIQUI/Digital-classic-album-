package com.classicmoments.studio

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File

private data class PhotoPreview(val settings: PhotoEdits, val bitmap: Bitmap)

@Composable
internal fun PhotoEditorScreen(media: AlbumMedia, file: File?, mediaCount: Int, busy: Boolean, error: String?,
    onSave: (PhotoEdits) -> Boolean, onRetry: () -> Unit, onClose: () -> Unit) {
    var edits by rememberSaveable(media.id, stateSaver = PhotoEditsSaver) { mutableStateOf(PhotoEdits()) }
    var history by rememberSaveable(media.id, stateSaver = PhotoHistorySaver) { mutableStateOf(PhotoEditHistory()) }
    var beautyOpen by rememberSaveable(media.id) { mutableStateOf(false) }
    var positioning by rememberSaveable(media.id) { mutableStateOf(false) }
    var before by rememberSaveable(media.id) { mutableStateOf(false) }
    val initialCount by rememberSaveable(media.id) { mutableIntStateOf(mediaCount) }
    var submitted by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var cropMenu by remember { mutableStateOf(false) }
    var editingText by rememberSaveable(media.id) { mutableStateOf(false) }
    var decorMenu by remember { mutableStateOf(false) }
    var captionDraft by rememberSaveable(media.id) { mutableStateOf("") }
    var loadError by remember { mutableStateOf<String?>(null) }
    var renderError by remember { mutableStateOf<String?>(null) }
    val changed = edits != PhotoEdits()
    val editable = !busy && !submitted
    fun commit(next: PhotoEdits) { edits = next; history = history.record(next) }
    fun finishGesture() { history = history.record(edits) }
    val source by produceState<Bitmap?>(null, media.id, file?.path) {
        try {
            value = withContext(Dispatchers.IO) { PhotoEditorEngine.decode(file ?: throw java.io.IOException(), 1024) }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            loadError = "This photo cannot be opened for editing. Your source is unchanged."
        } catch (_: OutOfMemoryError) { loadError = "Not enough memory to preview this photo. Close other apps and retry." }
    }
    val rotatedWidth = source?.let { if (edits.quarterTurns % 2 == 0) it.width else it.height } ?: 1
    val rotatedHeight = source?.let { if (edits.quarterTurns % 2 == 0) it.height else it.width } ?: 1
    val cropBounds = edits.cropBounds(rotatedWidth, rotatedHeight)
    val renderSettings = if (positioning) edits.copy(crop = PhotoCrop.ORIGINAL, cropX = 0.5f, cropY = 0.5f,
        overlayText = "", frame = PhotoFrame.NONE, blurStrength = 0f) else edits
    val preview by produceState<PhotoPreview?>(null, source, renderSettings) {
        renderError = null
        source?.let { bitmap ->
            try {
                delay(120) // Coalesce slider motion; only the settled draft needs a rendered preview.
                value = withContext(Dispatchers.Default) { val job = currentCoroutineContext(); PhotoPreview(renderSettings, PhotoEditorEngine.render(bitmap, renderSettings) { job.ensureActive() }) }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                renderError = "Preview failed. Reset edits or close and reopen this photo."
            } catch (_: OutOfMemoryError) { renderError = "Not enough memory for preview. Reset edits or reopen the photo." }
        }
    }
    LaunchedEffect(mediaCount, busy, error) {
        if (mediaCount > initialCount) onClose()
        else if (!busy && error != null) submitted = false
    }
    fun close() { if (editable) { if (changed) discard = true else onClose() } }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BackHandler { close() }
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                val previewHeight = (maxHeight * 0.33f).coerceIn(100.dp, 240.dp)
                Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Photo studio", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { close() }, enabled = editable) { Text("Close editor") }
                    }
                    if (busy || submitted) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Surface(Modifier.fillMaxWidth().height(previewHeight), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Box(Modifier.fillMaxSize()) {
                            val bitmap = if (before) source else preview?.bitmap
                            if (positioning && !before && preview?.settings == renderSettings && bitmap != null) {
                                CropPositionPreview(bitmap, edits, editable, Modifier.fillMaxSize(),
                                    onMove = { x, y -> edits = edits.copy(cropX = x, cropY = y) }, onFinish = { finishGesture() })
                            } else if (bitmap != null) Image(bitmap.asImageBitmap(), if (before) "Original photo preview" else "Edited photo preview",
                                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(loadError ?: "Preparing preview...") }
                            if (!before && edits.crop != PhotoCrop.ORIGINAL) Surface(Modifier.align(Alignment.TopEnd)) {
                                TextButton(enabled = editable, onClick = { positioning = !positioning; finishGesture() }) {
                                    Text(if (positioning) "Done positioning" else "Position crop")
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        TextButton(modifier = Modifier.weight(1f), enabled = editable && (history.canUndo || edits != history.current), onClick = {
                            if (edits != history.current) edits = history.current
                            else { history = history.undo(); edits = history.current }
                            before = false; positioning = false
                        }) { Text("Undo") }
                        TextButton(modifier = Modifier.weight(1f), enabled = editable && edits == history.current && history.canRedo, onClick = {
                            history = history.redo(); edits = history.current; before = false; positioning = false
                        }) { Text("Redo") }
                        TextButton(modifier = Modifier.weight(1f), enabled = source != null && editable, onClick = { before = !before; positioning = false; finishGesture() }) {
                            Text(if (before) "Show edited" else "Show original")
                        }
                    }
                    val scroll = rememberLazyListState()
                    val toolsScope = rememberCoroutineScope()
                    Row(Modifier.fillMaxWidth()) {
                        listOf("Crop tools" to 1, "Color tools" to 2, "Filter tools" to 5).forEach { (label, index) ->
                            TextButton(enabled = editable, modifier = Modifier.weight(1f),
                                onClick = { toolsScope.launch { scroll.animateScrollToItem(index) } }) { Text(label) }
                        }
                        Box(Modifier.weight(1f)) {
                            TextButton(enabled = editable, onClick = { decorMenu = true }) { Text("Decor tools") }
                            DropdownMenu(expanded = decorMenu, onDismissRequest = { decorMenu = false }) {
                                DropdownMenuItem(text = { Text("Beauty retouch") }, enabled = source != null, onClick = {
                                    decorMenu = false; positioning = false; before = false; finishGesture(); beautyOpen = true
                                })
                                listOf("Text tools" to 6, "Frame tools" to 7, "Blur tools" to 8).forEach { (label, index) ->
                                    DropdownMenuItem(text = { Text(label) }, onClick = {
                                        decorMenu = false; positioning = false
                                        toolsScope.launch { scroll.animateScrollToItem(index) }
                                    })
                                }
                            }
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        LazyColumn(Modifier.fillMaxSize().padding(end = 32.dp).testTag("photo-edit-controls"), state = scroll,
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                OutlinedButton(enabled = editable && source != null, modifier = Modifier.fillMaxWidth().testTag("beauty-open"), onClick = {
                                    positioning = false; before = false; finishGesture(); beautyOpen = true
                                }) { Text("Beauty Studio") }
                                Text("Blemish retouch, under-eye correction and local skin tone. Originals stay unchanged.", style = MaterialTheme.typography.bodySmall)
                                Text("Choose a crop ratio, then drag its frame or adjust crop position below. Edits save as a separate JPEG up to 2048 px.", style = MaterialTheme.typography.bodySmall)
                                (error ?: loadError ?: renderError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                if (error != null) TextButton(onClick = onRetry, enabled = editable) { Text("Retry loading") }
                            }
                            item {
                                Column {
                                    OutlinedButton(enabled = editable, modifier = Modifier.fillMaxWidth(), onClick = {
                                        commit(edits.copy(quarterTurns = (edits.quarterTurns + 1) % 4, cropX = 0.5f, cropY = 0.5f))
                                    }) { Text("Rotate 90°") }
                                    Box {
                                        OutlinedButton(enabled = editable, modifier = Modifier.fillMaxWidth(), onClick = { cropMenu = true }) { Text("Crop: ${edits.crop.label}") }
                                        DropdownMenu(expanded = cropMenu, onDismissRequest = { cropMenu = false }) {
                                            PhotoCrop.entries.forEach { crop -> DropdownMenuItem(text = { Text(crop.label) },
                                                onClick = {
                                                    commit(edits.copy(crop = crop, cropX = 0.5f, cropY = 0.5f)); before = false
                                                    positioning = crop != PhotoCrop.ORIGINAL; cropMenu = false
                                                }) }
                                        }
                                    }
                                    if (edits.crop != PhotoCrop.ORIGINAL) {
                                        EditSlider("Crop horizontal", edits.cropX, 0f..1f, editable && cropBounds.width < rotatedWidth, "edit-crop-x",
                                            onFinish = { finishGesture() }) { edits = edits.copy(cropX = it) }
                                        EditSlider("Crop vertical", edits.cropY, 0f..1f, editable && cropBounds.height < rotatedHeight, "edit-crop-y",
                                            onFinish = { finishGesture() }) { edits = edits.copy(cropY = it) }
                                        TextButton(enabled = editable, onClick = { commit(edits.copy(cropX = 0.5f, cropY = 0.5f)) }) { Text("Center crop") }
                                    }
                                }
                            }
                            item { EditSlider("Brightness", edits.brightness, -0.5f..0.5f, editable, "edit-brightness", { finishGesture() }) { edits = edits.copy(brightness = it) } }
                            item { EditSlider("Contrast", edits.contrast, 0.5f..1.5f, editable, "edit-contrast", { finishGesture() }) { edits = edits.copy(contrast = it) } }
                            item { EditSlider("Saturation", edits.saturation, 0f..2f, editable, "edit-saturation", { finishGesture() }) { edits = edits.copy(saturation = it) } }
                            item {
                                Text("Filters", style = MaterialTheme.typography.titleMedium)
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PhotoFilter.entries.forEach { filter -> FilterChip(selected = edits.filter == filter, enabled = editable,
                                        onClick = { commit(edits.copy(filter = filter)) }, label = { Text(filter.label) }) }
                                }
                                TextButton(enabled = editable && changed, onClick = {
                                    commit(PhotoEdits()); before = false; positioning = false
                                }) { Text("Reset edits") }
                            }
                            item {
                                Text("Text & frames", style = MaterialTheme.typography.titleMedium)
                                OutlinedButton(enabled = editable, modifier = Modifier.fillMaxWidth(), onClick = {
                                    captionDraft = edits.overlayText; editingText = true
                                }) { Text(if (edits.overlayText.isEmpty()) "Add text" else "Edit text") }
                                if (edits.overlayText.isNotEmpty()) {
                                    TextButton(enabled = editable, onClick = { commit(edits.copy(overlayText = "")) }) { Text("Remove text") }
                                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PhotoTextColor.entries.forEach { color -> FilterChip(selected = edits.textColor == color, enabled = editable,
                                            onClick = { commit(edits.copy(textColor = color)) }, label = { Text(color.label) }) }
                                    }
                                    Text("Text auto-fits inside the photo. Position is relative to the cropped image.", style = MaterialTheme.typography.bodySmall)
                                    EditSlider("Text size", edits.textSize, 0.03f..0.15f, editable, "edit-text-size", { finishGesture() }) { edits = edits.copy(textSize = it) }
                                    EditSlider("Text horizontal", edits.textX, 0f..1f, editable, "edit-text-x", { finishGesture() }) { edits = edits.copy(textX = it) }
                                    EditSlider("Text vertical", edits.textY, 0f..1f, editable, "edit-text-y", { finishGesture() }) { edits = edits.copy(textY = it) }
                                    TextButton(enabled = editable, onClick = { commit(edits.copy(textX = 0.5f, textY = 0.5f)) }) { Text("Center text") }
                                    TextButton(enabled = editable, onClick = { commit(edits.copy(textBacking = !edits.textBacking)) }) {
                                        Text(if (edits.textBacking) "Text backing: On" else "Text backing: Off")
                                    }
                                }
                            }
                            item {
                                Text("Frames", style = MaterialTheme.typography.titleMedium)
                                PhotoFrame.entries.forEach { frame ->
                                    FilterChip(selected = edits.frame == frame, enabled = editable, modifier = Modifier.fillMaxWidth(),
                                        onClick = { positioning = false; commit(edits.copy(frame = frame)) }, label = { Text(frame.label) })
                                }
                                if (edits.frame != PhotoFrame.NONE) EditSlider("Frame width", edits.frameWidth, 0.01f..0.1f, editable,
                                    "edit-frame-width", { finishGesture() }) { edits = edits.copy(frameWidth = it) }
                            }
                            item {
                                Text("Blur & focus", style = MaterialTheme.typography.titleMedium)
                                Text("Manual circular focus, not subject detection. Position applies to the cropped photo.", style = MaterialTheme.typography.bodySmall)
                                EditSlider("Blur strength", edits.blurStrength, 0f..1f, editable, "edit-blur", { finishGesture() }) { edits = edits.copy(blurStrength = it) }
                                TextButton(enabled = editable, onClick = { commit(edits.copy(focusEnabled = !edits.focusEnabled)) }) {
                                    Text(if (edits.focusEnabled) "Clear focus: On" else "Clear focus: Off")
                                }
                                if (edits.focusEnabled) {
                                    EditSlider("Focus horizontal", edits.focusX, 0f..1f, editable, "edit-focus-x", { finishGesture() }) { edits = edits.copy(focusX = it) }
                                    EditSlider("Focus vertical", edits.focusY, 0f..1f, editable, "edit-focus-y", { finishGesture() }) { edits = edits.copy(focusY = it) }
                                    EditSlider("Focus radius", edits.focusRadius, 0.05f..0.75f, editable, "edit-focus-radius", { finishGesture() }) { edits = edits.copy(focusRadius = it) }
                                    TextButton(enabled = editable, onClick = { commit(edits.copy(focusX = 0.5f, focusY = 0.5f)) }) { Text("Center focus") }
                                }
                                TextButton(enabled = editable && edits.blurStrength > 0f, onClick = { commit(edits.copy(blurStrength = 0f)) }) { Text("Remove blur") }
                            }
                        }
                        StudioScrollBar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(28.dp))
                    }
                    Button(enabled = editable && !positioning && error == null && loadError == null && renderError == null && preview?.settings == renderSettings && changed,
                        onClick = { submitted = onSave(edits) }, modifier = Modifier.fillMaxWidth()) { Text("Save edited copy") }
                }
            }
        }
        if (beautyOpen && source != null) BeautyStudioScreen(media.id, source!!, edits.beauty,
            onApply = { value -> commit(edits.copy(beauty = value)); beautyOpen = false; before = false },
            onClose = { beautyOpen = false })
        if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("Discard photo edits?") },
            text = { Text("Your source photo will stay unchanged.") },
            confirmButton = { TextButton(onClick = { discard = false; onClose() }) { Text("Discard edits") } },
            dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } })
        if (editingText) AlertDialog(onDismissRequest = { editingText = false }, title = { Text("Text overlay") }, text = {
            OutlinedTextField(value = captionDraft, enabled = editable, minLines = 2, maxLines = 3,
                onValueChange = { if (it.length <= 120 && it.count { character -> character == '\n' } <= 2) captionDraft = it },
                label = { Text("Caption") }, supportingText = { Text("${captionDraft.length}/120 · up to 3 lines") })
        }, confirmButton = { TextButton(enabled = editable && captionDraft.trim() != edits.overlayText, onClick = {
            positioning = false; before = false; commit(edits.copy(overlayText = captionDraft.trim())); editingText = false
        }) { Text("Apply text") } }, dismissButton = { TextButton(onClick = { editingText = false }) { Text("Cancel") } })
    }
}

@Composable
private fun EditSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, enabled: Boolean,
    tag: String, onFinish: () -> Unit = {}, onChange: (Float) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    Slider(value = value, onValueChange = onChange, onValueChangeFinished = onFinish,
        valueRange = range, enabled = enabled, modifier = Modifier.testTag(tag))
}
