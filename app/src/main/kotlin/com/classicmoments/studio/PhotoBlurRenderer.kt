package com.classicmoments.studio

import android.graphics.Bitmap
import com.classicmoments.albums.PhotoEdits
import kotlin.math.*

/** Bounded offline separable box blur. The source passed here is the private output bitmap. */
internal object PhotoBlurRenderer {
    fun apply(output: Bitmap, edits: PhotoEdits) {
        if (edits.blurStrength == 0f) return
        val scale = min(1f, 512f / max(output.width, output.height))
        val w = (output.width * scale).roundToInt().coerceAtLeast(1)
        val h = (output.height * scale).roundToInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(output, w, h, true)
        // createScaledBitmap may return output itself; never recycle or modify it here.
        val pixels = IntArray(w * h)
        try { small.getPixels(pixels, 0, w, 0, 0, w, h) }
        finally { if (small !== output) small.recycle() }
        val radius = (min(w, h) * 0.05f * edits.blurStrength).roundToInt().coerceAtLeast(1)
        val scratch = IntArray(pixels.size)
        pass(pixels, scratch, w, h, radius, true)
        pass(scratch, pixels, w, h, radius, false)
        val blurred = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        try {
            val full = Bitmap.createScaledBitmap(blurred, output.width, output.height, true)
            try {
                val originalRow = IntArray(output.width)
                val blurredRow = IntArray(output.width)
                val shortEdge = min(output.width, output.height).toFloat()
                val focusRadius = shortEdge * edits.focusRadius
                val feather = (shortEdge * 0.08f).coerceAtLeast(1f)
                for (y in 0 until output.height) {
                    output.getPixels(originalRow, 0, output.width, 0, y, output.width, 1)
                    full.getPixels(blurredRow, 0, output.width, 0, y, output.width, 1)
                    for (x in originalRow.indices) {
                        val distance = hypot(x - edits.focusX * (output.width - 1), y - edits.focusY * (output.height - 1))
                        var amount = if (edits.focusEnabled) ((distance - focusRadius) / feather).coerceIn(0f, 1f) else 1f
                        amount = amount * amount * (3f - 2f * amount)
                        originalRow[x] = blend(originalRow[x], blurredRow[x], amount)
                    }
                    output.setPixels(originalRow, 0, output.width, 0, y, output.width, 1)
                }
            } finally { if (full !== blurred) full.recycle() }
        } finally { blurred.recycle() }
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun channel(shift: Int): Int = (((a ushr shift) and 255) * (1f - t) + ((b ushr shift) and 255) * t).roundToInt()
        return (255 shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    private fun pass(input: IntArray, output: IntArray, w: Int, h: Int, radius: Int, horizontal: Boolean) {
        val length = if (horizontal) w else h
        val lines = if (horizontal) h else w
        val count = radius * 2 + 1
        for (line in 0 until lines) {
            fun pixel(position: Int): Int = input[if (horizontal) line * w + position.coerceIn(0, length - 1)
                else position.coerceIn(0, length - 1) * w + line]
            var red = 0; var green = 0; var blue = 0
            for (offset in -radius..radius) {
                val p = pixel(offset); red += (p ushr 16) and 255; green += (p ushr 8) and 255; blue += p and 255
            }
            for (position in 0 until length) {
                output[if (horizontal) line * w + position else position * w + line] =
                    (255 shl 24) or ((red / count) shl 16) or ((green / count) shl 8) or (blue / count)
                val remove = pixel(position - radius); val add = pixel(position + radius + 1)
                red += ((add ushr 16) and 255) - ((remove ushr 16) and 255)
                green += ((add ushr 8) and 255) - ((remove ushr 8) and 255)
                blue += (add and 255) - (remove and 255)
            }
        }
    }
}
