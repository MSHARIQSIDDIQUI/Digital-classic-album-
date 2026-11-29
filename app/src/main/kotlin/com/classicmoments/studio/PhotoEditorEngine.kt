package com.classicmoments.studio

import android.graphics.*
import androidx.exifinterface.media.ExifInterface
import android.os.Build
import com.classicmoments.albums.*
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

internal object PhotoEditorEngine {
    fun decode(file: File, maxEdge: Int): Bitmap {
        require(maxEdge in 1..2048)
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val factor = minOf(1f, maxEdge.toFloat() / maxOf(info.size.width, info.size.height))
                decoder.setTargetSize((info.size.width * factor).roundToInt().coerceAtLeast(1),
                    (info.size.height * factor).roundToInt().coerceAtLeast(1))
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Unsupported photo")
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxEdge) sample *= 2
        val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
            inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: throw IOException("Photo cannot be decoded")
        val orientation = try { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
            catch (_: IOException) { 1 }
        val transform = Matrix().apply {
            when (orientation) {
                2 -> setScale(-1f, 1f)
                3 -> setRotate(180f)
                4 -> setScale(1f, -1f)
                5 -> { setRotate(90f); postScale(-1f, 1f) }
                6 -> setRotate(90f)
                7 -> { setRotate(270f); postScale(-1f, 1f) }
                8 -> setRotate(270f)
            }
        }
        if (transform.isIdentity) return decoded
        return try { Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true) }
            finally { decoded.recycle() }
    }

    fun render(source: Bitmap, edits: PhotoEdits, checkCancelled: () -> Unit = {}): Bitmap {
        val retouched = if (edits.beauty.strokes.isEmpty()) source else PhotoBeautyRenderer.render(source, edits.beauty, checkCancelled)
        try { return renderAdjusted(retouched, edits) }
        finally { if (retouched !== source) retouched.recycle() }
    }

    private fun renderAdjusted(source: Bitmap, edits: PhotoEdits): Bitmap {
        val rotated = if (edits.quarterTurns == 0) source else Bitmap.createBitmap(source, 0, 0,
            source.width, source.height, Matrix().apply { postRotate(edits.quarterTurns * 90f) }, true)
        try {
            val bounds = edits.cropBounds(rotated.width, rotated.height)
            val width = bounds.width
            val height = bounds.height
            val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val colors = ColorMatrix().apply { setSaturation(if (edits.filter == PhotoFilter.MONO) 0f else edits.saturation) }
                val c = edits.contrast
                val shift = 128f * (1f - c) + edits.brightness * 255f
                colors.postConcat(ColorMatrix(floatArrayOf(c,0f,0f,0f,shift, 0f,c,0f,0f,shift,
                    0f,0f,c,0f,shift, 0f,0f,0f,1f,0f)))
                if (edits.filter == PhotoFilter.WARM) colors.postConcat(ColorMatrix(floatArrayOf(
                    1.08f,0f,0f,0f,3f, 0f,1f,0f,0f,0f, 0f,0f,0.9f,0f,0f, 0f,0f,0f,1f,0f)))
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(colors) }
                Canvas(output).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(rotated, -bounds.left.toFloat(), -bounds.top.toFloat(), paint)
                }
                PhotoBlurRenderer.apply(output, edits)
                PhotoDecorationRenderer.draw(Canvas(output), width, height, edits)
                return output
            } catch (error: Throwable) { output.recycle(); throw error }
        } finally { if (rotated !== source) rotated.recycle() }
    }
}
