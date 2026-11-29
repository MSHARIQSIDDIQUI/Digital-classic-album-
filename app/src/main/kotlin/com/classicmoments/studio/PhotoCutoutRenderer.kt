package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import java.nio.FloatBuffer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToInt

internal object PhotoCutoutRenderer {
    /** Soft confidence alpha retains fine edges and preserves any transparency in the source. */
    suspend fun mask(source: Bitmap, confidence: FloatBuffer): Bitmap {
        val buffer = confidence.duplicate().apply { rewind() }
        require(buffer.remaining() == source.width * source.height) { "Unexpected foreground mask dimensions" }
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val row = IntArray(source.width)
        var visible = false
        try {
            for (y in 0 until source.height) {
                currentCoroutineContext().ensureActive()
                source.getPixels(row, 0, source.width, 0, y, source.width, 1)
                for (x in row.indices) {
                    val value = buffer.get()
                    val strength = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
                    val alpha = ((row[x] ushr 24) * strength).roundToInt().coerceIn(0, 255)
                    if (alpha > 16) visible = true
                    row[x] = if (alpha == 0) 0 else (alpha shl 24) or (row[x] and 0x00FFFFFF)
                }
                output.setPixels(row, 0, source.width, 0, y, source.width, 1)
            }
            check(visible) { "No clear foreground was found. Try a photo with a more distinct subject." }
            return output
        } catch (error: Throwable) { output.recycle(); throw error }
    }
    fun composite(source: Bitmap, background: Int?): Bitmap {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        try {
            Canvas(output).apply { if (background != null) drawColor(background); drawBitmap(source, 0f, 0f, null) }
            return output
        } catch (error: Throwable) { output.recycle(); throw error }
    }
}
