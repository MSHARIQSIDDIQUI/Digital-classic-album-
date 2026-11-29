package com.classicmoments.sphereprobe

import kotlin.math.*

data class ProbeFrame(val width: Int,val height: Int,val pixels: IntArray,val pose: CapturePose,
    val horizontalFov: Float,val verticalFov: Float) {
    init { require(width in 2..CapturePlan.MAX_FRAME_EDGE && height in 2..CapturePlan.MAX_FRAME_EDGE && pixels.size==width*height)
        require(horizontalFov in 45f..90f && verticalFov in 60f..100f) }
}
data class StitchMetrics(val coverage: Double,val overlapRms: Double,val overlapPixels: Int,val elapsedNanos: Long) {
    val qualityAccepted get() = coverage>=.995 && overlapPixels>0 && overlapRms<=12.0
}
data class StitchPreview(val width: Int,val height: Int,val pixels: IntArray,val metrics: StitchMetrics)

/** Pose-only projection/feather blending; no feature alignment, lens correction or parallax repair. */
object PoseStitcher {
    fun render(width: Int=512,readiness: ()->DeviceReadiness={ DeviceReadiness() },
        cancelled: ()->Boolean={ false },clock: ()->Long=System::nanoTime,
        source: (CaptureTarget)->ProbeFrame?): StitchPreview {
        require(width in 64..CapturePlan.MAX_OUTPUT_WIDTH && width%2==0)
        val started=clock()
        fun checkBudget() {
            if(cancelled()) throw CaptureStopped("Cancelled")
            readiness().refusal()?.let { throw CaptureStopped(it) }
            if(clock()-started >= CapturePlan.WORKER_LIMIT_NS) throw CaptureStopped("Processing time budget exceeded")
        }
        checkBudget()
        val height=width/2;val count=width*height
        val rx=FloatArray(count);val ry=FloatArray(count);val rz=FloatArray(count)
        val red=FloatArray(count);val green=FloatArray(count);val blue=FloatArray(count);val weights=FloatArray(count);val squared=FloatArray(count);val contributors=ByteArray(count)
        val longitude=DoubleArray(width) { (it+.5)/width*2*PI-PI }
        for(y in 0 until height) {
            checkBudget();val latitude=PI/2-(y+.5)/height*PI;val c=cos(latitude);val s=sin(latitude).toFloat()
            for(x in 0 until width) { val i=y*width+x;rx[i]=(sin(longitude[x])*c).toFloat();ry[i]=s;rz[i]=(-cos(longitude[x])*c).toFloat() }
        }
        for(target in CapturePlan.targets) {
            checkBudget()
            val frame=source(target) ?: throw CaptureStopped("Missing frame ${target.id}; keep the capture session")
            val basis=frame.pose.basis();val hf=tan(frame.horizontalFov*PI/360).toFloat();val vf=tan(frame.verticalFov*PI/360).toFloat()
            for(y in 0 until height) {
                checkBudget()
                for(x in 0 until width) {
                    val i=y*width+x;val vx=rx[i];val vy=ry[i];val vz=rz[i]
                    val depth=vx*basis.forward.x+vy*basis.forward.y+vz*basis.forward.z
                    if(depth<=.01f) continue
                    val nx=(vx*basis.right.x+vy*basis.right.y+vz*basis.right.z)/(depth*hf)
                    val ny=(vx*basis.up.x+vy*basis.up.y+vz*basis.up.z)/(depth*vf)
                    val edge=1f-max(abs(nx),abs(ny));if(edge<=0) continue
                    val sx=(nx+1)*.5f*(frame.width-1);val sy=(1-ny)*.5f*(frame.height-1)
                    val x0=sx.toInt().coerceIn(0,frame.width-1);val y0=sy.toInt().coerceIn(0,frame.height-1)
                    val x1=min(frame.width-1,x0+1);val y1=min(frame.height-1,y0+1);val fx=sx-x0;val fy=sy-y0
                    val a=frame.pixels[y0*frame.width+x0];val b=frame.pixels[y0*frame.width+x1]
                    val c=frame.pixels[y1*frame.width+x0];val d=frame.pixels[y1*frame.width+x1]
                    if((a ushr 24)!=255 || (b ushr 24)!=255 || (c ushr 24)!=255 || (d ushr 24)!=255) continue
                    fun channel(shift: Int): Float {
                        val upper=((a ushr shift) and 255)*(1-fx)+((b ushr shift) and 255)*fx
                        val lower=((c ushr shift) and 255)*(1-fx)+((d ushr shift) and 255)*fx
                        return upper*(1-fy)+lower*fy
                    }
                    val r=channel(16);val g=channel(8);val bl=channel(0);val weight=edge*edge
                    if(weight>.01f) contributors[i]=(contributors[i]+1).toByte()
                    red[i]+=r*weight;green[i]+=g*weight;blue[i]+=bl*weight;weights[i]+=weight
                    squared[i]+=(r*r+g*g+bl*bl)*weight
                }
            }
        }
        checkBudget()
        val pixels=IntArray(count);var covered=0;var overlaps=0;var variance=0.0
        for(y in 0 until height) {
            checkBudget()
            for(x in 0 until width) {
                val i=y*width+x;val w=weights[i]
                if(w<=.0001f) continue
                covered++
                val r=red[i]/w;val g=green[i]/w;val b=blue[i]/w
                pixels[i]=0xff000000.toInt() or (r.roundToInt().coerceIn(0,255) shl 16) or (g.roundToInt().coerceIn(0,255) shl 8) or b.roundToInt().coerceIn(0,255)
                if(contributors[i]>=2 && w>.05f) { variance+=max(0.0,squared[i].toDouble()/w-(r.toDouble()*r+g.toDouble()*g+b.toDouble()*b))/3;overlaps++ }
            }
        }
        return StitchPreview(width,height,pixels,StitchMetrics(covered.toDouble()/count,if(overlaps==0) Double.POSITIVE_INFINITY else sqrt(variance/overlaps),overlaps,clock()-started))
    }
}
