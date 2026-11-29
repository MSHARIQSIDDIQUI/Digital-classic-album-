package com.classicmoments.albums

import kotlin.math.*

/** Offline local retouch. Explicit painted regions, no face inference, source mutation or medical claims. */
object BeautyRetouch {
    fun render(input: IntArray, width: Int, height: Int, edits: BeautyEdits, checkCancelled: () -> Unit = {}): IntArray {
        require(width in 1..2048 && height in 1..2048 && input.size == width * height)
        val output = input.copyOf()
        for (stroke in edits.strokes) {
            checkCancelled()
            val r = max(1f, min(width, height) * stroke.radius)
            fun px(p: BeautyPoint) = p.x / 10000f * (width - 1)
            fun py(p: BeautyPoint) = p.y / 10000f * (height - 1)
            val left = floor(stroke.points.minOf(::px) - r).toInt().coerceAtLeast(0)
            val right = ceil(stroke.points.maxOf(::px) + r).toInt().coerceAtMost(width - 1)
            val top = floor(stroke.points.minOf(::py) - r).toInt().coerceAtLeast(0)
            val bottom = ceil(stroke.points.maxOf(::py) + r).toInt().coerceAtMost(height - 1)
            val mw = right - left + 1; val mask = ByteArray(mw * (bottom - top + 1))
            fun stamp(cx: Float, cy: Float) {
                for (y in max(top, floor(cy-r).toInt())..min(bottom, ceil(cy+r).toInt())) {
                    checkCancelled()
                    for (x in max(left, floor(cx-r).toInt())..min(right, ceil(cx+r).toInt())) {
                        val distance = hypot(x - cx, y - cy) / r
                        val t = ((1f - distance) / .65f).coerceIn(0f, 1f)
                        val alpha = (255 * t * t * (3 - 2 * t)).roundToInt()
                        val index = (y - top) * mw + x - left
                        if (alpha > (mask[index].toInt() and 255)) mask[index] = alpha.toByte()
                    }
                }
            }
            val first = stroke.points.first(); stamp(px(first), py(first))
            stroke.points.zipWithNext().forEach { (a,b) ->
                val ax = px(a); val ay = py(a); val bx = px(b); val by = py(b)
                val steps = ceil(hypot(bx-ax, by-ay) / max(1f, r * .4f)).toInt().coerceAtLeast(1)
                for (step in 1..steps) { val t = step.toFloat()/steps; stamp(ax+(bx-ax)*t, ay+(by-ay)*t) }
            }
            val sample = stroke.sample
            // Match surrounding colour to the selected clean patch, retaining its texture.
            val offsets = FloatArray(3)
            if (stroke.tool == BeautyTool.BLEMISH && sample != null) {
                val targetMean = FloatArray(3); val sourceMean = FloatArray(3); var count = 0
                for (i in 0 until 24) {
                    val a = i * (2 * PI / 24); val dx = cos(a).toFloat() * r * 1.2f; val dy = sin(a).toFloat() * r * 1.2f
                    val tx = (px(first)+dx).roundToInt(); val ty = (py(first)+dy).roundToInt()
                    val sx = (px(sample)+dx).roundToInt(); val sy = (py(sample)+dy).roundToInt()
                    if (tx !in 0 until width || ty !in 0 until height || sx !in 0 until width || sy !in 0 until height) continue
                    val t = input[ty*width+tx]; val s = input[sy*width+sx]
                    if ((t ushr 24) < 250 || (s ushr 24) < 250) continue
                    for (c in 0..2) { val shift = 16-c*8; targetMean[c] += (t ushr shift) and 255; sourceMean[c] += (s ushr shift) and 255 }; count++
                }
                if (count > 0) for (c in 0..2) offsets[c] = ((targetMean[c]-sourceMean[c])/count).coerceIn(-24f,24f)
            }
            for (y in top..bottom) {
                checkCancelled()
                for (x in left..right) {
                    val amount = (mask[(y-top)*mw+x-left].toInt() and 255) / 255f * stroke.strength
                    if (amount == 0f) continue
                    val index = y*width+x; val original = output[index]
                    var donor = original
                    if (stroke.tool == BeautyTool.BLEMISH && sample != null) {
                        val sx = (px(sample)+x-px(first)).roundToInt(); val sy = (py(sample)+y-py(first)).roundToInt()
                        if (sx !in 0 until width || sy !in 0 until height) continue
                        donor = input[sy*width+sx]
                        if ((donor ushr 24) < 250) continue
                    }
                    var result = original and -0x1000000
                    for (c in 0..2) {
                        val shift = 16-c*8; val channel = (original ushr shift) and 255
                        val target = when (stroke.tool) {
                            BeautyTool.BLEMISH -> (((donor ushr shift) and 255) + offsets[c]).coerceIn(0f,255f)
                            BeautyTool.UNDER_EYE -> channel + (255-channel)*.18f
                            BeautyTool.TONE -> {
                                val light = if (stroke.lightness >= 0) channel+(255-channel)*stroke.lightness else channel*(1+stroke.lightness)
                                (light + (if(c == 0) 1 else if(c == 2) -1 else 0)*stroke.warmth*40).coerceIn(0f,255f)
                            }
                        }
                        result = result or ((channel+(target-channel)*amount).roundToInt().coerceIn(0,255) shl shift)
                    }
                    output[index] = result
                }
            }
        }
        return output
    }
}
