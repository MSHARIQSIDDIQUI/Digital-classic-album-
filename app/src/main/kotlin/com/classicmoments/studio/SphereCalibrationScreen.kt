package com.classicmoments.studio

import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.view.Display
import androidx.activity.compose.BackHandler
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun SphereCalibrationScreen(model: SphereCalibrationViewModel,store: SphereCalibrationStore,onExport: ()->Unit,onClose: ()->Unit) {
    val context=LocalContext.current;val owner=LocalLifecycleOwner.current
    val state by model.state.collectAsStateWithLifecycle()
    var foreground by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var previewRequested by remember { mutableStateOf(true) }
    var resourceSample by remember { mutableStateOf(CalibrationResources()) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    var slot by remember { mutableIntStateOf(0) }
    var reference by remember { mutableStateOf<Float?>(null) }
    var started by remember { mutableLongStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var discard by remember { mutableStateOf(false) }
    var review by remember { mutableIntStateOf(-1) }
    var camera by remember { mutableStateOf<SphereCalibrationCamera?>(null) }
    var sensor by remember { mutableStateOf<SphereCalibrationSensors?>(null) }
    var pose by remember { mutableStateOf<CalibrationPose?>(null) }
    var stable by remember { mutableLongStateOf(0) }
    val preview=remember { PreviewView(context).apply { implementationMode=PreviewView.ImplementationMode.COMPATIBLE;scaleType=PreviewView.ScaleType.FIT_CENTER } }
    val rotation={ preview.display?.rotation ?: (context.getSystemService(android.content.Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: 0 }
    val resources=resourceSample.copy(foreground=foreground)
    val resourceError=resources.refusal()
    val active=foreground && previewRequested && resourceError==null && state.operation!=CalibrationOperation.EXPORT
    DisposableEffect(owner) {
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_RESUME) foreground=true
            if(event==Lifecycle.Event.ON_PAUSE) { foreground=false;previewRequested=false;model.cancelWaiting() }
        }
        owner.lifecycle.addObserver(observer);onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(foreground) {
        if(!foreground) { resourceSample=CalibrationResources();return@LaunchedEffect }
        while(true) { resourceSample=withContext(Dispatchers.Default) { calibrationResources(context.applicationContext,foreground) };delay(1000) }
    }
    LaunchedEffect(active) {
        if(!active) { pose=null;stable=0;return@LaunchedEffect }
        while(true) {
            now=SystemClock.elapsedRealtimeNanos();pose=sensor?.buffer?.latest;stable=sensor?.buffer?.stableNanos ?: 0
            if(active && SphereCalibration.previewExpired(started,now)) { previewRequested=false;model.cancelWaiting();cameraError="Two-minute preview limit reached. Rest, then resume if needed." }
            delay(100)
        }
    }
    LaunchedEffect(resourceError) { if(resourceError!=null && started>0) { previewRequested=false;model.cancelWaiting() } }
    DisposableEffect(active,owner) {
        if(active) {
            val sensors=SphereCalibrationSensors(context.applicationContext,rotation)
            sensor=sensors;reference=null;started=SystemClock.elapsedRealtimeNanos();ready=false;cameraError=null
            var controller: SphereCalibrationCamera?=null
            if(!sensors.available || !sensors.start()) {
                cameraError="A working rotation sensor is required for calibration.";previewRequested=false
            } else {
                controller=SphereCalibrationCamera(context,owner,preview,rotation,
                    onReady={ ready=true },onError={ cameraError=it;previewRequested=false;model.cancelWaiting() })
                camera=controller;controller.start()
            }
            onDispose { controller?.close();sensors.stop();ready=false;reference=null;camera=null;sensor=null;pose=null;model.cancelWaiting() }
        } else onDispose {}
    }
    LaunchedEffect(state.operation) {
        if(state.operation==CalibrationOperation.CAPTURE) {
            delay(10000);previewRequested=false;model.cancelWaiting();cameraError="Capture timed out. Earlier calibration shots remain available."
        }
    }
    val poseError=SphereCalibration.captureRefusal(pose,reference,slot,stable,now)
    val canReference=active && ready && !state.busy && pose?.let { now>=it.timeNanos && now-it.timeNanos<=200_000_000 && abs(it.pitch)<=5 && abs(it.roll)<=5 }==true && stable>=500_000_000
    val canCapture=active && ready && !state.busy && state.session!=null && poseError==null && sensor!=null
    fun close() { model.cancelWaiting();previewRequested=false;onClose() }
    BackHandler { if(!state.busy || state.operation==CalibrationOperation.CAPTURE) close() }
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val previewHeight=(maxHeight*.28f).coerceIn(90.dp,230.dp)
            Column(Modifier.fillMaxSize().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("360 camera calibration",style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                    TextButton(enabled=!state.busy || state.operation==CalibrationOperation.CAPTURE,onClick={ close() }) { Text("Back to album") }
                }
                Box(Modifier.fillMaxWidth().height(previewHeight)) {
                    if(active) AndroidView(factory={ preview },modifier=Modifier.fillMaxSize())
                    else Text("Preview paused",Modifier.align(Alignment.Center))
                    Text("+",Modifier.align(Alignment.Center),style=MaterialTheme.typography.headlineLarge,color=androidx.compose.ui.graphics.Color.White)
                }
                if(state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text("Experimental: three overlapping normal photos for camera/sensor calibration. This does not create a 360 photo.",style=MaterialTheme.typography.bodyMedium)
                    Text("Use a still, textured scene several metres away. Keep the phone level and near the same position. First aim forward and set the reference.",style=MaterialTheme.typography.bodySmall)
                    (resourceError ?: cameraError)?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                    if(!previewRequested) OutlinedButton(enabled=foreground && resourceError==null && !state.busy,onClick={ previewRequested=true }) { Text("Resume calibration preview") }
                    pose?.let { Text("Direction ${reference?.let { ref -> SphereCalibration.angle(it.heading-ref).roundToInt().toString() } ?: "not set"} | tilt ${it.pitch.roundToInt()} | level ${it.roll.roundToInt()}",style=MaterialTheme.typography.labelLarge) }
                    OutlinedButton(enabled=canReference,onClick={ reference=pose!!.heading;slot=0;review=-1 },modifier=Modifier.testTag("calibration-reference")) { Text("Set front reference") }
                    CalibrationTargetControls(slot,!state.busy) { slot=it;review=-1 }
                    if(reference!=null && pose!=null) {
                        val delta=SphereCalibration.angle(SphereCalibration.targets[slot]-SphereCalibration.angle(pose!!.heading-reference!!))
                        Text(if(abs(delta)<=3) "Direction aligned" else "Turn ${if(delta<0) "left" else "right"} ${abs(delta).roundToInt()} degrees",style=MaterialTheme.typography.titleMedium)
                        if(abs(pose!!.pitch)>5) Text(if(pose!!.pitch>0) "Tilt the camera down to the horizon." else "Tilt the camera up to the horizon.")
                        if(abs(pose!!.roll)>5) Text("Keep the phone upright and level.")
                    }
                    Text(if(!ready && active) "Starting the bounded camera..." else if(canCapture) "Aligned. Hold the scene steady and capture." else poseError ?: "Waiting for camera/resource checks.")
                    state.message?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
                    Text("Saved calibration shots: ${state.session?.frames?.size ?: 0}/3. One device-wide set is kept privately, separate from albums, until you export a ZIP. Reopening requires a fresh reference; retake all three to compare one continuous session.",style=MaterialTheme.typography.bodySmall)
                    state.session?.frames?.sortedBy { it.slot }?.forEach { frame ->
                        TextButton(onClick={ review=frame.slot },enabled=!state.busy) { Text("Review ${SphereCalibration.labels[frame.slot]}") }
                    }
                    state.session?.frames?.find { it.slot==review }?.let { frame -> AsyncImage(store.file(frame),"Calibration shot ${frame.slot}",Modifier.fillMaxWidth().height(180.dp),contentScale=ContentScale.Fit) }
                    OutlinedButton(enabled=!state.busy && (state.session?.frames?.isNotEmpty()==true || state.session==null && state.message!=null),onClick={ previewRequested=false;onExport() }) { Text(if(state.session==null) "Export stored shots for recovery" else "Export calibration ZIP") }
                    if(state.operation==CalibrationOperation.EXPORT) TextButton(onClick=model::cancelExport) { Text("Cancel export") }
                    TextButton(enabled=!state.busy,onClick={ discard=true }) { Text("Discard calibration session") }
                    if(state.session==null && !state.busy) TextButton(onClick=model::reload) { Text("Retry loading session") }
                    Text("Preview pauses on background, resource limits or after two minutes. No stitching, uploads or automatic calibration approval. ZIP contains these photos and diagnostic metadata only.",style=MaterialTheme.typography.bodySmall)
                }
                Button(enabled=canCapture,modifier=Modifier.fillMaxWidth().testTag("calibration-capture"),onClick={
                    val sensors=sensor ?: return@Button;val front=reference ?: return@Button
                    if(!active || resourceSample.copy(foreground=foreground).refusal()!=null || SphereCalibration.captureRefusal(sensors.buffer.latest,front,slot,sensors.buffer.stableNanos,SystemClock.elapsedRealtimeNanos())!=null) return@Button
                    val requestResources=resourceSample.copy(foreground=foreground)
                    val requestTime=SystemClock.elapsedRealtimeNanos()
                    val token=model.beginCapture() ?: return@Button;val selectedSlot=slot
                    camera?.take(selectedSlot,front,sensors.epoch,sensors.buffer,onResult={ packet ->
                        val meta=JSONObject(packet.metadata).put("requestElapsedRealtimeNanos",requestTime).put("batteryAtRequest",requestResources.battery).put("thermalAtRequest",requestResources.thermalStatus).put("heapHeadroomAtRequest",requestResources.heapHeadroom)
                        model.received(token,selectedSlot,packet.copy(metadata=meta.toString()))
                    },onFailure={ model.failed(token,it);cameraError=it;previewRequested=false }) ?: model.failed(token,"Camera is paused.")
                }) { Text(if(state.busy) "Working..." else (if(state.session?.frames?.any { it.slot==slot }==true) "Retake " else "Capture ")+SphereCalibration.labels[slot]) }
            }
        }
    }
    if(discard) AlertDialog(onDismissRequest={ discard=false },title={ Text("Discard calibration shots?") },text={ Text("Only this private calibration session will be removed. Export first if you want to keep its photos. Album and gallery media are not part of this session.") },
        confirmButton={ TextButton(onClick={ discard=false;previewRequested=false;model.discard() }) { Text("Discard calibration shots") } },dismissButton={ TextButton(onClick={ discard=false }) { Text("Keep shots") } })
}

@Composable
internal fun CalibrationTargetControls(slot: Int,enabled: Boolean,onSelect: (Int)->Unit) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        SphereCalibration.labels.forEachIndexed { index,label -> FilterChip(selected=slot==index,enabled=enabled,onClick={ onSelect(index) },label={ Text(label) },modifier=Modifier.weight(1f)) }
    }
}
