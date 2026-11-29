package com.classicmoments.studio

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.graphics.ImageFormat
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Read-only capability probe: no camera open, captures, sensor subscription or album/database access. */
class SphereCaptureReadinessTest {
    @Test fun reportCapabilitiesWithoutEnablingCapture() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val sensors=context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val cameras=context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val power=context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val activity=context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val battery=context.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level=battery?.getIntExtra(BatteryManager.EXTRA_LEVEL,-1) ?: -1
        val scale=battery?.getIntExtra(BatteryManager.EXTRA_SCALE,-1) ?: -1
        val percent=if(level>=0 && scale>0) (level.toDouble()*100/scale).toInt().coerceIn(0,100) else -1
        val runtime=Runtime.getRuntime();val heap=runtime.maxMemory()-(runtime.totalMemory()-runtime.freeMemory())
        val rear=JSONArray();var cameraError: String?=null
        try {
            for(id in cameras.cameraIdList.take(10)) {
                val info=cameras.getCameraCharacteristics(id)
                if(info.get(CameraCharacteristics.LENS_FACING)!=CameraCharacteristics.LENS_FACING_BACK) continue
                val physical=info.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                val focals=info.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                val jpeg=info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(ImageFormat.JPEG)
                rear.put(JSONObject().apply {
                    put("hasSensorGeometry",physical!=null && physical.width>0 && physical.height>0 && focals?.any { it>0 }==true)
                    put("hasJpegOutput",jpeg?.isNotEmpty()==true)
                    put("sensorOrientationDegrees",info.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: JSONObject.NULL)
                })
            }
        } catch(_: Exception) { cameraError="Camera metadata unavailable; calibration remains unverified" }
        val result=JSONObject().apply {
            put("readOnlyProbe",true);put("cameraOpened",false);put("captureEnabled",false);put("calibrationVerified",false)
            put("api",Build.VERSION.SDK_INT)
            put("gameRotationVector",sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)!=null)
            put("rotationVector",sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)!=null)
            put("batteryPercent",percent)
            put("thermalStatus",if(Build.VERSION.SDK_INT>=29) power.currentThermalStatus else -1)
            put("memoryClassMiB",activity.memoryClass);put("estimatedAppHeapHeadroomMiB",heap/(1024*1024))
            put("freeStorageMiB",StatFs(context.filesDir.absolutePath).availableBytes/(1024*1024))
            put("rearCameras",rear)
            if(cameraError!=null) put("cameraMetadataNote",cameraError)
            put("limitation","One-time snapshot only. Does not measure active-camera memory, live thermal response, sensor freshness/axes or actual capture calibration.")
        }
        val file=File(context.cacheDir,"sphere-capture-readiness.json")
        file.writeText(result.toString(2))
        assertTrue(file.length() in 1..32768);assertFalse(result.getBoolean("captureEnabled"))
        println("SPHERE_READINESS "+result.toString())
    }
}
