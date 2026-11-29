package com.classicmoments.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.roundToInt

@Composable
internal fun PhotoBackgroundScreen(media: AlbumMedia, source: File?, mediaCount: Int, busy: Boolean, error: String?,
    onSave: (PhotoCutout) -> Boolean, onRetry: () -> Unit, onClose: () -> Unit,
    service: PhotoBackgroundRemover? = null,
    onAnimate: (PhotoCutout, CutoutAnimation) -> Boolean = { _, _ -> false }, animationProgress: Int? = null,
    canCancelAnimation: Boolean = false, onCancelAnimation: () -> Unit = {}) {
    val context = LocalContext.current
    val remover = remember(service, context) { service ?: MlKitPhotoBackgroundRemover(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var resultName by rememberSaveable(media.id) { mutableStateOf("") }
    var backgroundName by rememberSaveable(media.id) { mutableStateOf(CutoutBackground.TRANSPARENT.name) }
    var repairing by rememberSaveable(media.id) { mutableStateOf(false) }
    var before by rememberSaveable(media.id) { mutableStateOf(false) }
    var backdropName by rememberSaveable(media.id) { mutableStateOf("") }
    var cutoutX by rememberSaveable(media.id) { mutableFloatStateOf(0f) }
    var cutoutY by rememberSaveable(media.id) { mutableFloatStateOf(0f) }
    var cutoutScale by rememberSaveable(media.id) { mutableFloatStateOf(1f) }
    var backdropX by rememberSaveable(media.id) { mutableFloatStateOf(0f) }
    var backdropY by rememberSaveable(media.id) { mutableFloatStateOf(0f) }
    var backdropZoom by rememberSaveable(media.id) { mutableFloatStateOf(1f) }
    var animate by rememberSaveable(media.id) { mutableStateOf(false) }
    var motionName by rememberSaveable(media.id) { mutableStateOf(CutoutMotion.ZOOM.name) }
    var seconds by rememberSaveable(media.id) { mutableIntStateOf(5) }
    var previewPlaying by remember { mutableStateOf(false) }
    var previewPosition by remember { mutableFloatStateOf(0f) }
    val backgrounds = remember(context) { CutoutBackgroundStorage(context.applicationContext) }
    var ready by remember { mutableStateOf<Boolean?>(null) }
    var working by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Checking on-device AI model...") }
    var message by remember { mutableStateOf<String?>(null) }
    var submitted by rememberSaveable(media.id) { mutableStateOf(false) }
    val initialCount by rememberSaveable(media.id) { mutableIntStateOf(mediaCount) }
    var job by remember { mutableStateOf<Job?>(null) }
    val result = resultName.takeIf { it.isNotEmpty() }?.let { PhotoCutoutFiles.file(context, it) }?.takeIf { it.isFile }
    val background = CutoutBackground.entries.firstOrNull { it.name == backgroundName } ?: CutoutBackground.TRANSPARENT
    val backdrop = backdropName.takeIf { it.isNotEmpty() }?.let(backgrounds::file)
    val missingBackdrop = backdropName.isNotEmpty() && backdrop?.isFile != true
    val scene = PhotoCutout(resultName.ifEmpty { "preview.png" }, background, backdropName.takeIf { it.isNotEmpty() },
        CutoutPlacement(cutoutX, cutoutY, cutoutScale), CutoutBackdrop(backdropX, backdropY, backdropZoom))
    val animation = CutoutAnimation(seconds, CutoutMotion.entries.firstOrNull { it.name == motionName } ?: CutoutMotion.ZOOM)
    val pose = if (animate) animation.pose(scene.placement, previewPosition) else CutoutPose(cutoutX, cutoutY, cutoutScale)
    fun close() {
        if (busy) return
        job?.cancel()
        backdrop?.let { scope.launch(NonCancellable + Dispatchers.IO) { it.delete() } }
        result?.let { scope.launch(NonCancellable + Dispatchers.IO) { it.delete() } }
        onClose()
    }
    fun runWork(action: suspend () -> Unit) {
        if (working || busy) return
        working = true; message = null
        job = scope.launch {
            try { action() }
            catch (canceled: CancellationException) { throw canceled }
            catch (_: OutOfMemoryError) { message = "Not enough memory. Close other apps or choose a smaller photo, then try again." }
            catch (failure: Exception) { message = failure.message?.take(300) ?: "The operation failed. Check Google Play services and try again." }
            finally { working = false }
        }
    }
    LaunchedEffect(remover) {
        working = true
        try {
            ready = remover.isReady()
            status = if (ready == true) "AI model ready - photos are processed on your phone." else "First use: download the AI model before removing a background."
        } catch (canceled: CancellationException) { throw canceled }
        catch (failure: Exception) { ready = false; message = failure.message; status = "AI model unavailable. Other album features still work." }
        finally { working = false }
    }
    LaunchedEffect(mediaCount, busy) {
        if (submitted && !busy) {
            if (mediaCount > initialCount) close() else submitted = false
        }
    }
    val editable = !busy && !working && !submitted
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && editable && result != null) runWork {
            previewPlaying = false
            var imported: File? = null; var accepted = false
            try {
                val photo = backgrounds.importPhoto(uri).also { imported = it }
                val previous = backdrop
                backdropName = photo.name; backdropX = 0f; backdropY = 0f; backdropZoom = 1f
                before = false; previewPosition = 0f; accepted = true
                if (previous != null && previous != photo) withContext(NonCancellable + Dispatchers.IO) { previous.delete() }
            } finally { if (!accepted) withContext(NonCancellable + Dispatchers.IO) { imported?.delete() } }
        }
    }
    LaunchedEffect(previewPlaying, animate, animation, scene, before, working, busy) {
        if (!previewPlaying || !animate || before || working || busy) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (isActive) {
            val frame = withFrameNanos { it }
            previewPosition = ((frame - start) / (seconds * 1_000_000_000.0)).toFloat().coerceIn(0f, 1f)
            if (previewPosition >= 1f) { previewPlaying = false; break }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val cancelExport by rememberUpdatedState(onCancelAnimation)
    val cancelable by rememberUpdatedState(canCancelAnimation)
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) previewPlaying = false
            if (event == Lifecycle.Event.ON_STOP && cancelable) cancelExport()
        }
        lifecycle.addObserver(observer); onDispose { lifecycle.removeObserver(observer) }
    }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        DisposableEffect(view, busy && canCancelAnimation) {
            val previous = view.keepScreenOn
            if (busy && canCancelAnimation) view.keepScreenOn = true
            onDispose { view.keepScreenOn = previous }
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Remove background", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    TextButton(enabled = !busy, onClick = { close() }) { Text(if (working) "Cancel and close" else "Close cutout") }
                }
                Box(Modifier.fillMaxWidth().weight(1f).testTag("cutout-preview"), contentAlignment = Alignment.Center) {
                    if (!before && result != null) CutoutScenePreview(result, backdrop?.takeIf { it.isFile }, scene, pose, Modifier.fillMaxSize())
                    else AsyncImage(model = source, contentDescription = "Original photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                }
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).testTag("cutout-controls"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Keep detected foreground subjects, choose a photo or color behind them, and position the cutout. Scroll for placement and optional animation controls.")
                    Text("This photo is processed on your phone, not uploaded by this tool. Google Play services downloads the model and ML Kit reports usage/diagnostic metrics.", style = MaterialTheme.typography.bodySmall)
                    Text(status)
                    (error ?: message)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (error != null) TextButton(enabled = !busy && !working, onClick = onRetry) { Text("Retry loading") }
                    if (ready != true) {
                        Text("Connect to internet for the initial model download (mobile data may be used). Once installed, cutouts can run offline. Requires Google Play services.", style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(enabled = editable, modifier = Modifier.fillMaxWidth(), onClick = {
                            runWork {
                                status = "Checking Google Play services..."
                                remover.download { status = it }
                                ready = remover.isReady()
                                check(ready == true) { "Model is not ready yet. Please retry." }
                                status = "AI model ready - background removal can run offline."
                            }
                        }) { Text("Download / check AI model") }
                    }
                    OutlinedButton(enabled = editable && ready == true && source?.isFile == true, modifier = Modifier.fillMaxWidth(), onClick = {
                        runWork {
                            previewPlaying = false; previewPosition = 0f
                            status = "Removing background on your phone..."
                            var generated: File? = null
                            var accepted = false
                            try {
                                val output = remover.remove(source!!).also { generated = it }
                                // Save only validated cache basenames; real service always stages here.
                                check(PhotoCutoutFiles.file(context, output.name).canonicalFile == output.canonicalFile)
                                currentCoroutineContext().ensureActive()
                                val previous = result
                                resultName = output.name; before = false; accepted = true
                                status = "Cutout ready. Checkerboard indicates transparency. Save a new PNG copy to this album."
                                if (previous != null && previous != output) withContext(NonCancellable + Dispatchers.IO) { previous.delete() }
                            } finally { if (!accepted) withContext(NonCancellable + Dispatchers.IO) { generated?.delete() } }
                        }
                    }) { Text(if (result == null) "Remove background now" else "Run removal again") }
                    if (result != null) {
                        Text("AI can miss animals or parts of subjects. Use Restore/Erase corrections before saving if the cutout is incomplete.", style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(enabled = editable && source?.isFile == true, onClick = {
                            previewPlaying = false; repairing = true
                        }, modifier = Modifier.fillMaxWidth()) { Text("Repair cutout - Restore / Erase") }
                        TextButton(enabled = editable, onClick = { before = !before; previewPlaying = false }) { Text(if (before) "Show cutout" else "Show original") }
                        OutlinedButton(enabled = editable, modifier = Modifier.fillMaxWidth(), onClick = {
                            try { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            catch (_: Exception) { message = "No photo picker is available." }
                        }) { Text(if (backdropName.isEmpty()) "Choose background photo" else "Change background photo") }
                        if (backdropName.isNotEmpty()) {
                            Text(if (missingBackdrop) "Background photo is missing. Choose it again or clear it." else "A private background copy is selected. Its original is unchanged.")
                            TextButton(enabled = editable, onClick = {
                                val previous = backdrop; backdropName = ""; previewPlaying = false; previewPosition = 0f
                                previous?.let { scope.launch(NonCancellable + Dispatchers.IO) { it.delete() } }
                            }) { Text("Clear background photo") }
                        }
                        Text("Output background", style = MaterialTheme.typography.titleSmall)
                        CutoutBackground.entries.chunked(2).forEach { options ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                options.forEach { choice ->
                                    FilterChip(selected = backdropName.isEmpty() && background == choice, onClick = {
                                        val previous = backdrop; backdropName = ""; backgroundName = choice.name; before = false
                                        previewPlaying = false; previewPosition = 0f
                                        previous?.let { scope.launch(NonCancellable + Dispatchers.IO) { it.delete() } }
                                    },
                                        enabled = editable, label = { Text(choice.label) }, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        CutoutPlacementControls(scene, editable) { next ->
                            cutoutX = next.placement.x; cutoutY = next.placement.y; cutoutScale = next.placement.scale
                            backdropX = next.backdrop.x; backdropY = next.backdrop.y; backdropZoom = next.backdrop.zoom
                            previewPlaying = false; previewPosition = 0f; before = false
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(animate, { animate = it; previewPlaying = false; previewPosition = 0f; before = false }, enabled = editable,
                                modifier = Modifier.testTag("animate-cutout"))
                            Text("Animate cutout (MP4)", Modifier.padding(start = 8.dp))
                        }
                        if (animate) {
                            Text("Motion preset", style = MaterialTheme.typography.titleSmall)
                            CutoutMotion.entries.forEach { motion ->
                                FilterChip(selected = motionName == motion.name, enabled = editable,
                                    onClick = { motionName = motion.name; previewPlaying = false; previewPosition = 0f }, label = { Text(motion.label) })
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(3, 5, 8).forEach { duration ->
                                    FilterChip(selected = seconds == duration, enabled = editable,
                                        onClick = { seconds = duration; previewPlaying = false; previewPosition = 0f }, label = { Text("${duration}s") })
                                }
                            }
                            Text("Preview time: ${((previewPosition * seconds * 10).roundToInt() / 10f)}s / ${seconds}s")
                            Slider(previewPosition, { previewPosition = it; before = false }, enabled = editable && !previewPlaying,
                                modifier = Modifier.testTag("cutout-animation-time"))
                            OutlinedButton(enabled = editable && !missingBackdrop, onClick = {
                                before = false
                                if (previewPlaying) previewPlaying = false else { previewPosition = 0f; previewPlaying = true }
                            }) { Text(if (previewPlaying) "Pause preview" else "Preview animation") }
                            Text("Silent MP4. Motion moves the cutout as one piece; it does not animate body poses. Keep this screen open during export. Backgrounding cancels unfinished animation.", style = MaterialTheme.typography.bodySmall)
                            if (backdropName.isEmpty() && background == CutoutBackground.TRANSPARENT) Text("Choose a background photo or solid color before exporting MP4.")
                        }
                        Text(if (animate) "A separate silent MP4 is added to this album, up to 1280px on its longest edge. Your original and cover stay unchanged." else "Save a new PNG copy, up to 2048px. Transparency is preserved when no photo or solid background is selected. Your original and cover stay unchanged.", style = MaterialTheme.typography.bodySmall)
                    } else if (resultName.isNotEmpty()) Text("The temporary cutout is unavailable. Run background removal again.")
                }
                if (working || busy) {
                    if (busy && animationProgress != null) {
                        Text("Exporting animation: $animationProgress%")
                        LinearProgressIndicator(progress = { animationProgress / 100f }, modifier = Modifier.fillMaxWidth())
                    } else LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (canCancelAnimation) TextButton(onClick = onCancelAnimation) { Text("Cancel animation export") }
                }
                Button(enabled = editable && result != null && source?.isFile == true && !missingBackdrop &&
                    (!animate || backdropName.isNotEmpty() || background != CutoutBackground.TRANSPARENT), modifier = Modifier.fillMaxWidth(), onClick = {
                    previewPlaying = false
                    submitted = if (animate) onAnimate(scene, animation) else onSave(scene)
                    if (!submitted) message = "Could not start saving. Check the album status and try again."
                }) { Text(if (busy || submitted) "Saving cutout..." else if (animate) "Save animated MP4 copy" else "Save cutout copy") }
            }
        }
    }
    if (repairing && result != null && source?.isFile == true) CutoutRepairScreen(source, result,
        onApplied = { corrected ->
            val previous = result; resultName = corrected.name; before = false; repairing = false
            status = "Corrections applied to preview. Save a new cutout copy when ready."
            scope.launch(NonCancellable + Dispatchers.IO) { if (previous != corrected) previous.delete() }
        }, onClose = { repairing = false })

}
