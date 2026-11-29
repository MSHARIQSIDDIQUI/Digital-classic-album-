package com.classicmoments.studio

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.*
import android.os.*
import com.classicmoments.albums.*
import java.util.UUID

internal class SphereCalibrationSensors(context: Context,private val rotation: ()->Int): SensorEventListener {
    private val manager=context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor=manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        ?: manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    val epoch: String=UUID.randomUUID().toString()
    val buffer=CalibrationPoseBuffer()
    val available get()=sensor!=null
    private val matrix=FloatArray(9)
    fun start(): Boolean = sensor?.let { manager.registerListener(this,it,SensorManager.SENSOR_DELAY_GAME) } ?: false
    fun stop() { manager.unregisterListener(this) }
    override fun onAccuracyChanged(sensor: Sensor?,accuracy: Int) = Unit
    override fun onSensorChanged(event: SensorEvent) {
        if(event.values.size<3) return
        try {
            SensorManager.getRotationMatrixFromVector(matrix,event.values)
            buffer.add(SphereCalibration.pose(matrix,event.timestamp,rotation().coerceIn(0,3)))
        } catch(_: IllegalArgumentException) { /* Invalid samples age out and block capture. */ }
    }
}
internal fun calibrationResources(context: Context,foreground: Boolean): CalibrationResources {
    try {
        val power=context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val activity=context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val battery=context.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level=battery?.getIntExtra(BatteryManager.EXTRA_LEVEL,-1) ?: -1
        val scale=battery?.getIntExtra(BatteryManager.EXTRA_SCALE,-1) ?: -1
        val percent=if(level>=0 && scale>0) (level.toDouble()*100/scale).toInt().coerceIn(0,100) else -1
        val runtime=Runtime.getRuntime();val memory=ActivityManager.MemoryInfo();activity.getMemoryInfo(memory)
        return CalibrationResources(foreground,percent,if(Build.VERSION.SDK_INT>=29) power.currentThermalStatus else -1,
            StatFs(context.filesDir.absolutePath).availableBytes,runtime.maxMemory()-(runtime.totalMemory()-runtime.freeMemory()),memory.lowMemory)
    } catch(_: Exception) { return CalibrationResources(foreground=foreground) }
}
