package com.classicmoments.albums

import kotlin.math.*

/** Fixed-point source-image coordinates survive preview/export sizes and draft restoration exactly. */
data class BeautyPoint(val x: Int, val y: Int) {
    init { require(x in 0..10000 && y in 0..10000) }
    companion object {
        fun at(x: Float, y: Float): BeautyPoint {
            require(x.isFinite() && y.isFinite())
            return BeautyPoint((x.coerceIn(0f, 1f) * 10000).roundToInt(), (y.coerceIn(0f, 1f) * 10000).roundToInt())
        }
    }
}
enum class BeautyTool(val label: String) { BLEMISH("Blemish"), UNDER_EYE("Under-eye"), TONE("Skin tone") }
data class BeautyStroke(val tool: BeautyTool, val points: List<BeautyPoint>, val radius: Float = .02f,
    val strength: Float = .5f, val lightness: Float = .1f, val warmth: Float = 0f, val sample: BeautyPoint? = null) {
    init {
        require(points.isNotEmpty() && points.size <= MAX_POINTS)
        require(radius in .005f.. .08f && strength in .1f..1f)
        require(lightness in -.3f.. .3f && warmth in -.3f.. .3f)
        require(tool != BeautyTool.BLEMISH || (sample != null && points.size == 1))
    }
    companion object { const val MAX_POINTS = 32 }
}
data class BeautyEdits(val strokes: List<BeautyStroke> = emptyList()) {
    init { require(strokes.size <= MAX_STROKES) }
    fun append(stroke: BeautyStroke) = if (strokes.size < MAX_STROKES) copy(strokes = strokes + stroke) else this
    companion object { const val MAX_STROKES = 40 }
}

/** Mapping for an aspect-fit source image, with explicit zoom and a normalized viewport centre. */
data class BeautyViewport(val imageWidth: Int, val imageHeight: Int, val width: Float, val height: Float,
    val zoom: Float = 1f, val centreX: Float = .5f, val centreY: Float = .5f) {
    init { require(imageWidth > 0 && imageHeight > 0 && width.isFinite() && height.isFinite() && width > 0 && height > 0)
        require(zoom in 1f..4f && centreX in 0f..1f && centreY in 0f..1f) }
    val scale = min(width / imageWidth, height / imageHeight) * zoom
    val left = width / 2 - centreX * imageWidth * scale
    val top = height / 2 - centreY * imageHeight * scale
    fun point(x: Float, y: Float): BeautyPoint? {
        if (!x.isFinite() || !y.isFinite() || x !in 0f..width || y !in 0f..height) return null
        val u = (x - left) / (imageWidth * scale); val v = (y - top) / (imageHeight * scale)
        return if (u.isFinite() && v.isFinite() && u in 0f..1f && v in 0f..1f) BeautyPoint.at(u, v) else null
    }
}
