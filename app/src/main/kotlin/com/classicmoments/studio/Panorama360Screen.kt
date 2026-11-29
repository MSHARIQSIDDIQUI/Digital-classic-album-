package com.classicmoments.studio

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import kotlin.math.roundToInt
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.classicmoments.albums.PanoramaView
import kotlinx.coroutines.*
import java.io.File

private data class PanoramaImage(val demo: Boolean,val bitmap: Bitmap)

@Composable
internal fun Panorama360Screen(mediaId: String,file: File,onClose: ()->Unit,onHome: ()->Unit) {
    var demo by rememberSaveable(mediaId) { mutableStateOf(false) }
    var opened by rememberSaveable(mediaId) { mutableStateOf(false) }
    var controls by rememberSaveable(mediaId) { mutableStateOf(false) }
    var yaw by rememberSaveable(mediaId) { mutableFloatStateOf(0f) }
    var pitch by rememberSaveable(mediaId) { mutableFloatStateOf(0f) }
    var fov by rememberSaveable(mediaId) { mutableFloatStateOf(75f) }
    var error by remember(mediaId,file.path) { mutableStateOf<String?>(null) }
    var rendering by remember { mutableStateOf(true) }
    val context=LocalContext.current
    val supported=remember(context) { (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).deviceConfigurationInfo.reqGlEsVersion >= 0x20000 }
    val loaded by produceState<PanoramaImage?>(null,mediaId,file.path,demo) {
        value=null;error=null
        var decoded: Bitmap?=null
        try {
            withContext(Dispatchers.IO) { decoded=if(demo) PanoramaDemo.create() else PhotoEditorEngine.decode(file,2048) }
            currentCoroutineContext().ensureActive()
            if(!PanoramaView.supports(decoded!!.width,decoded!!.height)) {
                error="This image is not in the supported 2:1 full-sphere format. Use a 360 x 180 equirectangular panorama, not an ordinary photo or partial phone panorama."
            } else { value=PanoramaImage(demo,decoded!!);decoded=null }
        } catch(failure: Exception) {
            if(failure is CancellationException) throw failure
            error="This photo cannot be opened as a panorama. Its album copy is unchanged."
        } catch(_: OutOfMemoryError) { error="Not enough memory to open this panorama. Close other apps and retry." }
        finally { decoded?.recycle() }
    }
    val bitmap=loaded?.takeIf { it.demo==demo }?.bitmap
    val pose=PanoramaView(yaw,pitch,fov)
    fun change(value: PanoramaView) { yaw=value.yaw;pitch=value.pitch;fov=value.fieldOfView }
    Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        AlbumImmersiveWindow(true);BackHandler(onBack=onClose)
        Surface(Modifier.fillMaxSize().testTag("panorama-screen"),color=Color.Black) {
            Box(Modifier.fillMaxSize()) {
                val image=bitmap
                val active=opened && image != null && supported && error==null
                if(active && image != null) {
                    PanoramaGlContent(image,pose,::change,{ controls=!controls },{ rendering=false },{ error=it;rendering=false })
                    if(rendering) CircularProgressIndicator(Modifier.align(Alignment.Center))
                } else Column(Modifier.fillMaxSize().safeDrawingPadding().padding(top=72.dp,start=20.dp,end=20.dp,bottom=170.dp)
                    .verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text(if(demo) "360 photo viewer - demo" else "360 photo viewer",color=Color.White,style=MaterialTheme.typography.headlineSmall)
                    Text("For full 360 x 180 equirectangular photos (2:1). This viewer cannot turn a normal photo into a 360 scene. Partial panoramas, cubemaps, stereo images and 360 video are not supported in this version.",color=Color.White)
                    if(image != null) {
                        Image(image.asImageBitmap(),"Flat panorama preview. Tap to start the interactive 360 view.",Modifier.fillMaxWidth().height(140.dp)
                            .clickable(enabled=supported && error==null,role=Role.Button,onClickLabel="Start 360 view") { opened=true;rendering=true },contentScale=ContentScale.Fit)
                        Text("Flat preview only. Tap Start 360 view below to enable dragging.",color=Color.White,style=MaterialTheme.typography.labelLarge)
                    }
                    if(!supported) Text("OpenGL ES 2.0 is unavailable on this device. Use the ordinary photo viewer.",color=Color.White)
                    error?.let { Text(it,color=Color(0xFFFFB4AB)) }
                    if(image==null && error==null) { CircularProgressIndicator();Text("Loading panorama...",color=Color.White) }
                    Text("Confirm your image is a full-sphere panorama. Drag to look, pinch to zoom, or use direction buttons. A 2:1 shape alone does not prove a photo is 360. Display texture is limited to 2048 px; your source is preserved.",color=Color.White)
                }
                if(!active) Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().safeDrawingPadding(),color=Color(0xFF111820)) {
                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick={ demo=!demo;opened=demo;controls=false;rendering=true;error=null;change(PanoramaView()) },
                            modifier=Modifier.fillMaxWidth().testTag("panorama-demo")) { Text(if(demo) "Use album photo" else "Try demo panorama") }
                        Button(enabled=image!=null && supported && error==null,onClick={ opened=true;rendering=true },
                            modifier=Modifier.fillMaxWidth().testTag("panorama-open")) { Text("Start 360 view") }
                    }
                }
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().safeDrawingPadding().padding(8.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                    Surface(color=MaterialTheme.colorScheme.surface.copy(alpha=.9f)) { TextButton(onClick=onClose,modifier=Modifier.testTag("panorama-back")) { Text("Back to photo") } }
                    Surface(color=MaterialTheme.colorScheme.surface.copy(alpha=.9f)) { TextButton(onClick=onHome,modifier=Modifier.testTag("panorama-home")) { Text("Home") } }
                }
                if(opened && demo && image!=null && error==null && !controls) Surface(Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(8.dp),color=Color.Black.copy(alpha=.7f)) {
                    Text("Demo panorama",Modifier.padding(8.dp),color=Color.White,style=MaterialTheme.typography.labelSmall)
                }
                if(opened && image!=null && error==null) {
                    if(controls) Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.48f).safeDrawingPadding(),color=MaterialTheme.colorScheme.surface.copy(alpha=.96f)) {
                        Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick={ controls=false }) { Text("Hide 360 controls") }
                            Text(if(demo) "Demo panorama. Drag to look; pinch to zoom. No motion sensor is used." else "Drag to look around. Pinch to zoom. No motion sensor is used.",style=MaterialTheme.typography.bodySmall)
                            PanoramaControls(pose,::change)
                            if(demo) TextButton(onClick={ demo=false;opened=false;rendering=true;controls=false;change(PanoramaView()) }) { Text("Use album photo") }
                        }
                    } else Surface(Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(8.dp),color=MaterialTheme.colorScheme.surface.copy(alpha=.85f)) {
                        TextButton(onClick={ controls=true }) { Text("360 controls") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PanoramaControls(view: PanoramaView,onChange: (PanoramaView)->Unit) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
        OutlinedButton(onClick={ onChange(view.look(-15f,0f)) }) { Text("Look left") }
        OutlinedButton(onClick={ onChange(view.look(15f,0f)) }) { Text("Look right") }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
        OutlinedButton(onClick={ onChange(view.look(0f,15f)) }) { Text("Look up") }
        OutlinedButton(onClick={ onChange(view.look(0f,-15f)) }) { Text("Look down") }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
        OutlinedButton(enabled=view.fieldOfView>35f,onClick={ onChange(view.zoom(1.25f)) }) { Text("Zoom in") }
        OutlinedButton(enabled=view.fieldOfView<100f,onClick={ onChange(view.zoom(.8f)) }) { Text("Zoom out") }
        TextButton(onClick={ onChange(PanoramaView()) },modifier=Modifier.testTag("panorama-reset")) { Text("Reset view") }
    }
}

@Composable
private fun PanoramaGlContent(bitmap: Bitmap,pose: PanoramaView,onChange: (PanoramaView)->Unit,onTap: ()->Unit,
    onReady: ()->Unit,onError: (String)->Unit) {
    val context=LocalContext.current;val owner=LocalLifecycleOwner.current
    val change by rememberUpdatedState(onChange);val tap by rememberUpdatedState(onTap)
    val ready by rememberUpdatedState(onReady);val error by rememberUpdatedState(onError)
    val view=remember(bitmap) { PanoramaSurfaceView(context,bitmap,{ change(it) },{ tap() },{ ready() },{ error(it) }) }
    DisposableEffect(view,owner) {
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_RESUME) { view.onResume();view.requestRender() }
            if(event==Lifecycle.Event.ON_PAUSE) view.onPause()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer);view.close() }
    }
    AndroidView(factory={ view },update={ it.setView(pose) },modifier=Modifier.fillMaxSize().testTag("panorama-gl").semantics {
        stateDescription="Heading ${pose.yaw.roundToInt()} degrees, elevation ${pose.pitch.roundToInt()} degrees, field of view ${pose.fieldOfView.roundToInt()} degrees"
    })
}
