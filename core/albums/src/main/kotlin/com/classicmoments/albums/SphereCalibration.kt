package com.classicmoments.albums

import kotlin.math.*

data class CalibrationPose(val timeNanos: Long,val heading: Float,val pitch: Float,val roll: Float) {
    init { require(timeNanos>=0 && heading in -180f..180f && pitch in -90f..90f && roll in -180f..180f) }
}
data class CalibrationResources(val foreground: Boolean=false,val battery: Int=-1,val thermalStatus: Int=-1,
    val freeBytes: Long=0,val heapHeadroom: Long=0,val systemLowMemory: Boolean=true) {
    fun refusal(): String? = when {
        !foreground -> "Preview paused while the app is not active."
        thermalStatus !in 0..1 -> "Preview paused: device heat is elevated or unavailable."
        battery !in 20..100 -> "Preview paused: battery is below 20% or unavailable."
        freeBytes < 256L*1024*1024 -> "Preview paused: at least 256 MB free storage is required."
        systemLowMemory || heapHeadroom < 96L*1024*1024 -> "Preview paused: not enough memory headroom."
        else -> null
    }
}
object SphereCalibration {
    const val MAX_JPEG_BYTES=4*1024*1024
    const val MAX_DIRECTORY_BYTES=32L*1024*1024
    const val MAX_PREVIEW_NANOS=120_000_000_000L
    val targets=listOf(0f,-20f,20f)
    val labels=listOf("Front","Left 20 degrees","Right 20 degrees")
    fun angle(value: Float): Float = (((value.toDouble()+180)%360+360)%360-180).toFloat()
    /** Android sensor matrix maps device coordinates to world East/North/Up. Back camera looks along -device Z. */
    fun pose(matrix: FloatArray,time: Long,displayQuarterTurns: Int): CalibrationPose {
        require(matrix.size==9 && matrix.all { it.isFinite() } && displayQuarterTurns in 0..3)
        val fx=-matrix[2];val fy=-matrix[5];val fz=-matrix[8]
        val up=when(displayQuarterTurns) {
            0 -> floatArrayOf(matrix[1],matrix[4],matrix[7])
            1 -> floatArrayOf(-matrix[0],-matrix[3],-matrix[6])
            2 -> floatArrayOf(-matrix[1],-matrix[4],-matrix[7])
            else -> floatArrayOf(matrix[0],matrix[3],matrix[6])
        }
        require(abs(fx*fx+fy*fy+fz*fz-1)<.03 && abs(up.sumOf { (it*it).toDouble() }-1)<.03 && abs(fx*up[0]+fy*up[1]+fz*up[2])<.03)
        val heading=(atan2(fx,fy)*180/PI).toFloat()
        val pitch=(asin(fz.coerceIn(-1f,1f))*180/PI).toFloat()
        val norm=sqrt((1-fz*fz).coerceAtLeast(0f))
        val roll=if(norm<.01f) 0f else {
            val ex=-fz*fx/norm;val ey=-fz*fy/norm;val ez=(1-fz*fz)/norm
            val sine=fx*(ey*up[2]-ez*up[1])+fy*(ez*up[0]-ex*up[2])+fz*(ex*up[1]-ey*up[0])
            (atan2(sine,ex*up[0]+ey*up[1]+ez*up[2])*180/PI).toFloat()
        }
        return CalibrationPose(time,heading,pitch,roll)
    }
    fun previewExpired(start: Long,now: Long)=start>0 && (now<start || now-start>=MAX_PREVIEW_NANOS)
    fun distance(a: CalibrationPose,b: CalibrationPose)=maxOf(abs(angle(a.heading-b.heading)),abs(a.pitch-b.pitch),abs(angle(a.roll-b.roll)))
    fun captureRefusal(pose: CalibrationPose?,reference: Float?,slot: Int,stableNanos: Long,now: Long): String? {
        require(slot in targets.indices)
        if(pose==null || now<pose.timeNanos || now-pose.timeNanos>200_000_000) return "Waiting for fresh orientation."
        if(reference==null || !reference.isFinite()) return "Set the front reference first."
        if(abs(angle(pose.heading-reference-targets[slot]))>3 || abs(pose.pitch)>5 || abs(pose.roll)>5) return "Align direction and keep the phone level."
        if(stableNanos<500_000_000) return "Hold still for half a second."
        return null
    }
}
class CalibrationPoseBuffer {
    private val poses=ArrayDeque<CalibrationPose>()
    private var anchor: CalibrationPose?=null;private var stableSince=0L
    val latest get()=poses.lastOrNull()
    val stableNanos get()=latest?.let { (it.timeNanos-stableSince).coerceAtLeast(0) } ?: 0
    fun add(pose: CalibrationPose) {
        if(latest?.let { pose.timeNanos<=it.timeNanos }==true) return
        if(anchor==null || SphereCalibration.distance(anchor!!,pose)>.7f) { anchor=pose;stableSince=pose.timeNanos }
        poses.addLast(pose);while(poses.size>160) poses.removeFirst()
    }
    fun nearest(time: Long): CalibrationPose? {
        if(time<0) return null
        return poses.minByOrNull { abs(it.timeNanos-time) }?.takeIf { abs(it.timeNanos-time)<=150_000_000 }
    }
}
