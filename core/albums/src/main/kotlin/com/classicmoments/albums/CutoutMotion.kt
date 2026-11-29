package com.classicmoments.albums

import kotlin.math.PI
import kotlin.math.sin

/** Positions are fractions of half the output frame; positive y points down in the UI. */
data class CutoutPlacement(val x: Float = 0f, val y: Float = 0f, val scale: Float = 1f) {
    init { require(x.isFinite() && x in -1f..1f && y.isFinite() && y in -1f..1f && scale.isFinite() && scale in 0.2f..2f) }
}
data class CutoutBackdrop(val x: Float = 0f, val y: Float = 0f, val zoom: Float = 1f) {
    init { require(x.isFinite() && x in -1f..1f && y.isFinite() && y in -1f..1f && zoom.isFinite() && zoom in 1f..3f) }
}
data class CutoutPose(val x: Float, val y: Float, val scale: Float, val rotation: Float = 0f)
enum class CutoutMotion(val label: String) { ZOOM("Slow zoom"), FLOAT("Float"), SWAY("Gentle sway") }
data class CutoutAnimation(val seconds: Int = 5, val motion: CutoutMotion = CutoutMotion.ZOOM) {
    init { require(seconds in listOf(3, 5, 8)) }
    fun pose(placement: CutoutPlacement, progress: Float): CutoutPose {
        require(progress.isFinite())
        val p = progress.coerceIn(0f, 1f)
        val wave = sin(2 * PI * p).toFloat()
        return when (motion) {
            CutoutMotion.ZOOM -> CutoutPose(placement.x, placement.y, placement.scale * (1f + 0.1f * p * p * (3 - 2 * p)))
            CutoutMotion.FLOAT -> CutoutPose(placement.x, (placement.y - 0.08f * sin(PI * p).toFloat()).coerceIn(-1f, 1f), placement.scale)
            CutoutMotion.SWAY -> CutoutPose((placement.x + 0.08f * wave).coerceIn(-1f, 1f), placement.y, placement.scale, 3f * wave)
        }
    }
}
