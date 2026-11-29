package com.classicmoments.studio

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import kotlin.math.hypot

private data class AutoHealRequest(val stroke: BeautyStroke, val draft: BeautyEdits)

private data class BeautyPreview(val edits: BeautyEdits, val bitmap: Bitmap)

@Composable
internal fun BeautyStudioScreen(mediaId: String, source: Bitmap, initial: BeautyEdits,
    onApply: (BeautyEdits) -> Unit, onClose: () -> Unit) {
    var history by rememberSaveable(mediaId, stateSaver = PhotoHistorySaver) {
        mutableStateOf(PhotoEditHistory(listOf(PhotoEdits(beauty = initial))))
    }
    val draft = history.current.beauty
    var toolName by rememberSaveable(mediaId) { mutableStateOf(BeautyTool.BLEMISH.name) }
    val tool = BeautyTool.valueOf(toolName)
    var radius by rememberSaveable { mutableFloatStateOf(.02f) }
    var strength by rememberSaveable { mutableFloatStateOf(.5f) }
    var lightness by rememberSaveable { mutableFloatStateOf(.1f) }
    var warmth by rememberSaveable { mutableFloatStateOf(0f) }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var cx by rememberSaveable { mutableFloatStateOf(.5f) }; var cy by rememberSaveable { mutableFloatStateOf(.5f) }
    var tx by rememberSaveable { mutableIntStateOf(5000) }; var ty by rememberSaveable { mutableIntStateOf(5000) }
    var sx by rememberSaveable { mutableIntStateOf(-1) }; var sy by rememberSaveable { mutableIntStateOf(-1) }
    val sample = if (sx >= 0 && sy >= 0) BeautyPoint(sx,sy) else null
    var autoSample by rememberSaveable { mutableStateOf(true) }
    var autoRequest by remember { mutableStateOf<AutoHealRequest?>(null) }
    val findingSample = autoRequest != null
    val sourcePixels = remember(source) { lazy { IntArray(source.width*source.height).also {
        source.getPixels(it,0,source.width,0,0,source.width,source.height)
    } } }
    var modeName by rememberSaveable { mutableStateOf(BeautyInteraction.RETOUCH.name) }
    val mode = BeautyInteraction.valueOf(modeName)
    var before by rememberSaveable { mutableStateOf(false) }
    var precision by rememberSaveable { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    var renderError by remember { mutableStateOf<String?>(null) }
    var rendering by remember { mutableStateOf(true) }
    val preview by produceState<BeautyPreview?>(null, source, draft) {
        rendering = true; renderError = null
        var allocated: Bitmap? = null
        try {
            delay(100)
            withContext(Dispatchers.Default) {
                val job = currentCoroutineContext()
                allocated = PhotoBeautyRenderer.render(source, draft) { job.ensureActive() }
            }
            currentCoroutineContext().ensureActive()
            value = BeautyPreview(draft, allocated!!); allocated = null
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            renderError = "Retouch preview failed. Undo or reset these retouches."
        } catch (_: OutOfMemoryError) { renderError = "Not enough memory for retouch preview. Undo or close and reopen the photo." }
        finally { allocated?.recycle(); rendering = false }
    }
    val ready = !rendering && renderError == null && preview?.edits == draft
    val canPaint = ready && !findingSample && !before && draft.strokes.size < BeautyEdits.MAX_STROKES
    fun commit(value: BeautyEdits) { history = history.record(history.current.copy(beauty=value)); before=false; hint=null }
    LaunchedEffect(autoRequest) {
        val request = autoRequest ?: return@LaunchedEffect
        try {
            val match = withContext(Dispatchers.Default) {
                val job = currentCoroutineContext()
                AutoHeal.find(sourcePixels.value,source.width,source.height,request.stroke.points.first(),request.stroke.radius) { job.ensureActive() }
            }
            if (match == null) hint = "No reliable nearby sample found. Choose Sample clean skin manually or use a smaller brush."
            else {
                sx=match.x;sy=match.y
                commit(request.draft.append(request.stroke.copy(sample=match)))
                hint="Nearby sample chosen automatically. Compare the result; undo and sample manually if needed."
            }
        } catch(error: Exception) {
            if(error is CancellationException) throw error
            hint="Automatic sampling failed. Choose a clean sample manually."
        } catch(_: OutOfMemoryError) { hint="Not enough memory for automatic sampling. Use manual sampling." }
        finally { autoRequest=null }
    }
    fun paint(points: List<BeautyPoint>) {
        if (!canPaint) return
        if (tool == BeautyTool.BLEMISH && autoSample) {
            autoRequest=AutoHealRequest(BeautyStroke(tool,listOf(points.first()),radius,strength,lightness,warmth,points.first()),draft)
            hint="Finding a nearby sample...";return
        }
        if (tool == BeautyTool.BLEMISH && sample == null) { hint = "First tap Sample clean skin, then tap a clear patch near the blemish."; return }
        val selected = if (tool == BeautyTool.BLEMISH) listOf(points.first()) else points
        if (tool == BeautyTool.BLEMISH && sample != null) {
            val point = selected.first()
            val distance = hypot((point.x-sample.x)/10000f*source.width, (point.y-sample.y)/10000f*source.height)
            if (distance < radius*minOf(source.width,source.height)*2) { hint = "Choose a clean sample a little farther from this spot, or reduce the brush size."; return }
        }
        commit(draft.append(BeautyStroke(tool, selected, radius, strength, lightness, warmth, if(tool == BeautyTool.BLEMISH) sample else null)))
    }
    fun close() { if(draft != initial) discard=true else onClose() }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth=false)) {
        BackHandler { close() }
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                val panelHeight = (maxHeight*.4f).coerceIn(130.dp,310.dp)
                Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text("Beauty Studio", style=MaterialTheme.typography.titleLarge, modifier=Modifier.weight(1f))
                        TextButton(onClick={ close() }) { Text("Close retouch") }
                    }
                    BeautyRetouchPreview(if(before) source else preview?.bitmap ?: source, zoom,cx,cy,radius,BeautyPoint(tx,ty),
                        if(before) null else sample,mode,canPaint,Modifier.fillMaxWidth().weight(1f),
                        onCentre={ x,y -> cx=x;cy=y }, onCursor={ tx=it.x;ty=it.y },
                        onSample={ autoSample=false;sx=it.x;sy=it.y;modeName=BeautyInteraction.RETOUCH.name;hint="Sample selected. Now tap the blemish." }, onStroke={ paint(it) })
                    if(rendering || findingSample) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceEvenly) {
                        TextButton(enabled=history.canUndo && !findingSample, onClick={ history=history.undo();before=false }) { Text("Undo retouch") }
                        TextButton(enabled=history.canRedo && !findingSample, onClick={ history=history.redo();before=false }) { Text("Redo retouch") }
                        TextButton(onClick={ before=!before }) { Text(if(before) "Show retouched" else "Before retouch") }
                    }
                    Column(Modifier.fillMaxWidth().height(panelHeight).verticalScroll(rememberScrollState()).testTag("beauty-controls"),
                        verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text("Manual local retouch on the full photo, before crop and filters. No automatic face detection.", style=MaterialTheme.typography.bodySmall)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            BeautyTool.entries.forEach { value -> FilterChip(tool == value, enabled=!findingSample, onClick={ toolName=value.name;before=false;modeName=BeautyInteraction.RETOUCH.name;hint=null }, label={ Text(value.label) }) }
                        }
                        Text(when(tool) {
                            BeautyTool.BLEMISH -> "Auto sample: tap a small blemish to find a nearby patch. It does not detect skin or faces. Use low strength and compare; choose a manual sample if a patch shows. Avoid eyes, lips and hair."
                            BeautyTool.UNDER_EYE -> "Brush only the dark area below each eye. Use a low strength and avoid the eyeball and lashes."
                            BeautyTool.TONE -> "Brush the skin areas you want to adjust. Lightness and warmth affect painted areas only."
                        }, style=MaterialTheme.typography.bodySmall)
                        if(tool == BeautyTool.BLEMISH) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Checkbox(checked=autoSample,enabled=!findingSample,onCheckedChange={ autoSample=it;modeName=BeautyInteraction.RETOUCH.name;hint=null },
                                modifier=Modifier.testTag("beauty-auto-sample").semantics { contentDescription="Auto sample nearby texture" })
                            Text("Auto sample")
                        }
                        if(tool == BeautyTool.BLEMISH) OutlinedButton(enabled=canPaint, onClick={ autoSample=false;before=false;modeName=BeautyInteraction.SAMPLE.name;hint="Tap a clear patch close to the blemish. The green ring marks the sample." }) {
                            Text(if(mode == BeautyInteraction.SAMPLE) "Tap clean skin on photo" else "Sample clean skin")
                        }
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            FilterChip(mode == BeautyInteraction.RETOUCH, onClick={ modeName=BeautyInteraction.RETOUCH.name }, label={ Text("Retouch mode") })
                            FilterChip(mode == BeautyInteraction.MOVE, onClick={ modeName=BeautyInteraction.MOVE.name }, label={ Text("Move view") })
                        }
                        BeautySlider("Zoom", zoom,1f..4f,true,"beauty-zoom") { zoom=it }
                        TextButton(onClick={ zoom=1f;cx=.5f;cy=.5f }) { Text("Fit photo") }
                        BeautySlider("Brush size",radius,.005f.. .08f,!before,"beauty-size") { radius=it }
                        BeautySlider("Strength",strength,.1f..1f,!before,"beauty-strength") { strength=it }
                        if(tool == BeautyTool.TONE) {
                            BeautySlider("Skin lightness",lightness,-.3f.. .3f,!before,"beauty-lightness") { lightness=it }
                            BeautySlider("Skin warmth",warmth,-.3f.. .3f,!before,"beauty-warmth") { warmth=it }
                        }
                        Text("Settings apply to your next tap or stroke. Release your finger to preview. Use Move view to pan a zoomed photo.",style=MaterialTheme.typography.bodySmall)
                        TextButton(onClick={ precision=!precision }) { Text(if(precision) "Hide precision point" else "Precision point controls") }
                        if(precision) {
                            BeautySlider("Target horizontal",tx/10000f,0f..1f,canPaint,"beauty-target-x") { tx=(it*10000).toInt() }
                            BeautySlider("Target vertical",ty/10000f,0f..1f,canPaint,"beauty-target-y") { ty=(it*10000).toInt() }
                            if(tool == BeautyTool.BLEMISH) OutlinedButton(enabled=canPaint,onClick={ autoSample=false;sx=tx;sy=ty;modeName=BeautyInteraction.RETOUCH.name;hint="Clean skin sample selected." }) { Text("Sample at crosshair") }
                            OutlinedButton(enabled=canPaint,onClick={ paint(listOf(BeautyPoint(tx,ty))) }) { Text("Retouch at crosshair") }
                        }
                        Text("${draft.strokes.size}/${BeautyEdits.MAX_STROKES} retouches. Undo removes one stroke. Apply returns to Photo studio; Save edited copy writes a new JPEG up to 2048 px.",style=MaterialTheme.typography.bodySmall)
                        if(draft.strokes.size >= BeautyEdits.MAX_STROKES) Text("Retouch limit reached. Undo a stroke or apply and save this pass.")
                        (renderError ?: hint)?.let { Text(it,color=if(renderError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
                        TextButton(enabled=draft.strokes.isNotEmpty() && !findingSample,onClick={ commit(BeautyEdits()) }) { Text("Reset retouches") }
                    }
                    Button(enabled=ready && !findingSample && draft != initial,onClick={ onApply(draft) },modifier=Modifier.fillMaxWidth().testTag("beauty-apply")) { Text("Apply retouches") }
                }
            }
        }
        if(discard) AlertDialog(onDismissRequest={ discard=false },title={ Text("Discard retouch changes?") },text={ Text("Your original and the Photo studio edits stay unchanged.") },
            confirmButton={ TextButton(onClick=onClose) { Text("Discard retouches") } },dismissButton={ TextButton(onClick={ discard=false }) { Text("Keep retouching") } })
    }
}

@Composable
private fun BeautySlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, enabled: Boolean,
    tag: String, onChange: (Float) -> Unit) {
    Text(label,style=MaterialTheme.typography.labelLarge)
    Slider(value,onChange,enabled=enabled,valueRange=range,modifier=Modifier.testTag(tag).semantics { contentDescription=label })
}
