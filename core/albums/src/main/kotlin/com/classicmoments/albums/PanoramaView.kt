package com.classicmoments.albums

import kotlin.math.*

/** Rectilinear camera inside a full 360x180 equirectangular image. Angles are degrees. */
data class PanoramaView(val yaw: Float = 0f, val pitch: Float = 0f, val fieldOfView: Float = 75f) {
    init { require(yaw.isFinite() && yaw >= -180f && yaw < 180f && pitch in -85f..85f && fieldOfView in 35f..100f) }
    fun look(yawDelta: Float, pitchDelta: Float): PanoramaView {
        if(!yawDelta.isFinite() || !pitchDelta.isFinite()) return this
        val angle=((yaw.toDouble()+yawDelta+180)%360+360)%360-180
        return copy(yaw=angle.toFloat().coerceAtMost(179.99998f),pitch=(pitch.toDouble()+pitchDelta).coerceIn(-85.0,85.0).toFloat())
    }
    fun drag(dx: Float, dy: Float, viewportHeight: Int): PanoramaView {
        if(viewportHeight <= 0 || !dx.isFinite() || !dy.isFinite()) return this
        return look((-dx.toDouble()*fieldOfView/viewportHeight).coerceIn(-1e6,1e6).toFloat(),
            (dy.toDouble()*fieldOfView/viewportHeight).coerceIn(-1e6,1e6).toFloat())
    }
    fun zoom(factor: Float): PanoramaView = if(!factor.isFinite() || factor <= 0) this
        else copy(fieldOfView=(fieldOfView.toDouble()/factor).coerceIn(35.0,100.0).toFloat())

    /** CPU projection reference for mathematical and shader-output tests. NDC: centre0, edges +/-1. */
    fun uv(x: Float = 0f, y: Float = 0f, aspect: Float = 1f): Pair<Float,Float> {
        require(x.isFinite() && y.isFinite() && aspect.isFinite() && aspect > 0)
        val t=tan(fieldOfView*PI/360);val rx=x*aspect*t;val ry=y*t;val rz=-1.0
        val p=pitch*PI/180;val a=yaw*PI/180
        val py=cos(p)*ry-sin(p)*rz;val pz=sin(p)*ry+cos(p)*rz
        val vx=cos(a)*rx-sin(a)*pz;val vz=sin(a)*rx+cos(a)*pz
        val length=sqrt(vx*vx+py*py+vz*vz)
        val u=((.5+atan2(vx,-vz)/(2*PI))%1+1)%1
        return u.toFloat() to (.5-asin((py/length).coerceIn(-1.0,1.0))/PI).toFloat()
    }
    companion object {
        fun supports(width: Int,height: Int): Boolean = width >= 64 && height >= 32 && abs(width.toDouble()/height-2) <= .04
    }
}
