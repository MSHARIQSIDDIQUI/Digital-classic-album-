package com.classicmoments.albums

import kotlin.math.*

/** Local patch matching, not skin/face detection. Null means manual sampling is preferable. */
object AutoHeal {
    fun find(input: IntArray, width: Int, height: Int, target: BeautyPoint, radius: Float,
        checkCancelled: () -> Unit = {}): BeautyPoint? {
        require(width in 1..2048 && height in 1..2048 && input.size == width*height && radius in .005f.. .08f)
        if(min(width,height) < 32) return null
        val r=max(2f,min(width,height)*radius)
        val tx=target.x/10000f*(width-1); val ty=target.y/10000f*(height-1)
        fun pixel(x: Float,y: Float): Int? {
            if(x < 0 || y < 0 || x > width-1 || y > height-1) return null
            return input[y.roundToInt()*width+x.roundToInt()].takeIf { (it ushr 24) >= 250 }
        }
        fun channels(p: Int)=floatArrayOf(((p ushr 16) and 255).toFloat(),((p ushr 8) and 255).toFloat(),(p and 255).toFloat())
        fun ring(x: Float,y: Float): List<FloatArray>? {
            val points=mutableListOf<FloatArray>()
            for(i in 0 until 16) {
                val angle=i*2*PI/16; val px=pixel(x+cos(angle).toFloat()*r*1.35f,y+sin(angle).toFloat()*r*1.35f) ?: return null
                points+=channels(px)
            }
            return points
        }
        fun mean(values: List<FloatArray>)=FloatArray(3) { c -> values.sumOf { it[c].toDouble() }.toFloat()/values.size }
        fun variance(values: List<FloatArray>,mean: FloatArray)=values.sumOf { v -> (0..2).sumOf { c -> (v[c]-mean[c]).toDouble().pow(2) } }.toFloat()/(values.size*3)
        val targetRing=ring(tx,ty) ?: return null;val targetMean=mean(targetRing)
        val targetVariance=variance(targetRing,targetMean)
        // Reject highly contrasted surrounds rather than forcing a match.
        if(targetVariance > 900f) return null
        var best: BeautyPoint?=null;var bestScore=Float.POSITIVE_INFINITY
        for(distance in listOf(2.8f,4f,5.5f)) for(direction in 0 until 16) {
            checkCancelled()
            val angle=direction*2*PI/16;val x=tx+cos(angle).toFloat()*r*distance;val y=ty+sin(angle).toFloat()*r*distance
            val candidateRing=ring(x,y) ?: continue;val candidateMean=mean(candidateRing)
            val colour=(0..2).sumOf { c -> (candidateMean[c]-targetMean[c]).toDouble().pow(2) }.toFloat()/3
            if(colour > 625f) continue
            val inner=mutableListOf<FloatArray>()
            for(iy in -2..2) for(ix in -2..2) pixel(x+ix*r*.3f,y+iy*r*.3f)?.let { inner+=channels(it) }
            if(inner.size != 25) continue
            val innerMean=mean(inner);val innerVariance=variance(inner,innerMean)
            if(innerVariance > max(100f,targetVariance*2+36)) continue
            val centre=channels(pixel(x,y) ?: continue)
            val outlier=(0..2).maxOf { abs(centre[it]-innerMean[it]) }
            if(outlier > 18f) continue
            val ringVariance=variance(candidateRing,candidateMean)
            if(ringVariance > max(225f,targetVariance*2+64)) continue
            val score=colour+abs(ringVariance-targetVariance)*.5f+innerVariance*.25f+distance*2
            if(score < bestScore) { bestScore=score;best=BeautyPoint.at(x/(width-1),y/(height-1)) }
        }
        return best
    }
}
