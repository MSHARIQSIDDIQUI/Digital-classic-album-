package com.classicmoments.studio

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import kotlinx.coroutines.delay
import com.classicmoments.albums.CameraLook

@Composable
fun CameraCaptureScreen(save: CaptureSaveState, stagingDirectory: File, onCaptured: (File) -> Unit,
    onDiscard: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val compact = LocalConfiguration.current.screenHeightDp < 520
    val owner = LocalLifecycleOwner.current
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val previewView = remember(context) { PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FIT_CENTER
    } }
    val interactions = remember(previewView, executor) { CameraInteractions(previewView, executor) }
    val interactionState = interactions.state
    var videoMode by rememberSaveable { mutableStateOf(false) }
    var lookName by rememberSaveable { mutableStateOf(CameraLook.ORIGINAL.name) }
    val photoLook = save.pending?.let { CameraLook.fromCaptureName(it.name) }
        ?: (CameraLook.entries.firstOrNull { it.name == lookName } ?: CameraLook.ORIGINAL)
    var facing by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var audio by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    var switchAvailable by remember { mutableStateOf(false) }
    var photoCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var takingPhoto by remember { mutableStateOf(false) }
    var finalizing by remember { mutableStateOf(false) }
    var seconds by remember { mutableLongStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var discardDialog by remember { mutableStateOf(false) }
    val captured by rememberUpdatedState(onCaptured)
    val activeLook by rememberUpdatedState(if (videoMode) CameraLook.ORIGINAL else photoLook)
    DisposableEffect(previewView) {
        // CameraX attaches TextureView asynchronously after binding. Reapply once it is laid out.
        val listener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> CameraFilterEngine.preview(previewView, activeLook) }
        previewView.addOnLayoutChangeListener(listener)
        onDispose { previewView.removeOnLayoutChangeListener(listener); CameraFilterEngine.preview(previewView, CameraLook.ORIGINAL) }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        audio = granted
        if (!granted) message = "Microphone access was denied. You can still record a silent video."
    }
    val blocked = save.saving || save.pending != null || takingPhoto || recording != null || finalizing
    val canAdjust = ready && !save.saving && save.pending == null && !takingPhoto && !finalizing
    val latestCanAdjust by rememberUpdatedState(canAdjust)
    SideEffect { interactions.enabled = canAdjust && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
    DisposableEffect(previewView, interactions) {
        previewView.contentDescription = "Camera preview. Tap to focus or pinch to zoom. Camera adjustments also has accessible sliders and centre focus."
        previewView.setOnTouchListener(CameraPreviewTouch(context, interactions))
        onDispose { previewView.setOnTouchListener(null); interactions.unbind() }
    }
    LaunchedEffect(interactionState.focus?.id) {
        interactionState.focus?.id?.let { id -> delay(3500); interactions.hideFocus(id) }
    }

    fun closeOrStop() {
        when {
            save.saving || takingPhoto || finalizing -> Unit
            recording != null -> { finalizing = true; recording?.stop() }
            save.pending != null -> discardDialog = true
            else -> onClose()
        }
    }
    BackHandler { closeOrStop() }

    DisposableEffect(owner, videoMode, facing, retry) {
        ready = false
        photoCapture = null
        videoCapture = null
        var disposed = false
        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (!disposed) try {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
                    throw SecurityException("Camera permission unavailable")
                val cameras = future.get()
                provider = cameras
                val hasBack = cameras.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                val hasFront = cameras.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                switchAvailable = hasBack && hasFront
                if (!hasBack && !hasFront) error("No camera")
                val actualFacing = if (facing == CameraSelector.LENS_FACING_BACK && !hasBack)
                    CameraSelector.LENS_FACING_FRONT else if (facing == CameraSelector.LENS_FACING_FRONT && !hasFront)
                    CameraSelector.LENS_FACING_BACK else facing
                val selector = CameraSelector.Builder().requireLensFacing(actualFacing).build()
                val preview = Preview.Builder().build().apply { setSurfaceProvider(previewView.surfaceProvider) }
                val boundCamera = if (videoMode) {
                    val recorder = Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.HD,
                        FallbackStrategy.lowerQualityOrHigherThan(Quality.HD))).build()
                    val capture = VideoCapture.withOutput(recorder)
                    videoCapture = capture
                    cameras.bindToLifecycle(owner, selector, preview, capture)
                } else {
                    val capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                    photoCapture = capture
                    cameras.bindToLifecycle(owner, selector, preview, capture)
                }
                interactions.bind(boundCamera, owner)
                message = null
                ready = true
            } catch (_: Exception) {
                message = "This camera could not start. Try again, switch cameras if available, or import from your gallery."
            }
        }, executor)
        onDispose { disposed = true; interactions.unbind(); recording?.stop(); provider?.unbindAll() }
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) { interactions.refresh(); interactions.enabled = latestCanAdjust }
            if (event == Lifecycle.Event.ON_STOP) interactions.pause()
            if (event == Lifecycle.Event.ON_RESUME &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) audio = false
            if (event == Lifecycle.Event.ON_STOP && recording != null) {
                finalizing = true
                recording?.stop()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    fun captureFile(extension: String, look: CameraLook = CameraLook.ORIGINAL): File {
        val directory = stagingDirectory.apply { if (!exists()) check(mkdirs()) }
        check(directory.usableSpace > 32L * 1024 * 1024)
        return File.createTempFile(if (extension == "jpg") look.capturePrefix() else "Video-", ".$extension", directory)
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { closeOrStop() }, enabled = !save.saving && !takingPhoto && !finalizing) { Text("Back to album") }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilterChip(selected = !videoMode, enabled = !blocked, onClick = { videoMode = false }, label = { Text("Photo mode") })
                FilterChip(selected = videoMode, enabled = !blocked, onClick = { videoMode = true }, label = { Text("Video mode") })
                TextButton(enabled = !blocked && switchAvailable, onClick = {
                    facing = if (facing == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
                }) { Text("Switch camera") }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                AndroidView(factory = { previewView }, update = { CameraFilterEngine.preview(it, if (videoMode) CameraLook.ORIGINAL else photoLook) },
                    onRelease = { CameraFilterEngine.preview(it, CameraLook.ORIGINAL) }, modifier = Modifier.fillMaxSize())
                CameraFocusIndicator(interactionState.focus)
                Box(Modifier.align(Alignment.BottomStart).padding(4.dp)) {
                    CameraAdjustmentControls(interactionState, canAdjust,
                        onZoom = interactions::zoomTo, onExposure = interactions::expose,
                        onFocusCentre = { interactions.focus(previewView.width / 2f, previewView.height / 2f) })
                }
                if (!videoMode && compact) Box(Modifier.align(Alignment.TopEnd)) {
                    CameraLookControls(photoLook, !blocked, compact = true) { lookName = it.name }
                }
            }
            if (!videoMode && !compact) CameraLookControls(photoLook, !blocked) { lookName = it.name }
            else if (!videoMode) Text(if (photoLook == CameraLook.ORIGINAL) "Saves original photo."
                else "Saves original + ${photoLook.label} copy (up to 2048 px).", style = MaterialTheme.typography.bodySmall)
            else Text("Video records original colours. Photo looks return in Photo mode.", style = MaterialTheme.typography.bodySmall)
            Text(if (ready) (if (videoMode) "Video camera ready" else "Photo camera ready") else "Starting camera…",
                style = MaterialTheme.typography.bodySmall)
            interactionState.feedback?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (!ready && message != null) TextButton(onClick = { retry++ }) { Text("Retry camera") }
            save.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                Button(onClick = { save.pending?.let(onCaptured) }, enabled = !save.saving) { Text("Retry saving capture") }
                TextButton(onClick = { discardDialog = true }, enabled = !save.saving) { Text("Discard capture") }
            }
            if (save.saving) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Saving capture to album…") }
            if (videoMode) {
                TextButton(enabled = !blocked, onClick = {
                    if (audio) audio = false
                    else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) audio = true
                    else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text(if (audio) "Sound: on" else "Sound: off") }
                if (recording != null) Text("Recording: ${seconds}s")
                Text("Up to 5 minutes. Leaving the camera stops and saves the clip.", style = MaterialTheme.typography.bodySmall)
            }
            Button(enabled = ready && !save.saving && save.pending == null && !takingPhoto && !finalizing && (recording != null || !interactionState.adjusting),
                modifier = Modifier.fillMaxWidth(), onClick = shutter@ {
                    if (!ready || save.saving || save.pending != null || takingPhoto || finalizing || (recording == null && interactions.state.adjusting)) return@shutter
                    if (recording != null) {
                        finalizing = true
                        recording?.stop()
                    } else if (videoMode) {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                            message = "Camera permission is required. Return to the album and open capture again."
                        } else try {
                            val file = captureFile("mp4")
                            val options = FileOutputOptions.Builder(file).setFileSizeLimit(LocalMediaStorage.MAX_BYTES)
                                .setDurationLimitMillis(300_000).build()
                            var pending = videoCapture!!.output.prepareRecording(context, options)
                            if (audio && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                                pending = pending.withAudioEnabled()
                            seconds = 0
                            recording = pending.start(executor) { event ->
                                when (event) {
                                    is VideoRecordEvent.Status -> seconds = event.recordingStats.recordedDurationNanos / 1_000_000_000
                                    is VideoRecordEvent.Finalize -> {
                                        recording?.close(); recording = null; finalizing = false
                                        if (event.error in listOf(VideoRecordEvent.Finalize.ERROR_NONE,
                                                VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED,
                                                VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED,
                                                VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE) && file.length() > 0) captured(file)
                                        else { file.delete(); message = "Recording failed. Try recording again." }
                                    }
                                }
                            }
                        } catch (_: Exception) { message = "Could not start recording. Check storage and retry." }
                    } else try {
                        val file = captureFile("jpg", photoLook)
                        takingPhoto = true
                        photoCapture!!.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), executor,
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(result: ImageCapture.OutputFileResults) { takingPhoto = false; captured(file) }
                                override fun onError(error: ImageCaptureException) {
                                    takingPhoto = false; file.delete(); message = "Photo capture failed. Try again."
                                }
                            })
                    } catch (_: Exception) { takingPhoto = false; message = "Could not take a photo. Check storage and retry." }
                }) { Text(if (finalizing) "Finishing video…" else if (recording != null) "Stop & save video"
                    else if (videoMode) "Start recording" else "Take photo") }
        }
    }
    if (discardDialog) AlertDialog(onDismissRequest = { discardDialog = false }, title = { Text("Discard this capture?") },
        text = { Text("This unsaved capture will be removed. Existing album media is unchanged.") },
        confirmButton = { TextButton(onClick = { discardDialog = false; onDiscard() }) { Text("Discard unsaved capture") } },
        dismissButton = { TextButton(onClick = { discardDialog = false }) { Text("Keep capture") } })
}
