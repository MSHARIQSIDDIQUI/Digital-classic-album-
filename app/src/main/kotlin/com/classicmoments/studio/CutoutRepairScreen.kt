package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

private val RepairSaver = Saver<List<RepairStroke>, FloatArray>(save = { CutoutRepair.encode(it) },
    restore = { runCatching { CutoutRepair.decode(it) }.getOrDefault(emptyList()) })
private class RepairImages(val original: Bitmap, val cutout: Bitmap) {
    fun close() { original.recycle(); cutout.recycle() }
}

@Composable
internal fun CutoutRepairScreen(source: File, draft: File, onApplied: (File) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    var strokes by rememberSaveable(draft.name, stateSaver = RepairSaver) { mutableStateOf(emptyList<RepairStroke>()) }
    var redo by rememberSaveable(draft.name, stateSaver = RepairSaver) { mutableStateOf(emptyList<RepairStroke>()) }
    var modeName by rememberSaveable { mutableStateOf(RepairMode.RESTORE.name) }
    var radius by rememberSaveable { mutableFloatStateOf(.03f) }
    var guide by rememberSaveable { mutableStateOf(true) }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var panX by rememberSaveable { mutableFloatStateOf(0f) }; var panY by rememberSaveable { mutableFloatStateOf(0f) }
    var moving by rememberSaveable { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var images by remember(source.path, draft.path) { mutableStateOf<RepairImages?>(null) }
    var active by remember { mutableStateOf(emptyList<RepairPoint>()) }
    var viewport by remember { mutableStateOf(Size.Zero) }
    var busy by remember { mutableStateOf(false) }; var message by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val mode = RepairMode.valueOf(modeName)
    LaunchedEffect(source.path, draft.path) {
        var pending: RepairImages? = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                var original = PhotoEditorEngine.decode(source, 1024); var removed: Bitmap? = null
                try {
                    removed = PhotoEditorEngine.decode(draft, 1024)
                    require(kotlin.math.abs(original.width - removed.width) <= 2 && kotlin.math.abs(original.height - removed.height) <= 2) { "Run removal again before correcting this cutout." }
                    if (original.width != removed.width || original.height != removed.height) {
                        val scaled = Bitmap.createScaledBitmap(original, removed.width, removed.height, true)
                        if (scaled !== original) original.recycle(); original = scaled
                    }
                    RepairImages(original, removed).also { pending = it }
                } catch (failure: Throwable) { removed?.recycle(); original.recycle(); throw failure }
            }
            currentCoroutineContext().ensureActive(); images = loaded; pending = null
        } catch (canceled: CancellationException) { throw canceled }
        catch (_: OutOfMemoryError) { message = "Not enough memory to repair this photo. Close other apps and retry." }
        catch (failure: Exception) { message = failure.message ?: "Could not open the cutout." }
        finally { pending?.close() }
    }
    DisposableEffect(images) { val owned = images; onDispose { owned?.close() } }
    fun close() {
        if (busy) { job?.cancel(); onClose() }
        else if (strokes.isNotEmpty()) discard = true else onClose()
    }
    fun commit(points: List<RepairPoint>) {
        if (points.isNotEmpty() && strokes.size < CutoutRepair.MAX_STROKES) {
            strokes = strokes + RepairStroke(mode, radius, points); redo = emptyList()
        }
        active = emptyList()
    }
    fun geometry(image: Bitmap): FloatArray {
        val fit = min(viewport.width / image.width, viewport.height / image.height) * zoom
        val travelX = ((image.width * fit - viewport.width) / 2).coerceAtLeast(0f)
        val travelY = ((image.height * fit - viewport.height) / 2).coerceAtLeast(0f)
        return floatArrayOf(fit, (viewport.width - image.width * fit) / 2 + panX * travelX,
            (viewport.height - image.height * fit) / 2 + panY * travelY, travelX, travelY)
    }
    fun point(position: Offset, image: Bitmap, clamp: Boolean = false): RepairPoint? {
        val g = geometry(image); if (g[0] <= 0) return null
        val x = (position.x - g[1]) / (image.width * g[0]); val y = (position.y - g[2]) / (image.height * g[0])
        return if (clamp || (x in 0f..1f && y in 0f..1f)) RepairPoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f)) else null
    }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Repair cutout", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = { close() }) { Text(if (busy) "Cancel and close" else "Close repair") }
                }
                Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().onSizeChanged { viewport = Size(it.width.toFloat(), it.height.toFloat()) }) {
                    val bitmaps = images
                    if (bitmaps == null) Text(message ?: "Opening correction preview...", Modifier.align(Alignment.Center))
                    else Canvas(Modifier.fillMaxSize().testTag("cutout-repair-canvas").semantics { contentDescription = "Cutout repair canvas" }
                        .pointerInput(bitmaps, viewport, zoom, moving, mode, radius, busy) {
                            if (!busy) detectTapGestures { position ->
                                if (!moving) point(position, bitmaps.original)?.let { commit(listOf(it)) }
                            }
                        }
                        .pointerInput(bitmaps, viewport, zoom, moving, mode, radius, busy) {
                            if (!busy) detectDragGestures(onDragStart = { position ->
                                active = if (!moving && strokes.size < CutoutRepair.MAX_STROKES) point(position, bitmaps.original)?.let { listOf(it) } ?: emptyList() else emptyList()
                            }, onDragEnd = { commit(active) }, onDragCancel = { active = emptyList() }) { change, delta ->
                                change.consume()
                                if (moving) {
                                    val g = geometry(bitmaps.original)
                                    panX = if (g[3] > 0) (panX + delta.x / g[3]).coerceIn(-1f, 1f) else 0f
                                    panY = if (g[4] > 0) (panY + delta.y / g[4]).coerceIn(-1f, 1f) else 0f
                                } else if (active.isNotEmpty()) point(change.position, bitmaps.original, true)?.let { next ->
                                    val retained = if (active.size >= 128) active.filterIndexed { index, _ -> index % 2 == 0 } else active
                                    active = retained + next
                                }
                            }
                        }) {
                        drawIntoCanvas { draw ->
                            val canvas = draw.nativeCanvas; val checkpoint = canvas.save()
                            try {
                                val g = geometry(bitmaps.original)
                                canvas.translate(g[1], g[2]); canvas.scale(g[0], g[0]); canvas.clipRect(0, 0, bitmaps.original.width, bitmaps.original.height)
                                val paint = Paint(); val tile = 20f / g[0].coerceAtLeast(.01f)
                                var y = 0
                                while (y * tile < bitmaps.original.height) { var x = 0; while (x * tile < bitmaps.original.width) {
                                    paint.color = if ((x + y) % 2 == 0) 0xFFF7F3EB.toInt() else 0xFFD1CDC4.toInt()
                                    canvas.drawRect(x * tile, y * tile, (x + 1) * tile, (y + 1) * tile, paint); x++
                                }; y++ }
                                if (guide) canvas.drawBitmap(bitmaps.original, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 55 })
                                val layer = canvas.saveLayer(0f, 0f, bitmaps.original.width.toFloat(), bitmaps.original.height.toFloat(), null)
                                try { CutoutRepairEngine.draw(canvas, bitmaps.original, bitmaps.cutout,
                                    strokes + if (active.isNotEmpty()) listOf(RepairStroke(mode, radius, active)) else emptyList()) }
                                finally { canvas.restoreToCount(layer) }
                            } finally { canvas.restoreToCount(checkpoint) }
                        }
                    }
                }
                Column(Modifier.heightIn(max = 290.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Restore paints original photo pixels back into missing subjects. Erase removes unwanted background. The faint source guide is preview-only; turn it off to inspect transparency.", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RepairMode.entries.forEach { option -> FilterChip(selected = mode == option, enabled = !busy,
                            onClick = { modeName = option.name; moving = false }, label = { Text(if (option == RepairMode.RESTORE) "Restore" else "Erase") }, modifier = Modifier.weight(1f)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled = !busy && strokes.isNotEmpty(), onClick = { redo = redo + strokes.last(); strokes = strokes.dropLast(1) }) { Text("Undo correction") }
                        TextButton(enabled = !busy && redo.isNotEmpty(), onClick = { strokes = strokes + redo.last(); redo = redo.dropLast(1) }) { Text("Redo correction") }
                    }
                    Text("Brush size: ${(radius * 1000).roundToInt() / 10f}%")
                    Slider(radius, { radius = it }, enabled = !busy, valueRange = .005f.. .12f, modifier = Modifier.testTag("repair-brush-size"))
                    Text("Zoom: ${(zoom * 100).roundToInt()}%")
                    Slider(zoom, { zoom = it; panX = 0f; panY = 0f }, enabled = !busy, valueRange = 1f..3f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(moving, { moving = it }, enabled = !busy); Text(if (moving) "Drag to move the zoomed view" else "Drag to paint", Modifier.padding(start = 8.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(guide, { guide = it }, enabled = !busy); Text("Source guide (not saved)", Modifier.padding(start = 8.dp))
                    }
                    if (strokes.size >= CutoutRepair.MAX_STROKES) Text("Apply these corrections, then reopen repair to continue.")
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Button(enabled = !busy && images != null && strokes.isNotEmpty(), modifier = Modifier.fillMaxWidth(), onClick = {
                    busy = true; message = null
                    val changes = strokes.toList()
                    job = scope.launch {
                        var generated: File? = null; var accepted = false
                        try {
                            val file = CutoutRepairEngine.save(context, source, draft, changes).also { generated = it }
                            currentCoroutineContext().ensureActive(); accepted = true; onApplied(file)
                        } catch (canceled: CancellationException) { throw canceled }
                        catch (_: OutOfMemoryError) { message = "Not enough memory to apply corrections. Try fewer strokes." }
                        catch (failure: Exception) { message = failure.message ?: "Could not apply corrections." }
                        finally {
                            if (!accepted) withContext(NonCancellable + Dispatchers.IO) { generated?.delete() }
                            busy = false
                        }
                    }
                }) { Text("Apply corrections") }
            }
        }
        if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("Discard corrections?") },
            text = { Text("These brush strokes have not been applied. Your existing cutout is unchanged.") },
            confirmButton = { TextButton(onClick = { discard = false; onClose() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } })
    }
}
