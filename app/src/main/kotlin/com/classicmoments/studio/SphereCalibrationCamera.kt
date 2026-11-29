package com.classicmoments.studio

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.util.Size
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.classicmoments.albums.*
import org.json.JSONArray
import org.json.JSONObject

internal data class CalibrationJpeg(val bytes: ByteArray,val rotation: Int,val metadata: String)

@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
internal class SphereCalibrationCamera(private val context: Context,private val owner: LifecycleOwner,
    private val previewView: PreviewView,private val rotation: ()->Int,
    private val onReady: (String)->Unit,private val onError: (String)->Unit) {
    private val executor=ContextCompat.getMainExecutor(context)
    private var closed=false;private var provider: ProcessCameraProvider?=null
    private var preview: Preview?=null;private var capture: ImageCapture?=null
    private var metadata="{}";private var realtime=false
    fun start() {
        val future=ProcessCameraProvider.getInstance(context)
        future.addListener({
            if(!closed) try {
                check(androidx.core.content.ContextCompat.checkSelfPermission(context,android.Manifest.permission.CAMERA)==android.content.pm.PackageManager.PERMISSION_GRANTED)
                val service=future.get();provider=service
                val selector=ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(ResolutionStrategy(Size(1280,960),ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER)).build()
                val view=Preview.Builder().setResolutionSelector(selector).setTargetRotation(rotation()).build()
                val photo=ImageCapture.Builder().setResolutionSelector(selector).setTargetRotation(rotation())
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).setJpegQuality(85).build()
                preview=view;capture=photo;view.setSurfaceProvider(previewView.surfaceProvider)
                val bound=service.bindToLifecycle(owner,CameraSelector.DEFAULT_BACK_CAMERA,view,photo)
                val info=Camera2CameraInfo.from(bound.cameraInfo)
                val physical=info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                val focals=info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                val active=info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
                realtime=info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE)==CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME
                metadata=JSONObject().apply {
                    put("sensorOrientationDegrees",info.getCameraCharacteristic(CameraCharacteristics.SENSOR_ORIENTATION) ?: JSONObject.NULL)
                    put("timestampRealtime",realtime);put("opticalCalibrationVerified",false)
                    if(physical!=null) { put("sensorWidthMm",physical.width.toDouble());put("sensorHeightMm",physical.height.toDouble()) }
                    put("availableFocalLengthsMm",JSONArray().apply { focals?.filter { it.isFinite() }?.forEach { put(it.toDouble()) } })
                    if(active!=null) put("activeSensorPixels",JSONArray(listOf(active.left,active.top,active.width(),active.height())))
                    put("note","Static geometry only; active optical FOV, distortion, exposure and sensor-to-camera alignment remain unverified.")
                }.toString()
                onReady(metadata)
            } catch(_: Exception) { close();onError("Calibration camera could not start within the bounded resolution. Ordinary capture remains available.") }
        },executor)
    }
    fun take(slot: Int,reference: Float,epoch: String,buffer: CalibrationPoseBuffer,onResult: (CalibrationJpeg)->Unit,onFailure: (String)->Unit) {
        val camera=capture
        if(closed || camera==null || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || ContextCompat.checkSelfPermission(context,android.Manifest.permission.CAMERA)!=android.content.pm.PackageManager.PERMISSION_GRANTED) { onFailure("Camera is paused.");return }
        camera.targetRotation=rotation()
        try {
            camera.takePicture(executor,object: ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    var packet: CalibrationJpeg?=null;var failure: String?=null
                    try {
                        if(closed) return
                        require(image.format==ImageFormat.JPEG && image.planes.size==1)
                        require(maxOf(image.width,image.height)<=1600 && image.width.toLong()*image.height<=1_600_000)
                        val bytes=image.planes[0].buffer.duplicate();require(bytes.remaining() in 1..SphereCalibration.MAX_JPEG_BYTES)
                        val data=ByteArray(bytes.remaining());bytes.get(data)
                        val degrees=image.imageInfo.rotationDegrees;require(degrees in listOf(0,90,180,270))
                        val time=image.imageInfo.timestamp
                        val matched=if(realtime && time>=0) buffer.nearest(time) else null
                        val latest=buffer.latest
                        val meta=JSONObject().apply {
                            put("slot",slot);put("referenceEpoch",epoch);put("referenceHeading",reference.toDouble())
                            put("camera",JSONObject(metadata));put("imageTimestampNanos",time);put("rotationDegrees",degrees)
                            put("width",image.width);put("height",image.height)
                            val crop=image.cropRect;put("cropRect",JSONArray(listOf(crop.left,crop.top,crop.width(),crop.height())))
                            put("callbackElapsedRealtimeNanos",android.os.SystemClock.elapsedRealtimeNanos())
                            put("sensorTimestampDeltaNanos",matched?.let { it.timeNanos-time } ?: JSONObject.NULL)
                            put("timestampMatched",matched!=null);put("calibrationVerified",false)
                            for((name,pose) in listOf("matchedPose" to matched,"callbackPose" to latest)) if(pose!=null) put(name,JSONObject().apply {
                                put("sensorTimestampNanos",pose.timeNanos);put("relativeHeading",SphereCalibration.angle(pose.heading-reference).toDouble())
                                put("pitch",pose.pitch.toDouble());put("roll",pose.roll.toDouble())
                            })
                        }.toString()
                        packet=CalibrationJpeg(data,degrees,meta)
                    } catch(_: OutOfMemoryError) { failure="Not enough memory for calibration capture. Preview paused." }
                    catch(_: Exception) { failure="Capture exceeded a format/size limit or could not be read. Preview paused." }
                    finally { image.close() }
                    if(!closed) packet?.let(onResult) ?: failure?.let(onFailure)
                }
                override fun onError(exception: ImageCaptureException) { if(!closed) onFailure("Calibration shot failed. Retry after preview resumes.") }
            })
        } catch(_: Exception) { onFailure("Calibration capture could not start.") }
    }
    fun close() {
        if(closed) return;closed=true
        val cases=listOfNotNull(preview,capture)
        if(cases.isNotEmpty()) provider?.unbind(*cases.toTypedArray())
        capture=null;preview=null
    }
}
