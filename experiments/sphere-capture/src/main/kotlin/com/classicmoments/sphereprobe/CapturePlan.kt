package com.classicmoments.sphereprobe

import kotlin.math.*

/** Feasibility code only: this directory is not an Android/Gradle app dependency. */
data class Vec3(val x: Float,val y: Float,val z: Float) {
    fun dot(v: Vec3)=x*v.x+y*v.y+z*v.z
}
data class CapturePose(val yaw: Float,val pitch: Float,val roll: Float=0f) {
    init { require(yaw in -360f..360f && pitch in -90f..90f && roll in -180f..180f) }
    fun basis(): CameraBasis {
        val y=yaw*PI/180;val p=pitch*PI/180;val r=roll*PI/180
        val right=Vec3(cos(y).toFloat(),0f,sin(y).toFloat())
        val up=Vec3((-sin(y)*sin(p)).toFloat(),cos(p).toFloat(),(cos(y)*sin(p)).toFloat())
        fun mix(a: Vec3,b: Vec3,t: Double,s: Double)=Vec3((a.x*t+b.x*s).toFloat(),(a.y*t+b.y*s).toFloat(),(a.z*t+b.z*s).toFloat())
        return CameraBasis(mix(right,up,cos(r),sin(r)),mix(up,right,cos(r),-sin(r)),
            Vec3((sin(y)*cos(p)).toFloat(),sin(p).toFloat(),(-cos(y)*cos(p)).toFloat()))
    }
}
data class CameraBasis(val right: Vec3,val up: Vec3,val forward: Vec3)
data class CaptureTarget(val id: Int,val pose: CapturePose)
object CapturePlan {
    val targets: List<CaptureTarget> = buildList {
        listOf(-60f,-20f,20f,60f).forEachIndexed { row,pitch ->
            val yaws=if(row%2==0) (0..330 step 30).toList() else (330 downTo 0 step 30).toList()
            yaws.forEach { add(CaptureTarget(size,CapturePose(it.toFloat(),pitch))) }
        }
        add(CaptureTarget(size,CapturePose(0f,90f)));add(CaptureTarget(size,CapturePose(0f,-90f)))
    }
    const val MAX_FRAME_EDGE=768
    const val MAX_SESSION_BYTES=96L*1024*1024
    const val MAX_OUTPUT_WIDTH=1024
    const val WORKER_LIMIT_NS=8_000_000_000L
    // rays xyz + accumulated rgb/weight/squared RGB + packed output; one decoded frame.
    fun primitiveWorkingBytes(outputWidth: Int,frameEdge: Int=MAX_FRAME_EDGE): Long {
        require(outputWidth in 64..MAX_OUTPUT_WIDTH && outputWidth%2==0 && frameEdge in 1..MAX_FRAME_EDGE)
        return outputWidth.toLong()*(outputWidth/2)*(3*4+5*4+4+1)+frameEdge.toLong()*frameEdge*4
    }
}
enum class Heat { NORMAL,LIGHT,MODERATE,SEVERE,UNKNOWN }
data class DeviceReadiness(val foreground: Boolean=false,val rotationSensor: Boolean=false,
    val calibratedCamera: Boolean=false,val calibratedSensorAxes: Boolean=false,val batteryPercent: Int=-1,
    val freeStorageBytes: Long=0,val memoryHeadroomBytes: Long=0,val heat: Heat=Heat.UNKNOWN) {
    fun refusal(): String? = when {
        !foreground -> "Foreground operation required"
        !rotationSensor -> "Rotation sensor unavailable"
        !calibratedCamera || !calibratedSensorAxes -> "Camera/sensor calibration unverified"
        batteryPercent !in 20..100 -> "Battery level too low or unknown"
        freeStorageBytes < 256L*1024*1024 -> "Insufficient storage reserve"
        memoryHeadroomBytes < 96L*1024*1024 -> "Insufficient memory headroom"
        heat==Heat.MODERATE || heat==Heat.SEVERE || heat==Heat.UNKNOWN -> "Processing paused: thermal state elevated or unknown"
        else -> null
    }
}
class CaptureStopped(message: String): IllegalStateException(message)


data class CaptureRecord(val targetId: Int,val encodedBytes: Long) {
    init { require(targetId in CapturePlan.targets.indices && encodedBytes in 1..CapturePlan.MAX_SESSION_BYTES) }
}
data class CaptureLedger(val records: Map<Int,CaptureRecord> = emptyMap()) {
    init { require(records.all { (id,frame) -> id==frame.targetId } && records.size<=50 && records.values.sumOf { it.encodedBytes }<=CapturePlan.MAX_SESSION_BYTES) }
    fun record(frame: CaptureRecord): CaptureLedger {
        val next=records+ (frame.targetId to frame)
        require(next.values.sumOf { it.encodedBytes }<=CapturePlan.MAX_SESSION_BYTES) { "Capture storage budget exceeded" }
        return CaptureLedger(next)
    }
    val complete get()=records.keys==CapturePlan.targets.map { it.id }.toSet()
}
object CaptureAlignment {
    fun refusal(target: CapturePose,actual: CapturePose,stableMillis: Long,sensorAgeMillis: Long,device: DeviceReadiness): String? {
        device.refusal()?.let { return it }
        if(sensorAgeMillis !in 0..150) return "Fresh orientation required"
        if(stableMillis<500) return "Hold still"
        val a=target.basis();val b=actual.basis()
        val angle=acos(((a.right.dot(b.right)+a.up.dot(b.up)+a.forward.dot(b.forward)-1)/2).toDouble().coerceIn(-1.0,1.0))*180/PI
        return if(angle>2.0) "Align with target" else null
    }
}
